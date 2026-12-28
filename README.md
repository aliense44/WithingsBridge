# Withings Bridge

**Local BLE synchronization for compatible Withings scales on Android.**

Created by Mateusz “aliense44”<br>
Independent open-source project for local synchronization of compatible Withings scales with Android and Health Connect.

![Withings Bridge logo](GRAFIKA/LOGO.png)

Withings Bridge reads stored measurements over Bluetooth Low Energy, keeps the history on the phone and can export user-approved records to Health Connect. It does not use a Withings cloud account for synchronization.

**Current version:** 2.4.0 (versionCode 20).

<p align="center">
  <a href="https://aliense44.github.io/WithingsBridge/">Project website</a> ·
  <a href="https://github.com/aliense44/WithingsBridge/releases/latest">Download latest APK</a> ·
  <a href="README.pl.md">Polski</a>
</p>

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

## Version 2.4.0

- Profile-scoped body-composition reference indicators use explicitly stored demographic data and historical height where required; unsupported or unsubstantiated ranges remain unavailable.
- Password-protected portable backups include profile configuration, local measurement history and deletion markers, with optional KL inclusion only after explicit user selection.
- WPP diagnostic capture is optional and disabled by default; measurement import/export remains available in CSV and JSON formats.

## Version 2.3.3

Version 2.3.3 (versionCode 17) adds portable measurement import/export, configuration backup and restore, explicit KL display/copy controls, and a two-step action for clearing local measurement history. The existing scale synchronization and Health Connect data are kept separate from portable files.

- Measurement history can be exported from Settings as CSV or versioned JSON, for one selected profile or all profiles. The portable export contains measurement values and the information needed to identify the profile, but excludes protocol details and synchronization metadata.
- CSV and JSON measurement files can be imported from the device. Imported measurements are stored as local-only records; the import does not recreate WPP protocol records, grant export consent or automatically write imported values to Health Connect. Existing records are checked for duplicates.
- Settings can export a separate configuration backup. It includes local profiles and their settings, WPP-to-profile mappings, dated height history, Health Connect activity source mappings, and selected app preferences such as automatic-export policy and language.
- Configuration backups use a versioned JSON format. Import offers two modes: **Merge** preserves existing entries and adds or updates entries from the backup; **Restore** replaces the backed-up configuration with the contents of the file. Neither mode imports measurement history, the KL secret or Health Connect records. Android permissions and device-specific BLE registration are not transferred.
- The KL section in Settings now lets the user explicitly reveal the saved key and copy it to the clipboard. The key remains encrypted at rest with Android Keystore and is excluded from configuration backups, diagnostics and logs. Treat the clipboard and any revealed key as sensitive.
- Clearing local measurement history now requires a second confirmation. It removes local measurements only; profiles, WPP mappings, the KL key and records already stored in Health Connect are retained.
- These additions do not change the WBS13 measurement protocol or the existing Health Connect export rules.

## Version 2.3.2

Version 2.3.2 (versionCode 16) redesigns the Body tab with the supplied holographic silhouettes, simplifies the Today step presentation and replaces manual date-of-birth entry with the Android date picker. Package id and signing configuration are unchanged. The Room schema remains 8; no migration or stored-data change was made.

- Body uses the supplied male and female transparent illustrations in a dark navy, cyan and teal composition. The silhouette is chosen only from the selected profile's explicitly stored biological sex: explicit Male shows the male asset, explicit Female shows the female asset, and missing, unknown, unspecified or Unassigned selection shows no silhouette without reserving an empty figure area. The app never infers sex from a profile name, measurements, language or account appearance, and changing the selected profile updates the illustration immediately.
- The Body screen shows only whole-body values that already exist for the selected profile and selected weigh-in. It does not add regional arm, trunk or leg percentages, invent segmental measurements or fabricate metabolic age or other unavailable values. The silhouettes are visual illustrations, not sensors, and the existing WBS13 whole-body limitation remains explicit.
- Today's step card continues to use Health Connect step context and keeps every mapped or unassigned source separate; values are never added together when sources may overlap. This release removes application and device names from the Today card only. Missing data, errors and confirmed zero steps remain distinguishable, profile filtering is unchanged, and source details remain available in Settings.
- Historical activity charts in Trends retain the existing 7/30/90-day ranges and 7-day moving average. The existing `AggregateRequest`, `StepsRecord.COUNT_TOTAL`, `DataOrigin`, source-to-profile mappings, STEPS permissions, local-day handling and historical reads are unchanged. Steps use Health Connect-provided data without a custom correction or invented step-count algorithm.
- The profile date-of-birth field is now a read-only calendar field that opens the standard Android `DatePickerDialog`; it no longer behaves like free text. The current value is preselected when editing, future dates are disabled, cancel leaves the previous value, and the optional value can be cleared. The date is displayed as `dd.MM.yyyy` in both English and Polish. The picker's returned year/month/day are converted directly into a local date, so no UTC/local conversion shifts the selected calendar day.
- Internal dates remain ISO strings/Room values and existing API formats are unchanged. The date picker changes presentation and input only; no Room migration or stored-date rewrite was added.
- Existing Trends reference visualizations and information dialogs remain unchanged: BMI, BMI-derived weight and Gallagher BMI-equivalent bands keep their documented colours, explanations, provenance and limitations. The existing research-derived warnings and the statement that these ranges are not validated for WBS13 BIA remain in place.
- General visual styling continues to use the existing shared design tokens and reusable Compose components. The Body tab establishes the new composition; other tabs reuse common surfaces, borders, typography and navigation styling without being completely redesigned. The pinned header, bottom navigation, insets, scrolling and accessible touch targets are preserved.

## Version 2.3.1

Version 2.3.1 (versionCode 15) adds local demographic completion, historical age-aware references, a provisional Gallagher research comparison, a separate Mifflin predicted-REE context, dual indicators in the Trends selected-weigh-in panel, metric-specific vector icons and optional read-only Health Connect activity context with explicit source-to-profile mappings. Package id and signing configuration are unchanged.

- Profiles can store a date of birth and exactly two biological-sex values (Male/Female). They stay on the phone, are not included in Health Connect export, logs, diagnostics or automatic backups, and are never inferred from a name, measurement, WPP ID, language or country. Existing profiles keep all data and remain usable when values are missing.
- Date of birth and biological sex are required only for demographic reference calculations; they do not block the app, BLE reads, local storage or history. Existing profiles show a "Complete profile for personalised references" prompt. New profiles can still sync and store measurements, but reference indicators that need missing data stay withheld with an explicit status. Height-dependent references reuse the dated height history. No data is invented.
- Completed age is calculated on the local calendar date of each historical weigh-in, including a defined leap-day rule. Historical BMI, BMI-derived weight, Gallagher body fat/fat mass and predicted REE use that historical age; today's age and current height never reclassify older measurements when dated history exists.
- The Room schema remains 8 with the existing additive 7→8 migration. The optional activity source mappings are stored in app-private preferences, so no 8→9 migration was added. No destructive migration is used.
- The selected-weigh-in panel keeps separate personal-history and reference indicators. Personal history uses only strictly earlier weigh-ins, requires at least three values and is neutral. Adult BMI remains a sex-independent CDC screening category; the BMI-derived weight interval uses historical height. The Withings visceral-fat index remains manufacturer-specific (0–5 normal, 5.1–20 high).
- Body fat and fat mass use the Gallagher 2000 BMI-equivalent thresholds from the embedded offline dataset for the white subgroup, by historical age band 20–39/40–59/60–79 and sex. Markers show the 18.5, 25 and 30 BMI equivalents. The UI labels this as provisional research-derived context, not a clinical norm and not validated for WBS13 BIA. It is not used below 20 or above 79, no ethnicity is inferred, and no diagnosis word is derived from it. Fat-mass markers express the same thresholds using the weight from the same weigh-in; they are not an independent range.
- BMR can show a separate Mifflin-St Jeor predicted resting energy expenditure when sex, historical age, height and same-weigh-in weight are available. It is labelled predicted REE, not measured BMR, and has no normal/abnormal category. FMI/FFMI, muscle-mass norms, water/bone ranges, resting-heart-rate cutoffs, metabolic-age thresholds, vascular-age references and Body+/BodyProfile categories are deliberately not applied because WBS13 field semantics or validation are not established.
- Health Connect activity context is optional and read-only. It uses separate `READ_STEPS` and `READ_EXERCISE` permissions, `aggregate()` for de-duplicated step totals, and 7/30/90-day summaries of steps, active days, exercise sessions and workout duration. Missing steps permission does not block exercise discovery or summaries, and missing exercise permission does not block steps. A 90-day read offers `READ_HEALTH_DATA_HISTORY` only after selection of that window and only when the current Health Connect feature API reports history support; setup and normal 7/30-day reads never request it. This packaged client has no `ActivityIntensityRecord`, so moderate/vigorous minutes are not claimed. Activity never changes BMI, Gallagher, FMI/FFMI or VFI thresholds and is described as observational, not causal.
- Health Connect is one shared device store. Settings lists discovered activity sources and lets the user assign each exact source and record type (steps or exercise sessions) to one active local profile or Unassigned. New sources start unassigned. A profile has at most one steps source; exercise mappings can be configured independently. Device metadata is shown when Health Connect reports it, but mapping stays at a filterable app-origin level unless an optional platform device-source API reports metadata for an exact package observed in readable records. On Android 14 with SDK extension 22 or newer, or on API level 37 or newer, that exact synthetic package can be a separate device-provider source; the current phone is not assigned automatically and historical `android` records remain a separate legacy source. Unsupported runtimes, missing methods, permission errors or partial responses keep the data-origin fallback, with no hardcoded SPN. The app never infers ownership from weight, names, WPP IDs, step count or proximity, and changing mappings never rewrites scale measurements, WPP mappings, BLE synchronization or export records. The old whole-device preference is never applied globally and remains a pending note until the user chooses a specific source.
- Existing chart gestures, History, KL, BLE/WPP, profile/WPP mappings and Health Connect export behaviour are preserved. See [reference ranges](docs/REFERENCE_RANGES.md) and [privacy](docs/PRIVACY.md).

## Version 2.3.0

Version 2.3.0 (versionCode 14) adds clearer measurement presentation, profile display preferences, interactive trends and a limited, sourced reference-range view. Package id and signing configuration are unchanged. The Room schema remains version 7; no migration is required, and no existing measurement, profile, WPP mapping or setting is removed.

- Physical measurements use one shared presentation formatter with two decimal places: weight, fat mass, lean mass, muscle mass, water mass, bone mass, body-fat percentage and BMI. Counts and ages remain integral. Stored and exported values are not rounded before calculations or export.
- Profiles gain a saved default profile (a named profile or the last used profile) and an independent pin for the first profile in the chooser. These preferences do not change WPP mappings, history, export consent or BLE behaviour. Missing or archived profiles fall back safely.
- Trends now support pinch zoom, one-finger pan after zoom, tap selection, reset, visible-axis scaling and a selected-weigh-in card with all values from that weigh-in. No points are interpolated.
- A BMI reference-range card uses the CDC adult categories and shows the marker, category and legend. Other parameters show no invented range. BIA values carry a hydration/limitation note.
- No sex or birth-date fields were added: the implemented BMI range does not need them, and adding sensitive profile data without a sourced, working range would have no benefit.
- Google Health API two-account export was audited but is not implemented in this release. It must not be confused with the local Health Connect store or Google Fit. See [docs/GOOGLE_HEALTH_AUDIT.md](docs/GOOGLE_HEALTH_AUDIT.md).
- Polish and English resources, both READMEs and the changelog were updated. BLE/WPP behaviour and the existing Health Connect export policy were not changed.


## App features

### Five tabs

| Tab | Purpose |
| --- | --- |
| Today | Latest body weight with the change since the previous measurement, last successful sync and a recent trend. Tapping the body-weight card opens Body for the same profile and does not start a sync. |
| Body | Whole-body composition values for the selected profile, with a supplied holographic silhouette only when that profile stores explicit male or female biological sex; the illustration carries no segment data. |
| History | Every stored measurement, newest first, with filters and a detail screen where a single reading can be deleted after confirmation. |
| Trends | Interactive values over time for the selected profile and metric, with zoom, pan, point selection and full weigh-in details. |
| Scale | Model and status, "Sync now" with sync progress, automatic sync, Health Connect and profile shortcuts, pairing help and diagnostics. |

Profiles and Settings (export, language, data and diagnostics) are secondary screens opened from these tabs.

### Profiles, WPP IDs and assignment

- The scale reports a numeric WPP user ID with each record. You create local profiles and map a single, unambiguous WPP ID to a profile by hand; the app never guesses a person from body weight.
- Records without a usable ID, with an ambiguous ID or from guests stay unassigned until you assign them manually in the detail screen.
- A mapping can be applied to existing unassigned records. Moving an ID to another profile asks for confirmation.
- Profiles can be renamed, given a height (with a dated history so past BMI stays correct), given optional date of birth and biological sex for local demographic references, given Health Connect consent and archived. Missing demographics never block local measurements.
- Profile settings can save a default profile or the last used profile for startup and independently pin one profile first in the chooser. These preferences are presentation-only and do not change mappings, history, export consent or synchronization.

### Local database, history and details

Measurements are stored in a local Room database with stable deduplication. History offers filters and opens a detail screen that separates values reported by the scale from values the app calculated, shows the profile assignment (and how it was made), the Health Connect export status and the WPP source. Measurement history can be exported from Settings as privacy-filtered CSV or versioned JSON, for one selected profile or all profiles.

All physical values are presented with two decimal places; stored values are not rounded. Measurement details also show a reference-range card: adult BMI uses the sex-independent CDC categories, body fat/fat mass can show provisional Gallagher research markers, BMR can show a separate predicted REE, and visceral fat uses the Withings manufacturer scale. Parameters without a sourced, defensible model explicitly show that no reference range is available. See [docs/REFERENCE_RANGES.md](docs/REFERENCE_RANGES.md).

The detail screen has a trash button for deleting that reading. The confirmation shows its date, time and value. For a combined weigh-in made of several WPP source records, the dialog warns that all records of that weigh-in will be deleted and the rest of the history stays unchanged. Deletion has no undo and affects local history only; Health Connect records exported earlier are not changed. The deterministic ids of deleted readings are stored as tombstones, so a later scale sync cannot recreate them, including after an app restart. The separate clear-history action in Settings is unchanged and does not delete Health Connect data.

### Health Connect

- Health Connect is optional. History and trends work without it.
- Android permissions: the app asks for write access to weight, body fat, lean body mass, bone mass, body water mass, heart rate, basal metabolic rate and height. A separate, optional diagnostic read permission lets the app read back the last write per type.
- Optional activity context uses separate read permissions for steps, exercise and (for a 90-day window) Health Connect history. It is read-only, does not use scale export permissions and never feeds a body-composition threshold. This client has no `ActivityIntensityRecord`, so moderate/vigorous minutes are unavailable. Explicit source-and-record-type mappings apply to this view only; unassigned, stale or unresolved sources are shown separately and never folded into a profile.
- Consent is layered: Health Connect permissions at the Android level, export consent per profile, and approval of each record assignment. Without all of them nothing is written.
- Manual export: Settings has buttons to export pending measurements, retry failed ones and check the last write per type.
- Automatic export is off by default and requires profile consent, a record assignment consent, an unambiguous WPP mapping and Health Connect permissions. A policy decides how repeated weigh-ins are handled: every weigh-in, or only the latest within a chosen time window (older ones stay local, marked as skipped automatically, and can be exported manually).
- A value reported directly by the scale always wins. If the scale omits body-fat percentage or lean mass, the app can export its own arithmetic derivation (fat mass / weight, weight − fat mass); such values are labelled as calculated, rounded to one decimal for body fat, and use a distinct Health Connect client record id. At most one record of each parameter is written per weigh-in.
- Measurements exported by an older version may lack derived body fat or height. Settings has a separate “Backfill historical export” action: it requeues only measurements with an older mapping, requires current profile consent, and relies on stable ids to update existing records instead of duplicating them.
- Health Connect has no record type for muscle mass, visceral fat, metabolic age, vascular age or BMI, so those stay local. Samsung Health imports only some Health Connect types: weight, body fat, basal metabolic rate, height and heart rate; lean mass, bone mass and body water mass may exist in Health Connect without appearing in Samsung Health. See [docs/HEALTH_CONNECT_EXPORT.md](docs/HEALTH_CONNECT_EXPORT.md) and [docs/WPP_MEASUREMENT_MAP.md](docs/WPP_MEASUREMENT_MAP.md).

### Google Health API and two accounts

Google Health API is a separate Google OAuth/account service and is not the same as Health Connect or Google Fit. Version 2.3.0 does not implement two-account Google export: no Google OAuth client, token vault, account-to-profile mapping or routing is present, and no two-account export was tested. The app does not show a fake account selector. Health Connect remains the local, device-level destination with its existing per-profile consent and export policy. See the [Google Health audit](docs/GOOGLE_HEALTH_AUDIT.md) for the result, limitations, official requirements and the manual profile-specific CSV alternative.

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
- Storage: validated (exactly 32 ASCII characters), encrypted with AES-GCM using a non-exportable Android Keystore key and kept in app-private storage. It is excluded from saved instance state, logs, diagnostics and backups. Settings now provides an explicit reveal and copy action; the key is copied only at the user's request. Treat the displayed value and clipboard as sensitive. Android backup is disabled.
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
- Automatic two-account Google Health export is not implemented; Health Connect is one shared local store, not a separate account store. Only the sourced models listed in [reference ranges](docs/REFERENCE_RANGES.md) are shown; other parameters intentionally show no range.
- Interactive trend gestures still require manual testing on the target phone; pinch, pan and tap cannot be validated as a hardware experience by unit tests alone.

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

[Setup guide](docs/SETUP.md), [WBS13 pairing audit](docs/WBS13_PAIRING.md), [reference ranges](docs/REFERENCE_RANGES.md), [Google Health audit](docs/GOOGLE_HEALTH_AUDIT.md), [architecture](docs/ARCHITECTURE.md), [dependencies](docs/DEPENDENCIES.md), [CONTRIBUTING.md](CONTRIBUTING.md) and [CHANGELOG.md](CHANGELOG.md). The code uses public protocol descriptions as technical references; no implementation from the PolyForm Noncommercial ESPHome component is included.

The original Withings Bridge application code is licensed under the [MIT License](LICENSE). Third-party dependencies and referenced protocol projects have their own licenses. This license does not grant rights to Withings trademarks, firmware or account services.
