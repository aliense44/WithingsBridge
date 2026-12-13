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
| Withings Body Smart (WBS13) | The only supported model. Manual BLE/WPP authentication and measurement retrieval were reported working on physical Android hardware in version 1.0.4. Versions 2.0.1, 2.1.0 and 2.2.0 have not been revalidated on a physical scale. |
| Other Withings scales | No confirmed support; do not assume compatibility |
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
- Dark interface with five destinations: Today, Body, History, Trends and Scale. History has filters and a detail screen that separates values reported by the scale from calculated ones. Profiles and settings are secondary screens.
- Body screen shows whole-body fat, lean, water and bone values only. The WBS13 does not provide limb or torso segment data, so none is shown or implied.
- Typed synchronization state (scanning, connecting, authenticating, reading, saving, done, failed) shared by manual and background sync; only one session may use the radio at a time.
- Complete English and Polish interface. The language is chosen on the first screen, remembered, and can be changed in Settings or in the Android per-app language settings (Android 13+).
- Nine-step first-run wizard: language, welcome, KL key, scale preparation and pairing, profiles, Health Connect, automatic sync, background work and a summary.

## Requirements

- Android 10 (API 29) or newer; Android 10–11 require location permission for BLE scanning, and Android 12+ requires “Nearby devices”. Bluetooth must be enabled.
- Android Studio / JDK 17 and Android SDK platform 36 to build.
- A verified compatible scale and its KL for WPP authentication.
- Health Connect is optional. Local BLE retrieval and history work without granting Health Connect access.

The Open Source edition uses the separate application ID `pl.local.withingsbridge.opensource` so it can be installed alongside a previous Withings Bridge installation. It does not import data or KL from another installation; configure it as a new app.

## Install and configure

1. Install a debug APK built from this repository.
2. Grant “Nearby devices” when Android asks. Turn on Bluetooth and pair with the scale through the Android system dialog if prompted.
3. Enter the 32-character ASCII KL obtained for your own scale, save it and confirm the app reports that it was verified. The app does not fetch the KL automatically; see below for the optional Windows KL Fetcher.
4. Run a manual sync once. Add a profile and map a single, unambiguous WPP profile ID if the scale provides one.
5. Enable automatic BLE discovery only if desired. Set Android battery policy according to the device vendor if background work is delayed.
6. Grant Health Connect permissions and per-profile export consent separately. You can use local history without either.

### Obtaining the KL

The supported public Withings OAuth flow provides access to cloud health data. It does not document retrieval of the local BLE association secret needed by WPP. Withings Bridge therefore does not ask for a Withings password and never fetches KL itself. Paste a KL you already have into the app. It is stored locally in encrypted form and is never displayed again after saving. See [manual KL guidance](docs/PRIVACY.md#association-key-kl).

Optional: [Withings Bridge KL Fetcher](tools/kl-fetcher/README.md) is a small Windows/Python tool that reads the KL of your own WBS13 from your Withings account. It relies on unofficial, undocumented Withings services that may stop working at any time, cannot sign in to accounts that require an e-mail code or two-step verification, and keeps no password, session or KL on disk. The Android app has no Withings login.

### Preparing and pairing the scale

See [docs/WBS13_PAIRING.md](docs/WBS13_PAIRING.md) for the code audit and the two stages: (A) switch the scale to local Bluetooth in the Withings app (Wi-Fi configuration, hold the button about 3 seconds, Other options, I don't have a Wi-Fi), and (B) pair from Android; the app starts pairing when the scale requires it and Android shows the system dialog. The dialog and code behaviour are not verified on a real scale.

### Background work

Android battery optimization can delay or stop background detection. The wizard and Settings show the status and open the system battery settings; on Samsung One UI the path is Settings, Battery, Background usage limits, Never sleeping apps. The app does not request exemption through a special permission and cannot guarantee background delivery, which depends on Android and the phone manufacturer. See [docs/SETUP.md](docs/SETUP.md).

## Build and test

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug
```

Instrumented tests require a connected Android device or emulator:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Release builds from this repository are not signed for distribution; sign them with a private release key stored outside source control.

### Verification status for 2.2.0

In the environment where 2.2.0 was prepared (Linux, JDK 17, Android SDK 36, no phone, emulator or scale) these Gradle tasks completed successfully: `clean :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug` (163 unit tests, 0 failures, 0 lint errors). The KL Fetcher unit tests (Python, mocked responses) also pass.

| Check | Status |
| --- | --- |
| Unit tests (Android) | Passed in the build environment above. |
| Debug and release builds | Debug and unsigned release assembled in the build environment above. |
| Instrumented tests | Not run: no device or emulator was available. |
| Physical WBS13 manual sync | Reported working in 1.0.4 only. Not revalidated for 2.x. |
| WBS13 pairing dialog and code entry | Not verified on hardware (see docs/WBS13_PAIRING.md). |
| Background BLE sync | Reported working in 1.0.4 only. Not revalidated. Vendor power policies vary. |
| Health Connect export | Reported working in 1.0.4 only. Not revalidated. |
| KL Fetcher live login / Windows EXE | Not verified: logic is unit-tested with mocked responses only; the EXE was not built on Windows. |
| Other scale models | No confirmed support. |

### Screenshots

Screenshots will be added after capture with synthetic, clearly labeled demo measurements. No real user measurements are included in this repository.

## Known limitations

- Supported model is the Withings Body Smart WBS13 only. The scale measures the whole body; there is no segmental (arms, legs, trunk) data and none is shown.
- Pairing instructions come from the community project [withings-local](https://github.com/pierosavi/withings-local) and are marked as not verified on hardware by this app.
- KL fetching with the Windows tool is unofficial and may stop working; it does not support accounts that need an e-mail code or two-step verification.
- Body-fat percentage and lean mass that the app computes from fat mass and weight (when the scale does not send them) are shown in the app, marked as calculated, but are not exported to Health Connect. Only values the scale reported are exported.
- Status messages are stored in the language that was active when they were produced; after a language change the status line is reset.
- The profile table is still keyed by profile name. A surrogate-id migration was deferred because it could not be verified without a device.
- Background BLE delivery depends on the phone vendor and cannot be guaranteed.

## Troubleshooting

- Sync stays on scanning: check Bluetooth and the Nearby devices permission, step on the scale to wake it, keep the phone close.
- Authentication rejected: re-enter the KL; confirm it belongs to this scale.
- KL unreadable after a system restore or security change: the Keystore key may be gone; remove and re-enter the KL.
- Nothing exports: check the profile has export consent and Health Connect permissions are granted.
- Copy diagnostics from Device, Diagnostics and settings. Bluetooth addresses are shortened to the last byte; still review the text before sharing.

## Data and privacy

Measurements, profile mappings, export choices and diagnostics remain in app-local storage. Android backup is disabled so encrypted KL ciphertext cannot be restored without its device-bound Keystore key. The app has no analytics or telemetry. See [Privacy and security](docs/PRIVACY.md) and [SECURITY.md](SECURITY.md).

## Architecture and contribution

See [architecture](docs/ARCHITECTURE.md), [dependency and provenance review](docs/DEPENDENCIES.md) and [CONTRIBUTING.md](CONTRIBUTING.md). The code uses public protocol descriptions as technical references; no implementation from the PolyForm Noncommercial ESPHome component is included.

## License

The original Withings Bridge application code is licensed under the [MIT License](LICENSE). Third-party dependencies and referenced protocol projects have their own licenses. This license does not grant rights to Withings trademarks, firmware or account services.
