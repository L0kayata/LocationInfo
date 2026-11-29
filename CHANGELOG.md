# Changelog

All notable changes to LocationInfo are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.0] - 2026-11-29

### Added
- **Overview Dashboard**: Live permission status, Location/Wi-Fi system toggle checks, GMS availability indicator, real-time GNSS/Wi-Fi/Multi-SIM summaries, and app version footer.
- **GNSS & Dual-Source Location**:
  - Side-by-side comparison of Android Framework `LocationManager` providers (`GPS`, `Fused`, `Network`, `Passive`) and Google Play Services `FusedLocationProviderClient` with planar distance delta and `isMock` badge.
  - Per-carrier `GnssStatus` satellite listing with physical satellite deduplication, constellation filters, sorting, and carrier detail view.
  - On-demand **NMEA Stream** (200-entry ring buffer, sentence filter, pause/clear) and **GNSS Raw Measurements** (`GnssClock`, AGC, and per-signal raw telemetry).
- **Wi-Fi Environment**:
  - Active Wi-Fi monitoring via `ConnectivityManager.NetworkCallback` (`FLAG_INCLUDE_LOCATION_INFO`), including SSID, BSSID, RSSI, frequency/channel, Wi-Fi 7 MLO link details, and TX/RX link speeds.
  - Nearby AP scanner (`WifiManager.ScanResultsCallback`) with manual scan throttle handling, 2.4 / 5 / 6 GHz band filters, sorting, and AP detail view (including 802.11mc/az ranging capabilities).
- **Cellular & Multi-SIM**:
  - Parallel observation across all active SIM slots via `SubscriptionManager` and `TelephonyCallback`.
  - Serving and neighbor cell separation for 5G NR, 4G LTE, 3G WCDMA, and 2G GSM with RAT filters, active Modem refresh (`requestCellInfoUpdate`), and detailed RF identity views.
- **App Icon & Release Packaging**:
  - Custom adaptive launcher icon featuring the GNSS, Wi-Fi, and Cell symbols arranged in a balanced triangle with harmonious low-saturation colors on a white background (`scripts/generate_app_icon.py`).
  - Signed Release APK configuration with R8 code & resource shrinking and optional non-required hardware feature declarations for broader Android 15+ device compatibility.
