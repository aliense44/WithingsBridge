# Changelog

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
