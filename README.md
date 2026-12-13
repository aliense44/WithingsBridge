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
| Withings Body Smart (WBS13) | Manual BLE/WPP authentication and measurement retrieval were reported working on physical Android hardware in version 1.0.4. Versions 2.0.1 and 2.1.0 have not been revalidated on a physical scale. |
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
- Dark interface with four destinations: Today, Body, Trends and Device. Measurements history, profiles and settings are secondary screens.
- Body screen shows whole-body fat, lean, water and bone values only. The WBS13 does not provide limb or torso segment data, so none is shown or implied.
- Typed synchronization state (scanning, connecting, authenticating, reading, saving, done, failed) shared by manual and background sync; only one session may use the radio at a time.
- English and Polish string resources for the redesigned screens (see Known limitations for what is not yet translated).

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
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug
```

Instrumented tests require a connected Android device or emulator:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Release builds from this repository are not signed for distribution; sign them with a private release key stored outside source control.

### Verification status for 2.1.0

Version 2.1.0 was written without access to a compiler, an emulator or a scale. **Nothing in 2.1.0 has been compiled, unit-tested, instrumented-tested or run on hardware.** Do not treat the project as building until you have run the commands above. See [docs/AUDIT_2_1_MAPPING.md](docs/AUDIT_2_1_MAPPING.md) for the list of changes and the checks still required.

| Check | Status |
| --- | --- |
| Unit tests | Not run for 2.1.0. New and updated test sources exist. |
| Debug and release builds | Not run for 2.1.0. |
| Instrumented tests | Not run. Room schemas must be generated by the first build before migration tests can use them. |
| Physical WBS13 manual sync | Reported working in 1.0.4 only. Not revalidated for 2.0.1 or 2.1.0. |
| Background BLE sync | Reported working in 1.0.4 only. Not revalidated. Vendor power policies vary. |
| Health Connect export | Reported working in 1.0.4 only. Not revalidated. |
| Other scale models | Unverified. No compatibility is claimed. |

### Screenshots

Screenshots will be added after capture with synthetic, clearly labeled demo measurements. No real user measurements are included in this repository.

## Known limitations

- Redesigned screens use string resources in English and Polish. Older screens (settings, history dialogs, profile mapping, parts of the setup wizard) still contain Polish-only text.
- Pairing instructions in the app come from the community project [withings-local](https://github.com/pierosavi/withings-local) and are marked as not verified on hardware by this app.
- Body-fat percentage and lean mass that the app computes from fat mass and weight (when the scale does not send them) are shown in the app, marked as derived, but are not exported to Health Connect. Only values the scale reported are exported.
- The profile table is still keyed by profile name. A surrogate-id migration was deferred because it could not be verified without a build.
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
