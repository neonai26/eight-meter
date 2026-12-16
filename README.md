# 八号修车 (Eight Repair)

[简体中文](README_CN.md) | **English**

An Android Bluetooth tool for debugging factory metering modules and using enhanced modded metering features.

## Factory Metering Tuning

- **Broad Factory Version Support**: Factory tuning controls (battery spec presets, dashboard current limit, battery platform switching, and power-on SOC memory) remain available even on non-`V4` versions; only the enhanced firmware upgrade is restricted to factory `V4.x.x` modules.
- **Battery Specification Presets**: Switch between 8 factory voltage/capacity presets (`48V 50Ah`, `60V 50Ah`, `72V 23/32/38/50/58/60Ah`).
- **Current Limit Adjustment**: Adjust dashboard current limit (`20–150 A`) with quick `±5A` controls.
- **One-Tap Upgrade (`V4.x.x` Only)**: Built-in enhanced firmware (reports `V4.0.0` after flashing) supports ternary lithium (NCM) batteries only—not lead-acid or other chemistries—with a confirmation warning before flashing.

## Modded Metering Features (Enhanced `V4.0.0`)

- **Live Diagnostics & Quick Mode Switch**: View SOC %, total voltage, real-time current (positive = charging, negative = riding), temperature, remaining/full capacity (`20–200 Ah`), battery health (SOH), cycle count, runtime, and auxiliary charge voltage, with a prominent top-level switch for Rider Swap-Battery Mode (pure-voltage SOC without Coulomb correction).
- **Soft-Parameter Console**: Adjust capacity (`20–200 Ah`), full/empty voltage (with full-voltage UI 100% tuning tip), charge cutoff current, over-voltage/over-current/over-temperature protection, parking calibration window, positive/negative-only charging animation detection thresholds & thermal protection, smart switches, and dashboard current limit.
- **11-Point OCV-SOC Curve & NCM Presets**: Customize `0%–100%` voltage points in 10% steps, or pick from 18 built-in ternary lithium presets in a clean modal dialog (`48V / 60V / 72V` × `Standard NCM / HV NCM` × `Standard / +1S / +2S`).
- **Riding Diagnostics & Maintenance**: Inspect peak discharge/regen current, min/max voltage & temperature, dynamic internal resistance (`mΩ`), and SOH self-learning status; run zero-current calibration, OCV SOC recalculation, cycle count adjustment, record reset, and factory defaults restore.

## Screenshots

![Scan, Factory Tuning, and Live Diagnostics](docs/images/screenshots_1_connect_diag.png)

![Soft-Parameter Console, OCV Curve, and Maintenance](docs/images/screenshots_2_params_maint.png)

## Download

- Signed Android APK (Android 7.0+): [`releases/八号修车_v1.0.5.apk`](releases/八号修车_v1.0.5.apk)
