import com.eightmeter.app.protocol.BfgService;
import com.eightmeter.app.protocol.NbCrypto;
import com.eightmeter.app.protocol.NbProtocol;
import com.eightmeter.app.protocol.NinebotSession;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

public final class ProtocolSelfTest {
    public static void main(String[] args) throws Exception {
        byte[] fw = Files.readAllBytes(Paths.get(args[0]));
        if (fw.length != 26512) throw new AssertionError("Unexpected firmware size: " + fw.length);
        long vsum = NbProtocol.iapVerifySum(fw);
        if (vsum != 0xffdcb348L) {
            throw new AssertionError(String.format("iapVerifySum mismatch: 0x%08x", vsum));
        }

        assertTrue(NbProtocol.isV4FactoryVersion(0x0426), "0x0426 must be V4 factory");
        assertTrue(NbProtocol.isV4FactoryVersion(0x0402), "0x0402 bootloader must be allowed in V4");
        assertTrue(NbProtocol.isV4FactoryVersion(0x0499), "0x0499 must be V4 factory");
        assertTrue(!NbProtocol.isV4FactoryVersion(0x058A), "0x058A must NOT be V4 factory");
        assertTrue(!NbProtocol.isV4FactoryVersion(0x0326), "0x0326 must NOT be V4 factory");
        assertTrue(NbProtocol.isModdedVersion(0x0588), "0x0588 must be modded");
        assertTrue(NbProtocol.isModdedVersion(0x0589), "0x0589 must be modded");
        assertTrue(NbProtocol.isModdedVersion(0x058A), "0x058A must be modded");
        assertTrue(!NbProtocol.isModdedVersion(0x0426), "0x0426 must NOT be modded");

        byte[] fwData = NinebotSession.GEN2_FW_DATA;
        assertTrue(fwData.length == 16, "GEN2_FW_DATA must be 16 bytes");

        NbCrypto nonSnTx = new NbCrypto(fwData);
        NbCrypto nonSnRx = new NbCrypto(fwData);
        byte[] btName = "TESTSN12345678".getBytes(StandardCharsets.US_ASCII);
        nonSnTx.resetSn();
        nonSnTx.setKey(btName, fwData);
        nonSnRx.resetSn();
        nonSnRx.setKey(btName, fwData);

        byte[] prePlain = NbProtocol.buildPlainFrame(
                NbProtocol.SYNC2_GEN2, NbProtocol.BT_ID, NbProtocol.BOARD_BLE,
                NbProtocol.CMD_PRE_COMM, 0x00, new byte[0]);
        byte[] preEnc = nonSnTx.encrypt(prePlain);
        assertTrue(preEnc.length == 13, "PRE_COMM encrypted length must be 13");
        assertTrue(preEnc[0] == (byte) 0x5A && preEnc[1] == (byte) 0xA5, "Gen2 header must be 5A A5");
        assertTrue(preEnc[7] == 0x00 && preEnc[8] == 0x00, "nonSN tail[0..1] must be 0");
        assertTrue(preEnc[11] == 0x00 && preEnc[12] == 0x00, "nonSN tail[4..5] must be 0");
        int expectedCsum = (~(0x3E + 0x04 + 0x5B + 0x00)) & 0xFFFF;
        int actualCsum = (preEnc[9] & 0xFF) | ((preEnc[10] & 0xFF) << 8);
        assertTrue(actualCsum == expectedCsum, "nonSN checksum mismatch");
        NbCrypto.DecryptResult preDec = nonSnRx.decrypt(preEnc);
        assertTrue(preDec.rc == 0, "nonSN decrypt rc must be 0");
        assertTrue(Arrays.equals(prePlain, preDec.plaintext), "nonSN decrypt mismatch");

        byte[] auth = new byte[]{1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16};
        byte[] genPwd = NbCrypto.generatePassword(auth);
        assertTrue(genPwd.length == 16, "Generated password must be 16 bytes");

        NbCrypto tx = new NbCrypto(fwData);
        NbCrypto rx = new NbCrypto(fwData);
        tx.setKey(genPwd, auth);
        tx.setAuthParam(auth);
        tx.startSn();
        rx.setKey(genPwd, auth);
        rx.setAuthParam(auth);
        rx.startSn();

        byte[] plain = NbProtocol.buildPlainFrame(
                NbProtocol.SYNC2_GEN2, NbProtocol.BT_ID, NbProtocol.BOARD_BFG,
                NbProtocol.CMD_READ, 0xB0, new byte[]{0x20});
        byte[] enc = tx.encrypt(plain);
        assertTrue(enc.length == plain[2] + 13, "Wrong encrypted length");
        assertTrue(tx.getCounter() == 2, "First SN TX counter must be 2");
        assertTrue(enc[enc.length - 2] == 0x00 && enc[enc.length - 1] == 0x02, "SN counter tail must be big-endian 0x0002");

        NbCrypto.DecryptResult dec = rx.decrypt(enc);
        assertTrue(dec.rc == 0, "SN decrypt rc must be 0");
        assertTrue(Arrays.equals(plain, dec.plaintext), "SN decrypt mismatch");
        assertTrue(rx.getCounter() == 2, "RX counter must advance to 2");

        NbCrypto.DecryptResult replay = rx.decrypt(enc);
        assertTrue(replay.rc == 2, "Replay frame must return rc=2");

        byte[] truncated = Arrays.copyOf(enc, enc.length - 2);
        byte[] repaired = NbCrypto.makeUpEncryptedIapFrame(truncated);
        assertTrue(repaired.length == enc.length, "Makeup length mismatch");

        byte[] sc = new byte[32];
        sc[0] = 0x33; sc[1] = 0x56;
        sc[2] = 0x02;
        sc[3] = 0x0D;
        sc[4] = (byte) (10000 & 0xFF); sc[5] = (byte) ((10000 >>> 8) & 0xFF);
        int crc = NbProtocol.crc16Ccitt(sc, 0, 30);
        sc[30] = (byte) (crc & 0xFF); sc[31] = (byte) ((crc >>> 8) & 0xFF);
        BfgService.SoftCfg parsed = BfgService.parseSoftCfg(sc);
        assertTrue(parsed.valid, "SoftCfg should be valid");
        assertTrue(parsed.internalCapScale() == 4, "100Ah should use capScale=4");
        assertTrue((parsed.flags & 0x10) == 0, "Default SoftCfg bit4 should be 0 (standard Coulomb mode)");

        sc[3] = 0x1D;
        int crc2 = NbProtocol.crc16Ccitt(sc, 0, 30);
        sc[30] = (byte) (crc2 & 0xFF); sc[31] = (byte) ((crc2 >>> 8) & 0xFF);
        BfgService.SoftCfg parsedSwap = BfgService.parseSoftCfg(sc);
        assertTrue(parsedSwap.valid && (parsedSwap.flags & 0x10) != 0, "SoftCfg bit4 should enable rider swap-battery mode");

        assertTrue((fw[0x3C34] & 0xFF) == 0x00 && (fw[0x3C3A] & 0xFF) == 0x04, "Firmware version must be V4.0.0 (0x0400)");
        int[] testVolts = {48, 60, 72};
        for (int v : testVolts) {
            for (int chem = 0; chem <= 1; chem++) {
                for (int extra = 0; extra <= 2; extra++) {
                    int[] curve = BfgService.buildPresetOcvCurve(v, chem, extra);
                    assertTrue(curve.length == 11, "Preset curve must have 11 points");
                    assertTrue(curve[0] >= 2500 && curve[10] <= 10000, "Preset curve out of bounds");
                    for (int k = 1; k < 11; k++) {
                        assertTrue(curve[k] > curve[k - 1], "Preset curve must be strictly increasing");
                    }
                }
            }
        }
        assertTrue(BfgService.getPresetSeriesCount(72, BfgService.CHEM_NCM_STD, 0) == 20, "72V NCM should be 20S");
        assertTrue(BfgService.getPresetSeriesCount(72, BfgService.CHEM_NCM_STD, 2) == 22, "72V NCM +2 should be 22S");
        assertTrue(BfgService.getPresetSeriesCount(48, BfgService.CHEM_NCM_HV, 1) == 14, "48V HV NCM +1 should be 14S");

        byte[] bbRaw = new byte[32];
        System.arraycopy(NbProtocol.u32Le(85400L), 0, bbRaw, 0x00, 4);
        System.arraycopy(NbProtocol.u32Le(18200L), 0, bbRaw, 0x04, 4);
        System.arraycopy(NbProtocol.u32Le(45600L), 0, bbRaw, 0x08, 4);
        System.arraycopy(NbProtocol.u32Le(3200L), 0, bbRaw, 0x0C, 4);
        System.arraycopy(NbProtocol.u16Le(7250), 0, bbRaw, 0x10, 2);
        System.arraycopy(NbProtocol.u16Le(8390), 0, bbRaw, 0x12, 2);
        System.arraycopy(NbProtocol.u16Le(385), 0, bbRaw, 0x14, 2);
        System.arraycopy(NbProtocol.u16Le(210), 0, bbRaw, 0x16, 2);
        System.arraycopy(NbProtocol.u16Le(24), 0, bbRaw, 0x18, 2);
        System.arraycopy(NbProtocol.u16Le(12), 0, bbRaw, 0x1A, 2);
        System.arraycopy(NbProtocol.u32Le(3660L), 0, bbRaw, 0x1C, 4);
        BfgService.BlackBox bb = BfgService.parseBlackBox(bbRaw);
        assertTrue(bb.valid, "BlackBox should be valid");
        assertTrue(bb.peakDisMa == 85400L && bb.peakChgMa == 18200L, "BlackBox peak currents mismatch");
        assertTrue(bb.tripDisMah == 45600L && bb.tripChgMah == 3200L, "BlackBox trip mAh mismatch");
        assertTrue(bb.minV10Mv == 7250 && bb.maxV10Mv == 8390, "BlackBox voltage min/max mismatch");
        assertTrue(bb.maxTemp01C == 385 && bb.minTemp01C == 210, "BlackBox temp max/min mismatch");
        assertTrue(bb.dcirMOhm == 24 && bb.dcirSamples == 12 && bb.runSeconds == 3660L, "BlackBox dcir/runSeconds mismatch");

        byte[] bbReset = new byte[32];
        System.arraycopy(NbProtocol.u16Le(0xFFFF), 0, bbReset, 0x10, 2);
        System.arraycopy(NbProtocol.u16Le(0x0000), 0, bbReset, 0x12, 2);
        System.arraycopy(NbProtocol.u16Le(0xFE70), 0, bbReset, 0x14, 2);
        System.arraycopy(NbProtocol.u16Le(0x05DC), 0, bbReset, 0x16, 2);
        BfgService.BlackBox bbR = BfgService.parseBlackBox(bbReset);
        assertTrue(bbR.valid && bbR.minV10Mv == 0xFFFF && bbR.maxV10Mv == 0, "BlackBox reset voltage sentinel mismatch");
        assertTrue(bbR.maxTemp01C == -400 && bbR.minTemp01C == 1500, "BlackBox reset temp sentinel mismatch");

        byte[] sohRaw = new byte[16];
        System.arraycopy(NbProtocol.u16Le(5800), 0, sohRaw, 0x00, 2);
        System.arraycopy(NbProtocol.u16Le(10000), 0, sohRaw, 0x02, 2);
        System.arraycopy(NbProtocol.u16Le(985), 0, sohRaw, 0x04, 2);
        System.arraycopy(NbProtocol.u16Le(7), 0, sohRaw, 0x06, 2);
        sohRaw[0x08] = 1;
        sohRaw[0x09] = 25;
        System.arraycopy(NbProtocol.u16Le(4200), 0, sohRaw, 0x0A, 2);
        BfgService.SohLearn sl = BfgService.parseSohLearn(sohRaw);
        assertTrue(sl.valid, "SohLearn should be valid");
        assertTrue(sl.lastLearnedMah == 58000 && sl.smoothCapMah == 100000, "SohLearn 10mAh->mAh scaling mismatch");
        assertTrue(sl.soh01Pct == 985 && sl.learnCount == 7 && sl.accChgMah == 42000, "SohLearn fields mismatch");

        System.out.println("ALL PROTOCOL SELF-TESTS PASSED! (Gen2 + V4.0.0 dual-mode fw=26512B + 18 NCM OCV presets + BlackBox/SOH)");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
