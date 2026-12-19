# Build and verification

Use JDK 17, Gradle 8.7, Android SDK platform 34 and build tools 34.0.0. Set ANDROID_HOME to your SDK directory. Use an installed Gradle distribution or create a local wrapper. Signing files are intentionally excluded.

```sh
gradle clean testDebugUnitTest lintDebug assembleRelease
gradle assembleDebug
python3 scripts/check_apk.py app/build/outputs/apk/release/app-release-unsigned.apk
```

The debug APK is under app/build/outputs/apk/debug. Use Android Studio or apksigner with a private key to sign your own release. Run the packaging check again on the signed file.

```sh
apksigner verify --verbose --print-certs my-release.apk
zipalign -c 4 my-release.apk
python3 scripts/check_apk.py my-release.apk
```

## Alpha 2 verification

The 10 original JVM tests and six Robolectric cases pass. The new tests exercise the copy button with a synthetic device code on API 26, 28 and 33. They check that displaying a code leaves the clipboard alone, a tap writes just the displayed code with the sensitive flag, feedback is appropriate for the API level, and obsolete or canceled buttons cannot overwrite the clipboard. The clipboard tests use only JVM fixtures. No real device or login is involved. First test runs require access to Maven Central.

The release uses version code 2 and the Alpha 1 signing certificate. The application still downloads each CLI only on explicit installation. The APK packaging guard, signature and alignment checks pass.

## Alpha 1 evidence and limitations

- Ten JVM tests cover clean-device update behavior, npm signatures and tampering, truncated updates, version ordering, archive and symlink handling, rejected approvals, device authorization correlation, completion states and input filtering.
- Lint reported no errors. The legacy target is intentional and scoped to sideloading. The free-space check conservatively excludes reclaimable caches and produces one warning.
- Linux ARM64 smoke testing used the Termux PRoot 5.1.107.105 source compiled for Linux, the pinned ARM64 loader and the same Debian subset. npm payload verification, extraction and version probes passed for Codex 0.179.0, Claude Code 2.1.353 and OpenCode 1.19.6. Only the requested native tools and a Codex helper are extracted. The complete desktop packages are not installed.
- Codex app-server initialized and listed a catalog. A test-only loopback fixture with a synthetic account and streamed response returned the expected text. No live login, subscription or paid inference was tested. The fixture is outside the APK. The app requests read-only operation and disables several tools. Codex can still describe internal capabilities to the model. Never assume tool filtering is a sandbox.
- No physical Android run or independent external code review has been completed. Before production use, check first-launch network silence, manual installation, launch, login and logout, system browser return, update interruption and rollback, charging constraints, fresh install with scheduling enabled, cancellation, caller identity, denial and result review on real devices. Test a second app with sharing disabled. Never use a production key for a smoke test.

## Distribution

Android 10 [changed execution rules](https://developer.android.com/about/versions/10/behavior-changes-10). This alpha uses target 28 to run downloaded executables in private app storage and is intended for sideloading only. Android may show a compatibility warning or reject execution. Do not disable platform safeguards. Only the Android app source is licensed under MIT. Source and release assets must not bundle downloaded CLIs, Linux artifacts, test credentials, signing keys or machine-specific configuration.
