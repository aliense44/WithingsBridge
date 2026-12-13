# Withings Bridge

**Local BLE synchronization for compatible Withings scales on Android.**

Created by Mateusz “aliense44”<br>
Independent open-source project for local synchronization of compatible Withings scales with Android and Health Connect.

![Withings Bridge logo](GRAFIKA/LOGO.png)

Withings Bridge reads stored measurements over Bluetooth Low Energy, keeps the history on the phone and can export user-approved records to Health Connect. It does not use a Withings cloud account for synchronization.

> This is an independent project. It is not an official Withings product and is not sponsored, endorsed or supported by Withings. “Withings” is used only to identify compatible hardware. The included app logo is the Withings Bridge logo, not a Withings logo.

## Status and verified hardware

| Model | Status |
| --- | --- |
| Withings Body Smart (WBS13) | Manual BLE/WPP authentication and measurement retrieval were reported working on physical Android hardware in version 1.0.4. Version 2.0.1 has not been revalidated on a physical scale during this release preparation. |
| Other Withings scales | Unknown / not verified; the app must not be assumed compatible |
| Bluetooth Classic models | Not implemented |

Compatibility depends on the scale firmware, Android Bluetooth stack, pairing state and availability of its local association secret. Open an issue with redacted diagnostics if a different setup is tested. Never attach a real KL, account credential, database or raw measurement capture.

## Features

- Local WBS13 BLE discovery, WPP authentication and retrieval of stored measurements.
- Room history with stable deduplication and explicit WPP profile-ID mapping.
- Local user-created profiles; ambiguous and guest measurements are never inferred from body weight.
- Manual synchronization and Android background BLE discovery with WorkManager handoff.
- Optional Health Connect export, with separate user consent and permission handling.
- KL encrypted with AES-GCM using a non-exportable Android Keystore key.
- Diagnostic stages that avoid KL, plaintext credentials, raw advertisement payloads and private account data.
- Dark interface with Home, Measurements, Analysis, Profiles and More sections.

## Requirements

- Android 10 (API 29) or newer; Android 10–11 require location permission for BLE scanning, and Android 12+ requires “Nearby devices”. Bluetooth must be enabled.
- Android Studio / JDK 17 and Android SDK platform 36 to build.
- A verified compatible scale and its KL for WPP authentication.
- Health Connect is optional. Local BLE retrieval and history work without granting Health Connect access.

The Open Source edition uses the separate application ID `pl.local.withingsbridge.opensource` so it can be installed alongside a previous Withings Bridge installation. It does not import data or KL from another installation; configure it as a new app.

## Install and configure

1. Install a debug APK built from this repository.
2. Grant “Nearby devices” when Android asks. Turn on Bluetooth and pair with the scale through the Android system dialog if prompted.
3. Enter the 32-character ASCII KL obtained for your own scale, save it and confirm the app reports that it was verified. The app does not fetch the KL automatically.
4. Run a manual sync once. Add a profile and map a single, unambiguous WPP profile ID if the scale provides one.
5. Enable automatic BLE discovery only if desired. Set Android battery policy according to the device vendor if background work is delayed.
6. Grant Health Connect permissions and per-profile export consent separately. You can use local history without either.

### Obtaining the KL

The supported public Withings OAuth flow provides access to cloud health data. It does not document retrieval of the local BLE association secret needed by WPP. Withings Bridge therefore does not ask for a Withings password or claim to retrieve KL automatically. Obtain KL through a method you trust, then paste it into the app. It is stored locally in encrypted form and is never displayed again after saving. See [manual KL guidance](docs/PRIVACY.md#association-key-kl).

## Build and test

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

Instrumented tests require a connected Android device or emulator:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Release builds from this repository are not signed for distribution; sign them with a private release key stored outside source control.

### Recorded verification status for 2.0.1

These are the latest recorded results for the working copy. They were not rerun as part of preparing this public copy.

| Check | Recorded result and scope |
| --- | --- |
| Unit tests | 83 passed; the instrumented tests are not included in this count. |
| Debug build | `assembleDebug` succeeded. |
| Release build | `assembleRelease` succeeded and produced an unsigned APK. |
| Instrumented tests | `compileDebugAndroidTestKotlin` succeeded; connected execution was not run. |
| Physical WBS13 manual BLE/WPP sync | Previously reported successful on Android with version 1.0.4; not revalidated on 2.0.1. |
| Background BLE synchronization | Previously reported working on version 1.0.4; not revalidated on 2.0.1. Android background delivery varies by vendor and power settings. |
| Health Connect export | Previously reported successful on version 1.0.4; not revalidated on 2.0.1. |

### Screenshots

Screenshots will be added after capture with synthetic, clearly labeled demo measurements. No real user measurements are included in this repository.

## Data and privacy

Measurements, profile mappings, export choices and diagnostics remain in app-local storage. Android backup is disabled so encrypted KL ciphertext cannot be restored without its device-bound Keystore key. The app has no analytics or telemetry. See [Privacy and security](docs/PRIVACY.md) and [SECURITY.md](SECURITY.md).

## Architecture and contribution

See [architecture](docs/ARCHITECTURE.md), [dependency and provenance review](docs/DEPENDENCIES.md) and [CONTRIBUTING.md](CONTRIBUTING.md). The code uses public protocol descriptions as technical references; no implementation from the PolyForm Noncommercial ESPHome component is included.

## License

The original Withings Bridge application code is licensed under the [MIT License](LICENSE). Third-party dependencies and referenced protocol projects have their own licenses. This license does not grant rights to Withings trademarks, firmware or account services.
