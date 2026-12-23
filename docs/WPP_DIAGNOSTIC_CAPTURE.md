# WPP diagnostic capture

## Purpose and scope

This feature collects an evidence-preserving copy of the Withings Body Smart WBS13 stored-measurement response so that the original WPP bytes can be examined outside the application. It is an observation facility only. It does not change the WPP handshake, KL authentication, BLE framing, measurement decoding rules, metric calculations, profile assignment, or the Health Connect / Samsung Health export pipeline.

The capture is deliberately limited to a completed stored-list transaction:

1. The existing BLE session has completed its normal WPP authentication.
2. The complete stored-list response has been received.
3. The current parser has successfully processed the response and observed the T_NULL terminator.
4. The user had explicitly enabled WPP capture before the capture is scheduled.

A response that fails the existing outer TLV framing checks or does not end with T_NULL is not considered a completed stored-list response and is not captured. A malformed payload inside a structurally valid TLV is retained in the raw response bytes even when the current parser cannot decode its semantics.

## Consent, privacy and retention

- Capture is OFF by default. It is enabled only by the switch in Settings → BLE diagnostics.
- The capture contains the original stored-list WPP payloads in their received order. The payloads may include measurements, scale user IDs and undocumented protocol fields.
- The capture does not include BLE handshake traffic, challenge/response data, KL material, account credentials, tokens, Bluetooth addresses, or general BLE notifications.
- Raw payload bytes are not written to ordinary diagnostic logs.
- The archive is stored as one latest file under the application's private noBackupFilesDir/wpp-diagnostics/ directory. It is excluded from Android backup.
- The local archive is encrypted with AES-256-GCM using an Android Keystore key. Nothing is uploaded automatically.
- Turning capture off prevents future captures. It does not delete an existing archive; that archive remains available for an explicit export.
- A capture may be replaced by a later successful capture while the opt-in remains enabled. Only one latest capture is retained.
- If the local Keystore key is missing or permanently unavailable, the application reports the problem and does not silently generate a replacement key or overwrite the existing archive. The existing file is preserved, but its contents may no longer be recoverable on that device.
- Export is a separate, explicit user action through Android's Storage Access Framework. The exported archive is encrypted again with a user-selected passphrase of at least 12 characters. The passphrase is not stored. Keep it separately from the .wppx file.
- The decrypted JSON is sensitive. Do not publish it in issue trackers, public repositories, chats or other shared locations without first removing private measurement and scale-user data.

## Completeness metadata

The capture records:

- capture timestamp in Unix epoch milliseconds;
- expected stored-measurement count reported by the scale when reliable and non-negative (-1 represents unavailable in the portable plaintext format; negative status values are normalized to this sentinel);
- actual number of parsed measurement records;
- response-wide number of structurally parsed TLV objects;
- number of original response payloads;
- each original payload, byte-for-byte, in received order.

Completeness is diagnostic only:

| Result | Meaning |
|---|---|
| match | A non-negative scale-reported expected count equals the parsed record count |
| mismatch | A non-negative expected count differs from the parsed record count |
| unknown | No reliable non-negative expected count is available |

A mismatch never rejects measurements, changes synchronization state, or modifies the data sent to Health Connect or Samsung Health.

## WPPD v1 — encrypted local archive

All multi-byte integer fields are big-endian.

| Offset | Size | Description |
|---:|---:|---|
| 0 | 5 bytes | ASCII WPPD followed by version byte 01 |
| 5 | 12 bytes | Random AES-GCM IV |
| 17 | remaining | AES-256-GCM ciphertext followed by the 16-byte authentication tag |

The complete five-byte header is supplied as AES-GCM additional authenticated data (AAD). The AES-256 key is generated in Android Keystore under alias withings_bridge_wpp_capture_v1; it is not exported from the device.

The encrypted plaintext is the binary capture payload described below. The local archive is written with AtomicFile. Defensive limits are 2 MiB of raw response payload bytes and 4096 payload entries.

## WPPX v1 — portable encrypted export

All multi-byte integer fields are big-endian.

| Offset | Size | Description |
|---:|---:|---|
| 0 | 5 bytes | ASCII WPPX followed by version byte 01 |
| 5 | 16 bytes | Random PBKDF2 salt |
| 21 | 12 bytes | Random AES-GCM IV |
| 33 | remaining | AES-256-GCM ciphertext followed by the 16-byte authentication tag |

Key derivation and authentication:

- PBKDF2-HMAC-SHA256;
- 310,000 iterations;
- 256-bit derived AES key;
- random 16-byte salt;
- random 12-byte IV;
- 128-bit GCM authentication tag;
- AAD is the complete 33-byte prefix (header + salt + IV).

The passphrase must contain at least 12 characters. It is requested at export time, is not embedded in the archive and is cleared from the app-side character array after the attempt.

## Decrypted payload — binary format version 1

All multi-byte integer fields are big-endian. This structure is encrypted inside both WPPD and WPPX containers.

| Field | Type | Description |
|---|---|---|
| formatVersion | int32 | 1 |
| capturedAtEpochMillis | int64 | Capture timestamp |
| expectedMeasurementCount | int32 | Scale-reported count; -1 means unavailable |
| parsedMeasurementCount | int32 | Number of parsed measurement records |
| tlvObjectCount | int32 | Number of structurally parsed TLV objects in the whole response |
| payloadCount | int32 | Number of original stored-list payloads |
| repeated payload | int32 length + bytes | Original WPP payload bytes, including TLV headers and values |

Payload bytes are preserved without parser normalization or re-encoding. The binary format does not replace unknown TLV IDs, reorder objects, or infer measurement associations.

## Desktop decoder

Use Python 3 on a trusted computer. Install the only third-party dependency:

    py -m pip install cryptography

From the repository root, decrypt an export:

    py tools/decrypt_wpp_capture.py .\withings-bridge-wpp-capture.wppx

The script prompts for the passphrase using getpass; the passphrase is not a command-line argument. It creates withings-bridge-wpp-capture.json next to the archive. Existing output files are never overwritten. The JSON contains capture metadata and every original payload as a hexadecimal string.

The decoder validates the WPPX header/version, file-size limits, AES-GCM authentication tag, inner payload version, payload count and lengths, aggregate raw-payload limit, and absence of trailing bytes. A wrong passphrase and a modified ciphertext both fail authentication; AES-GCM cannot distinguish those two cases.

Run the decoder tests from the repository root:

    py -m pip install cryptography
    py -m unittest discover -s tools/tests -v

## Parser and Room persistence boundaries

ParsedMeasurements.rawObjects is an in-memory response-wide index containing the structurally delimited TLV objects in wire order, with payload index and header offset. Per-record WppMeasurement.rawObjects remains a conservative view that does not assign unknown objects to values without evidence.

The complete response-wide raw index and original payload archive are not persisted in Room. The existing measurements.wppDiagnostics field remains the reduced, formatted per-record audit string selected by the current mapper. It is not a substitute for the encrypted raw capture. No Room schema change is required for this feature; the existing schema version 9 and migration 8→9 remain unchanged.
