# Dependency and source-provenance review

## Application source

The Kotlin implementation in this project is the independent Android code developed in the Withings Bridge project. It does not contain copied implementation files from the protocol-reference repositories below. Their public descriptions are used for interoperability research; no copied code is licensed under the ESPHome project's noncommercial license.

| Reference | License observed | Use in this project |
| --- | --- | --- |
| [pierosavi/withings-local](https://github.com/pierosavi/withings-local) | MIT | Protocol and behavior reference only; no source files copied |
| [NavistAuLabs/esphome-withings-wpp](https://github.com/NavistAuLabs/esphome-withings-wpp) | PolyForm Noncommercial 1.0.0 | Read-only protocol/behavior reference; no code or scripts copied |

The reference images `interfejs1.png` and `interfejs2.png` were omitted from this public copy because redistribution rights were not established. `GRAFIKA/LOGO.png` and the app's `bridge_logo.png` are the author-supplied Withings Bridge artwork, not Withings marks.

Because PolyForm Noncommercial restricts commercial use, code from that repository must not be copied into this project unless a separate compatible permission is obtained. WPP facts and protocol observations are not presented as copied implementation.

## Dependency license report

The exact-version inventory is in [`DEPENDENCY_LICENSE_REPORT.csv`](DEPENDENCY_LICENSE_REPORT.csv). It was generated from the Gradle-resolved dependency trees for the release runtime, debug unit-test runtime, debug instrumented-test runtime, KSP plugin classpath, and a temporary buildscript classpath containing the exact Android Gradle Plugin, Kotlin Gradle Plugin/Compose plugin, and KSP implementation versions declared by this project. The toolchain classpath report resolved offline from the project's Gradle cache.

The combined inventory contains 271 distinct Maven coordinates and 420 coordinate/scope entries, plus the Gradle plugin marker coordinates and Gradle wrapper distribution. License evidence is recorded per artifact: cached Maven POM, JAR `Bundle-License` manifest, or the upstream project license where the POM did not declare a license. The 25 artifacts without a POM license entry were cross-checked against those upstream sources rather than left as unknown. Some toolchain-only dependencies declare multiple alternatives, including JNA's LGPL-2.1 or Apache-2.0 option; these are build tools and are not packaged into the app.

The report includes application and build-tool dependencies, not only direct declarations. Dependencies are resolved from the Gradle files and wrapper in this source snapshot. It does not include the Android SDK, JDK, operating system, or Gradle distribution's own internal libraries beyond the wrapper distribution license.

## Notices and distribution

This repository contains source, tests, documentation, and the author-supplied logo; it does not contain a built APK/AAB or vendored third-party dependency binaries or source. No third-party source files have been copied into the app. Before distributing an APK/AAB, generate and review binary-level notices for the exact release artifact and include any required third-party notices and license texts. The MIT license for this project does not replace dependency licenses.

## Project license choice

The project uses MIT for its original application source: it permits reuse, modification and commercial distribution with a short notice and warranty disclaimer. It is compatible with the project's Apache-2.0 AndroidX/Kotlin ecosystem and the other permissive licenses recorded in the dependency report. MIT does not provide Apache-2.0's express patent grant or detailed contributor patent termination clauses. This license covers only code the project can license; it grants no rights to Withings marks, firmware, accounts, or third-party components.

No repository is published or pushed by this project task.

## 2.1.0 change

No dependency was added, removed or upgraded. Newly used APIs (`collectAsStateWithLifecycle`, `BackHandler`, text measurement in Canvas) come from artifacts already declared: `lifecycle-runtime-compose`, `activity-compose` and Compose UI. Unit tests still depend only on JUnit 4; the new tests avoid coroutine and mocking libraries.
