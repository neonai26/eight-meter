package com.eightmeter.app.protocol;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@SuppressLint("MissingPermission")
public final class BleTransport {

    public static final UUID NB_SERVICE = UUID.fromString("6e400001-0000-0000-006e-696e65626f74");
    public static final UUID NB_WRITE = UUID.fromString("6e400002-0000-0000-006e-696e65626f74");
    public static final UUID NB_NOTIFY = UUID.fromString("6e400004-0000-0000-006e-696e65626f74");
    public static final UUID NB_NOTIFY_ALT = UUID.fromString("6e400006-0000-0000-006e-696e65626f74");

    public static final UUID NORDIC_SERVICE = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e");
    public static final UUID NORDIC_WRITE = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e");
    public static final UUID NORDIC_NOTIFY = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e");

    private static final UUID CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    public interface DisconnectListener {
        void onDisconnected();
    }

    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final BlockingQueue<byte[]> rxFrames = new LinkedBlockingQueue<>();
    private final ByteArrayOutputStream rxBuf = new ByteArrayOutputStream();
    private final Object rxLock = new Object();
    private final Object writeLock = new Object();
    private final AtomicBoolean discoveryStarted = new AtomicBoolean(false);

    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeChar;
    private int mtuPayload = 20;
    private volatile boolean connected = false;
    private volatile boolean active = false;
    private volatile boolean makeUpIapPack = false;
    private volatile byte[] lastSent = null;
    private volatile int echoCount = 0;
    private DisconnectListener disconnectListener;

    private CountDownLatch connectLatch;
    private CountDownLatch descriptorLatch;
    private CountDownLatch writeLatch;
    private volatile String connectError;

    private final Runnable flushIncompleteIapRunnable = new Runnable() {
        @Override
        public void run() {
            synchronized (rxLock) {
                if (!makeUpIapPack || rxBuf.size() < 3) return;
                byte[] buf = rxBuf.toByteArray();
                int idx = findSyncIndexFrom(buf, 0);
                if (idx < 0) {
                    rxBuf.reset();
                    return;
                }
                if (idx > 0) {
                    buf = Arrays.copyOfRange(buf, idx, buf.length);
                }
                if (buf.length >= 3) {
                    int expected = (buf[2] & 0xFF) + 13;
                    if (buf.length < expected && (expected - buf.length) <= 6) {
                        byte[] repaired = NbCrypto.makeUpEncryptedIapFrame(buf);
                        rxBuf.reset();
                        enqueueFrame(repaired);
                    }
                }
            }
        }
    };

    public BleTransport(Context context) {
        this.context = context.getApplicationContext();
    }

    public void setDisconnectListener(DisconnectListener listener) {
        this.disconnectListener = listener;
    }

    public void setMakeUpIapPack(boolean enabled) {
        this.makeUpIapPack = enabled;
    }

    public boolean isMakeUpIapPack() {
        return makeUpIapPack;
    }

    public boolean isConnected() {
        return connected;
    }

    public int getEchoCount() {
        return echoCount;
    }

    public boolean isEchoDetected() {
        return echoCount >= 2;
    }

    public void resetEchoDetector() {
        echoCount = 0;
        lastSent = null;
    }

    public void activate() {
        clearRxQueue();
        active = true;
    }

    public void clearRxQueue() {
        rxFrames.clear();
        synchronized (rxLock) {
            rxBuf.reset();
        }
    }

    public void connect(BluetoothDevice device, long timeoutMs) throws Exception {
        disconnect();
        connectError = null;
        connectLatch = new CountDownLatch(1);
        discoveryStarted.set(false);
        active = false;
        mtuPayload = 20;
        resetEchoDetector();
        clearRxQueue();

        BluetoothGattCallback callback = new BluetoothGattCallback() {
            @Override
            public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
                if (status != BluetoothGatt.GATT_SUCCESS && newState != BluetoothProfile.STATE_CONNECTED) {
                    boolean wasConnected = connected;
                    connected = false;
                    active = false;
                    connectError = "蓝牙连接失败（请确认车辆已开机并在附近）";
                    if (connectLatch != null) connectLatch.countDown();
                    if (wasConnected && disconnectListener != null) {
                        disconnectListener.onDisconnected();
                    }
                    return;
                }
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    boolean requested = g.requestMtu(517);
                    if (!requested) {
                        triggerDiscoverServicesOnce(g);
                    } else {
                        mainHandler.postDelayed(() -> {
                            if (gatt == g && !connected && connectError == null) {
                                triggerDiscoverServicesOnce(g);
                            }
                        }, 600);
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    boolean wasConnected = connected;
                    connected = false;
                    active = false;
                    if (connectLatch != null) connectLatch.countDown();
                    if (wasConnected && disconnectListener != null) {
                        disconnectListener.onDisconnected();
                    }
                }
            }

            @Override
            public void onMtuChanged(BluetoothGatt g, int mtu, int status) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    mtuPayload = Math.max(20, Math.min(512, mtu - 3));
                }
                triggerDiscoverServicesOnce(g);
            }

            @Override
            public void onServicesDiscovered(BluetoothGatt g, int status) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    connectError = "无法识别车辆蓝牙服务";
                    connectLatch.countDown();
                    return;
                }
                new Thread(() -> setupCharacteristics(g)).start();
            }

            @Override
            public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor descriptor, int status) {
                CountDownLatch latch = descriptorLatch;
                if (latch != null) latch.countDown();
            }

            @Override
            public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic characteristic, int status) {
                CountDownLatch latch = writeLatch;
                if (latch != null) latch.countDown();
            }

            @Override
            public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
                onNotifyBytes(value);
            }

            @SuppressWarnings("deprecation")
            @Override
            public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    onNotifyBytes(c.getValue());
                }
            }
        };

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE);
        } else {
            gatt = device.connectGatt(context, false, callback);
        }

        if (!connectLatch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
            disconnect();
            throw new Exception("连接车辆超时，请靠近车辆重试");
        }
        if (connectError != null || !connected) {
            String err = (connectError != null) ? connectError : "未能建立蓝牙通道";
            disconnect();
            throw new Exception(err);
        }
    }

    private void triggerDiscoverServicesOnce(BluetoothGatt g) {
        if (discoveryStarted.compareAndSet(false, true)) {
            g.discoverServices();
        }
    }

    private static BluetoothGattCharacteristic findCharByUuid(List<BluetoothGattService> services, UUID uuid) {
        for (BluetoothGattService svc : services) {
            for (BluetoothGattCharacteristic c : svc.getCharacteristics()) {
                if (uuid.equals(c.getUuid())) {
                    return c;
                }
            }
        }
        return null;
    }

    private void setupCharacteristics(BluetoothGatt g) {
        try {
            List<BluetoothGattService> services = g.getServices();
            BluetoothGattCharacteristic primaryWrite = null;
            BluetoothGattCharacteristic primaryNotify = null;

            BluetoothGattCharacteristic nw = findCharByUuid(services, NORDIC_WRITE);
            BluetoothGattCharacteristic nn = findCharByUuid(services, NORDIC_NOTIFY);
            if (nw != null && nn != null) {
                primaryWrite = nw;
                primaryNotify = nn;
            } else {
                BluetoothGattCharacteristic bw = findCharByUuid(services, NB_WRITE);
                BluetoothGattCharacteristic bn = findCharByUuid(services, NB_NOTIFY);
                if (bw != null && bn != null) {
                    primaryWrite = bw;
                    primaryNotify = bn;
                }
            }

            if (primaryWrite == null || primaryNotify == null) {
                for (BluetoothGattService svc : services) {
                    if (svc.getUuid().toString().toLowerCase(Locale.ROOT).contains("6e4000")) {
                        BluetoothGattCharacteristic wc = null;
                        BluetoothGattCharacteristic nc = null;
                        for (BluetoothGattCharacteristic c : svc.getCharacteristics()) {
                            int p = c.getProperties();
                            if (wc == null && ((p & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                                    || (p & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0)) {
                                wc = c;
                            }
                            if (nc == null && (p & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) {
                                nc = c;
                            }
                        }
                        if (wc != null && nc != null) {
                            primaryWrite = wc;
                            primaryNotify = nc;
                            break;
                        }
                    }
                }
            }

            if (primaryWrite == null || primaryNotify == null) {
                connectError = "该蓝牙设备不是支持的九号车辆";
                connectLatch.countDown();
                return;
            }

            writeChar = primaryWrite;

            List<BluetoothGattCharacteristic> notifyChars = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            addNotifyIfUnique(notifyChars, seen, primaryNotify);

            Set<UUID> knownNotifies = new HashSet<>();
            knownNotifies.add(NORDIC_NOTIFY);
            knownNotifies.add(NB_NOTIFY);
            knownNotifies.add(NB_NOTIFY_ALT);
            for (BluetoothGattService svc : services) {
                for (BluetoothGattCharacteristic c : svc.getCharacteristics()) {
                    if ((c.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) == 0) continue;
                    if (knownNotifies.contains(c.getUuid())) {
                        addNotifyIfUnique(notifyChars, seen, c);
                    }
                }
            }

            for (BluetoothGattCharacteristic nc : notifyChars) {
                g.setCharacteristicNotification(nc, true);
                BluetoothGattDescriptor cccd = nc.getDescriptor(CCCD_UUID);
                if (cccd != null) {
                    descriptorLatch = new CountDownLatch(1);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    } else {
                        cccd.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                        g.writeDescriptor(cccd);
                    }
                    descriptorLatch.await(2000, TimeUnit.MILLISECONDS);
                }
            }

            connected = true;
            activate();
            connectLatch.countDown();
        } catch (Exception e) {
            connectError = "蓝牙通道初始化失败";
            connectLatch.countDown();
        }
    }

    private static void addNotifyIfUnique(
            List<BluetoothGattCharacteristic> list,
            Set<String> seen,
            BluetoothGattCharacteristic c
    ) {
        if (c == null) return;
        String key = c.getUuid().toString().toLowerCase(Locale.ROOT);
        if (seen.add(key)) {
            list.add(c);
        }
    }

    public void sendRaw(byte[] data) throws Exception {
        if (!connected || gatt == null || writeChar == null) {
            throw new Exception("车辆已断开连接");
        }
        synchronized (writeLock) {
            lastSent = Arrays.copyOf(data, data.length);
            int props = writeChar.getProperties();
            boolean useNoResp = (props & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0;
            int writeType = useNoResp
                    ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                    : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;

            int off = 0;
            while (off < data.length) {
                int len = Math.min(mtuPayload, data.length - off);
                byte[] chunk = Arrays.copyOfRange(data, off, off + len);
                writeLatch = new CountDownLatch(1);

                boolean ok;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    int rc = gatt.writeCharacteristic(writeChar, chunk, writeType);
                    ok = (rc == android.bluetooth.BluetoothStatusCodes.SUCCESS);
                } else {
                    writeChar.setWriteType(writeType);
                    writeChar.setValue(chunk);
                    ok = gatt.writeCharacteristic(writeChar);
                }
                if (!ok) {
                    throw new Exception("蓝牙发送失败，请重试");
                }
                writeLatch.await(1000, TimeUnit.MILLISECONDS);
                off += len;
                if (off < data.length) {
                    Thread.sleep(10);
                }
            }
        }
    }

    public byte[] pollFrame(long timeoutMs) throws InterruptedException {
        return rxFrames.poll(timeoutMs, TimeUnit.MILLISECONDS);
    }

    public void resyncAfterTimeout() {
        synchronized (rxLock) {
            byte[] buf = rxBuf.toByteArray();
            if (buf.length < 3) return;
            int s1 = buf[0] & 0xFF;
            int s2 = buf[1] & 0xFF;
            if (s1 == NbProtocol.SYNC1 && (s2 == NbProtocol.SYNC2_GEN2 || s2 == NbProtocol.SYNC2_GEN3)) {
                int pendingTotal = (buf[2] & 0xFF) + 13;
                if (buf.length < pendingTotal) {
                    rxBuf.reset();
                    rxBuf.write(buf, 1, buf.length - 1);
                    extractFramesLocked();
                }
            }
        }
    }

    private void onNotifyBytes(byte[] chunk) {
        if (!active || chunk == null || chunk.length == 0) return;
        mainHandler.removeCallbacks(flushIncompleteIapRunnable);
        synchronized (rxLock) {
            rxBuf.write(chunk, 0, chunk.length);
            extractFramesLocked();
            if (makeUpIapPack && rxBuf.size() >= 3) {
                mainHandler.postDelayed(flushIncompleteIapRunnable, 45);
            }
        }
    }

    private void extractFramesLocked() {
        byte[] buf = rxBuf.toByteArray();
        int pos = 0;
        while (pos < buf.length) {
            int syncPos = findSyncIndexFrom(buf, pos);
            if (syncPos < 0) {
                if (buf[buf.length - 1] == (byte) NbProtocol.SYNC1) {
                    rxBuf.reset();
                    rxBuf.write(NbProtocol.SYNC1);
                } else {
                    rxBuf.reset();
                }
                return;
            }
            pos = syncPos;
            if (buf.length - pos < 3) break;
            int payloadLen = buf[pos + 2] & 0xFF;
            int expected = payloadLen + 13;
            if (buf.length - pos < expected) {
                if (makeUpIapPack) {
                    int nextSync = findSyncIndexFrom(buf, pos + 3);
                    if (nextSync > pos && (nextSync - pos) < expected && (expected - (nextSync - pos)) <= 6) {
                        byte[] truncated = Arrays.copyOfRange(buf, pos, nextSync);
                        enqueueFrame(NbCrypto.makeUpEncryptedIapFrame(truncated));
                        pos = nextSync;
                        continue;
                    }
                }
                break;
            }
            byte[] frame = Arrays.copyOfRange(buf, pos, pos + expected);
            enqueueFrame(frame);
            pos += expected;
        }
        rxBuf.reset();
        if (pos < buf.length) {
            rxBuf.write(buf, pos, buf.length - pos);
        }
    }

    private void enqueueFrame(byte[] frame) {
        byte[] sent = lastSent;
        if (sent != null && Arrays.equals(frame, sent)) {
            echoCount++;
            lastSent = null;
            return;
        }
        rxFrames.offer(frame);
    }

    private static int findSyncIndexFrom(byte[] buf, int start) {
        for (int i = start; i < buf.length - 1; i++) {
            if ((buf[i] & 0xFF) == NbProtocol.SYNC1) {
                int s2 = buf[i + 1] & 0xFF;
                if (s2 == NbProtocol.SYNC2_GEN2 || s2 == NbProtocol.SYNC2_GEN3) {
                    return i;
                }
            }
        }
        return -1;
    }

    public void disconnect() {
        mainHandler.removeCallbacks(flushIncompleteIapRunnable);
        connected = false;
        active = false;
        BluetoothGatt g = gatt;
        gatt = null;
        writeChar = null;
        if (g != null) {
            try {
                g.disconnect();
            } catch (Exception ignored) {}
            try {
                g.close();
            } catch (Exception ignored) {}
        }
        clearRxQueue();
    }
}
