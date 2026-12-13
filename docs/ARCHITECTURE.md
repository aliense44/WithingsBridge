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
| `health` | Health Connect reads/writes, export eligibility, consent and WorkManager jobs |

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

Room database `withings_bridge.db` remains schema version 3. Migrations 1→2 and 2→3 are kept intact; this UI/architecture work does not require a schema change. No destructive migration or database deletion is configured. Local setup completion and BLE preferences are stored separately from measurement rows. KL is encrypted in SharedPreferences and the AES key is held by Android Keystore; it is not stored in Room.

## Health Connect and profiles

WPP exposes numeric source IDs, not user display names. The user maps an unambiguous source ID to a locally named profile. Guests and unknown/ambiguous IDs stay unassigned. Historical assignments are preserved on resync unless the user explicitly applies a mapping to existing rows. Export consent remains separate from BLE read access.

## Known boundaries

- Physical verification in this repository is limited to WBS13 on Android devices tested by the maintainer.
- Health Connect is optional and its installed provider/permissions affect integration test availability.
- BLE background delivery and vendor battery policies require device-level testing; an accepted Android scan registration is not proof of an advertisement callback.
- The current scale integration is BLE GATT/WPP. Bluetooth Classic is not implemented.
