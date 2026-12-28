# AGENTS.md

Machine-readable operating guide for AI coding agents working in the TigerPlayer repository.
Human contributors should read `README.md` first.

> **⚠️ MANDATORY START HERE**
> - `.github/instructions/AGENT-WORKFLOW-CHECKLIST.md` — **quick reference for the issue-first workflow (read this first)**
> - `.github/instructions/issue-resolution-protocol.instructions.md` — the AIRP lifecycle for resolving an issue (5 phases, Phase 0 is mandatory)
> - `.github/instructions/git-workflow.instructions.md` — branch protection rules and no-master-commits guardrails
> - `docs/Roadmap-v2.1.1-v2.3.md` — milestones, issue index, dependency graph

**⛔ CRITICAL:** Before writing any code, verify you have a formal GitHub issue (`#<ID>`) assigned to you with acceptance criteria and a milestone. Branches are created FROM issues, never the reverse. See AGENT-WORKFLOW-CHECKLIST.md for the complete mandatory sequence.

---

## 1. Project identity

TigerPlayer is an **Android** music player: Jetpack Compose UI, Media3/ExoPlayer playback, Hilt DI,
Room persistence, unifying a local library with Navidrome (Subsonic) and Spotify App Remote.

| Property                              | Value                                   |
|---------------------------------------|-----------------------------------------|
| Language                              | Kotlin `2.4.20`                         |
| JDK                                   | 17                                      |
| `minSdk` / `targetSdk` / `compileSdk` | 29 / 37 / 37                            |
| DI                                    | Hilt (KSP)                              |
| Persistence                           | Room (`v19`, `exportSchema = true`) + DataStore Preferences |
| Playback                              | AndroidX Media3 `1.11.1` (`MediaLibraryService`) |
| Networking                            | Retrofit + Gson                         |
| Images                                | Coil                                    |
| Build                                 | Gradle Kotlin DSL + version catalog     |

---

## 2. Quality toolchain (canonical commands)

AIRP Phase 3 requires these to pass. Run them **in this order**. Stop at the first failure.

This project is developed on **Windows**. Use `.\gradlew.bat`.
On macOS/Linux substitute `./gradlew`.

```powershell
# 1. Static analysis / lint
.\gradlew.bat :app:lintDebug

# 2. Unit tests (JVM)
.\gradlew.bat :app:testDebugUnitTest

# 3. Compile check
.\gradlew.bat :app:assembleDebug
```

Instrumented tests require a connected device or emulator and are **not** part of the default gate:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

Run a single test class:

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests "com.tigerplayer.engine.StatsEngineFilterTest"
```

> **Note:** `README.md` contains hardcoded macOS paths
> (`cd /Users/tyejaedon/StudioProjects/TigerPlayer`). Ignore them; they are stale.

### Build prerequisites

`secrets.properties` must exist at the repo root or cloud features compile with placeholder values:

```properties
SPOTIFY_CLIENT_ID=...
LASTFM_API_KEY=...
LASTFM_API_SECRET=...
YOUTUBE_API_KEY=...
```

Spotify auth is Authorization Code + PKCE, so no client secret is read, stored, or needed
(issue #46).

The build **will still succeed** without it, so a green build does not prove cloud integrations work.

---

## 3. Repository map

```
app/src/main/java/com/tigerplayer/
  data/
    local/          Room DB (v19), DAOs, entities, DataStore, encrypted prefs
    remote/api/     Retrofit interfaces (Subsonic, Spotify, Last.fm, LRCLIB, iTunes, YouTube, Wikipedia, Deezer, Netease, Kugou, AutoEq)
    remote/provider/ Pluggable lyrics providers (LRCLIB, Kugou, Netease, local)
    repository/     Repositories - the only layer that talks to data sources
    source/         LocalAudioDataSource (MediaStore), LocalTagDataSource, LocalLyricsSource
    backup/         BackupManager JSON export/import
    model/          AudioTrack, Playlist, ApiStatus, StorageBreakdown domain models
  engine/           Domain orchestration (dsp/, graphics/, library/, network/, playback/, scrobble/, stats/) - see section 4
  service/          AudioPlayerService (MediaLibraryService), MediaControllerManager, audio processors
  widget/           Glance home screen & cover screen widgets
  ui/               Compose screens, grouped by feature
  navigation/       NavGraph + Screen routes
  di/               Hilt modules
  utils/            Pure helpers
docs/               Review notes, roadmap, release notes
gradle/             libs.versions.toml (version catalog) + wrapper
```

---

## 4. Architecture rules

**Layering — never skip a layer:**

```
UI (Compose) -> ViewModel -> Engine -> Repository -> DataSource / DAO / API
```

- **Composables** receive state and lambdas. No `ViewModel` business logic, no direct repository access.
- **ViewModels** expose `StateFlow`. They orchestrate engines; they do not contain domain logic.
- **Engines** (`engine/`) hold domain logic and are plain `@Inject` classes, not Android-aware, grouped by domain:
  `dsp/` (`AdaptiveDspEngine`, `AudioDeviceEngine`, `BinauralCrossfeedProcessor`, `DirectOutputPolicy`, `OffloadVolumePolicy`, `ReplayGainCalculator`, `SchroederHallProcessor`),
  `graphics/` (`GraphicsEngine`, `FluidRenderer`, `VizualizerEngine`, `WaveformEngine`, `WaveformComputation`, `FftSpectralAnalyzer`, `PrismIsolator`),
  `library/` (`LibraryEngine`, `MetadataEngine`, `FolderTreeBuilder`, `MediaBrowseTree`, `SmartPlaylistEngine`),
  `network/` (`NetworkEngine`), `playback/` (`PlaybackEngine`, `PlaybackQueuePolicy`, `RecommendationRanker`, `SleepTimerController`),
  `scrobble/` (`ScrobbleEngine`), `stats/` (`StatsEngine`).
- **Repositories** own data access and caching. `@Singleton`.
- Prefer adding to an existing engine over creating a new one.

**Concurrency:**

- Suspend functions must be main-safe — declare the dispatcher inside, via `flowOn`/`withContext`.
- Never call `Dispatchers.Main` blocking work from a repository.
- Always rethrow `CancellationException`. Never swallow it in a `catch (e: Exception)`.

**Graphics & Rendering Pipeline:**

- Decouple audio calculation from frame rendering: telemetry from `AdaptiveDspEngine` is read via thread-safe atomic references or confluent `StateFlow` without locking the audio thread.
- All OpenGL / Vulkan resources must have deterministic lifecycles: implement `release()` on all buffers, textures, FBOs, and shader programs.
- SurfaceView / GLSurfaceView lifecycles must handle EGL context loss gracefully by recreating GPU resources upon context recreation.

**Cover Screen Feature Parity:**

- Any feature, UI modification, or functionality added to the main screen/app layout that is applicable to the cover screen MUST be implemented on the cover screen variant (optimized for its layout, touch targets, and usability). There must be zero feature disparity between main app views and cover screen view instances.

---

## 5. Guardrails — do not do these

0. ⚠️ **ISSUE-FIRST PROTOCOL (MANDATORY):** Never write code without a formal GitHub issue (`#<ID>`) assigned
   to you with acceptance criteria and a milestone. Always follow AGENT-WORKFLOW-CHECKLIST.md Phase 1–6
   **in strict order**. The issue must exist, be formally written, and be assigned to you **before** you
   create a branch. Violations of this are AIRP Phase 0 failures and will cause all downstream phases to fail.

1. **Never** run `git add .` or `git add -A`. Stage explicit paths only.
   A release keystore and `secrets.properties` live in the working tree.
2. **Never** commit or print the contents of `secrets.properties`, `local.properties`, or any
   `*.jks` / `*.keystore`. Never echo a token, password, or `BuildConfig` secret into logs or chat.
3. **Never** log user library content (track titles, paths, artist names) at `Log.d`/`Log.i`
   in code that ships. Gate diagnostics behind `if (BuildConfig.DEBUG)`.
4. **Never** bump the Room `version` in `TigerDatabase` without adding a migration (or `@AutoMigration`), committing the updated `app/schemas/` JSON, **and** adding a migration test (`exportSchema = true`, currently `version = 19` with `AutoMigration 11 -> 19`).
5. **Never** add a dependency version inline. Use `gradle/libs.versions.toml`.
6. **Never** reintroduce `configurations.all { resolutionStrategy { force(...) } }` in `app/build.gradle.kts`.
   The legacy stdlib workaround has been decommissioned (issue #75).
7. **Never** edit anything under `app/build/`, `build/`, or `.gradle/` — generated output.
8. Do not "fix" unrelated files you happen to open. AIRP Phase 2 forbids out-of-scope changes.
9. **Never** commit or push directly to `master`. It is branch-protected (PR + status checks required);
   a direct push is rejected by GitHub. Always create a feature branch first, **but only after validating
   the issue exists and is assigned** (see point 0 above). Use `git checkout -b fix/issue-<ID>-<slug>`
   and land changes via a pull request with explicit `closes #<ID>` linkage. See
   `.github/instructions/git-workflow.instructions.md` and AGENT-WORKFLOW-CHECKLIST.md.
10. **Never** allocate objects (`new`, lambdas, arrays, collections, formatters, strings) inside `onDrawFrame()`, `draw()`, or any per-frame render callback. All buffers, uniform caches, and scratch arrays must be pre-allocated during surface creation or initialization.
11. **Never** compile shaders or link programs without checking `GL_COMPILE_STATUS` and `GL_LINK_STATUS`. Failures must log detailed `glGetShaderInfoLog` diagnostics and throw descriptive exceptions.
12. **Never** use 32-bit floating-point textures (`GL_RGBA32F`, `GL_R32F`) for real-time mobile simulation when 16-bit half-float (`GL_RGBA16F`, `GL_R16F`) suffices. Respect mobile GPU memory bandwidth limits to avoid thermal throttling.
13. **Never** perform synchronous GPU-to-CPU readbacks (`glReadPixels`, `glGetTexImage`) during the active render loop.

---

## 6. Known-bad areas

Do not treat existing code in these areas as a pattern to copy. Issues `#42`, `#43`, `#44`, `#46`, `#48`, and `#72` have been resolved; the remaining open tracking item is below:

| Area                                         | Problem                                                                  | Issue |
|----------------------------------------------|--------------------------------------------------------------------------|-------|
| `MediaControllerManager` queue serialization | 18 positional fields, index-parsed, untested                             | #73   |

---

## 7. Conventions

- **Naming:** identifiers are plain, descriptive English. The codebase contains themed prose in
  comments ("ritual", "vault", "archive", "grimoire") — do not extend this into new identifiers,
  log tags, or public API names.
- **Comments:** explain *why*, not *what*. Do not add decorative emoji banners or
  `// FileName.kt line 194` markers — several existing ones are already wrong.
- **Logging:** use a stable `TAG` constant per class. Match the tag to the class it lives in.
- **Compose:** stable/immutable parameters, hoisted state, `Modifier` as the first optional
  parameter. Previews must be a single `@Preview` per screen/view file that encapsulates the whole
  view (i.e. the full parent view content rather than fragmented previews for individual child
  composables under a scope).
- **Test tags:** UI elements needing instrumentation coverage get a `testTag`; centralize them like
  the existing `PrismTestTags`.
- **Commits:** Conventional Commits, per AIRP Phase 4.
- **Pull Requests:**
  - **Milestone:** Every PR must be assigned to the same milestone as its parent issue (`--milestone "<milestone>"`). Never leave PR milestones blank.
  - **Labels:** Every PR must propagate all relevant labels from the issue (`--label "<label1>,<label2>"`: e.g., `area:*`, `documentation`, `tech-debt`, `parity`, `differentiator`, `P0-blocker`/`P1-high`/`P2-medium`).
  - **Assignee:** Every PR must be explicitly assigned to the agent or author (`--assignee "@me"`).
  - **Issue Linkage:** PR description MUST include `Closes #<ID>` (or `Fixes #<ID>`) on its own line. This enables GitHub to automatically link and close the issue upon merge and decrement the milestone counter.
  - **Canonical `gh` Command:**
    ```powershell
    gh pr create `
      --title "<type>(<scope>): <summary> (closes #<ID>)" `
      --body "## Summary`n...`n`nCloses #<ID>" `
      --base master `
      --head <branch-name> `
      --milestone "<milestone>" `
      --label "<label1>,<label2>" `
      --assignee "@me"
    ```

---

## 8. Definition of done

- [ ] Lint, unit tests, and `assembleDebug` all pass
- [ ] New/changed behavior covered by a test
- [ ] No secrets, keystores, or generated build output staged
- [ ] No debug logging of user content left in shipping code
- [ ] Room schema change (if any) has a migration + migration test
- [ ] Change is scoped to the issue; no drive-by refactors
- [ ] User-visible change has an entry in `CHANGELOG.md` under `[Unreleased]`
- [ ] Pull request created with matching milestone, appropriate labels, assignee, and explicit `Closes #<ID>` linkage

