# unKeys — Project Guidelines

## Release vs Dev Builds

Release and test (dev) builds are **separate Android applications** that must always be able to coexist side-by-side on the same device:

| Build | `applicationId` | App / IME Label | Purpose | Published? |
| --- | --- | --- | --- | --- |
| `release` | `com.unkeys` | `unKeys` | Production app signed with `keystore.properties` | **Yes** — GitHub Releases via `publish-apk.ps1` |
| `debug` | `com.unkeys.dev` | `unKeys Dev` | Local testing build (`applicationIdSuffix = ".dev"`, `versionNameSuffix = "-dev"`) | **Never** |

### Rules

1. **Never publish `debug` / `unKeys Dev` builds** to GitHub Releases, Pages, or any public update channel. Only `app/build/outputs/apk/release/app-release.apk` (renamed to `unkeys-<versionName>.apk` by `publish-apk.ps1`) is allowed in releases.
2. **Keep `debug` isolated as a separate app**:
   - Preserve `applicationIdSuffix = ".dev"` and `versionNameSuffix = "-dev"` in `app/build.gradle.kts`.
   - Keep `unKeys Dev` label overrides in `app/src/debug/res/values/strings.xml` and `app/src/debug/res/values-ru/strings.xml` (and add other qualifiers if needed).
   - Keep `FileProvider` authority parameterized with `${applicationId}.fileprovider` so release and dev do not collide.
3. **Preserve smooth in-app updates for `release` (`com.unkeys`)**:
   - Never change `applicationId` (`com.unkeys`) or the release signing key in `keystore.properties`.
   - Always bump `versionCode` (integer) and `versionName` (semver, e.g. `1.1.0`) in `app/build.gradle.kts` before publishing a release.
   - Publish releases with tag `v<versionName>` and asset `unkeys-<versionName>.apk` using `publish-apk.ps1` so `AppUpdater` detects the update and verifies its SHA-256 digest cleanly.
   - Do not treat `-dev` builds as production releases or overwrite `--latest` with a test build.
4. **Do not commit** unless explicitly asked. Test changes in `unKeys Dev` (`assembleDebug`) first.
