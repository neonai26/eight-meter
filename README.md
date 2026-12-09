# 8 号计量 (Eight Meter)

[简体中文](README_CN.md) | **English**

An Android Bluetooth tool for debugging factory metering modules and using enhanced modded metering features.

## Factory Metering Tuning (`V4.x.x`)

- **Battery Specification Presets**: Switch between 8 factory voltage/capacity presets (`48V 50Ah`, `60V 50Ah`, `72V 23/32/38/50/58/60Ah`).
- **Current Limit Adjustment**: Adjust dashboard current limit (`20–150 A`) with quick `±5A` controls.
- **Platform & Power-On SOC**: Switch battery platform (`0–3`) and toggle power-on SOC memory.
- **One-Tap Upgrade**: Built-in modded firmware upgrade (restricted to factory `V4.x.x` modules).

## Modded Metering Features

- **Live Diagnostics**: View SOC %, total voltage, real-time current, temperature, remaining/full capacity (`20–200 Ah`), battery health (SOH), cycle count, runtime, auxiliary charge voltage, charging state, and active metering mode.
- **Dual Metering Modes (Standard Coulomb / Rider Swap-Battery)**: Defaults to standard Coulomb counting; enabling Rider Swap-Battery Mode disables Coulomb charge/discharge correction and calculates SOC purely from the 11-point voltage curve—ideal for frequent battery swapping and switchable anytime in the Soft-Parameter Console.
- **Soft-Parameter Console**: Adjust capacity (`20–200 Ah`), full/empty voltage, charge cutoff current, over-voltage/over-current/over-temperature protection, parking calibration window, two-wire charger detection thresholds, smart switches (including Rider Swap-Battery Mode), and dashboard current limit.
- **11-Point OCV-SOC Curve**: Customize `0%–100%` voltage points in 10% steps with a one-tap default 20S curve preset.
- **Riding Diagnostics & Maintenance**: Inspect peak discharge/regen current, min/max voltage & temperature, dynamic internal resistance (`mΩ`), and SOH self-learning status; run zero-current calibration, OCV SOC recalculation, cycle count adjustment, record reset, and factory defaults restore.

## Screenshots

![Scan, Factory Tuning, and Live Diagnostics](docs/images/screenshots_1_connect_diag.png)

![Soft-Parameter Console, OCV Curve, and Maintenance](docs/images/screenshots_2_params_maint.png)

## Download

- Signed Android APK (Android 7.0+): [`releases/8号计量_v1.0.1.apk`](releases/8号计量_v1.0.1.apk)
