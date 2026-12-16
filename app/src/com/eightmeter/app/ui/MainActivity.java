/* 彩蛋预告：后续将更新支持刷写多款魔改版原厂控制器固件，实现增加氮气加速、自定义母线和相线、正反转、适配第三方或其他电机等功能。 */
package com.eightmeter.app.ui;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.text.InputType;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.eightmeter.app.protocol.BfgService;
import com.eightmeter.app.protocol.BleTransport;
import com.eightmeter.app.protocol.IapFlasher;
import com.eightmeter.app.protocol.NbProtocol;
import com.eightmeter.app.protocol.NinebotSession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SuppressLint("MissingPermission")
public final class MainActivity extends Activity {

    private static final int REQ_PERMISSIONS = 1001;
    private static final int REQ_ENABLE_BT = 1002;

    private static final class ScannedDevice {
        final BluetoothDevice device;
        final String name;
        final String address;
        final byte[] manufacturerData;
        final boolean isLikelyNinebot;
        int rssi;

        ScannedDevice(BluetoothDevice device, String name, byte[] mfg, boolean likely, int rssi) {
            this.device = device;
            this.name = name;
            this.address = device.getAddress();
            this.manufacturerData = mfg;
            this.isLikelyNinebot = likely;
            this.rssi = rssi;
        }
    }

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Map<String, ScannedDevice> scannedMap = new LinkedHashMap<>();

    private BluetoothAdapter btAdapter;
    private BluetoothLeScanner leScanner;
    private boolean isScanning = false;

    private NinebotSession session;
    private int bfgVersion = 0;
    private boolean isModdedConnected = false;
    private BfgService.FactorySettings factorySettings = new BfgService.FactorySettings();
    private BfgService.BfgSnapshot snapshot = null;
    private int activeModTab = 0;
    private int easterTapCount = 0;
    private long lastEasterTapMs = 0L;

    private TextView tvTopStatus;
    private LinearLayout contentContainer;
    private AlertDialog busyDialog;
    private TextView busyMessageView;
    private ProgressBar busyProgressBar;

    private final Runnable stopScanRunnable = this::stopBleScan;

    private final ScanCallback bleScanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            handleScanResult(result);
        }

        @Override
        public void onBatchScanResults(List<ScanResult> results) {
            for (ScanResult r : results) {
                handleScanResult(r);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        if (bm != null) {
            btAdapter = bm.getAdapter();
        }

        session = new NinebotSession(this);
        session.setDisconnectListener(() -> uiHandler.post(() -> {
            bfgVersion = 0;
            isModdedConnected = false;
            snapshot = null;
            dismissBusyDialog();
            toast("车辆蓝牙已断开");
            renderCurrentScreen();
        }));

        buildRootLayout();
        renderCurrentScreen();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopBleScan();
        if (session != null) {
            session.disconnect();
        }
        worker.shutdownNow();
    }

    private void buildRootLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiKit.COLOR_BG);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(UiKit.COLOR_BG);
        topBar.setPadding(UiKit.dp(this, 20), UiKit.dp(this, 16), UiKit.dp(this, 20), UiKit.dp(this, 12));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("八号修车");
        tvTitle.setTextColor(UiKit.COLOR_TEXT);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvTitle.setOnClickListener(v -> {
            long now = System.currentTimeMillis();
            if (now - lastEasterTapMs > 1800L) {
                easterTapCount = 0;
            }
            lastEasterTapMs = now;
            easterTapCount++;
            if (easterTapCount >= 5) {
                easterTapCount = 0;
                new AlertDialog.Builder(this)
                        .setTitle("隐藏彩蛋 · 后续更新预告")
                        .setMessage("后续将更新支持刷写多款魔改版原厂控制器固件，实现增加氮气加速、自定义母线和相线、正反转、适配第三方或其他电机等功能，敬请期待！")
                        .setPositiveButton("知道了", null)
                        .show();
            }
        });

        tvTopStatus = UiKit.makeBadge(this, "未连接", UiKit.COLOR_SUBTEXT, UiKit.COLOR_BORDER);

        topBar.addView(tvTitle);
        topBar.addView(tvTopStatus);
        root.addView(topBar);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        contentContainer = new LinearLayout(this);
        contentContainer.setOrientation(LinearLayout.VERTICAL);
        contentContainer.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 4), UiKit.dp(this, 16), UiKit.dp(this, 24));
        scroll.addView(contentContainer);

        root.addView(scroll);
        setContentView(root);
    }

    private void renderCurrentScreen() {
        contentContainer.removeAllViews();
        if (!session.isConnected()) {
            tvTopStatus.setText("未连接");
            tvTopStatus.setTextColor(UiKit.COLOR_SUBTEXT);
            tvTopStatus.setBackground(UiKit.roundedRect(UiKit.COLOR_BORDER, 100, 0, 0, this));
            renderScanScreen();
            return;
        }

        tvTopStatus.setText("已连接");
        tvTopStatus.setTextColor(UiKit.COLOR_SUCCESS);
        tvTopStatus.setBackground(UiKit.roundedRect(UiKit.COLOR_SUCCESS_BG, 100, 0, 0, this));

        renderConnectedHeader();

        if (isModdedConnected) {
            renderModdedConsoleScreen();
        } else {
            renderFactoryV4Screen();
        }
    }

    private void renderScanScreen() {
        LinearLayout heroCard = UiKit.makeCard(this);

        TextView tvHead = UiKit.makeSectionTitle(this, "连接车辆蓝牙");
        heroCard.addView(tvHead);

        TextView tvSub = UiKit.makeHintText(this, "请打开车辆电源并关闭官方 App，点击下方按钮搜索附近车辆。");
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.bottomMargin = UiKit.dp(this, 14);
        tvSub.setLayoutParams(subLp);
        heroCard.addView(tvSub);

        Button btnScan = UiKit.makeButton(
                this,
                isScanning ? "停止搜索" : "搜索附近车辆",
                isScanning ? UiKit.COLOR_SUBTEXT : UiKit.COLOR_PRIMARY,
                Color.WHITE
        );
        btnScan.setOnClickListener(v -> {
            if (isScanning) {
                stopBleScan();
            } else {
                startBleScanWithCheck();
            }
        });
        heroCard.addView(btnScan);
        contentContainer.addView(heroCard);

        if (scannedMap.isEmpty()) {
            if (isScanning) {
                LinearLayout emptyCard = UiKit.makeCard(this);
                emptyCard.setGravity(Gravity.CENTER);
                ProgressBar pb = new ProgressBar(this);
                emptyCard.addView(pb);
                TextView tv = UiKit.makeHintText(this, "正在搜索附近车辆，请稍候...");
                tv.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = UiKit.dp(this, 8);
                tv.setLayoutParams(lp);
                emptyCard.addView(tv);
                contentContainer.addView(emptyCard);
            }
            return;
        }

        List<ScannedDevice> list = new ArrayList<>(scannedMap.values());
        Collections.sort(list, (a, b) -> {
            if (a.isLikelyNinebot != b.isLikelyNinebot) {
                return a.isLikelyNinebot ? -1 : 1;
            }
            return Integer.compare(b.rssi, a.rssi);
        });

        LinearLayout listCard = UiKit.makeCard(this);
        listCard.addView(UiKit.makeSectionTitle(this, "附近设备（点击连接）"));

        for (int i = 0; i < list.size(); i++) {
            ScannedDevice sd = list.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(UiKit.roundedRect(UiKit.COLOR_INPUT_BG, 12, UiKit.COLOR_BORDER, 1, this));
            row.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 12), UiKit.dp(this, 14), UiKit.dp(this, 12));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < list.size() - 1) rlp.bottomMargin = UiKit.dp(this, 8);
            row.setLayoutParams(rlp);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout titleRow = new LinearLayout(this);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvName = new TextView(this);
            tvName.setText(sd.name);
            tvName.setTextColor(UiKit.COLOR_TEXT);
            tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            tvName.setTypeface(Typeface.DEFAULT_BOLD);
            titleRow.addView(tvName);

            if (sd.isLikelyNinebot) {
                TextView tag = UiKit.makeBadge(this, "计量设备", UiKit.COLOR_PRIMARY, UiKit.COLOR_PRIMARY_LIGHT);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tlp.leftMargin = UiKit.dp(this, 8);
                tag.setLayoutParams(tlp);
                titleRow.addView(tag);
            }
            info.addView(titleRow);

            TextView tvSig = UiKit.makeHintText(this, "信号 " + signalLabel(sd.rssi));
            info.addView(tvSig);

            TextView tvConn = new TextView(this);
            tvConn.setText("连接 >");
            tvConn.setTextColor(UiKit.COLOR_PRIMARY);
            tvConn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            tvConn.setTypeface(Typeface.DEFAULT_BOLD);

            row.addView(info);
            row.addView(tvConn);
            row.setOnClickListener(v -> connectToDevice(sd));
            listCard.addView(row);
        }

        contentContainer.addView(listCard);
    }

    private String signalLabel(int rssi) {
        if (rssi >= -65) return "强";
        if (rssi >= -82) return "中";
        return "弱";
    }

    private void renderConnectedHeader() {
        LinearLayout card = UiKit.makeCard(this);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvName = new TextView(this);
        tvName.setText(session.getVehicleName());
        tvName.setTextColor(UiKit.COLOR_TEXT);
        tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        tvName.setTypeface(Typeface.DEFAULT_BOLD);
        left.addView(tvName);

        int badgeColor = isModdedConnected
                ? UiKit.COLOR_SUCCESS
                : (NbProtocol.isV4FactoryVersion(bfgVersion) ? UiKit.COLOR_PRIMARY : UiKit.COLOR_WARN);
        int badgeBg = isModdedConnected
                ? UiKit.COLOR_SUCCESS_BG
                : (NbProtocol.isV4FactoryVersion(bfgVersion) ? UiKit.COLOR_PRIMARY_LIGHT : UiKit.COLOR_WARN_BG);
        String verLabel = isModdedConnected
                ? (NbProtocol.isV4FactoryVersion(bfgVersion) ? "增强版 V4.0.0" : NbProtocol.formatVersionFriendly(bfgVersion))
                : NbProtocol.formatVersionFriendly(bfgVersion);

        TextView tvVer = UiKit.makeBadge(this, verLabel, badgeColor, badgeBg);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = UiKit.dp(this, 6);
        tvVer.setLayoutParams(vlp);
        left.addView(tvVer);

        Button btnRefresh = UiKit.makeOutlineButton(this, "刷新", UiKit.COLOR_PRIMARY);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.rightMargin = UiKit.dp(this, 8);
        btnRefresh.setLayoutParams(rlp);
        btnRefresh.setOnClickListener(v -> refreshVehicleState());

        Button btnDisc = UiKit.makeOutlineButton(this, "断开", UiKit.COLOR_SUBTEXT);
        btnDisc.setOnClickListener(v -> {
            session.disconnect();
            bfgVersion = 0;
            isModdedConnected = false;
            snapshot = null;
            renderCurrentScreen();
        });

        topRow.addView(left);
        topRow.addView(btnRefresh);
        topRow.addView(btnDisc);
        card.addView(topRow);
        contentContainer.addView(card);
    }

    private void renderFactoryV4Screen() {
        boolean isV4 = NbProtocol.isV4FactoryVersion(bfgVersion);
        boolean isBoot = NbProtocol.isBootloaderVersion(bfgVersion);

        if (isV4) {
            LinearLayout upCard = UiKit.makeCard(this);
            upCard.setBackground(UiKit.roundedRect(UiKit.COLOR_PRIMARY_LIGHT, 16, UiKit.COLOR_PRIMARY, 1, this));

            TextView tvTitle = UiKit.makeSectionTitle(this, isBoot ? "恢复增强版计量" : "升级至增强版计量");
            tvTitle.setTextColor(UiKit.COLOR_PRIMARY);
            upCard.addView(tvTitle);

            TextView tvDesc = UiKit.makeHintText(
                    this,
                    isBoot
                            ? "检测到上次升级未完成，点击下方按钮即可重新写入并恢复正常。"
                            : "当前为原厂计量版本，支持一键升级增强版（仅支持三元锂电池）：解锁 20~200Ah 自定义、11 档曲线与骑手换电模式。"
            );
            tvDesc.setTextColor(UiKit.COLOR_TEXT);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.bottomMargin = UiKit.dp(this, 14);
            tvDesc.setLayoutParams(dlp);
            upCard.addView(tvDesc);

            Button btnUpgrade = UiKit.makeButton(
                    this,
                    isBoot ? "立即恢复升级" : "一键升级增强版",
                    UiKit.COLOR_PRIMARY,
                    Color.WHITE
            );
            btnUpgrade.setOnClickListener(v -> confirmAndFlash());
            upCard.addView(btnUpgrade);
            contentContainer.addView(upCard);

            if (isBoot) {
                return;
            }
        } else {
            LinearLayout infoCard = UiKit.makeCard(this);
            infoCard.setBackground(UiKit.roundedRect(UiKit.COLOR_WARN_BG, 16, UiKit.COLOR_WARN, 1, this));
            TextView tvTitle = UiKit.makeSectionTitle(this, "原厂功能调试模式");
            tvTitle.setTextColor(UiKit.COLOR_WARN);
            infoCard.addView(tvTitle);
            String verHint = (bfgVersion == 0)
                    ? "未检测到 V4 计量模块，暂不支持刷写增强版固件；您仍可正常使用下方原厂电池规格选择、仪表限流及平台设置功能。"
                    : ("检测到当前版本为 " + NbProtocol.formatVersionShort(bfgVersion)
                            + "，暂不支持刷写增强版固件；您仍可正常使用下方原厂电池规格选择、仪表限流及平台设置功能。");
            TextView tvDesc = UiKit.makeHintText(this, verHint);
            tvDesc.setTextColor(UiKit.COLOR_TEXT);
            infoCard.addView(tvDesc);
            contentContainer.addView(infoCard);
        }

        LinearLayout presetCard = UiKit.makeCard(this);
        presetCard.addView(UiKit.makeSectionTitle(this, "原厂电池规格选择"));
        TextView tvPHint = UiKit.makeHintText(this, "选择与当前电池匹配的电压和容量规格：");
        LinearLayout.LayoutParams phlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        phlp.bottomMargin = UiKit.dp(this, 10);
        tvPHint.setLayoutParams(phlp);
        presetCard.addView(tvPHint);

        BfgService.FactoryPreset[] presets = BfgService.FACTORY_PRESETS;
        for (int i = 0; i < presets.length; i += 2) {
            BfgService.FactoryPreset p1 = presets[i];
            BfgService.FactoryPreset p2 = (i + 1 < presets.length) ? presets[i + 1] : null;
            View b1 = makePresetButton(p1);
            View b2 = (p2 != null) ? makePresetButton(p2) : new View(this);
            presetCard.addView(UiKit.makeTwoColRow(this, b1, b2));
        }
        contentContainer.addView(presetCard);

        renderDisCurrentCard(factorySettings.disCurrentA);

        LinearLayout miscCard = UiKit.makeCard(this);
        miscCard.addView(UiKit.makeSectionTitle(this, "其他原厂设置"));

        TextView tvPlatLbl = UiKit.makeHintText(this, "电池平台选择（切换后建议车辆断电 10 秒重启）");
        LinearLayout.LayoutParams pllp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pllp.bottomMargin = UiKit.dp(this, 8);
        tvPlatLbl.setLayoutParams(pllp);
        miscCard.addView(tvPlatLbl);

        LinearLayout platRow = new LinearLayout(this);
        platRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prlp.bottomMargin = UiKit.dp(this, 14);
        platRow.setLayoutParams(prlp);

        for (int p = 0; p <= 3; p++) {
            final int platVal = p;
            boolean active = (factorySettings.platform == p);
            Button bp = active
                    ? UiKit.makeButton(this, "平台 " + p, UiKit.COLOR_PRIMARY, Color.WHITE)
                    : UiKit.makeOutlineButton(this, "平台 " + p, UiKit.COLOR_SUBTEXT);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (p < 3) blp.rightMargin = UiKit.dp(this, 6);
            bp.setLayoutParams(blp);
            bp.setOnClickListener(v -> confirmAction(
                    "切换电池平台",
                    "确定切换到「平台 " + platVal + "」吗？切换后建议车辆断电 10 秒重启。",
                    () -> runTask("正在切换电池平台...", () -> {
                        BfgService.writeDisPlatform(session, platVal);
                        factorySettings.platform = platVal;
                    }, "已切换到平台 " + platVal + "，建议断电 10 秒重启")
            ));
            platRow.addView(bp);
        }
        miscCard.addView(platRow);

        if (factorySettings.hasSocRestore) {
            Switch sw = UiKit.makeSwitchRow(
                    this, miscCard,
                    "重启记忆上次电量",
                    "开启后车辆断电重启仍保留上次剩余电量",
                    factorySettings.socRestore
            );
            sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
                runTask("正在保存设置...", () -> {
                    BfgService.writeSocRestore(session, isChecked);
                    factorySettings.socRestore = isChecked;
                }, isChecked ? "已开启重启记忆电量" : "已关闭重启记忆电量");
            });
        }
        contentContainer.addView(miscCard);
    }

    private Button makePresetButton(BfgService.FactoryPreset p) {
        boolean active = (factorySettings.presetCode == p.value);
        Button btn = active
                ? UiKit.makeButton(this, p.label + " ✓", UiKit.COLOR_PRIMARY, Color.WHITE)
                : UiKit.makeOutlineButton(this, p.label, UiKit.COLOR_TEXT);
        btn.setOnClickListener(v -> confirmAction(
                "修改电池规格",
                "确定将电池规格设为「" + p.label + "」吗？",
                () -> runTask("正在应用电池规格...", () -> {
                    BfgService.writeDisPreset(session, p.value);
                    factorySettings.presetCode = p.value;
                }, "已设为 " + p.label)
        ));
        return btn;
    }

    private void renderDisCurrentCard(int initialAmp) {
        LinearLayout card = UiKit.makeCard(this);
        card.addView(UiKit.makeSectionTitle(this, "仪表限流调节"));

        int startVal = (initialAmp >= 20 && initialAmp <= 150) ? initialAmp : 60;
        final int[] currentVal = new int[]{startVal};

        TextView tvVal = new TextView(this);
        tvVal.setText(currentVal[0] + " A" + (initialAmp >= 20 ? "" : "（未读取到当前值）"));
        tvVal.setTextColor(UiKit.COLOR_PRIMARY);
        tvVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        tvVal.setTypeface(Typeface.DEFAULT_BOLD);
        tvVal.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.bottomMargin = UiKit.dp(this, 8);
        tvVal.setLayoutParams(vlp);
        card.addView(tvVal);

        SeekBar sb = new SeekBar(this);
        sb.setMax(130);
        sb.setProgress(currentVal[0] - 20);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                currentVal[0] = 20 + progress;
                tvVal.setText(currentVal[0] + " A");
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sblp.bottomMargin = UiKit.dp(this, 12);
        sb.setLayoutParams(sblp);
        card.addView(sb);

        Button btnMinus = UiKit.makeOutlineButton(this, "- 5A", UiKit.COLOR_SUBTEXT);
        Button btnPlus = UiKit.makeOutlineButton(this, "+ 5A", UiKit.COLOR_SUBTEXT);
        btnMinus.setOnClickListener(v -> sb.setProgress(Math.max(0, sb.getProgress() - 5)));
        btnPlus.setOnClickListener(v -> sb.setProgress(Math.min(130, sb.getProgress() + 5)));
        card.addView(UiKit.makeTwoColRow(this, btnMinus, btnPlus));

        Button btnApply = UiKit.makeButton(this, "应用限流设置", UiKit.COLOR_PRIMARY, Color.WHITE);
        btnApply.setOnClickListener(v -> {
            int target = currentVal[0];
            confirmAction(
                    "确认修改限流",
                    "确定将仪表限流设为 " + target + " A 吗？",
                    () -> runTask("正在写入限流参数...", () -> {
                        BfgService.writeDisCurrent(session, target);
                        factorySettings.disCurrentA = target;
                        if (snapshot != null) snapshot.disCurrentA = target;
                    }, "限流已设为 " + target + " A")
            );
        });
        card.addView(btnApply);
        contentContainer.addView(card);
    }

    private void renderModdedConsoleScreen() {

        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackground(UiKit.roundedRect(UiKit.COLOR_CARD, 14, UiKit.COLOR_BORDER, 1, this));
        tabBar.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4));
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tblp.bottomMargin = UiKit.dp(this, 12);
        tabBar.setLayoutParams(tblp);

        String[] titles = new String[]{"实时诊断", "参数设置", "电量曲线", "体检维护"};
        for (int i = 0; i < titles.length; i++) {
            final int idx = i;
            TextView tv = new TextView(this);
            tv.setText(titles[i]);
            tv.setGravity(Gravity.CENTER);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            tv.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 10), UiKit.dp(this, 4), UiKit.dp(this, 10));
            if (activeModTab == i) {
                tv.setTextColor(Color.WHITE);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                tv.setBackground(UiKit.roundedRect(UiKit.COLOR_PRIMARY, 10, 0, 0, this));
            } else {
                tv.setTextColor(UiKit.COLOR_SUBTEXT);
                tv.setTypeface(Typeface.DEFAULT);
            }
            tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tv.setOnClickListener(v -> {
                activeModTab = idx;
                renderCurrentScreen();
            });
            tabBar.addView(tv);
        }
        contentContainer.addView(tabBar);

        if (snapshot == null) {
            LinearLayout card = UiKit.makeCard(this);
            card.addView(UiKit.makeHintText(this, "尚未读取到电池数据，请点击上方「刷新」按钮。"));
            contentContainer.addView(card);
            return;
        }

        switch (activeModTab) {
            case 0:
                renderDiagTab(snapshot);
                break;
            case 1:
                renderSoftCfgTab(snapshot);
                break;
            case 2:
                renderOcvCurveTab(snapshot);
                break;
            case 3:
                renderMaintenanceTab(snapshot);
                break;
        }
    }

    private void renderDiagTab(BfgService.BfgSnapshot s) {

        LinearLayout hero = UiKit.makeCard(this);
        hero.setBackground(UiKit.roundedRect(UiKit.COLOR_PRIMARY, 18, 0, 0, this));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvSoc = new TextView(this);
        tvSoc.setText(s.displaySoc + "%");
        tvSoc.setTextColor(Color.WHITE);
        tvSoc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44);
        tvSoc.setTypeface(Typeface.DEFAULT_BOLD);
        tvSoc.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String chgLabel = (s.twoWireState == 2) ? "正负极充电中"
                : (s.twoWireState == 1 ? "识别充电中"
                : (s.currentMa > 300 ? "充电中"
                : (s.currentMa < -300 ? "骑行中" : "待机中")));
        TextView tvChg = UiKit.makeBadge(this, chgLabel, Color.WHITE, Color.parseColor("#33FFFFFF"));

        top.addView(tvSoc);
        top.addView(tvChg);
        hero.addView(top);

        TextView tvSub = new TextView(this);
        tvSub.setText(String.format(Locale.US,
                "总电压 %.2f V   ·   实时电流 %.2f A   ·   温度 %.1f °C",
                s.totalVoltageV, s.currentA, s.ntcTempC));
        tvSub.setTextColor(Color.parseColor("#E0ECFF"));
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = UiKit.dp(this, 8);
        tvSub.setLayoutParams(slp);
        hero.addView(tvSub);
        contentContainer.addView(hero);

        if (s.softCfg.valid) {
            boolean swapOn = (s.softCfg.flags & 0x10) != 0;
            LinearLayout modeCard = UiKit.makeCard(this);
            modeCard.setBackground(UiKit.roundedRect(
                    swapOn ? UiKit.COLOR_PRIMARY_LIGHT : UiKit.COLOR_CARD,
                    16,
                    swapOn ? UiKit.COLOR_PRIMARY : UiKit.COLOR_BORDER,
                    1,
                    this));
            Switch swQuickSwap = UiKit.makeSwitchRow(
                    this, modeCard,
                    "骑手换电模式（纯电压电量）",
                    swapOn ? "已开启：取消库仑计修正，仅按 11 档电压曲线换算电量"
                           : "当前为标准库仑计模式，开启后适合频繁换电使用",
                    swapOn);
            swQuickSwap.setOnCheckedChangeListener((btn, checked) -> {
                int nextFlags = checked ? (s.softCfg.flags | 0x10) : (s.softCfg.flags & ~0x10);
                runTask(checked ? "正在开启骑手换电模式..." : "正在切回标准库仑计模式...", () -> {
                    BfgService.writeSoftCfgFlags(session, nextFlags);
                    snapshot = BfgService.readFullSnapshot(session);
                }, checked ? "已开启骑手换电模式（纯电压电量）" : "已切回标准库仑计模式");
            });
            contentContainer.addView(modeCard);
        }

        LinearLayout gridCard = UiKit.makeCard(this);
        gridCard.addView(UiKit.makeSectionTitle(this, "电池实时数据"));

        gridCard.addView(UiKit.makeTwoColRow(this,
                UiKit.makeMetricTile(this, "剩余容量", String.format(Locale.US, "%.2f Ah", s.remainCapMah / 1000.0)),
                UiKit.makeMetricTile(this, "满电总容量", String.format(Locale.US, "%.2f Ah", s.fccMah / 1000.0))));

        String sohText = (s.sohLearn.valid && s.sohLearn.soh01Pct > 0)
                ? String.format(Locale.US, "%.1f%%", s.sohLearn.soh01Pct / 10.0)
                : (s.moduleSohPct + "%");
        gridCard.addView(UiKit.makeTwoColRow(this,
                UiKit.makeMetricTile(this, "电池健康度", sohText),
                UiKit.makeMetricTile(this, "循环次数", s.cycleCount + " 次")));

        String estText = (s.estTimeMin == 0xFFFF || s.estTimeMin == 0) ? "--" : (s.estTimeMin + " 分钟");
        gridCard.addView(UiKit.makeTwoColRow(this,
                UiKit.makeMetricTile(this, "辅助充电口电压", String.format(Locale.US, "%.2f V", s.auxChargeVoltageV)),
                UiKit.makeMetricTile(this, "预计时间", estText)));

        String modeText = (s.softCfg.valid && (s.softCfg.flags & 0x10) != 0) ? "换电纯电压" : "标准库仑计";
        gridCard.addView(UiKit.makeTwoColRow(this,
                UiKit.makeMetricTile(this, "累计运行时长", String.format(Locale.US, "%.1f 小时", s.runTimeMin / 60.0)),
                UiKit.makeMetricTile(this, "当前计量模式", modeText)));

        contentContainer.addView(gridCard);
    }

    private void renderSoftCfgTab(BfgService.BfgSnapshot s) {
        if (!s.softCfg.valid) {
            LinearLayout card = UiKit.makeCard(this);
            card.addView(UiKit.makeSectionTitle(this, "参数设置"));
            card.addView(UiKit.makeHintText(this, "当前版本不支持免刷机软参配置。"));
            contentContainer.addView(card);
            renderDisCurrentCard(s.disCurrentA);
            return;
        }

        BfgService.SoftCfg c = s.softCfg;
        LinearLayout card = UiKit.makeCard(this);
        card.addView(UiKit.makeSectionTitle(this, "电池参数设置"));

        EditText etFcc = UiKit.makeNumberInputRow(this, card, "电池容量 (20~200)",
                String.format(Locale.US, "%.1f", c.fcc10Mah / 100.0), "Ah", true);
        EditText etFullV = UiKit.makeNumberInputRow(this, card, "满电电压",
                String.format(Locale.US, "%.2f", c.fullV10Mv / 100.0), "V", true);
        TextView tvFullVHint = UiKit.makeHintText(this, "建议比电池满电电压低 0.5–1V，可提前显示 UI 电量 100%");
        tvFullVHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams fhlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fhlp.topMargin = -UiKit.dp(this, 6);
        fhlp.bottomMargin = UiKit.dp(this, 10);
        tvFullVHint.setLayoutParams(fhlp);
        card.addView(tvFullVHint);
        EditText etEmptyV = UiKit.makeNumberInputRow(this, card, "欠压放空电压",
                String.format(Locale.US, "%.2f", c.emptyV10Mv / 100.0), "V", true);
        EditText etFullI = UiKit.makeNumberInputRow(this, card, "充满截止电流",
                String.format(Locale.US, "%.1f", c.fullIMa / 1000.0), "A", true);
        EditText etChgOv = UiKit.makeNumberInputRow(this, card, "充电过压保护",
                String.format(Locale.US, "%.2f", c.chgOv10Mv / 100.0), "V", true);
        EditText etChgOc = UiKit.makeNumberInputRow(this, card, "充电过流保护",
                String.format(Locale.US, "%.1f", c.chgOcMa / 1000.0), "A", true);
        EditText etChgOt = UiKit.makeNumberInputRow(this, card, "充电高温保护",
                String.format(Locale.US, "%.1f", c.chgOt01C / 10.0), "°C", true);
        EditText etOcvWin = UiKit.makeNumberInputRow(this, card, "驻车校准等待",
                String.valueOf(Math.max(10, c.ocvWinS / 60)), "分钟", false);
        EditText etDetEnter = UiKit.makeNumberInputRow(this, card, "仅正负极充电开启充电动画进入电流",
                String.format(Locale.US, "%.1f", c.chgDetEnterMa / 1000.0), "A", true);
        EditText etDetRipple = UiKit.makeNumberInputRow(this, card, "仅正负极充电开启充电动画纹波容限",
                String.format(Locale.US, "%.2f", c.chgDetRippleMa / 1000.0), "A", true);
        EditText etDetExit = UiKit.makeNumberInputRow(this, card, "仅正负极充电开启充电动画退出电流",
                String.format(Locale.US, "%.1f", c.chgDetExitMa / 1000.0), "A", true);

        Switch swSwapMode = UiKit.makeSwitchRow(this, card, "骑手换电模式（纯电压电量）", "取消库仑计充放电修正，仅按 11 档电压曲线换算电量", (c.flags & 0x10) != 0);
        Switch swParkOcv = UiKit.makeSwitchRow(this, card, "驻车自动校准", "停车静置后根据电压缓慢修正电量", (c.flags & 0x01) != 0);
        Switch swBiDir = UiKit.makeSwitchRow(this, card, "电量双向校准", "允许电量向上或向下自动修正", (c.flags & 0x02) != 0);
        Switch swShortTrip = UiKit.makeSwitchRow(this, card, "短行程自动存档", "防止短途骑行后重启电量跳变", (c.flags & 0x04) != 0);
        Switch swTwoWireOt = UiKit.makeSwitchRow(this, card, "仅正负极充电开启充电动画高温保护", "仅正负极充电时同样启用过温保护", (c.flags & 0x08) != 0);
        Switch swSocRestore = UiKit.makeSwitchRow(this, card, "重启记忆上次电量", "开启后断电重启保留上次剩余电量", s.socRestoreEnabled);

        Button btnSave = UiKit.makeButton(this, "保存参数设置", UiKit.COLOR_PRIMARY, Color.WHITE);
        btnSave.setOnClickListener(v -> {
            try {
                BfgService.SoftCfg next = new BfgService.SoftCfg();
                next.valid = true;
                next.version = c.version;
                next.fcc10Mah = (int) Math.round(Double.parseDouble(etFcc.getText().toString().trim()) * 100.0);
                next.fullV10Mv = (int) Math.round(Double.parseDouble(etFullV.getText().toString().trim()) * 100.0);
                next.emptyV10Mv = (int) Math.round(Double.parseDouble(etEmptyV.getText().toString().trim()) * 100.0);
                next.fullIMa = (int) Math.round(Double.parseDouble(etFullI.getText().toString().trim()) * 1000.0);
                next.chgOv10Mv = (int) Math.round(Double.parseDouble(etChgOv.getText().toString().trim()) * 100.0);
                next.chgOcMa = (int) Math.round(Double.parseDouble(etChgOc.getText().toString().trim()) * 1000.0);
                next.chgOt01C = (int) Math.round(Double.parseDouble(etChgOt.getText().toString().trim()) * 10.0);
                next.ocvWinS = Integer.parseInt(etOcvWin.getText().toString().trim()) * 60;
                next.chgDetEnterMa = (int) Math.round(Double.parseDouble(etDetEnter.getText().toString().trim()) * 1000.0);
                next.chgDetRippleMa = (int) Math.round(Double.parseDouble(etDetRipple.getText().toString().trim()) * 1000.0);
                next.chgDetExitMa = (int) Math.round(Double.parseDouble(etDetExit.getText().toString().trim()) * 1000.0);
                int f = 0;
                if (swParkOcv.isChecked()) f |= 0x01;
                if (swBiDir.isChecked()) f |= 0x02;
                if (swShortTrip.isChecked()) f |= 0x04;
                if (swTwoWireOt.isChecked()) f |= 0x08;
                if (swSwapMode.isChecked()) f |= 0x10;
                next.flags = f;
                boolean restoreVal = swSocRestore.isChecked();

                runTask("正在保存电池参数...", () -> {
                    BfgService.writeSoftCfg(session, next);
                    if (restoreVal != s.socRestoreEnabled) {
                        BfgService.writeSocRestore(session, restoreVal);
                    }
                    snapshot = BfgService.readFullSnapshot(session);
                }, "参数已保存生效");
            } catch (NumberFormatException nfe) {
                toast("请检查输入的数字格式是否正确");
            }
        });
        card.addView(btnSave);
        contentContainer.addView(card);

        renderDisCurrentCard(s.disCurrentA);
    }

    private void renderOcvCurveTab(BfgService.BfgSnapshot s) {
        LinearLayout card = UiKit.makeCard(this);
        card.addView(UiKit.makeSectionTitle(this, "11 档电量-电压曲线"));

        if (!s.softCfg.valid || s.softCfg.version < 2) {
            card.addView(UiKit.makeHintText(this, "当前增强版不支持自定义电量曲线。"));
            contentContainer.addView(card);
            return;
        }

        TextView tvHint = UiKit.makeHintText(this, "设置 0% ~ 100% 对应电压，电量越高电压需严格大于前一档。");
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = UiKit.dp(this, 10);
        tvHint.setLayoutParams(hlp);
        card.addView(tvHint);

        EditText[] inputs = new EditText[11];
        for (int i = 0; i < 11; i++) {
            inputs[i] = UiKit.makeNumberInputRow(
                    this, card,
                    (i * 10) + "% 电量电压",
                    String.format(Locale.US, "%.2f", s.ocvCurve10Mv[i] / 100.0),
                    "V",
                    true
            );
        }

        Button btnDefault = UiKit.makeOutlineButton(this, "选择预设曲线", UiKit.COLOR_PRIMARY);
        btnDefault.setOnClickListener(v -> showOcvPresetDialog(inputs));

        Button btnSave = UiKit.makeButton(this, "保存电量曲线", UiKit.COLOR_PRIMARY, Color.WHITE);
        btnSave.setOnClickListener(v -> {
            try {
                int[] pts = new int[11];
                for (int i = 0; i < 11; i++) {
                    pts[i] = (int) Math.round(Double.parseDouble(inputs[i].getText().toString().trim()) * 100.0);
                }
                runTask("正在写入电量曲线...", () -> {
                    BfgService.writeOcvCurve(session, pts);
                    snapshot = BfgService.readFullSnapshot(session);
                }, "电量曲线已保存");
            } catch (NumberFormatException nfe) {
                toast("请检查电压数字格式");
            }
        });

        card.addView(UiKit.makeTwoColRow(this, btnDefault, btnSave));
        contentContainer.addView(card);
    }

    private void renderMaintenanceTab(BfgService.BfgSnapshot s) {

        if (s.blackBox.valid) {
            BfgService.BlackBox bb = s.blackBox;
            LinearLayout bbCard = UiKit.makeCard(this);
            bbCard.addView(UiKit.makeSectionTitle(this, "骑行体检记录"));

            String maxVStr = (bb.maxV10Mv > 0 && bb.maxV10Mv < 0xFFFF)
                    ? String.format(Locale.US, "%.2f", bb.maxV10Mv / 100.0) : "--";
            String minVStr = (bb.minV10Mv > 0 && bb.minV10Mv < 0xFFFF)
                    ? String.format(Locale.US, "%.2f", bb.minV10Mv / 100.0) : "--";
            String voltRange = ("--".equals(maxVStr) && "--".equals(minVStr))
                    ? "--" : (maxVStr + " / " + minVStr + " V");

            String maxTStr = (bb.maxTemp01C > -400 && bb.maxTemp01C < 1500)
                    ? String.format(Locale.US, "%.1f", bb.maxTemp01C / 10.0) : "--";
            String minTStr = (bb.minTemp01C > -400 && bb.minTemp01C < 1500)
                    ? String.format(Locale.US, "%.1f", bb.minTemp01C / 10.0) : "--";
            String tempRange = ("--".equals(maxTStr) && "--".equals(minTStr))
                    ? "--" : (maxTStr + " / " + minTStr + " °C");

            bbCard.addView(UiKit.makeTwoColRow(this,
                    UiKit.makeMetricTile(this, "最高 / 最低电压", voltRange),
                    UiKit.makeMetricTile(this, "最高 / 最低温度", tempRange)));

            bbCard.addView(UiKit.makeTwoColRow(this,
                    UiKit.makeMetricTile(this, "峰值放电 / 回充",
                            String.format(Locale.US, "%.1f / %.1f A", bb.peakDisMa / 1000.0, bb.peakChgMa / 1000.0)),
                    UiKit.makeMetricTile(this, "本次放 / 回充电量",
                            String.format(Locale.US, "%.2f / %.2f Ah", bb.tripDisMah / 1000.0, bb.tripChgMah / 1000.0))));

            bbCard.addView(UiKit.makeTwoColRow(this,
                    UiKit.makeMetricTile(this, "动态内阻", bb.dcirMOhm > 0 ? (bb.dcirMOhm + " mΩ") : "--"),
                    UiKit.makeMetricTile(this, "内阻样本数", bb.dcirSamples + " 次")));

            contentContainer.addView(bbCard);
        }

        if (s.sohLearn.valid) {
            BfgService.SohLearn sl = s.sohLearn;
            LinearLayout slCard = UiKit.makeCard(this);
            slCard.addView(UiKit.makeSectionTitle(this, "容量自学习状态"));
            String capStr = sl.smoothCapMah > 0
                    ? String.format(Locale.US, "%.2f Ah", sl.smoothCapMah / 1000.0) : "--";
            slCard.addView(UiKit.makeTwoColRow(this,
                    UiKit.makeMetricTile(this, "平滑学习容量", capStr),
                    UiKit.makeMetricTile(this, "已学习次数", sl.learnCount + " 次")));
            contentContainer.addView(slCard);
        }

        boolean isV13Plus = NbProtocol.isV13PlusVersion(bfgVersion) || (isModdedConnected && s.softCfg.valid);
        LinearLayout toolCard = UiKit.makeCard(this);
        toolCard.addView(UiKit.makeSectionTitle(this, "维护与校准"));

        Button bZero = UiKit.makeOutlineButton(this, "零电流校准", UiKit.COLOR_PRIMARY);
        bZero.setOnClickListener(v -> confirmAction(
                "零电流校准",
                "请确保车辆处于静止、未充电、未拧油门状态，再点击确定。",
                () -> runTask("正在校准零点电流...", () -> {
                    BfgService.runMaintenanceAction(session, 1, isV13Plus);
                    snapshot = BfgService.readFullSnapshot(session);
                }, "零电流校准完成")
        ));

        Button bRecalc = UiKit.makeOutlineButton(this, "按电压重算电量", UiKit.COLOR_PRIMARY);
        bRecalc.setOnClickListener(v -> confirmAction(
                "按电压重算电量",
                "将根据当前静置电压重新计算电量百分比，是否继续？",
                () -> runTask("正在重算电量...", () -> {
                    BfgService.runMaintenanceAction(session, 6, isV13Plus);
                    snapshot = BfgService.readFullSnapshot(session);
                }, "电量已重新计算")
        ));
        toolCard.addView(UiKit.makeTwoColRow(this, bZero, bRecalc));

        if (isV13Plus) {
            Button bApplySoh = UiKit.makeOutlineButton(this, "应用学习容量", UiKit.COLOR_SUCCESS);
            bApplySoh.setOnClickListener(v -> confirmAction(
                    "应用学习容量",
                    "将自学习得到的真实容量应用到电池总容量，是否继续？",
                    () -> runTask("正在应用学习容量...", () -> {
                        BfgService.runMaintenanceAction(session, 5, true);
                        snapshot = BfgService.readFullSnapshot(session);
                    }, "已应用学习容量")
            ));

            Button bResetBb = UiKit.makeOutlineButton(this, "重置骑行记录", UiKit.COLOR_SUBTEXT);
            bResetBb.setOnClickListener(v -> confirmAction(
                    "重置骑行记录",
                    "确定清空当前骑行体检统计数据吗？",
                    () -> runTask("正在重置记录...", () -> {
                        BfgService.runMaintenanceAction(session, 3, true);
                        snapshot = BfgService.readFullSnapshot(session);
                    }, "骑行记录已重置")
            ));
            toolCard.addView(UiKit.makeTwoColRow(this, bApplySoh, bResetBb));

            Button bCycle = UiKit.makeOutlineButton(this, "修改循环次数", UiKit.COLOR_SUBTEXT);
            bCycle.setOnClickListener(v -> promptModifyCycle(s.cycleCount, true));

            Button bClearSoh = UiKit.makeOutlineButton(this, "清除健康度记录", UiKit.COLOR_WARN);
            bClearSoh.setOnClickListener(v -> confirmAction(
                    "清除健康度记录",
                    "将清空历史容量自学习记录，是否继续？",
                    () -> runTask("正在清除记录...", () -> {
                        BfgService.runMaintenanceAction(session, 7, true);
                        snapshot = BfgService.readFullSnapshot(session);
                    }, "已清除健康度记录")
            ));
            toolCard.addView(UiKit.makeTwoColRow(this, bCycle, bClearSoh));

            Button bFactoryReset = UiKit.makeOutlineButton(this, "恢复默认参数", UiKit.COLOR_DANGER);
            bFactoryReset.setOnClickListener(v -> confirmAction(
                    "恢复出厂默认参数",
                    "将把软参设置与 11 档电量曲线全部恢复为默认值，确定继续？",
                    () -> runTask("正在恢复默认参数...", () -> {
                        BfgService.runMaintenanceAction(session, 4, true);
                        snapshot = BfgService.readFullSnapshot(session);
                    }, "已恢复默认参数")
            ));
            toolCard.addView(bFactoryReset);
        }

        contentContainer.addView(toolCard);
    }

    private void startBleScanWithCheck() {
        if (btAdapter == null) {
            toast("此手机不支持蓝牙");
            return;
        }
        if (!hasRequiredPermissions()) {
            requestRequiredPermissions();
            return;
        }
        if (!btAdapter.isEnabled()) {
            startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_ENABLE_BT);
            return;
        }

        leScanner = btAdapter.getBluetoothLeScanner();
        if (leScanner == null) {
            toast("请先打开手机蓝牙");
            return;
        }

        scannedMap.clear();
        isScanning = true;
        renderCurrentScreen();

        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build();
        leScanner.startScan(null, settings, bleScanCallback);
        uiHandler.removeCallbacks(stopScanRunnable);
        uiHandler.postDelayed(stopScanRunnable, 15000);
    }

    private void stopBleScan() {
        uiHandler.removeCallbacks(stopScanRunnable);
        if (isScanning && leScanner != null && hasRequiredPermissions()) {
            try {
                leScanner.stopScan(bleScanCallback);
            } catch (Exception ignored) {}
        }
        isScanning = false;
        if (!session.isConnected()) {
            renderCurrentScreen();
        }
    }

    public static boolean is14CharSnName(String name) {
        if (name == null || name.length() != 14) return false;
        boolean hasLetter = false;
        boolean hasDigit = false;
        for (int i = 0; i < 14; i++) {
            char c = name.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                hasLetter = true;
            } else if (c >= '0' && c <= '9') {
                hasDigit = true;
            } else {
                return false;
            }
        }
        return hasLetter && hasDigit;
    }

    private void handleScanResult(ScanResult result) {
        if (result == null || result.getDevice() == null) return;
        BluetoothDevice dev = result.getDevice();
        ScanRecord rec = result.getScanRecord();
        String name = (rec != null && rec.getDeviceName() != null) ? rec.getDeviceName() : dev.getName();
        if (name == null) return;
        name = name.trim();

        if (!is14CharSnName(name)) return;

        boolean likely = true;

        byte[] mfg = null;
        if (rec != null) {
            SparseArray<byte[]> mfgArr = rec.getManufacturerSpecificData();
            if (mfgArr != null && mfgArr.size() > 0) {
                mfg = mfgArr.valueAt(0);
            }
        }

        String addr = dev.getAddress();
        ScannedDevice existing = scannedMap.get(addr);
        if (existing == null) {
            scannedMap.put(addr, new ScannedDevice(dev, name, mfg, likely, result.getRssi()));
            uiHandler.post(() -> {
                if (!session.isConnected()) renderCurrentScreen();
            });
        } else {
            existing.rssi = result.getRssi();
        }
    }

    private void connectToDevice(ScannedDevice sd) {
        stopBleScan();
        showBusyDialog("正在连接 " + sd.name + "...", false);
        worker.execute(() -> {
            try {
                session.connectAndHandshake(sd.device, sd.name, sd.manufacturerData, new NinebotSession.HandshakeCallback() {
                    @Override
                    public void onStageMessage(String msg) {
                        updateBusyDialog(msg, -1);
                    }

                    @Override
                    public void onNeedPowerButtonPress(int secondsLeft) {
                        updateBusyDialog("请短按一下车辆电源键确认配对\n（剩余 " + secondsLeft + " 秒）", -1);
                    }

                    @Override
                    public void onPowerButtonConfirmed() {
                        updateBusyDialog("已确认按键，正在完成连接...", -1);
                    }
                });

                updateBusyDialog("正在读取计量模块版本...", -1);
                int ver = session.readBfgVersion();
                bfgVersion = ver;
                boolean modded = NbProtocol.isModdedVersion(ver)
                        || (NbProtocol.isV4FactoryVersion(ver) && !NbProtocol.isBootloaderVersion(ver) && BfgService.probeModdedSoftCfg(session));
                isModdedConnected = modded;

                if (modded) {
                    updateBusyDialog("正在读取电池诊断数据...", -1);
                    snapshot = BfgService.readFullSnapshot(session);
                    activeModTab = 0;
                } else {
                    snapshot = null;
                    if (!NbProtocol.isBootloaderVersion(ver)) {
                        updateBusyDialog("正在读取当前设置...", -1);
                        factorySettings = BfgService.readFactorySettings(session);
                    }
                }

                uiHandler.post(() -> {
                    dismissBusyDialog();
                    toast("连接成功");
                    renderCurrentScreen();
                });
            } catch (Exception e) {
                session.disconnect();
                bfgVersion = 0;
                isModdedConnected = false;
                snapshot = null;
                uiHandler.post(() -> {
                    dismissBusyDialog();
                    showErrorDialog("连接失败", e.getMessage());
                    renderCurrentScreen();
                });
            }
        });
    }

    private void refreshVehicleState() {
        showBusyDialog("正在刷新车辆数据...", false);
        worker.execute(() -> {
            try {
                int ver = session.readBfgVersion();
                bfgVersion = ver;
                boolean modded = NbProtocol.isModdedVersion(ver)
                        || (NbProtocol.isV4FactoryVersion(ver) && !NbProtocol.isBootloaderVersion(ver) && BfgService.probeModdedSoftCfg(session));
                isModdedConnected = modded;
                if (modded) {
                    snapshot = BfgService.readFullSnapshot(session);
                } else {
                    snapshot = null;
                    if (!NbProtocol.isBootloaderVersion(ver)) {
                        factorySettings = BfgService.readFactorySettings(session);
                    }
                }
                uiHandler.post(() -> {
                    dismissBusyDialog();
                    toast("已刷新");
                    renderCurrentScreen();
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    dismissBusyDialog();
                    toast("刷新失败：" + e.getMessage());
                });
            }
        });
    }

    private void confirmAndFlash() {
        if (!NbProtocol.isV4FactoryVersion(bfgVersion) || isModdedConnected) {
            toast("仅限原厂 V4.x.x 版本升级");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("升级前重要提示")
                .setMessage("本增强版固件仅支持三元锂电池，不支持铅酸电池和磷酸铁锂等其他类型电池。\n\n升级过程约 1 分钟，期间请保持车辆通电、手机靠近车辆，切勿断电或退出软件。\n\n请确认电池类型无误后再开始升级。")
                .setNegativeButton("退出", null)
                .setPositiveButton("确认升级", (d, w) -> executeBuiltInFlash())
                .show();
    }

    private void executeBuiltInFlash() {
        showBusyDialog("正在准备升级...", true);
        worker.execute(() -> {
            try {
                byte[] fw = IapFlasher.loadEmbeddedFirmware(MainActivity.this);
                IapFlasher.flashBfg(session, fw, bfgVersion, (pct, text) -> updateBusyDialog(text, pct));

                updateBusyDialog("正在验证新版本...", 100);
                int newVer = session.readBfgVersion();
                bfgVersion = newVer;
                boolean modded = NbProtocol.isModdedVersion(newVer)
                        || (NbProtocol.isV4FactoryVersion(newVer) && !NbProtocol.isBootloaderVersion(newVer) && BfgService.probeModdedSoftCfg(session));
                isModdedConnected = modded;
                if (modded) {
                    snapshot = BfgService.readFullSnapshot(session);
                    activeModTab = 0;
                }
                final String okVer = (modded && NbProtocol.isV4FactoryVersion(bfgVersion))
                        ? "增强版 V4.0.0"
                        : NbProtocol.formatVersionFriendly(bfgVersion);

                uiHandler.post(() -> {
                    dismissBusyDialog();
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("升级成功")
                            .setMessage("已成功升级至「" + okVer
                                    + "」，现在可以直接使用电池诊断与参数控制台。")
                            .setPositiveButton("开始使用", (d, w) -> renderCurrentScreen())
                            .setCancelable(false)
                            .show();
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    dismissBusyDialog();
                    showErrorDialog("升级未完成",
                            e.getMessage() + "\n\n如果计量模块停留在恢复模式，不会损坏车辆，重新点击「一键升级」即可完成恢复。");
                    refreshVehicleState();
                });
            }
        });
    }

    private interface ThrowingTask {
        void run() throws Exception;
    }

    private void runTask(String busyMsg, ThrowingTask task, String successToast) {
        showBusyDialog(busyMsg, false);
        worker.execute(() -> {
            try {
                task.run();
                uiHandler.post(() -> {
                    dismissBusyDialog();
                    if (successToast != null) toast(successToast);
                    renderCurrentScreen();
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    dismissBusyDialog();
                    showErrorDialog("操作未成功", e.getMessage());
                    renderCurrentScreen();
                });
            }
        });
    }

    private void promptModifyCycle(int current, boolean isV13Plus) {
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setText(String.valueOf(current));
        et.setPadding(UiKit.dp(this, 20), UiKit.dp(this, 14), UiKit.dp(this, 20), UiKit.dp(this, 14));
        new AlertDialog.Builder(this)
                .setTitle("修改循环次数")
                .setView(et)
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", (d, w) -> {
                    try {
                        int val = Integer.parseInt(et.getText().toString().trim());
                        runTask("正在修改循环次数...", () -> {
                            BfgService.writeCycleCount(session, val, isV13Plus);
                            snapshot = BfgService.readFullSnapshot(session);
                        }, "循环次数已更新为 " + val);
                    } catch (NumberFormatException e) {
                        toast("请输入有效数字");
                    }
                })
                .show();
    }

    private void showOcvPresetDialog(EditText[] inputs) {
        final int[] selVolt = {72};
        final int[] selChem = {BfgService.CHEM_NCM_STD};
        final int[] selExtra = {0};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(UiKit.dp(this, 20), UiKit.dp(this, 16), UiKit.dp(this, 20), UiKit.dp(this, 8));

        TextView tvSummary = new TextView(this);
        tvSummary.setTextColor(UiKit.COLOR_PRIMARY);
        tvSummary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvSummary.setTypeface(Typeface.DEFAULT_BOLD);
        tvSummary.setBackground(UiKit.roundedRect(UiKit.COLOR_PRIMARY_LIGHT, 10, 0, 0, this));
        tvSummary.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));

        Button[] voltBtns = new Button[3];
        Button[] chemBtns = new Button[2];
        Button[] extraBtns = new Button[3];

        int[] volts = {48, 60, 72};
        String[] chemNames = {"普压三元", "高压三元"};
        String[] extraNames = {"标准串数", "+1 串", "+2 串"};

        Runnable refreshUi = () -> {
            for (int i = 0; i < 3; i++) {
                boolean av = (volts[i] == selVolt[0]);
                voltBtns[i].setBackground(UiKit.roundedRect(av ? UiKit.COLOR_PRIMARY : UiKit.COLOR_CARD, 10, av ? UiKit.COLOR_PRIMARY : UiKit.COLOR_BORDER, 1, this));
                voltBtns[i].setTextColor(av ? Color.WHITE : UiKit.COLOR_TEXT);

                boolean ae = (i == selExtra[0]);
                extraBtns[i].setBackground(UiKit.roundedRect(ae ? UiKit.COLOR_PRIMARY : UiKit.COLOR_CARD, 10, ae ? UiKit.COLOR_PRIMARY : UiKit.COLOR_BORDER, 1, this));
                extraBtns[i].setTextColor(ae ? Color.WHITE : UiKit.COLOR_TEXT);
            }
            for (int i = 0; i < 2; i++) {
                boolean ac = (i == selChem[0]);
                chemBtns[i].setBackground(UiKit.roundedRect(ac ? UiKit.COLOR_PRIMARY : UiKit.COLOR_CARD, 10, ac ? UiKit.COLOR_PRIMARY : UiKit.COLOR_BORDER, 1, this));
                chemBtns[i].setTextColor(ac ? Color.WHITE : UiKit.COLOR_TEXT);
            }
            int sCnt = BfgService.getPresetSeriesCount(selVolt[0], selChem[0], selExtra[0]);
            int[] pts = BfgService.buildPresetOcvCurve(selVolt[0], selChem[0], selExtra[0]);
            tvSummary.setText(String.format(Locale.US, "%dV %s · %d 串（%.2fV ~ %.2fV）",
                    selVolt[0], chemNames[selChem[0]], sCnt, pts[0] / 100.0, pts[10] / 100.0));
        };

        box.addView(makePresetGroupLabel("电压平台"));
        box.addView(makePresetBtnRow(new String[]{"48V", "60V", "72V"}, voltBtns, idx -> {
            selVolt[0] = volts[idx];
            refreshUi.run();
        }));

        box.addView(makePresetGroupLabel("电芯类型"));
        box.addView(makePresetBtnRow(chemNames, chemBtns, idx -> {
            selChem[0] = idx;
            refreshUi.run();
        }));

        box.addView(makePresetGroupLabel("串数微调（兼容多加 1–2 串）"));
        box.addView(makePresetBtnRow(extraNames, extraBtns, idx -> {
            selExtra[0] = idx;
            refreshUi.run();
        }));

        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = UiKit.dp(this, 6);
        tvSummary.setLayoutParams(slp);
        box.addView(tvSummary);
        refreshUi.run();

        new AlertDialog.Builder(this)
                .setTitle("选择预设电量曲线")
                .setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("填入曲线", (d, w) -> {
                    int sCnt = BfgService.getPresetSeriesCount(selVolt[0], selChem[0], selExtra[0]);
                    int[] pts = BfgService.buildPresetOcvCurve(selVolt[0], selChem[0], selExtra[0]);
                    for (int i = 0; i < 11; i++) {
                        inputs[i].setText(String.format(Locale.US, "%.2f", pts[i] / 100.0));
                    }
                    toast("已填入 " + selVolt[0] + "V " + chemNames[selChem[0]] + " " + sCnt + " 串曲线，请点击「保存电量曲线」生效");
                })
                .show();
    }

    private TextView makePresetGroupLabel(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextColor(UiKit.COLOR_SUBTEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiKit.dp(this, 6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private interface IntAction {
        void run(int idx);
    }

    private LinearLayout makePresetBtnRow(String[] labels, Button[] outBtns, IntAction onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = UiKit.dp(this, 12);
        row.setLayoutParams(rlp);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            Button b = UiKit.makeOutlineButton(this, labels[i], UiKit.COLOR_TEXT);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            b.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 8), UiKit.dp(this, 6), UiKit.dp(this, 8));
            b.setMinHeight(UiKit.dp(this, 38));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = UiKit.dp(this, 8);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> onClick.run(idx));
            outBtns[i] = b;
            row.addView(b);
        }
        return row;
    }

    private void confirmAction(String title, String msg, Runnable onConfirm) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", (d, w) -> onConfirm.run())
                .show();
    }

    private void showErrorDialog(String title, String msg) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg != null ? msg : "发生未知错误，请重试")
                .setPositiveButton("知道了", null)
                .show();
    }

    private void showBusyDialog(String msg, boolean horizontalProgress) {
        dismissBusyDialog();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(UiKit.dp(this, 24), UiKit.dp(this, 20), UiKit.dp(this, 24), UiKit.dp(this, 20));

        busyMessageView = new TextView(this);
        busyMessageView.setText(msg);
        busyMessageView.setTextColor(UiKit.COLOR_TEXT);
        busyMessageView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        busyMessageView.setLineSpacing(UiKit.dp(this, 3), 1.0f);
        box.addView(busyMessageView);

        if (horizontalProgress) {
            busyProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            busyProgressBar.setMax(100);
            busyProgressBar.setProgress(0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = UiKit.dp(this, 14);
            busyProgressBar.setLayoutParams(lp);
            box.addView(busyProgressBar);
        } else {
            busyProgressBar = new ProgressBar(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = UiKit.dp(this, 14);
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            busyProgressBar.setLayoutParams(lp);
            box.addView(busyProgressBar);
        }

        busyDialog = new AlertDialog.Builder(this)
                .setView(box)
                .setCancelable(false)
                .create();
        busyDialog.show();
    }

    private void updateBusyDialog(String msg, int progress) {
        uiHandler.post(() -> {
            if (busyMessageView != null && msg != null) {
                busyMessageView.setText(msg);
            }
            if (busyProgressBar != null && progress >= 0) {
                busyProgressBar.setProgress(Math.min(100, progress));
            }
        });
    }

    private void dismissBusyDialog() {
        if (busyDialog != null && busyDialog.isShowing()) {
            try {
                busyDialog.dismiss();
            } catch (Exception ignored) {}
        }
        busyDialog = null;
        busyMessageView = null;
        busyProgressBar = null;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private boolean hasRequiredPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestRequiredPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requestPermissions(new String[]{
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
            }, REQ_PERMISSIONS);
        } else {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, REQ_PERMISSIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMISSIONS) {
            if (hasRequiredPermissions()) {
                startBleScanWithCheck();
            } else {
                toast("请授予蓝牙权限以便连接车辆");
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_ENABLE_BT && resultCode == RESULT_OK) {
            startBleScanWithCheck();
        }
    }
}
