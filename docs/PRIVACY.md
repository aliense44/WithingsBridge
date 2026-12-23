# Privacy and security

## Data location

Measurements, profile names, optional date of birth/biological sex, WPP-ID mappings, export choices, the optional activity source mappings and diagnostics are stored locally by the app. Date of birth and biological sex are never sent to a server or Health Connect, and are never included in export, diagnostics, logs or automatic backups. The application does not add analytics, advertising SDKs, a developer-operated server or cloud synchronization. Android backup is disabled and, additionally, data-extraction and legacy backup rules exclude all app data (preferences, database, private files). User-selected exports go to Health Connect only after the required Android permissions and per-profile consent are granted.

Diagnostics contain event stages, exception class names, timestamps, aggregate counts and non-secret BLE metadata. They must never contain KL, a KL substring, decrypted secret bytes, Withings passwords/tokens, raw WPP frames, raw BLE advertisement bytes, private databases or personal measurement values.

## Association key (KL)

KL is a 32-character ASCII secret used by the local WPP authentication exchange. It is stored as AES-GCM ciphertext in app-private preferences; its AES key is non-exportable Android Keystore material. The app does not put KL in Room, Android logs or diagnostics. Settings can reveal the stored value only after an explicit user action; the revealed text is transient UI state and is cleared when hidden, editing begins or the key is removed. An explicit Copy action places it on the Android clipboard, which is outside the app's encrypted storage; clear or replace the clipboard after use. KL is excluded from legacy configuration backups and measurement CSV/JSON exports; it can be included only through the new password-encrypted portable backup after an explicit user choice. It is never written in plaintext to the selected backup file.

The public Withings OAuth documentation describes authorization to access cloud health data, not a supported API for retrieving the local WPP association secret. Automatic login/KL retrieval is therefore not implemented. The user should obtain KL by a method they trust and enter it into the app’s protected field. Do not send a Withings password or KL to an issue tracker or maintainer.

The optional [KL Fetcher](../tools/kl-fetcher/README.md) is a separate desktop tool, not part of the Android app. It signs in directly to Withings over HTTPS using unofficial, undocumented endpoints, never stores the password, the Withings session or the KL, never logs them, and has no intermediary server. When you copy the KL it sits in the Windows clipboard until it is cleared or replaced. The Android app itself still has no Withings login.

Changing or removing KL affects only the locally stored encrypted credential. It does not reset or reconfigure the scale.

## Permissions

- Bluetooth scan/connect permissions are used for device discovery and GATT sync.
- Boot and foreground-service declarations support the background BLE workflow on Android versions that require them.
- Health Connect read/write permissions are optional; the app requests only the metric types used by the configured feature. Scale export and optional activity context use separate permission sets and code paths.
- Optional activity context requests only the granted record types: `READ_STEPS`, `READ_EXERCISE` and, after an explicit 90-day selection with feature support, `READ_HEALTH_DATA_HISTORY`. It is read-only, separate from scale export permissions and does not request background-read access.
- Battery-exemption settings are user-controlled and are not requested silently.

## Demographic and activity data

Date of birth and biological sex are used only for local reference calculations and are not required for the app, BLE reads, measurement storage or history. Existing or new profiles may omit them; reference rows that need missing data stay withheld. Values are never inferred from names, WPP IDs, measurements, language or country. Biological sex has exactly two stored choices, Male and Female.

Activity source mappings are stored in app-private preferences and are not Room measurement or export fields. They contain stable source keys and profile names, never UDI, serial numbers, advertising IDs or account IDs. A device-provider source key contains the synthetic package name that Health Connect returned and that was observed in readable records; manufacturer, model and display label are never identity keys. Optional platform device-source metadata is read only on a supported runtime and any unavailable or partial response falls back to data origins. Changing or clearing mappings never rewrites scale measurements, WPP mappings or previously exported Health Connect records. Health Connect activity summaries are descriptive UI context only; they do not feed BMI, Gallagher, FMI/FFMI or VFI thresholds and are not written back to Health Connect. Health Connect is shared device storage, so unassigned or mixed sources are not attributed to a person by guessing, and mappings never include profile names or activity values in diagnostics.

## Backups and export

The app disables Android automatic backup. User-initiated CSV and JSON files contain a fixed allow-list of measurement results, timestamp accuracy and the assigned profile name. They exclude KL, Android Keystore material, authentication secrets, internal IDs, WPP/source-user identifiers, raw BLE/WPP captures, diagnostics and Health Connect sync/export status. BMI is included only when the app can calculate it from the profile height valid at the measurement time and is marked as calculated. Date of birth, biological sex and profile height are not included. Measurement export to Health Connect remains governed by explicit profile consent and record eligibility. The newer `.wbbak` portable backup is a separate, user-initiated format: the configuration, local measurement history and deletion markers are encrypted together in an authenticated AES-GCM envelope protected by a user passphrase; KL is included only by explicit opt-in. The optional WPP diagnostic capture is stored locally in encrypted form, is off by default and is exported only through an explicit user action.

## Reporting a vulnerability

Use the private reporting instructions in [SECURITY.md](../SECURITY.md). Include app version, Android version, device model and redacted diagnostic stages. Remove KL, account credentials, health data, stable BLE identifiers, databases and raw captures before sharing.

## Version 2.1 notes

- The KL entry field uses a password keyboard with autocorrect and suggestions disabled, is never kept in saved instance state, is cleared when the screen stops or the field is closed, and the window is marked secure (no screenshots or recents thumbnail) while it is shown.
- Diagnostics are stored in non-backed-up app storage and redact Bluetooth addresses to the last byte. The in-app device list also shows the redacted form. The diagnostic text is still user-visible; review it before sharing.
- Health Connect export covers only measurements whose profile has export consent. The exporter re-checks eligibility immediately before writing. Values the app derived (fat percentage from fat mass and weight, lean mass from weight minus fat mass) stay local: they are shown in the app, marked as derived, and are not exported to Health Connect.
- The Body screen shows whole-body values only. No segmental (arm, leg, torso) values exist in the data.
