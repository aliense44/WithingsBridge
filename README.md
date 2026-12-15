# Withings Bridge

**Local BLE synchronization for compatible Withings scales on Android.**

Created by Mateusz “aliense44”<br>
Independent open-source project for local synchronization of compatible Withings scales with Android and Health Connect.

![Withings Bridge logo](GRAFIKA/LOGO.png)

Withings Bridge reads stored measurements over Bluetooth Low Energy, keeps the history on the phone and can export user-approved records to Health Connect. It does not use a Withings cloud account for synchronization.

**Current version:** 2.2.3 (versionCode 13).

**New to Withings Bridge?** Follow the [complete first-installation guide](docs/INSTALLATION_EN.md).

> This is an independent project. It is not an official Withings product and is not sponsored, endorsed or supported by Withings. “Withings” is used only to identify compatible hardware. The included app logo is the Withings Bridge logo, not a Withings logo.

## Language / Język

- **English:** This is the primary README. The complete Polish documentation is available in [README.pl.md](README.pl.md).
- **Polski:** To jest główny plik README w języku angielskim. Pełna polska dokumentacja znajduje się w pliku [README.pl.md](README.pl.md).

## What it is and what problem it solves

Some Withings scales can be read over Bluetooth Low Energy (BLE) without the Withings cloud, but the official app only talks to the Withings cloud. Withings Bridge is an Android app that talks to a compatible scale directly, stores every stored measurement in a local database on the phone, shows it with history and trends, and can optionally copy approved records to Health Connect. It keeps working for local use without any Withings account, internet connection or telemetry.

The target hardware is the Withings Body Smart (WBS13) and a Samsung Galaxy S23 Ultra class Android phone, but the app is written for any Android 10+ device with BLE.

## Status and verified hardware

| Model | Status |
| --- | --- |
| Withings Body Smart (WBS13) | The only supported model. Manual BLE/WPP authentication and measurement retrieval were reported working on physical Android hardware in version 1.0.4. Versions 2.0.1, 2.1.0 and 2.2.0 have not been revalidated on a physical scale. |
| Other Withings scales | No confirmed support; do not assume compatibility |
| Bluetooth Classic models | Not implemented |

Compatibility depends on the scale firmware, Android Bluetooth stack, pairing state and availability of its local association secret (KL). Open an issue with redacted diagnostics if a different setup is tested. Never attach a real KL, account credential, database or raw measurement capture.

The WBS13 measures the whole body only. It provides no segmental data for arms, legs or trunk, and the app neither shows nor implies any.

## Version 2.2.3

Version 2.2.3 (versionCode 13) adds local deletion of a single reading and a direct Body shortcut from Today. Package id and signing configuration are unchanged. Settings and the diagnostics view need no functional change for this release.

- History detail has a trash button. The confirmation shows the reading date, time and value and warns when a combined weigh-in consists of several WPP source records.
- Deletion removes only the selected reading from local history, returns to History and has no undo. It does not remove previously exported Health Connect data or change the export logic. The existing clear-history action in Settings remains separate; no whole-history clear was added to History.
- Deleted deterministic ids are stored as tombstones in a new `deleted_measurements` table (Room schema 7). A later scale sync cannot recreate an explicitly deleted reading.
- The database migration 6 to 7 creates only the tombstone table. Existing measurements, profiles, WPP mappings and height history remain unchanged; no destructive migration is used.
- Tapping the body-weight card on Today opens Body for the current profile and shows the body silhouette without an extra tap. It does not start BLE synchronization; Back returns to Today.
- Polish and English resources, tests, both READMEs and the changelog were updated. BLE synchronization and Health Connect export logic were not changed.

## App features

### Five tabs

| Tab | Purpose |
| --- | --- |
| Today | Latest body weight with the change since the previous measurement, last successful sync and a recent trend. Tapping the body-weight card opens Body for the same profile and does not start a sync. |
| Body | Whole-body weight, fat, lean mass, water and bone values for the selected profile, with a body outline that carries no segment data. |
| History | Every stored measurement, newest first, with filters and a detail screen where a single reading can be deleted after confirmation. |
| Trends | Values over time for the selected profile and metric. |
| Scale | Model and status, "Sync now" with sync progress, automatic sync, Health Connect and profile shortcuts, pairing help and diagnostics. |

Profiles and Settings (export, language, data and diagnostics) are secondary screens opened from these tabs.

### Profiles, WPP IDs and assignment

- The scale reports a numeric WPP user ID with each record. You create local profiles and map a single, unambiguous WPP ID to a profile by hand; the app never guesses a person from body weight.
- Records without a usable ID, with an ambiguous ID or from guests stay unassigned until you assign them manually in the detail screen.
- A mapping can be applied to existing unassigned records. Moving an ID to another profile asks for confirmation.
- Profiles can be renamed, given a height (with a dated history so past BMI stays correct), given Health Connect consent and archived.

### Local database, history and details

Measurements are stored in a local Room database with stable deduplication. History offers filters and opens a detail screen that separates values reported by the scale from values the app calculated, shows the profile assignment (and how it was made), the Health Connect export status and the WPP source. History can be exported as CSV from Settings.

The detail screen has a trash button for deleting that reading. The confirmation shows its date, time and value. For a combined weigh-in made of several WPP source records, the dialog warns that all records of that weigh-in will be deleted and the rest of the history stays unchanged. Deletion has no undo and affects local history only; Health Connect records exported earlier are not changed. The deterministic ids of deleted readings are stored as tombstones, so a later scale sync cannot recreate them, including after an app restart. The separate clear-history action in Settings is unchanged and does not delete Health Connect data.

### Health Connect

- Health Connect is optional. History and trends work without it.
- Android permissions: the app asks for write access to weight, body fat, lean body mass, bone mass, body water mass, heart rate, basal metabolic rate and height. A separate, optional diagnostic read permission lets the app read back the last write per type.
- Consent is layered: Health Connect permissions at the Android level, export consent per profile, and approval of each record assignment. Without all of them nothing is written.
- Manual export: Settings has buttons to export pending measurements, retry failed ones and check the last write per type.
- Automatic export is off by default and requires profile consent, a record assignment consent, an unambiguous WPP mapping and Health Connect permissions. A policy decides how repeated weigh-ins are handled: every weigh-in, or only the latest within a chosen time window (older ones stay local, marked as skipped automatically, and can be exported manually).
- A value reported directly by the scale always wins. If the scale omits body-fat percentage or lean mass, the app can export its own arithmetic derivation (fat mass / weight, weight − fat mass); such values are labelled as calculated, rounded to one decimal for body fat, and use a distinct Health Connect client record id. At most one record of each parameter is written per weigh-in.
- Measurements exported by an older version may lack derived body fat or height. Settings has a separate “Backfill historical export” action: it requeues only measurements with an older mapping, requires current profile consent, and relies on stable ids to update existing records instead of duplicating them.
- Health Connect has no record type for muscle mass, visceral fat, metabolic age, vascular age or BMI, so those stay local. Samsung Health imports only some Health Connect types: weight, body fat, basal metabolic rate, height and heart rate; lean mass, bone mass and body water mass may exist in Health Connect without appearing in Samsung Health. See [docs/HEALTH_CONNECT_EXPORT.md](docs/HEALTH_CONNECT_EXPORT.md) and [docs/WPP_MEASUREMENT_MAP.md](docs/WPP_MEASUREMENT_MAP.md).

### Synchronization

- Manual sync: scan, connect, authenticate with WPP, read stored measurements and save them. A typed state (scanning, connecting, authenticating, reading, saving, done, failed) is shown, and only one session at a time may use the Bluetooth radio.
- Automatic sync: optional BLE discovery in the background, handed off to WorkManager and a foreground service when the scale is seen. Background delivery depends on Android and the phone manufacturer and is not guaranteed.

### First-run wizard (nine steps)

1. Language (Polski or English; remembered, changeable in Settings or in the Android per-app language settings on Android 13+).
2. Welcome and supported model.
3. KL key: paste a key, get it on a computer with the KL Fetcher, or read what KL is.
4. Scale: preparation, pairing instructions and a live connection test.
5. Profiles.
6. Health Connect.
7. Automatic synchronization.
8. Background work and battery optimization.
9. Summary.

Steps 3 to 8 are optional. On an optional step that you have not configured, the main button reads "Skip this step". Once you have configured it (a verified KL, a tested scale connection, a profile or WPP mapping, a granted Health Connect write permission, automatic sync on, or battery restriction lifted) the same button reads "Next". "Skip to summary" jumps to the summary from any middle step. The summary reports the setup as verified only when the KL is verified and the scale connection was tested; otherwise it lists what is missing and still lets you in. A step's state is re-read when you return from a system screen.

### Background work and battery optimization

Android battery optimization can delay or stop background detection. The wizard and Settings show the current state, open the system battery settings and offer a re-check. On Samsung One UI the path is Settings, Battery, Background usage limits, Never sleeping apps (menu names differ between One UI versions). The app does not request the exemption permission and cannot guarantee delivery. See the Android [Doze and App Standby documentation](https://developer.android.com/training/monitoring-device-state/doze-standby) and [docs/SETUP.md](docs/SETUP.md).

### Languages

The complete interface exists in English (default resources) and Polish. The language is chosen on the first screen and can be changed in Settings. Status messages already stored are kept in the language that was active when they were produced; the status line resets after a language change.

## KL: what it is and how it is protected

KL is a 32-character ASCII secret that your scale shares with your Withings account. The WBS13 uses it in the WPP challenge/response, so without it the app cannot authenticate to the scale.

- Getting it: Withings does not document a way to read it. Paste a KL you already have, or use the optional [KL Fetcher](#windows-kl-fetcher). The Android app never asks for a Withings password.
- Storage: validated (exactly 32 ASCII characters), encrypted with AES-GCM using a non-exportable Android Keystore key, kept in app-private storage, never shown again after saving, and kept out of saved instance state, logs, diagnostics, backups and the clipboard. Android backup is disabled.
- If the Keystore key becomes unavailable (restore, security change), remove and re-enter the KL.

See [Privacy and security](docs/PRIVACY.md#association-key-kl).

## Windows KL Fetcher

[tools/kl-fetcher](tools/kl-fetcher/README.md) is an optional, separate desktop tool (Python 3.10+ with tkinter, standard library only) that reads the KL of your own WBS13 from your Withings account so you can type or paste it into the app.

- Use: enter your Withings e-mail and password, sign in, pick your scale from the list (masked MAC addresses, explicit choice even for one scale), press "Show KL key", then "Copy KL to clipboard" and paste it into the app.
- Run from source: `cd tools\kl-fetcher` then `python main.py`.
- Build the EXE on Windows: `build_exe.bat` (creates a virtual environment, installs PyInstaller, runs the tests and builds `dist\Withings Bridge KL Fetcher.exe`). The EXE is unsigned and Windows SmartScreen may warn. Verification status: the EXE has not been built or run on Windows by the author of these changes.
- Security: HTTPS to `scalews.withings.net` only with verified TLS, redirects limited to the same host, no password, session or KL written to disk or logs, generic error messages, logout when the window closes (also when closed during sign-in), clipboard cleared after 60 seconds if the tool is still open and the clipboard still holds the key. Python cannot guarantee that secrets are physically overwritten in memory; the tool does not claim that.
- Limits: it relies on unofficial, undocumented Withings services that may stop working at any time, and cannot sign in to accounts that need an e-mail code or two-step verification. The live login has not been verified against a real account.

## Requirements

- Android 10 (API 29) or newer; Android 10–11 require location permission for BLE scanning, Android 12+ requires "Nearby devices". Bluetooth must be on.
- To build: JDK 17, Android SDK platform 36 and the bundled Gradle wrapper (Gradle 9.3.1).
- A compatible scale and its KL.
- Health Connect is optional.
- For the KL Fetcher: Python 3.10+ (and `python3-tk` on Linux).

The Open Source edition uses the application ID `pl.local.withingsbridge.opensource`, so it can be installed beside a previous Withings Bridge installation. It does not import data or KL from another installation.

## Install and configure, step by step

1. Build or obtain a debug APK (see below) and install it. Allow installation from the source you used.
2. Open the app and choose the language.
3. In the KL step enter your 32-character KL and confirm that the app reports it as verified.
4. Prepare the scale: see [docs/WBS13_PAIRING.md](docs/WBS13_PAIRING.md) for (A) switching the scale to local Bluetooth in the Withings app and (B) pairing from Android. Grant "Nearby devices" when asked and confirm the Android pairing dialog if it appears.
5. Run "Detect and test the connection".
6. Add profiles and map a WPP ID to each one if the scale provides IDs.
7. Optionally grant Health Connect permissions and per-profile export consent.
8. Optionally enable automatic synchronization and lift battery restrictions.
9. Check the summary. You can repeat or change every step later in Settings.

## Build and test

Windows:

```powershell
.\gradlew.bat clean :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug
python -m unittest discover -s tools/kl-fetcher/tests -v
```

Instrumented tests need a connected device or emulator:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Release builds are unsigned; sign them with a private key stored outside source control. `local.properties` is machine-specific and is not committed.

### Verification status

| Check | Status |
| --- | --- |
| Android unit tests | Run in the Linux build environment (JDK 17, Android SDK 36); results are listed in the pull request. This is not a test on a phone. |
| Debug and release builds | Assembled in that environment; the release APK is unsigned. |
| Lint | 0 errors; warnings remain (see the pull request). |
| KL Fetcher Python tests | Pass with mocked Withings responses; no live account was used. |
| Instrumented tests | Not run: no device or emulator was available. |
| Physical WBS13 manual sync | Reported working in 1.0.4 only. Not revalidated for 2.x. |
| WBS13 pairing dialog and code entry | Not verified on hardware (see docs/WBS13_PAIRING.md). |
| Background BLE sync | Reported working in 1.0.4 only. Not revalidated. Vendor power policies vary. |
| Health Connect export | Reported working in 1.0.4 only. Not revalidated. |
| KL Fetcher live login and Windows EXE | Not verified; the EXE has not been built or run on Windows. |
| Other scale models | No confirmed support. |

Screenshots will be added after capture with synthetic, clearly labeled demo measurements. No real user measurements are included in this repository.

## Known limitations

- Supported model is the Withings Body Smart WBS13 only; whole-body measurement, no segmental data.
- Pairing instructions come from the community project [withings-local](https://github.com/pierosavi/withings-local) and are not verified on hardware by this app.
- KL retrieval with the Windows tool is unofficial and may stop working; accounts with an e-mail code or two-step verification are not supported.
- Derived body-fat percentage and lean mass are exported only when the scale did not report them; Samsung Health does not display lean body mass even though Health Connect receives it.
- Deleting a reading is permanent in the app and cannot be undone. Its tombstone stops a later scale sync from restoring it; Health Connect records exported earlier are not removed by local deletion.
- Stored status messages keep the language active when they were produced.
- The profile table is still keyed by profile name; a surrogate-id migration was deferred because it could not be verified without a device.
- Background BLE delivery depends on the phone vendor and cannot be guaranteed.

## Troubleshooting

- Sync stays on scanning: check Bluetooth and the Nearby devices permission, step on the scale to wake it, keep the phone close.
- Pairing fails or no dialog appears: follow the two stages in [docs/WBS13_PAIRING.md](docs/WBS13_PAIRING.md); remove an old bond for the scale in Android Bluetooth settings and try again.
- Authentication rejected: re-enter the KL and confirm it belongs to this scale.
- KL unreadable after a restore or security change: remove and re-enter it.
- Nothing exports: check profile export consent, record assignment and the Health Connect write permissions.
- Background sync is delayed: lift battery restrictions as described above.
- Copy diagnostics from Scale, then Diagnostics and settings. Bluetooth addresses are shortened, but review the text before sharing.

## Privacy and data

Measurements, profile mappings, export choices and diagnostics stay in app-local storage. The app has no analytics, telemetry or Withings login, and Android backup is disabled. The optional KL Fetcher talks only to Withings. See [Privacy and security](docs/PRIVACY.md) and [SECURITY.md](SECURITY.md).

## Documentation and license

[Setup guide](docs/SETUP.md), [WBS13 pairing audit](docs/WBS13_PAIRING.md), [architecture](docs/ARCHITECTURE.md), [dependencies](docs/DEPENDENCIES.md), [CONTRIBUTING.md](CONTRIBUTING.md) and [CHANGELOG.md](CHANGELOG.md). The code uses public protocol descriptions as technical references; no implementation from the PolyForm Noncommercial ESPHome component is included.

The original Withings Bridge application code is licensed under the [MIT License](LICENSE). Third-party dependencies and referenced protocol projects have their own licenses. This license does not grant rights to Withings trademarks, firmware or account services.
