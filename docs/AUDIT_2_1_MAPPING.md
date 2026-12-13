# Audit 2.1 mapping

Status key: DONE (changed in code), PRE-EXISTING (already correct in the 2.0.1 source), DEFERRED (not done, reason given), NEEDS HARDWARE.
Nothing here was compiled, unit-tested or run on a device.

| Area | Item | Status |
| --- | --- | --- |
| Security | KL out of `rememberSaveable`, password keyboard, no autocorrect, clear on exit and stop | DONE (`SecureKl.kt`) |
| Security | FLAG_SECURE during KL entry, restored afterwards | DONE (reference counted) |
| Security | Backup and extraction rules | DONE (`res/xml`) |
| Security | Bond receiver not exported | DONE |
| Security | Redaction of Bluetooth addresses | DONE (`DiagnosticsRedactor`) |
| BLE | Generation guards, save watchdog, saved-result reporting, serialized dispose, bonding timeout, rediscovery, bounded write retry, GATT classification | DONE |
| BLE | WPP framing | Unchanged on purpose |
| Sync | Single coordinator, typed state, WorkManager retry when a manual session is active | DONE |
| Sync | Monitoring re-registration after a session | PRE-EXISTING behavior kept; not re-verified |
| Health Connect | Shared exporter and mutex, batching, eligibility re-check | DONE |
| Health Connect | Derived fat percent and lean mass exported as if measured | Changed in the follow-up: derived values stay local and visible (marked as derived) and are excluded from Health Connect export. Not exposed as an opt-in setting |
| Room | Schema export, canonical profile names | DONE |
| Room | `setProfileHeight` atomicity, transactional rename, map and archive | PRE-EXISTING |
| Room | Surrogate profile id migration | DEFERRED (cannot be verified without a build; risk to user data) |
| Room | Export status strings are Polish constants in the database | Kept; constants centralized in `ExportStatus` |
| Diagnostics | Thread-safe ring buffer, off-main reads | DONE |
| Keystore | Off-main calls, unavailable key handled as typed failure | DONE |
| UI | Four destinations, Body, Trends, Device, wizard pairing step, palette, tabular digits, reduced motion | DONE |
| UI | Setup wizard is still the earlier seven-step flow with a safer KL field, a typed sync status and a pairing help card; layout was not rebuilt | PARTIAL |
| Strings | Resource files for new UI | DONE (en, pl) |
| Strings | Older screens (settings, history dialogs, profile mapping, parts of wizard) | DEFERRED: still Polish literals |
| Pairing | Steps (Bluetooth mode, 3 s hold, 6-digit code) | From a community project; labelled unverified |
| Hardware | Every BLE, bonding, background and Health Connect behavior | NEEDS HARDWARE |
