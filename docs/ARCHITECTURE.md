# Architecture

## Current module layout

The project intentionally remains a single Android application module while its active sync path is being stabilized. Main boundaries are:

| Package | Responsibility |
| --- | --- |
| `ui` | Compose navigation, setup flow, presentation state and permission prompts |
| `ble` | BLE discovery/GATT state machine, WPP framing/authentication, advertisement diagnostics and background handoff |
| `devices` | Verified scale descriptors, adapter registry and device identification |
| `data` | Room entities/DAOs, measurement mapping, profile mapping, deduplication and history presentation grouping |
| `security` | KL format validation, AES-GCM, encrypted preference storage and Android Keystore access |
| `health` | Health Connect reads/writes, export eligibility, consent, the shared `HealthExportService`, WorkManager jobs and the separate optional activity-context reader |
| `sync` | `SyncCoordinator` (single session lease shared by the manual path, the worker and the legacy service) and the typed `SyncUiState` |

`BridgeViewModel` owns screen-facing flows and invokes the data, BLE, KL and Health Connect boundaries. UI state is not persisted as a substitute for Room records.

## Verified device adapter

`ScaleAdapterRegistry` currently contains only the `Wbs13ScaleAdapter`. It recognizes the advertised WPP service family and WBS13 model identifier; it does not claim that every device with a Withings name is compatible. The existing BLE/GATT state machine and `Wpp` protocol implementation remain the active transport and protocol path. No Bluetooth Classic adapter or placeholder adapter is registered.

Future hardware support should add a real adapter with advertisement fixtures and device tests. A device descriptor must state the verified transport and protocol. Discovery, model identification and session execution remain distinct concepts even where today’s single supported adapter delegates to the existing WBS13 client.

## Sync path

1. Manual discovery uses Android `BluetoothLeScanner` and identifies a WBS13 advertisement without relying on a stable MAC address.
2. Background discovery is registered through a stable explicit `PendingIntent`; a receiver parses result extras and hands a live match to WorkManager. Work is correlated through secret-free diagnostic IDs.
3. `ScaleBleClient` establishes GATT, performs the existing WPP challenge flow with KL, requests stored measurements and closes the link.
4. Parsed rows are mapped into `MeasurementEntity`; repository transactions preserve deduplication and existing profile assignment semantics.
5. Health Connect export is scheduled only for supported records with explicit profile mapping and consent. Local history does not require Health Connect.

The WPP commands, challenge digest, characteristics and measurement parser are retained. The app does not issue the destructive `cmd=2` stored-measure action.

## Persistence

Room database `withings_bridge.db` is at schema version 8 in 2.3.1, with the existing additive 7→8 migration for optional local demographics. Earlier migrations are kept and schema export is enabled (`app/schemas`). No 8→9 migration was added and no destructive migration or database deletion is configured. The optional activity source mappings live in app-private SharedPreferences, so they do not alter Room or measurement/export rows. Local setup completion and BLE preferences are also stored separately. KL is encrypted in SharedPreferences and the AES key is held by Android Keystore; it is not stored in Room.

## Reference models and profile completion

`ui/ReferenceModels.kt` contains the offline, version-labelled reference constants and formulas. `MetricEvidenceLogic` combines a neutral personal-history comparison with metric-specific reference context; it never substitutes current age/height for historical measurements when dated data exists. CDC BMI is sex-independent and age 20+. Gallagher body fat/fat mass is a provisional white-subgroup research comparison using historical completed age and biological sex, restricted to ages 20–79. Mifflin-St Jeor is a separate predicted-REE context for BMR, not a normal range. FMI/FFMI, muscle, water, bone, resting-heart-rate, metabolic-age and vascular-age norms are deliberately not implemented.

Demographics are optional at the storage layer but required for the demographic references that need them. Missing data does not block sync, persistence or history; the UI reports the missing requirement and withholds only the affected reference. No sex or ethnicity is inferred. Existing and new profiles can save measurements without completion.

## Health Connect activity context

`HealthActivityBridge` is separate from `HealthConnectBridge` and never writes or uses export permissions. It reads steps through Health Connect aggregation (avoiding manual summation of overlapping intervals) and exercise sessions for count/duration, with exact duplicate sessions removed. Steps and exercise are discovered and summarized independently: a missing steps read permission does not block exercise, and a missing exercise permission does not block steps. Every activity `readRecords` loop uses one helper that stops on a null or empty `pageToken` and never sends the terminal token back. The UI offers 7/30/90-day windows. History access is checked through `HealthConnectFeatures` and offered only after the user selects 90 days; it is not requested during setup or a normal 7/30-day read, and no background-read permission is requested. The packaged client has no `ActivityIntensityRecord`, so moderate/vigorous minutes are not available.

`HealthActivityPreferences` stores explicit mappings keyed by stable source key and record type, never by display name alone. Discovery reads only granted `StepsRecord`/`ExerciseSessionRecord` types and groups by `DataOrigin.packageName`; a scan merges only scanned types, preserving sources for a type that could not be scanned. `PlatformDeviceSourceApi` optionally reads `getCurrentDeviceDataSource` and `getDeviceDataSources` through reflection. The installed compile platform exposes only SDK extension 17, while the current API contract makes both methods available on API level 37 or newer, or on Android 14/API 34 with U Extensions 22 or newer, so compileSdk remains 36 without `compileSdkExtension` and no direct framework linkage is added. Each method is guarded separately and any unavailable service, missing method, error, permission denial or partial response falls back to the data-origin path. A returned synthetic package is used as a device-provider identity only when exactly that package appears in readable record metadata; no SPN is hardcoded, no source is invented from the listing, and the current phone is never assigned automatically. Historical `android` records remain a separate legacy source. Package labels are used only when Android package visibility already allows them; missing labels fall back to reported device metadata or the package name. New sources are unassigned, a source/type can map to only one profile, and a profile has at most one steps source. Archived profiles make mappings unresolved; disappeared sources stay inactive. The legacy whole-device preference is never applied globally. Activity summaries never modify body-composition thresholds, measurements or exports.

## Health Connect and profiles

WPP exposes numeric source IDs, not user display names. The user maps an unambiguous source ID to a locally named profile. Guests and unknown/ambiguous IDs stay unassigned. Historical assignments are preserved on resync unless the user explicitly applies a mapping to existing rows. Export consent remains separate from BLE read access.

## Known boundaries

- Physical verification in this repository is limited to WBS13 on Android devices tested by the maintainer.
- Health Connect is optional and its installed provider/permissions affect integration test availability.
- BLE background delivery and vendor battery policies require device-level testing; an accepted Android scan registration is not proof of an advertisement callback.
- The current scale integration is BLE GATT/WPP. Bluetooth Classic is not implemented.

## Version 2.1 additions

- Sync coordination: `SyncCoordinator` owns one lease (12 minute expiry). The ViewModel acquires it for manual sync; the automatic receiver, worker and service use the same lease. A worker that finds a manual session returns `Result.retry()`. The BLE client reports `SyncPhase` and `SyncFailure`; the UI renders them with string resources and never parses status strings to decide what is busy.
- BLE client: every public entry point is confined to the main thread, dispose is serialized, callbacks are guarded by a session generation, bonding and local-save steps have watchdogs, write failures and BUSY are retried a bounded number of times with a fixed backoff, and a measurement that was saved locally is reported as saved even if the final acknowledgement fails. WPP framing is unchanged.
- Health Connect: manual and automatic export call `HealthExportService`, which serializes runs with one mutex, re-reads each row and re-checks eligibility under the lock, then inserts in batches of 25 with a per-measurement fallback.
- Diagnostics: a single-writer ring buffer in `noBackupFilesDir`, redacted on write (Bluetooth addresses keep only the last byte). Reading it is done off the main thread.
- UI: Today, Body, Trends and Device destinations; History, Profiles and Settings are sub-pages with back handling.
