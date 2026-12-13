# Public source preparation audit

**Prepared:** 2026-12-13<br>
**Project snapshot:** Withings Bridge Open Source Edition 2.0.1 (versionCode 8)<br>
**State:** local staged review only; nothing was created on GitHub or pushed.

## Copy and exclusions

The source directory had no `.git` directory, and its parent was not a Git repository. The public copy therefore starts with a new Git history; there was no prior project history available to inspect. The original source project was not modified.

The copy contains the Kotlin/Compose source, Android resources and manifest, Gradle wrapper/configuration, unit and instrumented tests, documentation, MIT license, and both app logo assets. The staged tree contains 87 files: 84 copied from the source snapshot plus this audit, the dependency-license report, and the staged-file manifest.

Excluded from the copy:

- `.android-build-home/`, `.gradle/`, `.gradle-build-home/`, `.kotlin/`, `build/`, and `app/build/`: local tool caches and generated build output.
- `local.properties`: machine-local Android SDK configuration.
- `GRAFIKA/interfejs1.png` and `GRAFIKA/interfejs2.png`: design references with unverified redistribution rights.
- Signing keys, APK/AAB, database, log, CSV, and private capture file patterns are excluded by the copy filter and `.gitignore`; none were copied.

## Secret and privacy scan

`gitleaks`, `trufflehog`, and `detect-secrets` were not available in the environment. A local pattern and content scan was used instead; it reports file paths and categories only and does not print suspected values. No production credentials, account tokens, personal measurement exports, private logs, databases, or signing material were identified in the copied files.

The source tests contained hard-coded key-shaped test text and placeholder Bluetooth addresses. In the public copy only, those fixtures were replaced with generated synthetic KL text and a reserved synthetic test address; the original project was left untouched. No KL or advertising payload is included in diagnostics or this report.

The final staged scan covered 80 text files. It found no secret-like assignment, literal Bluetooth address, Windows absolute path, or email address, and no excluded file types are tracked. Thirteen files contain exact 32-character quoted strings; these were reviewed as service/UUID/status/resource/dependency identifiers, not KL values. The test KL fixtures are generated expressions rather than hard-coded 32-character strings.

The custom scan is not equivalent to a dedicated secret scanner. Because the source had no Git history, historical secret scanning was not possible. Review the final staged content and run a dedicated scanner before publication if one becomes available.

## Verification status

The README records the last known validation results for the 2.0.1 working copy and marks which device checks came from earlier version 1.0.4. Tests and builds were not rerun during this source-copy preparation. The instrumented-test sources compiled in the prior recorded validation, but connected instrumented execution was not run. Physical WBS13, automatic background sync, and Health Connect results for 1.0.4 are historical user-reported results, not claims that 2.0.1 was revalidated on a physical device.

## License review

The exact transitive inventory and per-artifact license evidence are in [`DEPENDENCY_LICENSE_REPORT.csv`](DEPENDENCY_LICENSE_REPORT.csv). Gradle dependency resolution succeeded for all listed configurations. The source-only repository does not include application binaries or vendored dependencies. Before distributing a binary, review notices against the exact APK/AAB and include required license texts.

## Git and publication

The destination is a fresh local repository on branch `main`, with files staged for review and no remote configured. The proposed first commit message is:

The complete staged path list is recorded in [`PUBLIC_FILE_MANIFEST.txt`](PUBLIC_FILE_MANIFEST.txt).

```text
Prepare Withings Bridge Open Source Edition 2.0.1
```

GitHub CLI was not available. No GitHub repository was created, no remote was added, and no push was performed. After review and explicit authorization, create the public repository and push the staged `main` branch. For example, once the owner name is known and the repository has been created:

```powershell
git remote add origin 'https://github.com/<OWNER>/WithingsBridge.git'
git push -u origin main
```

## Update for 2.1.0

- Branch `work/perplexity-audit-2.1` was created from the 2.0.1 commit with a backup branch at the same commit. `main` was not modified.
- No new third-party dependency was added. The only build changes are Room schema export, the schema directory for androidTest assets, `versionCode 9` and `versionName 2.1.0`.
- No secrets were added. Test fixtures use generated or reserved synthetic values.
- No dedicated secret scanner was run on this change. No build, unit test or instrumented test was executed. Run them and a secret scanner before any release.
