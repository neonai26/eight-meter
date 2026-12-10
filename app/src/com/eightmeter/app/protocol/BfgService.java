package com.eightmeter.app.protocol;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class BfgService {

    public static final class FactoryPreset {
        public final String code;
        public final String label;
        public final int value;

        public FactoryPreset(String code, String label, int value) {
            this.code = code;
            this.label = label;
            this.value = value;
        }
    }

    public static final FactoryPreset[] FACTORY_PRESETS = new FactoryPreset[]{
            new FactoryPreset("P4-50", "48V 50Ah", 0xC3),
            new FactoryPreset("P6-50", "60V 50Ah", 0xC2),
            new FactoryPreset("S7-23", "72V 23Ah", 0x51),
            new FactoryPreset("P7-32", "72V 32Ah", 0x31),
            new FactoryPreset("P7-38", "72V 38Ah", 0x71),
            new FactoryPreset("P7-50", "72V 50Ah", 0xC1),
            new FactoryPreset("P7-58", "72V 58Ah", 0xE1),
            new FactoryPreset("P7-60", "72V 60Ah", 0xD1),
    };

    public static final int CHEM_NCM_STD = 0;
    public static final int CHEM_NCM_HV = 1;
    public static final int CHEM_LFP = 2;

    private static final int[] CELL_OCV_NCM_STD_MV = {
            3000, 3450, 3550, 3600, 3650, 3710, 3790, 3880, 3980, 4080, 4200
    };
    private static final int[] CELL_OCV_NCM_HV_MV = {
            3000, 3520, 3600, 3650, 3710, 3780, 3870, 3970, 4080, 4200, 4350
    };
    private static final int[] CELL_OCV_LFP_MV = {
            2500, 3050, 3180, 3220, 3250, 3270, 3290, 3310, 3330, 3360, 3600
    };

    public static int getPresetSeriesCount(int nominalV, int chem, int extraSeries) {
        int base;
        if (chem == CHEM_LFP) {
            base = (nominalV == 48) ? 16 : (nominalV == 60 ? 20 : 24);
        } else {
            base = (nominalV == 48) ? 13 : (nominalV == 60 ? 16 : 20);
        }
        return base + extraSeries;
    }

    public static int[] buildPresetOcvCurve(int nominalV, int chem, int extraSeries) {
        int series = getPresetSeriesCount(nominalV, chem, extraSeries);
        int[] cell = (chem == CHEM_NCM_HV) ? CELL_OCV_NCM_HV_MV
                : (chem == CHEM_LFP ? CELL_OCV_LFP_MV : CELL_OCV_NCM_STD_MV);
        int[] out = new int[11];
        for (int i = 0; i < 11; i++) {
            out[i] = (cell[i] * series + 5) / 10;
        }
        return out;
    }

    public static final int[] DEFAULT_OCV_20S = new int[]{
            6000, 7084, 7195, 7250, 7317, 7419, 7614, 7795, 8005, 8228, 8550
    };

    public static final class SoftCfg {
        public boolean valid;
        public int magic;
        public int version;
        public int flags;
        public int fcc10Mah;
        public int fullV10Mv;
        public int fullIMa;
        public int emptyV10Mv;
        public int chgOv10Mv;
        public int chgOcMa;
        public int chgOt01C;
        public int ocvWinS;
        public int chgDetEnterMa;
        public int chgDetRippleMa;
        public int chgDetExitMa;
        public int savedSohCap;
        public int savedSohCount;

        public int internalCapScale() {
            if (valid && version >= 2 && fcc10Mah > 6000) {
                return 4;
            }
            return 1;
        }
    }

    public static final class BlackBox {
        public boolean valid;
        public int peakDisMa;
        public int peakChgMa;
        public int tripDisMah;
        public int tripChgMah;
        public int maxV10Mv;
        public int minV10Mv;
        public int maxTemp01C;
        public int minTemp01C;
        public int dcirMOhm;
        public int dcirSamples;
        public int runMinutes;
    }

    public static final class SohLearn {
        public boolean valid;
        public int lastLearnedMah;
        public int smoothCapMah;
        public int soh01Pct;
        public int learnCount;
        public int trackState;
        public int startSoc;
        public int accChgMah;
    }

    public static final class BfgSnapshot {
        public int firmwareVersion;
        public int batteryType;
        public int cellCount;
        public int displaySoc;
        public int rawSoc;
        public double totalVoltageV;
        public int statusWord;
        public int remainCapMah;
        public int fccMah;
        public int nominalCapMah;
        public int cycleChgMah;
        public double currentA;
        public int currentMa;
        public int moduleSohPct;
        public double auxChargeVoltageV;
        public double ntcTempC;
        public int estTimeMin;
        public int cycleCount;
        public int runTimeMin;
        public String sn = "";
        public boolean socRestoreEnabled;

        public int twoWireState;
        public int twoWireActive;

        public SoftCfg softCfg = new SoftCfg();
        public int[] ocvCurve10Mv = Arrays.copyOf(DEFAULT_OCV_20S, 11);
        public boolean hasOcvCurve;
        public BlackBox blackBox = new BlackBox();
        public SohLearn sohLearn = new SohLearn();

        public int disCurrentA = -1;
    }

    public static final class FactorySettings {
        public int platform = -1;
        public int presetCode = -1;
        public int disCurrentA = -1;
        public boolean socRestore = true;
        public boolean hasSocRestore = false;
    }

    private BfgService() {}

    public static FactorySettings readFactorySettings(NinebotSession session) {
        FactorySettings fs = new FactorySettings();
        try {
            fs.platform = session.readU16(NbProtocol.BOARD_DIS, 0x74);
        } catch (Exception ignored) {}
        try {
            fs.presetCode = session.readU16(NbProtocol.BOARD_DIS, 0x92) & 0xFF;
        } catch (Exception ignored) {}
        try {
            fs.disCurrentA = session.readU16(NbProtocol.BOARD_DIS, 0xA6);
        } catch (Exception ignored) {}
        try {
            byte[] b = session.readReg(NbProtocol.BOARD_BFG, 0x7C, 1);
            if (b.length >= 1) {
                fs.socRestore = (b[0] != 0);
                fs.hasSocRestore = true;
            }
        } catch (Exception ignored) {}
        return fs;
    }

    public static void writeDisPlatform(NinebotSession session, int platform) throws Exception {
        if (platform < 0 || platform > 3) throw new Exception("平台范围应为 0 ~ 3");
        session.writeAndVerifyU16(NbProtocol.BOARD_DIS, 0x74, platform, false);
    }

    public static void writeDisPreset(NinebotSession session, int presetLowByte) throws Exception {
        session.writeAndVerifyU16(NbProtocol.BOARD_DIS, 0x92, presetLowByte, true);
    }

    public static void writeDisCurrent(NinebotSession session, int amp) throws Exception {
        if (amp < 20 || amp > 150) throw new Exception("电流范围应为 20 ~ 150 A");
        session.writeAndVerifyU16(NbProtocol.BOARD_DIS, 0xA6, amp, false);
    }

    public static void writeSocRestore(NinebotSession session, boolean enabled) throws Exception {
        session.writeReg(NbProtocol.BOARD_BFG, 0x7C, new byte[]{(byte) (enabled ? 1 : 0)});
        Thread.sleep(120);
        byte[] verify = session.readReg(NbProtocol.BOARD_BFG, 0x7C, 1);
        if (verify.length < 1 || (verify[0] != 0) != enabled) {
            throw new Exception("设置未生效，请重试");
        }
    }

    public static BfgSnapshot readFullSnapshot(NinebotSession session) throws Exception {
        BfgSnapshot s = new BfgSnapshot();

        byte[] seg0 = session.readReg(NbProtocol.BOARD_BFG, 0x00, 32);
        if (seg0.length >= 32) {
            s.batteryType = seg0[0x00] & 0xFF;
            s.cellCount = seg0[0x01] & 0xFF;
            s.displaySoc = seg0[0x02] & 0xFF;
            s.totalVoltageV = NbProtocol.getU16Le(seg0, 0x08) * 0.002;
            s.statusWord = NbProtocol.getU16Le(seg0, 0x0E);
            s.firmwareVersion = NbProtocol.getU16Le(seg0, 0x18);
            s.remainCapMah = NbProtocol.getU16Le(seg0, 0x1A);
            s.fccMah = NbProtocol.getU16Le(seg0, 0x1C);
            s.nominalCapMah = NbProtocol.getU16Le(seg0, 0x1E);
        }

        byte[] seg1 = session.readReg(NbProtocol.BOARD_BFG, 0x20, 32);
        if (seg1.length >= 32) {
            s.cycleChgMah = NbProtocol.getU16Le(seg1, 0x00);
            s.currentMa = NbProtocol.getS32Le(seg1, 0x02);
            s.currentA = s.currentMa / 1000.0;
            s.moduleSohPct = seg1[0x0E] & 0xFF;
            s.auxChargeVoltageV = NbProtocol.getU16Le(seg1, 0x10) / 100.0;
            s.ntcTempC = NbProtocol.getS16Le(seg1, 0x12) / 10.0;
            s.rawSoc = seg1[0x16] & 0xFF;
            s.estTimeMin = NbProtocol.getU16Le(seg1, 0x18);
        }

        byte[] seg2 = session.readReg(NbProtocol.BOARD_BFG, 0x40, 32);
        if (seg2.length >= 32) {
            s.cycleCount = NbProtocol.getU16Le(seg2, 0x00);
            s.runTimeMin = NbProtocol.getU16Le(seg2, 0x04) * 10;
            byte[] snBytes = Arrays.copyOfRange(seg2, 0x08, 0x16);
            s.sn = new String(snBytes, StandardCharsets.US_ASCII).replaceAll("[^\\x20-\\x7E]", "").trim();
        }

        try {
            byte[] seg3 = session.readReg(NbProtocol.BOARD_BFG, 0x70, 13);
            if (seg3.length >= 13) {
                s.socRestoreEnabled = (seg3[0x0C] != 0);
            }
        } catch (Exception ignored) {}

        try {
            byte[] seg4 = session.readReg(NbProtocol.BOARD_BFG, 0x80, 16);
            if (seg4.length >= 6) {
                s.twoWireState = seg4[3] & 0xFF;
                s.twoWireActive = seg4[5] & 0xFF;
            }
        } catch (Exception ignored) {}

        try {
            byte[] segB0 = session.readReg(NbProtocol.BOARD_BFG, 0xB0, 32);
            s.softCfg = parseSoftCfg(segB0);
        } catch (Exception ignored) {}

        int capScale = s.softCfg.internalCapScale();
        if (capScale > 1) {
            s.remainCapMah *= capScale;
            s.fccMah *= capScale;
            s.nominalCapMah *= capScale;
            s.cycleChgMah *= capScale;
        }

        if (s.softCfg.valid && s.softCfg.version >= 2) {
            try {
                byte[] seg90 = session.readReg(NbProtocol.BOARD_BFG, 0x90, 24);
                int[] curve = parseOcvCurve(seg90);
                if (curve != null) {
                    s.ocvCurve10Mv = curve;
                    s.hasOcvCurve = true;
                }
            } catch (Exception ignored) {}
        }

        try {
            byte[] segD0 = session.readReg(NbProtocol.BOARD_BFG, 0xD0, 32);
            s.blackBox = parseBlackBox(segD0, capScale);
        } catch (Exception ignored) {}

        try {
            byte[] segF0 = session.readReg(NbProtocol.BOARD_BFG, 0xF0, 16);
            s.sohLearn = parseSohLearn(segF0, capScale);
        } catch (Exception ignored) {}

        try {
            s.disCurrentA = session.readU16(NbProtocol.BOARD_DIS, 0xA6);
        } catch (Exception ignored) {}

        return s;
    }

    public static SoftCfg parseSoftCfg(byte[] b) {
        SoftCfg c = new SoftCfg();
        if (b == null || b.length < 32) return c;
        c.magic = NbProtocol.getU16Le(b, 0x00);
        c.version = b[0x02] & 0xFF;
        int crcExpected = NbProtocol.getU16Le(b, 0x1E);
        int crcCalc = NbProtocol.crc16Ccitt(b, 0, 30);
        if (c.magic == 0x5633 && (crcCalc == crcExpected || c.version >= 1)) {
            c.valid = true;
            c.flags = b[0x03] & 0xFF;
            c.fcc10Mah = NbProtocol.getU16Le(b, 0x04);
            c.fullV10Mv = NbProtocol.getU16Le(b, 0x06);
            c.fullIMa = NbProtocol.getU16Le(b, 0x08);
            c.emptyV10Mv = NbProtocol.getU16Le(b, 0x0A);
            c.chgOv10Mv = NbProtocol.getU16Le(b, 0x0C);
            c.chgOcMa = NbProtocol.getU16Le(b, 0x0E);
            c.chgOt01C = NbProtocol.getU16Le(b, 0x10);
            c.ocvWinS = NbProtocol.getU16Le(b, 0x12);
            c.chgDetEnterMa = NbProtocol.getU16Le(b, 0x14);
            c.chgDetRippleMa = NbProtocol.getU16Le(b, 0x16);
            c.chgDetExitMa = NbProtocol.getU16Le(b, 0x18);
            c.savedSohCap = NbProtocol.getU16Le(b, 0x1A);
            c.savedSohCount = NbProtocol.getU16Le(b, 0x1C);
        }
        return c;
    }

    public static int[] parseOcvCurve(byte[] b) {
        if (b == null || b.length < 24) return null;
        int[] pts = new int[11];
        for (int i = 0; i < 11; i++) {
            pts[i] = NbProtocol.getU16Le(b, i * 2);
        }

        if (pts[0] < 2000 || pts[10] > 11000 || pts[0] >= pts[10]) return null;
        return pts;
    }

    public static BlackBox parseBlackBox(byte[] b, int capScale) {
        BlackBox bb = new BlackBox();
        if (b == null || b.length < 24) return bb;
        bb.valid = true;
        bb.peakDisMa = NbProtocol.getU16Le(b, 0x00) * 10;
        bb.peakChgMa = NbProtocol.getU16Le(b, 0x02) * 10;
        bb.tripDisMah = NbProtocol.getU16Le(b, 0x04) * capScale;
        bb.tripChgMah = NbProtocol.getU16Le(b, 0x06) * capScale;
        bb.maxV10Mv = NbProtocol.getU16Le(b, 0x08);
        bb.minV10Mv = NbProtocol.getU16Le(b, 0x0A);
        bb.maxTemp01C = NbProtocol.getS16Le(b, 0x0C);
        bb.minTemp01C = NbProtocol.getS16Le(b, 0x0E);
        bb.dcirMOhm = NbProtocol.getU16Le(b, 0x10);
        bb.dcirSamples = NbProtocol.getU16Le(b, 0x12);
        bb.runMinutes = NbProtocol.getU16Le(b, 0x14);
        return bb;
    }

    public static SohLearn parseSohLearn(byte[] b, int capScale) {
        SohLearn s = new SohLearn();
        if (b == null || b.length < 14) return s;
        s.valid = true;
        s.lastLearnedMah = NbProtocol.getU16Le(b, 0x00) * capScale;
        s.smoothCapMah = NbProtocol.getU16Le(b, 0x02) * capScale;
        s.soh01Pct = NbProtocol.getU16Le(b, 0x04);
        s.learnCount = NbProtocol.getU16Le(b, 0x06);
        s.trackState = b[0x08] & 0xFF;
        s.startSoc = b[0x09] & 0xFF;
        s.accChgMah = NbProtocol.getU16Le(b, 0x0A) * capScale;
        return s;
    }

    public static void writeSoftCfgFlags(NinebotSession session, int flags) throws Exception {
        session.writeReg(NbProtocol.BOARD_BFG, 0xB3, new byte[]{(byte) (flags & 0x1F)});
        Thread.sleep(150);
    }

    public static void writeSoftCfg(NinebotSession session, SoftCfg cfg) throws Exception {
        if (cfg.fcc10Mah < 2000 || cfg.fcc10Mah > 20000) throw new Exception("电池容量需在 20 ~ 200 Ah 之间");
        if (cfg.fullV10Mv < 3500 || cfg.fullV10Mv > 10000) throw new Exception("满电电压需在 35.0 ~ 100.0 V 之间");
        if (cfg.emptyV10Mv < 2500 || cfg.emptyV10Mv > 9000) throw new Exception("欠压电压需在 25.0 ~ 90.0 V 之间");
        if (cfg.emptyV10Mv >= cfg.fullV10Mv) throw new Exception("欠压电压必须低于满电电压");
        if (cfg.fullIMa < 500 || cfg.fullIMa > 15000) throw new Exception("充满截止电流需在 0.5 ~ 15.0 A 之间");
        if (cfg.chgOv10Mv < 4000 || cfg.chgOv10Mv > 10500) throw new Exception("充电过压保护需在 40.0 ~ 105.0 V 之间");
        if (cfg.chgOcMa < 5000 || cfg.chgOcMa > 60000) throw new Exception("充电过流保护需在 5.0 ~ 60.0 A 之间");
        if (cfg.chgOt01C < 300 || cfg.chgOt01C > 650) throw new Exception("充电高温保护需在 30.0 ~ 65.0 °C 之间");
        if (cfg.ocvWinS < 600 || cfg.ocvWinS > 7200) throw new Exception("驻车校准等待时间需在 10 ~ 120 分钟之间");
        if (cfg.chgDetEnterMa < 500 || cfg.chgDetEnterMa > 10000) throw new Exception("仅正负极充电开启充电动画进入电流需在 0.5 ~ 10.0 A 之间");
        if (cfg.chgDetRippleMa < 200 || cfg.chgDetRippleMa > 5000) throw new Exception("仅正负极充电开启充电动画纹波容限需在 0.2 ~ 5.0 A 之间");
        if (cfg.chgDetExitMa < 100 || cfg.chgDetExitMa > 5000) throw new Exception("仅正负极充电开启充电动画退出电流需在 0.1 ~ 5.0 A 之间");

        session.writeReg(NbProtocol.BOARD_BFG, 0xB3, new byte[]{(byte) (cfg.flags & 0x1F)});
        session.writeReg(NbProtocol.BOARD_BFG, 0xB4, NbProtocol.u16Le(cfg.fcc10Mah));
        session.writeReg(NbProtocol.BOARD_BFG, 0xB6, NbProtocol.u16Le(cfg.fullV10Mv));
        session.writeReg(NbProtocol.BOARD_BFG, 0xB8, NbProtocol.u16Le(cfg.fullIMa));
        session.writeReg(NbProtocol.BOARD_BFG, 0xBA, NbProtocol.u16Le(cfg.emptyV10Mv));
        session.writeReg(NbProtocol.BOARD_BFG, 0xBC, NbProtocol.u16Le(cfg.chgOv10Mv));
        session.writeReg(NbProtocol.BOARD_BFG, 0xBE, NbProtocol.u16Le(cfg.chgOcMa));
        session.writeReg(NbProtocol.BOARD_BFG, 0xC0, NbProtocol.u16Le(cfg.chgOt01C));
        session.writeReg(NbProtocol.BOARD_BFG, 0xC2, NbProtocol.u16Le(cfg.ocvWinS));
        session.writeReg(NbProtocol.BOARD_BFG, 0xC4, NbProtocol.u16Le(cfg.chgDetEnterMa));
        session.writeReg(NbProtocol.BOARD_BFG, 0xC6, NbProtocol.u16Le(cfg.chgDetRippleMa));
        session.writeReg(NbProtocol.BOARD_BFG, 0xC8, NbProtocol.u16Le(cfg.chgDetExitMa));
        Thread.sleep(150);
    }

    public static void writeOcvCurve(NinebotSession session, int[] pts10Mv) throws Exception {
        if (pts10Mv == null || pts10Mv.length != 11) {
            throw new Exception("曲线必须包含 11 个电量档位");
        }
        if (pts10Mv[0] < 2500 || pts10Mv[10] > 10000) {
            throw new Exception("曲线电压需在 25.00 ~ 100.00 V 之间");
        }
        for (int i = 1; i < 11; i++) {
            if (pts10Mv[i] <= pts10Mv[i - 1]) {
                throw new Exception("电量越高电压必须越高于前一档（" + (i * 10) + "% 需高于 " + ((i - 1) * 10) + "%）");
            }
        }
        byte[] payload = new byte[22];
        for (int i = 0; i < 11; i++) {
            payload[i * 2] = (byte) (pts10Mv[i] & 0xFF);
            payload[i * 2 + 1] = (byte) ((pts10Mv[i] >>> 8) & 0xFF);
        }
        session.writeReg(NbProtocol.BOARD_BFG, 0x90, payload);
        Thread.sleep(150);
    }

    public static void writeCycleCount(NinebotSession session, int count, boolean isV13Plus) throws Exception {
        if (count < 0 || count > 65000) throw new Exception("循环次数范围 0 ~ 65000");
        if (!isV13Plus && count == 0) throw new Exception("V12 版本循环次数不能为 0");
        int reg = isV13Plus ? 0x40 : 0x14;
        session.writeReg(NbProtocol.BOARD_BFG, reg, NbProtocol.u16Le(count));
        Thread.sleep(120);
    }

    public static void runMaintenanceAction(NinebotSession session, int actionCode, boolean isV13Plus) throws Exception {
        if (!isV13Plus && actionCode == 1) {

            session.sendAndRecv(
                    NbProtocol.BOARD_BFG,
                    NbProtocol.CMD_SPECIAL,
                    0x07,
                    new byte[0],
                    NbProtocol.CMD_WRITE_ACK,
                    2000,
                    1
            );
            Thread.sleep(150);
            return;
        }
        session.writeReg(NbProtocol.BOARD_BFG, 0x7D, new byte[]{(byte) (actionCode & 0xFF)});
        Thread.sleep(150);
    }
}
