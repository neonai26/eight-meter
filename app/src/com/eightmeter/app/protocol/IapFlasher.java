package com.eightmeter.app.protocol;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Arrays;

public final class IapFlasher {

    public static final String ASSET_FIRMWARE_NAME = "bfg_v14_firmware.bin";
    private static final int CHUNK_SIZE = 128;
    private static final int MAX_BFG_SIZE = 0x6C00;

    public interface ProgressListener {
        void onProgress(int percent, String statusText);
    }

    private IapFlasher() {}

    public static byte[] loadEmbeddedFirmware(Context context) throws Exception {
        try (InputStream is = context.getAssets().open(ASSET_FIRMWARE_NAME);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            return prepareFirmwareForIap(bos.toByteArray());
        }
    }

    public static byte[] prepareFirmwareForIap(byte[] raw) throws Exception {
        if (raw == null || raw.length < 64) {
            throw new Exception("内置固件数据异常");
        }

        if (raw.length > 0x400
                && raw[0] == 0x52 && raw[1] == 0x41 && raw[2] == 0x57 && raw[3] == 0x20) {
            return Arrays.copyOfRange(raw, 0x400, raw.length);
        }
        return raw;
    }

    public static void flashBfg(
            NinebotSession session,
            byte[] firmware,
            int currentVersion,
            ProgressListener listener
    ) throws Exception {

        if (!NbProtocol.isV4FactoryVersion(currentVersion)) {
            throw new Exception("仅支持原厂 V4.x.x 计量模块升级，当前设备不支持");
        }
        if (firmware == null || firmware.length == 0 || firmware.length >= MAX_BFG_SIZE) {
            throw new Exception("固件大小超出安全范围，已中止升级");
        }

        BleTransport transport = session.getTransport();
        transport.setMakeUpIapPack(true);
        try {

            notifyProgress(listener, 2, "正在准备升级空间...");
            NbProtocol.Frame beginAck = session.sendAndRecv(
                    NbProtocol.BOARD_BFG,
                    NbProtocol.CMD_IAP_BEGIN,
                    0x00,
                    NbProtocol.u32Le(firmware.length),
                    NbProtocol.CMD_IAP_ACK,
                    5000,
                    2
            );
            checkIapAck(beginAck, "准备升级失败");

            Thread.sleep(250);

            int totalChunks = (firmware.length + CHUNK_SIZE - 1) / CHUNK_SIZE;
            byte[] chunk = new byte[CHUNK_SIZE];
            for (int i = 0; i < totalChunks; i++) {
                Arrays.fill(chunk, (byte) 0x00);
                int off = i * CHUNK_SIZE;
                int copyLen = Math.min(CHUNK_SIZE, firmware.length - off);
                System.arraycopy(firmware, off, chunk, 0, copyLen);

                int pct = 5 + (int) (((i + 1) * 85L) / totalChunks);
                notifyProgress(listener, pct, "正在写入增强版程序 (" + pct + "%)...");

                NbProtocol.Frame writeAck = session.sendAndRecv(
                        NbProtocol.BOARD_BFG,
                        NbProtocol.CMD_IAP_WRITE,
                        i & 0xFF,
                        chunk,
                        NbProtocol.CMD_IAP_ACK,
                        2500,
                        3
                );
                checkIapAck(writeAck, "写入过程出错");
            }

            notifyProgress(listener, 93, "正在校验程序完整性...");
            long verifySum = NbProtocol.iapVerifySum(firmware);
            NbProtocol.Frame verifyAck = session.sendAndRecv(
                    NbProtocol.BOARD_BFG,
                    NbProtocol.CMD_IAP_VERIFY,
                    0x00,
                    NbProtocol.u32Le(verifySum),
                    NbProtocol.CMD_IAP_ACK,
                    4000,
                    2
            );
            checkIapAck(verifyAck, "程序校验失败");

            notifyProgress(listener, 97, "正在重启计量模块...");
            try {
                session.sendAndRecv(
                        NbProtocol.BOARD_BFG,
                        NbProtocol.CMD_IAP_RESET,
                        0x00,
                        new byte[]{0x00},
                        NbProtocol.CMD_IAP_ACK,
                        2000,
                        0
                );
            } catch (Exception ignored) {

            }

            Thread.sleep(2800);
            notifyProgress(listener, 100, "升级完成！");
        } finally {
            transport.setMakeUpIapPack(false);
        }
    }

    private static void checkIapAck(NbProtocol.Frame ack, String prefix) throws Exception {
        if (ack == null) {
            throw new Exception(prefix + "：车辆未响应");
        }
        if (ack.index == 0) return;
        String reason;
        switch (ack.index) {
            case 0x01:
                reason = "程序体积超限";
                break;
            case 0x02:
                reason = "存储擦除失败";
                break;
            case 0x03:
                reason = "存储写入失败";
                break;
            case 0x04:
                reason = "存储未解锁";
                break;
            default:
                reason = "错误码 " + ack.index;
                break;
        }
        throw new Exception(prefix + "（" + reason + "），请重试升级");
    }

    private static void notifyProgress(ProgressListener listener, int pct, String text) {
        if (listener != null) {
            listener.onProgress(pct, text);
        }
    }
}
