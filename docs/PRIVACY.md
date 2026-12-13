# Privacy and security

## Data location

Measurements, profile names, WPP-ID mappings, export choices and diagnostics are stored locally by the app. The application does not add analytics, advertising SDKs, a developer-operated server or cloud synchronization. Android backup is disabled. User-selected exports go to Health Connect only after the required Android permissions and per-profile consent are granted.

Diagnostics contain event stages, exception class names, timestamps, aggregate counts and non-secret BLE metadata. They must never contain KL, a KL substring, decrypted secret bytes, Withings passwords/tokens, raw WPP frames, raw BLE advertisement bytes, private databases or personal measurement values.

## Association key (KL)

KL is a 32-character ASCII secret used by the local WPP authentication exchange. It is stored as AES-GCM ciphertext in app-private preferences; its AES key is non-exportable Android Keystore material. The app does not put KL in Room, Android logs, diagnostics, clipboard or backups, and does not display it again after saving.

The public Withings OAuth documentation describes authorization to access cloud health data, not a supported API for retrieving the local WPP association secret. Automatic login/KL retrieval is therefore not implemented. The user should obtain KL by a method they trust and enter it into the app’s protected field. Do not send a Withings password or KL to an issue tracker or maintainer.

Changing or removing KL affects only the locally stored encrypted credential. It does not reset or reconfigure the scale.

## Permissions

- Bluetooth scan/connect permissions are used for device discovery and GATT sync.
- Boot and foreground-service declarations support the background BLE workflow on Android versions that require them.
- Health Connect read/write permissions are optional; the app requests only the metric types used by the configured feature.
- Battery-exemption settings are user-controlled and are not requested silently.

## Backups and export

The app disables Android automatic backup. Users may export their own non-secret data from in-app controls when available. Any future backup format must exclude KL, Android Keystore material, authentication secrets and raw BLE/WPP captures. Measurement export to Health Connect is governed by explicit profile consent and record eligibility.

## Reporting a vulnerability

Use the private reporting instructions in [SECURITY.md](../SECURITY.md). Include app version, Android version, device model and redacted diagnostic stages. Remove KL, account credentials, health data, stable BLE identifiers, databases and raw captures before sharing.
