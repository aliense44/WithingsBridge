# Changelog

## 2.2.1-rc.1 (public test build)

- Corrected first-run wizard actions: an untouched optional step shows “Skip this step”; a configured step shows “Next”. Profile progress is based on an active profile or WPP mapping. Health Connect progress requires at least one actually granted write permission.
- Localized the initial Health Connect status in Polish and English.
- Added focused unit coverage for wizard progress, Health Connect permission handling and profile setup.
- Expanded the Polish and English README files to cover the current app, setup flow, privacy, limitations and Windows KL Fetcher.
- Public test build based on the merged 2.2.0 code. Android unit tests: 171 passed; KL Fetcher Python tests: 47 passed; lint: 0 errors (70 warnings). The project owner also smoke-tested the final build on a physical Android phone. Instrumented tests and the standalone Windows EXE build were not verified in this cycle.

## 2.2.0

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
