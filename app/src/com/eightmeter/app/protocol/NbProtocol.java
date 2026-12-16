package com.eightmeter.app.protocol;

import java.util.Arrays;

public final class NbProtocol {

    public static final int SYNC1 = 0x5A;
    public static final int SYNC2_GEN2 = 0xA5;
    public static final int SYNC2_GEN3 = 0xB5;

    public static final int BT_ID = 0x3E;
    public static final int BOARD_DIS = 0x01;
    public static final int BOARD_BLE = 0x04;
    public static final int BOARD_BFG = 0x10;

    public static final int CMD_READ = 0x01;
    public static final int CMD_WRITE = 0x02;
    public static final int CMD_WRITE_NO_ACK = 0x03;
    public static final int CMD_READ_ACK = 0x04;
    public static final int CMD_WRITE_ACK = 0x05;
    public static final int CMD_SPECIAL = 0x06;
    public static final int CMD_IAP_BEGIN = 0x07;
    public static final int CMD_IAP_WRITE = 0x08;
    public static final int CMD_IAP_VERIFY = 0x09;
    public static final int CMD_IAP_RESET = 0x0A;
    public static final int CMD_IAP_ACK = 0x0B;

    public static final int CMD_PRE_COMM = 0x5B;
    public static final int CMD_SET_PWD = 0x5C;
    public static final int CMD_AUTH = 0x5D;

    public static final int VER_BOOTLOADER = 0x0402;
    public static final int VER_FACTORY_GEN4 = 0x0426;
    public static final int VER_MOD_V12 = 0x0588;
    public static final int VER_MOD_V13 = 0x0589;
    public static final int VER_MOD_V14 = 0x058A;
    public static final int VER_MOD_V400 = 0x0400;

    private NbProtocol() {}

    public static final class Frame {
        public final int sync2;
        public final int src;
        public final int dst;
        public final int cmd;
        public final int index;
        public final byte[] data;

        public Frame(int sync2, int src, int dst, int cmd, int index, byte[] data) {
            this.sync2 = sync2 & 0xFF;
            this.src = src & 0xFF;
            this.dst = dst & 0xFF;
            this.cmd = cmd & 0xFF;
            this.index = index & 0xFF;
            this.data = (data == null) ? new byte[0] : data;
        }
    }

    public static byte[] buildPlainFrame(int sync2, int src, int dst, int cmd, int index, byte[] data) {
        int len = (data == null) ? 0 : data.length;
        byte[] out = new byte[7 + len];
        out[0] = (byte) SYNC1;
        out[1] = (byte) (sync2 & 0xFF);
        out[2] = (byte) (len & 0xFF);
        out[3] = (byte) (src & 0xFF);
        out[4] = (byte) (dst & 0xFF);
        out[5] = (byte) (cmd & 0xFF);
        out[6] = (byte) (index & 0xFF);
        if (len > 0) {
            System.arraycopy(data, 0, out, 7, len);
        }
        return out;
    }

    public static Frame parsePlainFrame(byte[] plain) {
        if (plain == null || plain.length < 7) return null;
        if ((plain[0] & 0xFF) != SYNC1) return null;
        int sync2 = plain[1] & 0xFF;
        if (sync2 != SYNC2_GEN2 && sync2 != SYNC2_GEN3) return null;
        int len = plain[2] & 0xFF;
        if (plain.length < 7 + len) return null;
        byte[] data = Arrays.copyOfRange(plain, 7, 7 + len);
        return new Frame(
                sync2,
                plain[3] & 0xFF,
                plain[4] & 0xFF,
                plain[5] & 0xFF,
                plain[6] & 0xFF,
                data
        );
    }

    public static long iapVerifySum(byte[] firmware) {
        long sum = 0;
        for (byte b : firmware) {
            sum += (b & 0xFF);
        }
        return (~sum) & 0xFFFFFFFFL;
    }

    public static int crc16Ccitt(byte[] data, int offset, int length) {
        int crc = 0xFFFF;
        for (int i = offset; i < offset + length; i++) {
            crc ^= ((data[i] & 0xFF) << 8);
            for (int bit = 0; bit < 8; bit++) {
                if ((crc & 0x8000) != 0) {
                    crc = ((crc << 1) ^ 0x1021) & 0xFFFF;
                } else {
                    crc = (crc << 1) & 0xFFFF;
                }
            }
        }
        return crc & 0xFFFF;
    }

    public static int getU16Le(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }

    public static int getS16Le(byte[] b, int off) {
        int v = getU16Le(b, off);
        return (v >= 0x8000) ? (v - 0x10000) : v;
    }

    public static int getS32Le(byte[] b, int off) {
        return (b[off] & 0xFF)
                | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16)
                | ((b[off + 3] & 0xFF) << 24);
    }

    public static long getU32Le(byte[] b, int off) {
        return (b[off] & 0xFFL)
                | ((b[off + 1] & 0xFFL) << 8)
                | ((b[off + 2] & 0xFFL) << 16)
                | ((b[off + 3] & 0xFFL) << 24);
    }

    public static byte[] u16Le(int v) {
        return new byte[]{(byte) (v & 0xFF), (byte) ((v >>> 8) & 0xFF)};
    }

    public static byte[] u32Le(long v) {
        return new byte[]{
                (byte) (v & 0xFF),
                (byte) ((v >>> 8) & 0xFF),
                (byte) ((v >>> 16) & 0xFF),
                (byte) ((v >>> 24) & 0xFF)
        };
    }

    public static boolean isV4FactoryVersion(int ver) {
        return (ver & 0xFF00) == 0x0400;
    }

    public static boolean isBootloaderVersion(int ver) {
        return ver == VER_BOOTLOADER;
    }

    public static boolean isModdedVersion(int ver) {
        return ver == VER_MOD_V12 || ver == VER_MOD_V13 || ver == VER_MOD_V14;
    }

    public static boolean isV14Version(int ver) {
        return ver == VER_MOD_V14;
    }

    public static boolean isV13PlusVersion(int ver) {
        return ver == VER_MOD_V13 || ver == VER_MOD_V14;
    }

    public static String formatVersionShort(int ver) {
        int major = (ver >>> 8) & 0xFF;
        int mid = (ver >>> 4) & 0x0F;
        int minor = ver & 0x0F;
        return String.format("V%X.%X.%X", major, mid, minor);
    }

    public static String formatVersionFriendly(int ver) {
        if (ver == VER_MOD_V14) return "增强版 V14";
        if (ver == VER_MOD_V13) return "增强版 V13";
        if (ver == VER_MOD_V12) return "增强版 V12";
        if (ver == VER_BOOTLOADER) return "恢复模式 (" + formatVersionShort(ver) + ")";
        if (isV4FactoryVersion(ver)) return "原厂版 " + formatVersionShort(ver);
        if (ver == 0) return "原厂调试模式";
        return "当前版本 " + formatVersionShort(ver);
    }
}
