# Compatibility audit: 2.3.5 (19) → 2.4.0 (20)

Audit date: 2026-12-28

## References inspected

- Current `main`: `fb3bf4d6586201ca77e1446c74953f06c9379498` (2.4.0, versionCode 20).
- Candidate 2.3.5 source A: `feature/wpp-diagnostic-capture`, `b4a38cdbe3a77b6ca2e4dead1c9e71378d43d096` (2.3.5, versionCode 19; commit 2026-12-19).
- Candidate 2.3.5 source B: `feature/wpp-diagnostic-capture-2.3.4`, `d2069383a6abb7e28b3baecb6db797ff8b2324b2` (2.3.5, versionCode 19; commit 2026-12-20).

There is no `2.3.5` release tag in the repository. Two different branch heads both declare the same app version and versionCode. Without the exact old APK or its source commit SHA, it is not possible to prove which branch produced the previously installed APK. The audit therefore treats both branch heads as candidate baselines.

## Structural source comparison

- Every tracked file path present in candidate A is also present in `main`; no candidate-A-only path was found.
- Every tracked file path present in candidate B is also present in `main`; no candidate-B-only path was found.
- `main` contains additional source, test, migration and tooling paths beyond both candidates.
- Key declaration inventories were checked in the database, measurement repository, CSV/JSON, activity preferences, app UI, ViewModel, setup wizard and WPP-related source. The checked public/internal declarations were not missing from `main`; some implementations were refactored or extended.

This is strong source-tree evidence that 2.4.0 incorporates both candidate lines, but it does not prove that every interaction has been manually exercised on a physical device.

## Feature-by-feature result

| Area | Result in 2.4.0 main |
|---|---|
| BLE/WPP sync and profile mapping | Present. |
| WPP metadata decoding | Present: AlgorithmVersion, AlgoParam, StoredMeasureDataExtendPos, group FirmwareVersion, MeasureAttribut and raw TLV object retention are represented in the current parser. |
| WPP stored-list completeness | Present through the dedicated completeness helper and regression tests. |
| WPP diagnostics capture | Present through WppDiagnosticCaptureStore and the BridgeViewModel/UI integration. |
| Encrypted WPPX export / decoder | Present. WPPX export uses AES-GCM with a password-derived key using PBKDF2-HMAC-SHA256; the Python decoder and its tests are present. |
| Room schema / migration | Current database schema is 9 and includes the 8→9 migration and migration tests. |
| CSV/JSON measurement import/export | Present in main. Imported measurement rows are treated as local-only, not automatically exported to Health Connect. |
| Reference indicators | Present and expanded in main, including profile/demographic-aware evidence and research limitations. |
| Health Connect activity context | Present, with source discovery, per-profile mappings, independent STEPS/EXERCISE handling and activity summaries. |
| Encrypted portable backup | Present. Includes configuration, measurement history, deletion markers and optional KL; supports RESTORE and MERGE. Room writes are transactional, with separate handling for the Android Keystore KL secret. |
| Restore during first-run onboarding | Present in main. The welcome step offers backup restore; the flow asks for the password and optionally KL, then launches the existing portable-backup importer. |
| Legacy configuration JSON import | Present. The Settings UI retains a legacy configuration import path for older JSON backups. |

## Compatibility note: legacy config-only JSON export

Candidate A exposes a standalone configuration-only JSON export action through Settings and `BridgeViewModel.exportConfiguration()`. Current `main` no longer exposes that action: the ViewModel/UI use the newer encrypted full portable backup instead. The underlying `ConfigurationBackupStore.export()` method still exists, and legacy JSON import is retained.

Candidate B does not expose the same standalone config-only export action. Because the repository has two different 2.3.5/versionCode 19 source heads, this is a confirmed difference between candidate A and current main, but it is not possible to prove that the user's old APK included it without identifying the APK's source commit. The encrypted portable backup is broader and safer, but it is not byte-for-byte or workflow-identical to the old config-only export.

## Build and verification status

The user reports that the clean `main` clone built, installed and launched successfully. The executed Gradle task set was:

- `:app:testDebugUnitTest`
- `:app:lintDebug`
- `:app:compileDebugAndroidTestKotlin`
- `:app:assembleDebug`

The Android test source compilation is not the same as running instrumented tests on a device. No connected-device migration test or backup restore acceptance test is recorded in this audit. The Python WPPX decoder unit tests are present in the repository workflow but were not part of the user's reported Gradle command.

## Conclusion

The current 2.4.0 `main` is a source-tree superset of both discovered 2.3.5/versionCode 19 candidates. No old-only source file paths were found. The principal potential UI-level compatibility difference is the standalone legacy configuration-only JSON export available in candidate A but not exposed in current main; the newer encrypted portable backup replaces most of its practical use, while old JSON import remains supported.

Do not delete old working directories or branches until:
1. the exact source baseline for the previously installed 2.3.5 APK has been identified, or the two candidate branches have been accepted as the complete comparison scope;
2. the standalone config-only export decision has been made;
3. portable backup restore and WPP diagnostics have passed the desired device-level acceptance checks.
