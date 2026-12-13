# Security policy

## Reporting

Please report vulnerabilities privately to the repository maintainer through the repository’s private security-advisory feature once a public repository exists. Do not open a public issue containing exploit details or personal data. Until then, contact the maintainer through a channel agreed with the project owner; no public endpoint is configured by this working copy.

## Never include

- KL, KL fragments, Withings password, access/refresh tokens or pairing codes.
- Room database files or exports containing measurements and profile names.
- Raw WPP frames, complete BLE advertisements, stable private device identifiers or unredacted logs.

Share only the app version, Android version, device model and minimal redacted event stages needed to reproduce the issue. This project has no automated crash reporting or telemetry.

## Scope

The application handles local health measurements and a device association secret. Reports are in scope for secret disclosure, unauthorized export, incorrect profile assignment, data loss, BLE/WPP authentication flaws and background receiver/work abuse.
