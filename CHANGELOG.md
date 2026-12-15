# Changelog

## 2.3.1

- Version 2.3.1 (versionCode 15). Package id and signing configuration are unchanged. Room schema is 8 with an additive 7→8 migration; no destructive fallback was added.
- Added optional local date of birth and exactly two biological-sex values to profiles, with no inference from names, measurements or WPP IDs. Existing profiles without them remain valid. The values stay local and are excluded from Health Connect export, logs, diagnostics and automatic backups.
- Added local-date completed-age calculation for each historical weigh-in, including leap-day handling, and used dated height history for BMI/weight calculations. Today's age or current height is not substituted for historical readings.
- Added separate personal-history and reference indicators to the Trends selected-weigh-in panel. Personal history uses strictly earlier weigh-ins only, excludes the selected/future groups, requires at least three prior values and shows numeric minimum, median and maximum with a neutral palette.
- Added conservative source-backed reference indicators: CDC adult BMI (age 20+), BMI-derived adult weight interval with historical height (age 20+) and Withings-specific visceral fat index 0–20 (0–5 normal, 5.1–20 high). Unsupported metrics explicitly show no reliable WBS13 reference; no population model was relabelled as a clinical norm.
- Added a compact indicator legend for personal-history markers, CDC BMI categories, BMI-derived weight and the Withings visceral-fat score, plus an explicit no-coloured-bar explanation for unsupported metrics. Added separate scalable vector icons for metrics in the selected-weigh-in panel while retaining text labels. No emoji, icon-sheet bitmap, low-resolution raster asset or Withings logo was used.
- Preserved existing chart gestures, History, KL, BLE/WPP and Health Connect export behaviour.
- Added unit tests for date parsing, historical age, leap-day handling, sex validation, strict prior-history filtering, personal median/min/max, BMI age gating, BMI-derived weight and manufacturer-specific visceral fat. Added an instrumented 7→8 migration test and updated existing migration-test paths.
- Updated README, Polish README, privacy/reference documentation and both language resources.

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
