---
applyTo: '**/*.gradle.kts,**/libs.versions.toml,**/gradle.properties,**/proguard-rules.pro'
---

# Build & Dependency Guidelines

## Version catalog is the single source of truth

All dependencies and plugin versions live in `gradle/libs.versions.toml`.

```kotlin
// Correct
implementation(libs.androidx.media3.exoplayer)

// Never
implementation("androidx.media3:media3-exoplayer:1.4.1")
```

Add a `[versions]` entry, then a `[libraries]` alias referencing it. Do not inline a version string
in `build.gradle.kts`.

## Do not reintroduce resolution-strategy workarounds

The legacy workaround that force-pinned the Kotlin stdlib across configurations to satisfy an
alpha dependency (`androidx.compose.remote.creation`) has been decommissioned and removed (issue #75).

- Do not add `configurations.all { resolutionStrategy { force(...) } }` entries.
- Do not add dependencies requiring forced stdlib or compiler workarounds.
- Rely on version catalog declarations and standard Gradle dependency resolution.

## Secrets

- Secrets are read from root `secrets.properties` into `BuildConfig` fields. The file is gitignored
  and must never be committed, printed, or echoed.
- Never add a `buildConfigField` containing a **client secret** or any credential that must stay
  confidential. Anything in `BuildConfig` is trivially extractable from the APK (issue #46).
  API keys that are merely rate-limiting identifiers are acceptable; authentication secrets are not.
- The build succeeds without `secrets.properties` using placeholder values, so a green build does
  **not** prove cloud integrations work. Verify those on device.

## Versioning

- `versionCode` must increase monotonically and never regress. SemVer-derived computation enforces
  a monotonic floor past `v2.9.1` (`2090199`): `2.2.0-beta.24+` resolves to `2090200 + betaNum`
  (strictly below the `2090299` stable floor).
- `applicationId` is `com.tigerplayer` (migrated from `com.example.tigerplayer`; issue `#45` closed).

## Release configuration

- Keep `isMinifyEnabled` and `isShrinkResources` enabled for release.
- Any new library using reflection, serialization, or JNI needs matching `proguard-rules.pro` keep
  rules. Verify with an actual `assembleRelease` install — R8 problems do not appear in debug builds.
- Never commit signing credentials. Keystore paths and passwords come from environment variables or
  an untracked `keystore.properties`.

## Adding a dependency — checklist

- [ ] Actually necessary; not duplicating something already present
- [ ] Declared in `libs.versions.toml`
- [ ] Stable release, not alpha/beta, unless justified in the PR description
- [ ] Actively maintained; no vendored binaries (the Spotify `.aar` is a liability, not a template)
- [ ] License compatible with the project
- [ ] Does not require a new `force(...)`
- [ ] ProGuard rules added if needed
- [ ] Release build verified

## Do not touch

`app/build/`, `build/`, `.gradle/`, `app/release/` — generated output. Note that `.gitignore` has
been polluted with thousands of individual generated paths; do not add more. Prefer directory
patterns.

