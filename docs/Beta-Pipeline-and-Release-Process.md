# Beta Pipeline & Release Process

This document outlines the architecture, branch promotion mechanics, semantic version coding, and signing workflow for pre-production beta releases in TigerPlayer.

---

## 1. Pipeline Architecture & Branch Topology

TigerPlayer uses a three-tier branch lifecycle:

```
[sandbox/experimentation]
         │
         │  (Promotion: .github/workflows/promote-to-beta.yml or PR)
         ▼
     [beta] ────► Quality Gates (android-ci.yml, security.yml)
         │  ────► Beta Production Release (.github/workflows/beta-release.yml)
         │        • Calculates monotonic versionCode & versionName
         │        • Builds FOSS & Full Release APKs + AAB
         │        • Signs with official release key (v2 scheme)
         │        • Verifies SHA-256 certificate fingerprint
         │        • Publishes GitHub Pre-Release with SBOM & Checksums
         │
         │  (Hardened Promotion: PR to master)
         ▼
     [master] ──► Production Release (v* tags)
```

### Roles of Branches:
1. **`sandbox/experimentation`**: Staging ground for exploratory adjustments, DSP spikes, and UI/UX experiments (Issue #269). Fast iteration without blocking master.
2. **`beta`**: Pre-production staging branch. Houses candidate features undergoing stabilization and external tester validation.
3. **`master`**: Protected production branch. Direct pushes are disabled; all merges require passing CI checks and PR reviews.

---

## 2. Beta Version Coding Specification

Android OS and Google Play require that `versionCode` is a positive 32-bit integer ($1 \le \text{versionCode} \le 2{,}147{,}483{,}647$) that strictly increases with every installed APK.

To ensure beta builds can be continuously updated by testers and cleanly superseded by official production releases, TigerPlayer employs the **SemVer Multiplier Formula**:

$$\text{versionCode} = \text{MAJOR} \times 1{,}000{,}000 + \text{MINOR} \times 10{,}000 + \text{PATCH} \times 100 + \text{BUILD\_INDEX}$$

- For candidate betas (`-beta.X`), `BUILD_INDEX` is in `01..89`.
- For stable releases, `BUILD_INDEX` is `90` (with hotfixes `.1..9` occupying `91..99`).
- **Unified Monotonic Scheme (issues #470, #551):**
  - Historical exceptions preserved: `2.9.1` → `2090199`, `2.2.0-beta.20..23` → `2020011 + betaNum`, `2.2.0-beta.24..98` → `2090200 + betaNum` (`< 2090299`), `2.2.0` → `2090299`.
  - For `2.9.x` with `patch >= 2`, the patch slot shifts by `+1` so codes stay strictly above the `2090200..2090299` range (e.g., `2.9.2-beta.1` → `2090301`, `2.9.2` → `2090390`).

### Example Progression:

| Release Phase | Tag / Version Name | Calculated `versionCode` | Android Upgrade Compatibility |
| :--- | :--- | :--- | :--- |
| **Legacy Baseline** | `v2.1.5` | `6` | Installed baseline |
| **Production v2.1.9** | `v2.1.9` | `2020030` | Historical `v2.1.x` ceiling |
| **Beta 20–23** | `v2.2.0-beta.20` | `2020031` | Preserved historical exception |
| **Production v2.9.1** | `v2.9.1` | `2090199` | Preserved historical exception |
| **Beta 24–27** | `v2.2.0-beta.27` | `2090227` | Monotonic floor for future betas |
| **Production v2.2.0** | `v2.2.0` | `2090299` | Preserved historical exception |
| **Beta v2.9.2-beta.1** | `v2.9.2-beta.1` | `2090301` | Shifts `2.9.x` patch (`+1`) above `2090299` |
| **Production v2.9.2** | `v2.9.2` | `2090390` | Supersedes all prior betas and `v2.9.1` |
| **Future Production** | `v2.10.0` | `2100090` | Monotonically supersedes `v2.9.x` |

In Gradle (`app/build.gradle.kts`), version codes and names can be injected via:
- Gradle CLI properties: `-PVERSION_CODE=2090390 -PVERSION_NAME=2.9.2`
- Environment variables: `BETA_VERSION_CODE` / `VERSION_CODE` and `BETA_VERSION_NAME` / `VERSION_NAME`
- Automatic dynamic derivation in `app/build.gradle.kts` using `calculateVersionCode(...)` (verified by `VersionCodeCalculationTest`).

---

## 3. Promoting Changes: Sandbox to Beta

Promotion from `sandbox/experimentation` to `beta` is automated via GitHub Actions:

### Automated Promotion via GitHub Actions
1. Navigate to **Actions** $\rightarrow$ **Promote to Beta** (`promote-to-beta.yml`).
2. Click **Run workflow**.
3. Options:
   - `source_branch`: `sandbox/experimentation` (default)
   - `target_branch`: `beta` (default)
   - `auto_merge`: `false` (creates/updates PR for review) or `true` (fast-forward merges if tests pass).

### Manual Promotion via Git CLI
```powershell
git fetch origin
git checkout beta
git merge origin/sandbox/experimentation
git push origin beta
```

---

## 4. Beta Production Release Workflow

The workflow `.github/workflows/beta-release.yml` triggers automatically on:
- Pushing new commits to the `beta` branch.
- Pushing a beta tag matching `v*-beta*` (e.g. `git tag v2.2.0-beta.1 && git push origin v2.2.0-beta.1`).
- Manual trigger via **Run workflow** (`workflow_dispatch`).

### Security & Signing Guardrails:
1. **Keystore Integrity**: Decodes `RELEASE_KEYSTORE_B64` into a temporary `release.keystore`.
2. **Certificate Verification**: Extracts the alias matching expected SHA-256 fingerprint:
   ```
   0aabbc79e9db6666f1f814487d5607865f2fc643ca940217ff941947c0fb0c9b
   ```
3. **Signature Scheme**: Uses `apksigner` enforcing `--v1-signing-enabled false --v2-signing-enabled true`.
4. **Post-Sign Audit**: Re-verifies the signed APKs with `apksigner verify --verbose --print-certs` before publishing.
5. **Leak Prevention**: Executes `rm -f release.keystore` in an `always()` cleanup step.

---

## 5. Artifact Distribution

Each published Beta release creates a **GitHub Pre-Release** containing:
- `TigerPlayer-<version>-full-signed.apk`: Sideloadable APK including Spotify App Remote.
- `TigerPlayer-<version>-foss-signed.apk`: Fully open-source sideloadable APK with zero proprietary binaries.
- `TigerPlayer-<version>-full.aab`: Distributable Android App Bundle.
- `SHA256SUMS-beta-signed.txt`: Cryptographic checksums of all signed assets.
- `tigerplayer-beta-sbom.spdx.json`: SPDX-compliant Software Bill of Materials.
