# Changelog

## 2.4.0 — Biomarker references and portable backup

- Version 2.4.0 (versionCode 20). Application id, namespace and signing configuration remain unchanged.
- Added profile-scoped body-composition reference indicators with explicit demographic requirements and documented research limitations.
- Added password-protected portable backup export/import for configuration, measurement history, deletion markers and optional KL key, with RESTORE and MERGE modes and transactional Room writes.
- Preserved historical profile assignments and safely reconciled imported profile references.
- Retained the WBS13 WPP diagnostic capture and decoder improvements from the preceding development line.
- Updated release-version regression coverage.


## 2.3.4 — WPP audit build

- Version 2.3.4 (versionCode 18). Dedicated audit branch based on the 2.3.3 development state.
- Extended WPP decoding to retain per-measure AlgorithmVersion (type and version), multiple AlgoParam (id and value) entries, StoredMeasureDataExtendPos, group FirmwareVersion and MeasureAttribut.
- Preserved ordered raw TLV payload bytes, including extension objects not yet interpreted, and stored a readable per-record audit trace in a new additive Room schema 8→9 migration.
- Expanded History → measurement details diagnostics with raw-value/type counts, the number of displayed metrics reported by the scale versus calculated by Bridge, unmapped type IDs, and attached algorithm/extension metadata.
- Measurement mappings, formulas, Health Connect export policy and reference-range logic are intentionally unchanged in this audit build. The new data is diagnostic only.
- Automated tests were added for metadata association, multiple AlgoParam entries, unknown TLV preservation and the additive database migration. Tests/builds and physical-device validation have not yet been run in the current environment.


## 2.3.3 — Measurement import/export and configuration backup

- Version 2.3.3 (versionCode 17), released on the main development line before the WPP 2.3.4 audit branch.
- Added user-initiated CSV and versioned JSON measurement export/import with profile filtering, allow-listed fields, validation, size limits and duplicate suppression. Imported rows remain local-only and are not eligible for Health Connect export.
- Added configuration backup JSON with RESTORE and MERGE modes for profiles, WPP mappings, height history, activity mappings and saved preferences. The legacy format excludes measurement history and KL; older configuration files remain importable in 2.4.0.
- Added import round-trip and duplicate-handling regression coverage.

## 2.3.2

- Version 2.3.2 (versionCode 16). Package id, namespace and signing configuration are unchanged. Room schema remains 8; no migration or destructive fallback was added, and stored dates/API formats were not changed.
- Redesigned Body with the supplied transparent male and female holographic illustrations and a dark navy/cyan/teal composition. The illustration is selected solely from the selected profile's explicitly stored biological sex; missing, unknown or Unassigned sex shows no silhouette and does not reserve an empty figure area. No sex is inferred from a name, measurement, language or account appearance.
- Body continues to show only real whole-body values from the selected profile and weigh-in. It does not add regional arm/trunk/leg percentages, invent segmental measurements or fabricate unavailable metabolic age or other values. Existing calculations, provenance, history and trend navigation are preserved.
- Today's step card now omits application and device names. Per-source values remain separate and are never summed when sources may overlap; missing data, errors and confirmed zero steps stay distinguishable, and profile filtering remains unchanged. Source details remain available in Settings. Health Connect aggregation, `DataOrigin` filtering, mappings, permissions, local-day handling and historical reads are unchanged.
- Added tests for explicit male/female silhouette selection, missing/unknown/Unassigned no-selection, profile switching and name-independent selection, plus date picker conversion, European date formatting and the release version/code.
- Replaced the profile date-of-birth free-text field with a read-only field backed by the standard Android `DatePickerDialog`. Values display as `dd.MM.yyyy` in both languages, current dates are preselected, future dates are disabled, cancel preserves the previous value and optional dates can be cleared. Picker year/month/day fields are converted directly into a local date, avoiding UTC timezone shifts; internal ISO storage is unchanged.
- Updated English/Polish resources, README files, architecture/reference documentation and this changelog. Existing 2.3.1 and 2.3.0 history remains intact.
- Verification for this change: Android Gradle unit tests and builds were not executed because the available environment has no JDK, Gradle or Android SDK; no physical-device test was performed for 2.3.2. The added tests were not run here.

## 2.3.1

- Version 2.3.1 (versionCode 15) refinement on the unreleased branch. Version name/code, application id, package and signing configuration are unchanged. Room schema remains 8 with the existing additive 7→8 migration; no 8→9 migration and no destructive fallback were added.
- Profile date of birth and biological sex are stored locally as optional fields, but are now explicitly required for the demographic references that need them. Existing profiles keep all data and show a clear "Complete profile for personalised references" prompt; the app, BLE reads, local storage and history remain usable. New profiles may also skip completion and still sync/store measurements, but affected reference indicators are withheld with a missing-data status instead of inventing values. Sex has exactly two choices, Male/Female (Mężczyzna/Kobieta), and is never inferred from a name, WPP ID, reading, language or country.
- Reference calculations use completed age on the local calendar date of each individual historical weigh-in and the height effective on that same date. They never substitute today's age or current height when dated history exists. The leap-day rule and established age/height history are reused.
- CDC BMI remains a sex-independent adult screening category for age 20+. The BMI-derived weight interval uses historical height and is labelled as BMI-derived, not ideal weight or a target.
- Added body fat and fat mass reference context from the supplied Gallagher 2000 white-subgroup BMI-equivalent dataset: exact markers at BMI 18.5/25/30 for male/female age bands 20–39, 40–59 and 60–79. It is labelled provisional research context, not a WBS13-validated normal range or clinical diagnosis; it uses research colouring rather than CDC healthy green, never applies below 20 or above 79, and does not infer ethnicity or silently choose an ethnic equation. Fat-mass markers use the weight from the same weigh-in and are not an independent range.
- Added a separate Mifflin-St Jeor predicted resting-energy-expenditure context for BMR when sex, historical age, height and same-weigh-in weight are available. It is not presented as measured BMR and has no normal/abnormal category.
- Deliberately did not apply FMI/FFMI, Schutz-based categories, EWGSOP2 appendicular lean-mass cutoffs to WBS13 total muscle mass, Body+/BodyProfile categories, water/bone clinical ranges, resting-heart-rate cutoffs, metabolic-age thresholds or a vascular-age reference. Documentation records the semantic/validation reasons.
- Kept separate personal-history and reference indicators in the selected-weigh-in panel. Personal history uses strictly earlier weigh-ins, requires three prior values and remains neutral. Added research markers/notes, predicted REE text, missing-demographic reasons and a research legend alongside the existing CDC/Withings legend.
- Added optional, user-controlled Health Connect activity context in Settings. It is read-only and separate from scale export/write logic, with separate permissions (`READ_STEPS`, `READ_EXERCISE`, and `READ_HEALTH_DATA_HISTORY` only for a 90-day window), a separate bridge and tests. Steps use Health Connect aggregation and daily groups; exercise sessions are counted/duration-summed after exact duplicate intervals are removed. The packaged client has no `ActivityIntensityRecord`, so moderate/vigorous minutes are explicitly unavailable.
- Activity has 7/30/90-day summaries of steps, average steps/day, active days, sessions and workout minutes. It never changes BMI, Gallagher, FMI/FFMI or VFI thresholds and is described as observational, not causal. It does not claim that activity caused body-composition changes or that shared-device activity belongs to a person.
- Replaced the whole-device activity choice with explicit activity source-to-profile mappings keyed by a stable source key and record type in app-private preferences. Newly discovered sources are unassigned; steps and exercise sessions can be mapped independently, one source/type cannot belong to two profiles, and a profile has at most one steps source so totals are not manually added across writers. Archived/renamed profiles and disappeared sources are handled without reassigning historical activity. The legacy `device_profile` value is preserved as a pending note and never applied globally. No Room migration was required.
- Added source discovery from permitted steps/exercise records using data origins and optional record device metadata, with app labels where package visibility permits and safe fallbacks otherwise. Physical sub-devices remain app-level when a data-origin filter cannot separate them. Steps use filtered aggregate calls; exercise sessions use full `pageToken` pagination and exact duplicate interval removal. Updated English/Polish READMEs, reference/privacy/architecture/Health Connect documentation and both language resources. Added unit tests for source identity/discovery, mapping uniqueness and isolation, archived mappings, cross-profile warnings, exercise de-duplication, activity windows and prior behavior. Existing tests for the 7→8 migration and prior features were retained.
- Added an optional, guarded platform device-source adapter for `getCurrentDeviceDataSource` and `getDeviceDataSources`. The installed compile platform exposes only SDK extension 17, while the current API contract makes both methods available on API level 37 or newer, or on Android 14/API 34 with U Extensions 22 or newer; the app therefore keeps compileSdk 36 without `compileSdkExtension`, uses reflection only after separate runtime guards, and never links those framework classes on unsupported Android versions. Exact returned synthetic packages are used only when their package matches a readable record data origin. No SPN is hardcoded, current-phone metadata is not assigned to a profile, app-origin fallback remains on unavailable/partial platform responses, and historical `android` records stay a separate legacy source.
- Corrected every activity read pagination loop to stop on either a null or empty `pageToken` and never send a terminal token back. Added regression tests for null, empty and multiple non-empty pages, platform API/extension guards, exact observed-package matching, partial source scans, independent steps/exercise capability, just-in-time history gating and summary type inclusion.
- Health Connect source discovery now scans only granted record types, preserves sources and mappings for a type that could not be scanned, distinguishes an unscanned type from a scanned type with no records, and presents only the granted type. Missing steps permission no longer blocks exercise discovery/summaries, and missing exercise permission no longer blocks steps. History permission is offered only for an explicitly selected 90-day window and only when the current feature API reports support; it is never part of setup or normal 7/30-day reads, and no background-read permission is requested.
- Existing chart gestures, History, KL, BLE/WPP, profile/WPP mappings and Health Connect export behavior remain preserved.

## 2.3.0

- Version 2.3.0 (versionCode 14). Package id and signing configuration are unchanged. Room schema remains version 7; no migration or destructive fallback was added.

### Measurement presentation

- One shared presentation formatter now uses two decimal places for weight, fat mass, lean mass, muscle mass, water mass, bone mass, body-fat percentage and BMI, including Today, Body, History, measurement details, Trends statistics, chart labels and tooltips. Counts and ages remain integral.
- Stored Room values and export calculations are unchanged; formatting happens only when text is displayed. Missing and non-finite values are not rendered as misleading zeroes.

### Profiles

- Profile settings can save a named default profile or the last used profile for startup. A separate pin controls only the first profile in the chooser.
- Missing, removed or archived profiles fall back to an active profile without changing WPP mappings, measurements, export consent or BLE behaviour.

### Trends

- Trends support pinch zoom around the gesture focus, one-finger pan after zoom, reset, tap selection and a y-axis based on visible values. The viewport is clamped to real history and never interpolates missing points.
- A selected-weigh-in card under the chart shows all available parameters from that weigh-in, using the existing history detail rows and historical-height BMI. Missing values are not shown as zero.

### Reference ranges

- Added a BMI reference-range card with a coloured bar, marker, category and legend. It uses the CDC adult BMI categories and is described as a screening aid, not a diagnosis.
- No ranges were invented for other parameters. Parameters without a sourced basis explicitly show that no reference range is available. BIA values have a hydration/method limitation note.
- Added [docs/REFERENCE_RANGES.md](docs/REFERENCE_RANGES.md) with the source and limitations. No sex, birth-date or Room schema change was made because the implemented BMI range does not require those fields.

### Google Health API audit

- Audited the separate Google Health API and the possibility of per-profile two-account export. The feature is not implemented in 2.3.0 because a genuine version would require a real Google Cloud/OAuth configuration, consent and token handling, supported-type filtering, idempotent export state, retry handling and two-account testing; none was available.
- No fake account selector or placeholder integration was added. The existing local Health Connect integration and its export policy are unchanged and remain separate from Google Health API and Google Fit.
- Added [docs/GOOGLE_HEALTH_AUDIT.md](docs/GOOGLE_HEALTH_AUDIT.md) with the audit result, limitations, official requirements and a manual profile-specific CSV alternative.

### BLE/WPP safety, documentation and tests

- BLE/WPP code was inspected but not changed: the existing stored-measurement path uses read actions and a sync acknowledgement; the destructive action is never sent according to the current source. Watchdogs, retries, single-session ownership and deduplication remain unchanged.
- Updated both READMEs, this changelog and Polish/English string resources. Added unit tests for formatting, profile preference resolution and ordering, viewport zoom/pan/selection geometry, grouping keys/details and BMI reference categories.

## 2.2.3

- Version 2.2.3 (versionCode 13). Package id and signing configuration are unchanged.

### Deleting readings from History

- The measurement detail screen now has a trash action. A confirmation shows the reading date, time and value. For a combined weigh-in it states that the whole selected weigh-in, made of several WPP source records, will be deleted and the rest of the history stays unchanged.
- Confirmation deletes the selected records in one transaction, returns to History and leaves every other measurement, profile, WPP mapping and Health Connect export untouched. There is no whole-history clear in this view; the existing clear-history action in Settings remains independent.
- Added a `deleted_measurements` tombstone table and Room schema 7. The deterministic measurement ids of explicitly deleted records are stored there, and `MeasurementRepository.save()` skips a tombstoned candidate before its normal existing-row handling. A later scale sync therefore cannot recreate a deleted reading, including after an app restart, while unrelated new readings are saved normally.
- Migration 6 to 7 creates only the tombstone table; existing measurements, profiles, WPP mappings and height history are not rewritten. No destructive migration or fallback that recreates the database is used.
- Local deletion does not call Health Connect. The confirmation and status message state that previously exported Health Connect values remain, and export logic is unchanged.

### Today to Body navigation

- Tapping the body-weight card on Today switches to Body for the current profile, with the body silhouette and composition content at the start of the page. The click is limited to that card, does not start BLE synchronization and does not reset the selected profile. Back returns to Today.

### Localization, documentation and tests

- Added Polish and English resources for the delete action, confirmation, combined-group warning, Health Connect consequence, deletion status and the Today card accessibility description. The complete string audit found matching keys and placeholders in `values` and `values-pl`.
- Updated `README.md`, `README.pl.md` and this changelog for 2.2.3. Settings and diagnostics behavior is unchanged; both READMEs state that.
- Added unit tests for selecting every record of a reading once, preventing a re-sent deleted reading and saving an unrelated new reading. Added instrumented tests for transactional deletion and tombstones, plus a 6 to 7 migration test that checks existing measurement, profile and WPP mapping preservation.

### Verification for 2.2.3

- Android unit tests: 217 passed, including 3 new deletion tests. Debug and release builds successful; the release APK is unsigned. Lint: 0 errors, 70 warnings.
- Android instrumented tests were compiled but not executed because no device or emulator was available. The deletion and 6 to 7 migration tests therefore still require a device run; migration correctness is not claimed from compilation alone. No physical scale test was performed in this cycle.

## 2.2.2

- Version 2.2.2 (versionCode 12). Package id and signing configuration are unchanged.

### Health Connect export

- Derived body fat and lean body mass are exported only when the scale did not report the direct value. A direct Withings value always takes precedence; derived values carry a distinct client record id suffix (`_derived`) and are documented as computed by Bridge. Body fat is rounded to one decimal place, masses to gram resolution; physically impossible values are rejected and reported instead of being written.
- Height is exported as a Health Connect `HeightRecord` per profile, using the profile height valid at the measurement timestamp. Adds `WRITE_HEIGHT`/`READ_HEIGHT` permissions, a stable client record id per profile and height, and duplicate-id suppression within a batch.
- Export diagnostics now report analyzed measurements, detected parameters, prepared and permission-skipped records, missing permission types, invalid record types, failure reasons, and read-back sampling for manual exports. Read-back confirmation is reported separately from `insertRecords()` success.
- `CLIENT_RECORD_VERSION` raised to 2 because the exported record mapping changed (derived values, height, validation and rounding). A separate export-mapping generation identifies measurements written by the older mapping.
- Added an explicit, idempotent **Backfill historical export** action. It requeues only measurements exported by an older mapping generation, subject to current profile consent, approval and non-guest status. Stable ids make the export an upsert, so newly supported records are added without duplicating existing ones.

### Profile height history

- New `profile_height_history` table (database version 6, migrations 4 to 5 and 5 to 6 with backfill of the current height). Clearing a height is stored as an explicit null entry, so historical measurements are not assigned a height that was no longer valid.
- Every height-history event now has a stable identity independent of the profile name. Renaming a profile does not duplicate the Health Connect record, while restoring an earlier value creates a distinct event instead of overwriting the earlier one. The migrated baseline is dated at the profile's real creation time, never at an invented per-measurement date.
- Height history follows profile renames; BMI and body-composition views use the height valid at each measurement's timestamp.
- Body measurements never change the profile automatically. WPP height (type 4) remains available in `rawValues` and is not mapped to the profile.

### Documentation and tests

- Added `docs/WPP_MEASUREMENT_MAP.md` (documented versus unofficial WPP identifiers, direct versus derived values) and `docs/HEALTH_CONNECT_EXPORT.md` (data types, permissions, Samsung Health visibility). Updated the Polish and English READMEs and the export-type strings.
- Added unit tests for derived-value precedence, rounding and validation, height timeline resolution including clearing and restored values, per-timestamp BMI, and Health Connect value conversion. Instrumented tests cover migrations from version 4, the 4 to 5 height baseline, the historical-export regression with an old exported row, and height event identity.
- Android unit tests: 193 passed. KL Fetcher Python tests: 47 passed. Debug and release builds successful. Lint: 0 errors, 70 warnings. Instrumented tests were compiled but not executed; no physical-device test was performed in this cycle.

### BLE scan deduplication and trend time

- A successful manual or automatic read now updates one shared post-success guard. A delayed scan batch from the same physical scan cannot open a second GATT connection after the read closes; a genuine new weigh-in is accepted again after the finite 60-second guard.
- A recognised WBS13 result pauses the system scan while another session or queued worker owns the radio. The owner re-registers monitoring after cleanup, and the pause path re-checks for work that finished during the stop so monitoring is not left disabled.
- Background unique work uses `KEEP` after a preflight check. A running read or scheduled retry is never replaced or appended behind, while a finished chain accepts the next real measurement normally.
- Unexpected WPP replies during probe, protocol error replies and timeouts now include safe routing diagnostics: protocol state, command id, GATT stage, session number and response class. Keys, challenges, authentication responses and frame payloads are never logged.
- Trend tooltips show a third line with the measurement clock time in the phone's local zone. A timestamp estimated from receive time is marked with `~` and announced as approximate in the accessibility description. No database schema or grouping logic was changed.

### BLE background reliability in 2.2.2

- GATT connect is now scheduled 500 ms after the scan is stopped. The log showed both failed connections starting immediately after scan activity and ending with status 133; the bounded settle delay lets the Android controller release the scan before opening GATT.
- A WorkManager retry now stops the system PendingIntent scan before starting its own filtered scan. This prevents a retry from scanning beside the background receiver and keeps a single owner of BLE radio activity. The 60-second post-success duplicate guard and the single-session lease are unchanged.
- Scan registration and scan-result delivery are diagnosed separately. `BG_SCAN_REGISTERED accepted=true` is no longer treated as proof of delivery; a later `BG_SCAN_DELIVERY_CONFIRMED` records the first actual result for that registration and its latency. Persistent state exposes the registration time, last delivery time and whether delivery was confirmed for the current registration.
- The `retry_cooldown` log now records the active retry interval and post-success guard. The supplied log confirms that skipped scan batches occurred while WorkManager already had a retry scheduled, not because a required retry was permanently blocked.
- The fallback diagnostic no longer claims that a missing in-memory device proves process recreation; it now describes the actual worker condition.

### Verification for 2.2.2

- Android unit tests: 203 passed. Android instrumented tests were compiled but not executed. Debug and release builds successful. Lint: 0 errors, 70 warnings. No physical-device or emulator test was performed in this cycle; GATT 133 recovery, task-removal behavior and background delivery therefore still require a hardware test.

## 2.2.1-rc.1 (public test build)

- Corrected first-run wizard actions: an untouched optional step shows “Skip this step”; a configured step shows “Next”. Profile progress is based on an active profile or WPP mapping. Health Connect progress requires at least one actually granted write permission.
- Localized the initial Health Connect status in Polish and English.
- Added focused unit coverage for wizard progress, Health Connect permission handling and profile setup.
- Expanded the Polish and English README files to cover the current app, setup flow, privacy, limitations and Windows KL Fetcher.
- Public test build based on the merged 2.2.0 code. Android unit tests: 171 passed; KL Fetcher Python tests: 47 passed; lint: 0 errors (70 warnings). The project owner also smoke-tested the final build on a physical Android phone. Instrumented tests and the standalone Windows EXE build were not verified in this cycle.

## 2.2.0

KL Fetcher security hardening (tools/kl-fetcher only)
- Closing the window during a running sign-in cancels it; a Withings session that is created after the close is logged out by the login thread, and the window waits up to 45 seconds for that. A session that still cannot be logged out expires on its own.
- Redirects are followed only within https://scalews.withings.net (no other host, scheme, port or embedded credentials); POST bodies are never replayed on 307/308, and 301-303 become body-less GETs. The opener has no http, ftp or file handlers.
- Any unexpected error after sign-in also logs out. Documentation states that Python cannot guarantee physical zeroing of secrets in memory.

UI and navigation
- Body screen: responsive metric selector (no clipping), vector body silhouette; the caption states that the WBS13 measures the whole body only.
- New History tab (Today, Body, History, Trends, Scale) with filters, newest first, and a detail screen showing scale-reported versus calculated values, Health Connect status and WPP source.

Localization
- Complete Polish and English UI through string resources; default resources are English, `values-pl` is Polish.
- First-run language selection, remembered, changeable in Settings; AndroidX per-app locales (LocaleManager on Android 13+, AppCompat persistence on Android 10-12). `MainActivity` is now an `AppCompatActivity` and the app theme extends `Theme.AppCompat.NoActionBar`.
- Unit tests check that both languages contain the same keys and placeholders.

Onboarding
- Wizard rebuilt into nine steps: language, welcome, KL, scale, profiles, Health Connect, auto sync, background work, summary. The summary does not report success unless KL is verified and the scale connection was tested.
- KL step with manual entry, KL Fetcher instructions and an explanation. Scale step with stage A (Withings app) and stage B (Android pairing) instructions, marked as not hardware-verified.
- Background work step with battery optimization status, open-settings and re-check buttons and a Samsung One UI hint.

Tools and docs
- `tools/kl-fetcher`: stdlib Windows tool that reads the KL of your own WBS13 from your Withings account (unofficial endpoints, MIT attribution to withings-local), with mocked-response tests.
- `docs/WBS13_PAIRING.md` (pairing audit) and `docs/SETUP.md`.
- No change to WPP, KL authentication, AES-GCM/Keystore, GATT handling, sync leasing, WorkManager, Health Connect export policy or the Room schema.

## 2.1.0 (not yet built or tested)

Follow-up corrections (not yet built or tested)
- Sync ownership: the lease hands out a unique `SyncToken` per session. State is published and the lease released only with the current token, so stale callbacks and late releases from an older session (also of the same source) are ignored.
- Manual sync uses one client per session whose callbacks capture that session's token.
- Background worker and legacy service wait for GATT cleanup (scan stop, disconnect, close) before releasing the lease and re-registering monitoring. The worker wait is bounded (3 s) and runs non-cancellable.
- Health Connect: body-fat percentage and lean mass calculated by the app are no longer exported; they remain stored and visible in the app, marked as derived.

Security
- Backup and data-extraction rules exclude all app data.
- KL input: not in saved state, password keyboard, autocorrect off, cleared on stop/exit, FLAG_SECURE while shown.
- Bond receiver not exported; Bluetooth addresses redacted in logs, history and diagnostics.
- Thread-safe, redacted diagnostics ring buffer; copy runs off the main thread.
- Keystore save, inspect and remove run off the main thread.

BLE and sync
- One sync lease shared by manual sync, the worker and the service; typed `SyncUiState`.
- Session generation guards, save watchdog, locally saved results reported even if the acknowledgement fails.
- Serialized dispose, main-thread confinement, bonding timeouts and service rediscovery.
- Bounded retry for write failures and BUSY; broader transient GATT status classification.
- WPP protocol framing unchanged.

Health Connect
- One exporter for manual and automatic export, shared mutex, eligibility re-check under the lock, batched inserts.

Data
- Room schema export enabled; canonical profile-name handling.

UI
- Today, Body, Trends and Device destinations; back handling; lifecycle-aware collection.
- Trend chart with axes, grid, tooltip, nearest-point selection and statistics.
- Body view with whole-body values only. New palette, tabular numerals, animation settings respected.
- English and Polish resources for the redesigned screens.

Docs
- README (en, pl), architecture, privacy, security, dependency notes, audit mapping.
