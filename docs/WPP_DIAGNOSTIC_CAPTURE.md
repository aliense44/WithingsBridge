# WPP diagnostic capture

## Consent and data handling

- Capture is disabled by default.
- The user must enable it in Settings → BLE diagnostics.
- Only a completed, post-authentication stored-measurement response is captured. General BLE notifications, pairing traffic, probe challenges, challenge responses, KL, account keys, Bluetooth addresses and device identifiers are not passed to the capture store.
- The archive contains raw WPP TLV payloads, capture timestamp, scale-reported stored-measurement count (or -1 when unavailable), parsed record count, TLV object count and payload count. Raw TLVs can contain sensitive measurements and scale user identifiers.
- One latest archive is retained in the app's no-backup directory. It is encrypted at rest with AES-256-GCM using a non-exportable Android Keystore key.
- Nothing is uploaded. Export requires a separate explicit user action.
- Export is encrypted again with a user-supplied passphrase. The passphrase must be at least 12 characters, is not persisted, and is cleared from the app-side character array after the export attempt. Share the passphrase separately from the archive.

## At-rest container: WPPD v1

All integers are big-endian.

| Offset | Size | Description |
|---:|---:|---|
| 0 | 5 | ASCII `WPPD` + version byte `01` |
| 5 | 12 | Random AES-GCM IV |
| 17 | remaining | AES-256-GCM ciphertext followed by the 16-byte authentication tag |

AAD is the complete 5-byte header. The key alias is `withings_bridge_wpp_capture_v1` in Android Keystore. The key is not exportable.

## Portable export: WPPX v1

All integers are big-endian.

| Offset | Size | Description |
|---:|---:|---|
| 0 | 5 | ASCII `WPPX` + version byte `01` |
| 5 | 16 | Random PBKDF2 salt |
| 21 | 12 | Random AES-GCM IV |
| 33 | remaining | AES-256-GCM ciphertext followed by the 16-byte authentication tag |

Key derivation:
- PBKDF2-HMAC-SHA-256
- 310,000 iterations
- 256-bit output
- AAD is bytes 0–32 (header + salt + IV)

The passphrase is never stored in the archive. The exported archive can be decrypted off-device with the passphrase.

## Decrypted payload format: binary v1

All integers are big-endian.

| Field | Type | Description |
|---|---|---|
| formatVersion | uint32 | Currently 1 |
| capturedAtEpochMillis | int64 | Capture time |
| expectedMeasurementCount | int32 | Scale count, or -1 if unavailable |
| parsedMeasurementCount | int32 | Number of parsed measurement records |
| tlvObjectCount | int32 | Number of TLV objects parsed |
| payloadCount | int32 | Number of stored-list WPP payloads |
| repeated payload | uint32 length + bytes | Original WPP payload bytes, including TLV headers and values |

The payloads are captured before interpretation and remain in their original stored-list order. No TLV object IDs or measurement-value IDs are rewritten in the archive.

## Decrypting an exported archive

On a trusted computer with Python 3:

```powershell
py -m pip install cryptography
py tools/decrypt_wpp_capture.py .\withings-bridge-wpp-capture.wppx
```

The script prompts for the passphrase and writes a JSON file containing the session metadata and each original payload
as hexadecimal. Do not post the plaintext JSON publicly; it contains raw measurement and scale-user data.
