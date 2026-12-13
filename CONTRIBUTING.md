# Contributing

Thanks for helping improve Withings Bridge.

## Before opening an issue or pull request

- Do not attach KL, Withings passwords/tokens, databases, raw WPP frames, raw BLE captures, health measurements or unredacted stable identifiers.
- Include Android version, phone model, scale model/firmware if known, app version and a redacted diagnostic excerpt.
- State whether a device was physically tested. Do not claim support for hardware tested only in an emulator.

## Code changes

- Keep user data local and secrets out of logs, tests that use real data, build files and fixtures.
- Preserve Room data and migrations. Any schema change needs a non-destructive migration and an instrumented migration test.
- Preserve BLE/WPP challenge handling, stored-record parsing, deduplication and Health Connect consent unless a protocol-specific test demonstrates a defect.
- Do not infer a person from weight or other measurement values.
- Add synthetic unit tests for pure logic and device tests for Android APIs. Label physical hardware validation separately.
- Do not add a fake scale adapter or claim compatibility without a real adapter and evidence.

## Local checks

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

Use a private signing key outside the repository. Do not commit `local.properties`, app data, `secrets/`, captures, logs, APKs, keystores or signing configuration.

## License

By contributing, you agree that your contribution is provided under the project’s MIT License. Retain third-party copyright and license notices for any approved third-party material.
