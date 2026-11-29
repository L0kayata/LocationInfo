# LocationInfo

LocationInfo is a lightweight Android 15+ (API 35+) inspection tool for reading, comparing, and monitoring real-time **GNSS / Location**, **Wi-Fi**, and **Cellular** telemetry on-device.

## Features

- **Overview Dashboard**: Displays runtime permission status, system Location and Wi-Fi toggles, Google Play Services (GMS) availability, and live summaries across GNSS, Wi-Fi, and all active SIM slots.
- **GNSS and Dual-Source Location**:
  - Compares Android Framework `LocationManager` providers (`GPS`, `Fused`, `Network`, `Passive`) against Google Play Services `FusedLocationProviderClient` side by side, including coordinates, horizontal/vertical accuracy, ellipsoidal and MSL altitude, speed, bearing, mock-location (`isMock`) badge, and planar distance delta.
  - Gracefully degrades when GMS is unavailable without affecting Framework location collection.
  - Lists per-carrier satellite signals (`GnssStatus`) with physical satellite deduplication, constellation filtering, sorting, and per-satellite carrier aggregation details.
  - Provides on-demand **NMEA Stream** (200-entry ring buffer, sentence type filters, pause/clear) and **GNSS Raw Measurements** (`GnssClock`, AGC, and per-signal raw metrics).
- **Wi-Fi Environment**:
  - Monitors the active Wi-Fi connection via `ConnectivityManager.NetworkCallback` (`FLAG_INCLUDE_LOCATION_INFO`), including SSID, BSSID, RSSI, frequency/channel, Wi-Fi standard (up to Wi-Fi 7), TX/RX link speeds, security type, and Wi-Fi 7 MLO link details.
  - Displays nearby scanned access points with passive updates (`WifiManager.ScanResultsCallback`), manual scan trigger with system throttle feedback, band filters (2.4 / 5 / 6 GHz), sorting, and full AP detail views (including 802.11mc/az ranging capability).
- **Cellular and Multi-SIM**:
  - Observes all active SIM slots in parallel via `SubscriptionManager` and `TelephonyCallback` (`CellInfoListener`, `DisplayInfoListener`, `ServiceStateListener`) for instant SIM switching.
  - Separates serving cells from neighbor cells across 5G NR, 4G LTE, 3G WCDMA, and 2G GSM, with RAT filtering, active Modem refresh (`requestCellInfoUpdate`), and complete cell identity and RF signal detail views.
- **Lifecycle-Aware Resource Control**: Every module supports immediate Pause/Resume, and all system callbacks and broadcast receivers automatically unregister shortly after the app moves to the background.

## Requirements

- Android 15 (API 35) or higher
- Google Play Services (optional; required only for the `GMS Fused` comparison source)

## Permissions

LocationInfo collects telemetry strictly in the foreground while visible. It does not request background location, does not record history to disk, and does not transmit data off-device.

| Permission | Purpose |
| :--- | :--- |
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | Required by Android to access GNSS providers, satellites, NMEA, raw measurements, unredacted Wi-Fi SSID/BSSID, Wi-Fi scan results, and cell tower lists. |
| `READ_PHONE_STATE` | Required to enumerate active SIM slots and subscribe to `TelephonyCallback` network state updates. |
| `ACCESS_WIFI_STATE` / `CHANGE_WIFI_STATE` / `ACCESS_NETWORK_STATE` | Required to inspect current Wi-Fi capabilities, hardware features, and trigger manual Wi-Fi scans. |

If only partial permissions are granted, unaffected modules continue to work normally while restricted views show an inline permission prompt.

## Building from Source

Prerequisites: JDK 17+ (JDK 21 recommended) and Android SDK with Platform 36 (`compileSdk = 36`).

```bash
# Build debug APK
./gradlew assembleDebug

# Run local JVM unit tests
./gradlew testDebugUnitTest

# Run Android Lint checks
./gradlew lintDebug

# Install debug build on a connected Android 15+ device
./gradlew installDebug

# Build signed release APK (requires keystore.properties or RELEASE_* env vars)
./gradlew assembleRelease
```

### Release Signing

Copy `keystore.properties.example` to `keystore.properties` (gitignored) and provide your keystore path, alias, and passwords, or pass them via environment variables (`RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`).

### App Icon Generation

The adaptive launcher icon and mipmap `.webp` assets are generated directly from the bottom-bar vector drawables using [scripts/generate_app_icon.py](./scripts/generate_app_icon.py):

```bash
python scripts/generate_app_icon.py
```

## Changelog

See [CHANGELOG.md](./CHANGELOG.md) for version history and release notes.

## Tech Stack

- 100% Kotlin, single-module Gradle project
- Jetpack Compose with Material 3 (Edge-to-Edge, light and dark themes)
- AndroidX Navigation 3 with `@Serializable` type-safe routes
- Kotlin Coroutines (`callbackFlow` + `StateFlow`) with manual dependency injection (`AppContainer`)
- Modern Android 15+ APIs only (no legacy SDK compatibility branches)

## License

This project is licensed under the Mozilla Public License 2.0. See [LICENSE](./LICENSE) for details.
