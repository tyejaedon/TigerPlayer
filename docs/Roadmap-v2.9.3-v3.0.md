# TigerPlayer Roadmap — v2.9.3 → v3.0

Single-trunk roadmap on `master`, continuing the monotonic `2.9.x` `versionCode` scheme (`app/build.gradle.kts`). Supersedes the completed [`Roadmap-v2.1.1-v2.3.md`](./Roadmap-v2.1.1-v2.3.md).

> **Baseline:** `v2.9.2` (`versionCode = 2090390`) — shipped with `v2.2 Parity` (0 open) and `v2.9.2` (0 open).

---

## Structural Diagram

```mermaid
flowchart TD
    B["v2.9.2 (2090390) - Baseline"]

    subgraph M293["v2.9.3 (2090490) - Polish, Trust & Signal Path"]
        I73["#73 High-Risk Tests"]
        I76["#76 Code Hygiene"]
        I70["#70 Signal Path UI"]
    end

    subgraph M294["v2.9.4 (2090590) - Dynamic PEQ & Auto EQ"]
        I279["#279 Peak-Normalized Headroom"]
        I280["#280 Dynamic PEQ Engine"]
        I66["#66 Per-Device Auto EQ"]
    end

    subgraph M295["v2.9.5 (2090690) - Audiophile Output & Crossfade"]
        I278["#278 24-bit / Float32 PCM"]
        I67["#67 True Overlapping Crossfade"]
    end

    subgraph M296["v2.9.6 (2090790) - Sharing, Backup & Velocity"]
        I69["#69 Year in Review Export"]
        I150["#150 Encrypted Credential Backup"]
        I99["#99 CI Instrumentation Smoke"]
        I460["#460 Build Speed & Module Blueprint"]
    end

    G210["v2.10.0 (2100090) - Additive Features"]
    G300["v3.0.0 (3000090) - Modular / Breaking Leap"]

    B --> I73
    B --> I76
    B --> I70

    I73 --> I279
    I76 --> I279
    I279 --> I280
    I280 --> I66

    I280 --> I278
    I73 --> I67

    I70 --> I69
    I76 --> I150
    I76 --> I99
    I76 --> I460

    I278 --> G210
    I67 --> G210
    I69 --> G210
    I150 --> G210
    I99 --> G210

    I460 --> G300
    G210 --> G300
```

---

## Milestones & Low-Level Caveats

### `v2.9.3` — Polish, Trust & Signal Path (`2090490`)
- **#73** High-risk test coverage (queue serialization, reconnect, etc.)
  - *Caveat:* `MediaControllerManager` queue snapshots still use 18 positional fields — consider locking behavior with round-trip tests before touching the format.
- **#76** Code hygiene (dead branches, misleading comments, swallowed catches)
  - *Caveat:* Avoid opportunistic refactors; keep fixes minimal so DSP diffs stay readable.
- **#70** Signal path / bit-perfect indicator (Main + Cover Screen)
  - *Caveat:* `AdaptiveDspEngine.signalPathState` already exists (`#282`) — read via `collectAsStateWithLifecycle()` without adding locks on the audio thread.
- *Housekeeping:* Bump default `versionName` to `2.9.3`, keep F-Droid `fastlane/metadata` changelogs current, re-enable `CheckAarMetadataTask` once SDK `37.1` lands.

### `v2.9.4` — Dynamic PEQ & Auto-Headphone EQ (`2090590`)
- **#279** Peak-normalized composite headroom / auto-preamp
  - *Caveat:* Linear summing of positive boosts over-attenuates; evaluate the actual frequency-response peak across overlapping filters (zero allocations on the audio thread).
- **#280** Dynamic multi-band `ParametricEqProfile` + `AutoEqParser` wiring
  - *Caveat:* Retire the dead `ACTION_LOAD_PEQ` path and guard filter coefficient updates with immutable `@Volatile` snapshots or slewed transitions to avoid clicks.
- **#66** Per-device automatic EQ profile switching
  - *Caveat:* Must respect bit-perfect mode and avoid re-applying built-in speaker EQ when USB/AUX/BT routes are active; preserve Main + Cover Screen parity.

### `v2.9.5` — Audiophile Output & True Crossfade (`2090690`)
- **#278** True 24-bit / Float32 PCM pass-through
  - *Caveat:* Some TPDF dithering already landed (`#581`) — focus on output encoding negotiation, Samsung HAL quirks, and `DirectOutputPolicy` fallback safety.
- **#67** True overlapping crossfade *(bake on `beta` first)*
  - *Caveat:* Requires overlapping audio buffers or dual-player routing — watch AudioFocus, offload transitions, and DSP state resets on track handoff.

### `v2.9.6` — Sharing, Encrypted Backup & Build Velocity (`2090790`)
- **#69** Year in Review / Wrapped shareable export card
  - *Caveat:* Render off the main thread without leaking artwork licensing assumptions; keep export opt-in and Cover Screen accessible.
- **#150** Opt-in passphrase-encrypted credential backup
  - *Caveat:* Never fall back to plaintext JSON; use a strong KDF + AES-256-GCM and keep backup rules excluding raw `*_secure_prefs.xml`.
- **#99** Re-enable CI Android instrumentation smoke
  - *Caveat:* Gate on a reproducible KVM/emulator setup rather than flaky retries.
- **#460** Gradle JVM tuning, icon pruning & modularization blueprint
  - *Caveat:* Verify R8/ProGuard keep rules and `foss`/`full` flavor boundaries before planning module splits.

---

## Promotion Gate: `v2.10.0` vs `v3.0.0`
- Keep shipping additive, single-module work as **`v2.10.0`** (`2100090`).
- Promote to **`v3.0.0`** (`3000090`) only when executing the structural/breaking leap from `#460` (multi-module split, major UI/design-system refresh, or breaking DB/`minSdk` baseline change).
- Use `sandbox/experimentation` → `beta` for risky experiments instead of a parallel `3.0` release branch.
