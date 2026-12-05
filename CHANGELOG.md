# Changelog

All notable changes to TigerPlayer are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Versioning follows the
`versionName` in `app/build.gradle.kts` (currently pre-1.0 internal versioning; see issue #45 for the
`versionCode`/package-name cleanup tracked ahead of a real store release).

For prose-style release summaries at major milestones, see `docs/Release-Notes-*.md`. This file is
the terse, per-change log — add an entry here in the same PR as the change, under `[Unreleased]`.

## [Unreleased]

### Added
- **Zero-Cost Bit-Perfect Bypass & Signal-Path Telemetry**: updated `AdaptiveDspEngine.isActive()` and `configure()` to return inactive / preserve native PCM format when bit-perfect mode is active or when a lossless stream has flat/disabled EQ, `STUDIO` environment, inactive crossfeed, `BYPASS` Prism mode, and unity ReplayGain; added a zero-allocation, zero-float-conversion byte-copy fast path (`outBuffer.put(inputBuffer)`) in `queueInput()`; added `SignalPathState` and `SignalPathDspMode` in `DspModels.kt` exposed via `AdaptiveDspEngine.signalPathState` `StateFlow` (updated on configure, DSP setting changes, and route changes without per-frame allocations); wired EQ/DSP bypass transitions in `AudioPlayerService` through `offloadTransitionMutex` fade-out/drain/fade-in and synced stream codec/route/offload telemetry; added unit tests in `AdaptiveDspEngineTest`. (closes #282)
- **Direct Hi-Res AudioTrack Output & Sample-Rate Negotiation**: added pure `DirectOutputPolicy` (`DirectPcmEncoding`, `DirectOutputDecision`) and `AudioDeviceEngine` device-type detection/policy helpers for 44.1 kHz–192 kHz direct PCM negotiation across USB DAC, wired, speaker, and Bluetooth routes; wired `AudioTrack.isDirectPlaybackSupported` (API 29+) and `AudioManager.getDirectPlaybackSupport` (API 33+) capability probing, guarded `DefaultAudioSink.Builder.setEnableFloatOutput` (preserving the Samsung PCM exception and default `AudioCapabilities`), and `AudioDeviceCallback` route re-evaluation via the existing `offloadTransitionMutex` fade lifecycle in `AudioPlayerService` with automatic fallback to the mixed path; added unit tests in `DirectOutputPolicyTest` and `AudioDeviceEngineTest`. (closes #291)
- **Smart Playlists & Rules Engine**: added `SmartPlaylistEntity` (Room DB v19 with `AutoMigration(18 -> 19)`), `PlaylistDao` smart playlist CRUD and live `@RawQuery` observation over `cached_tracks`, `playback_history`, and `artist_cache`; implemented `SmartPlaylistEngine` with a composable `SmartPredicate` AST (`AND`/`OR`/`NOT` over play count, last played, date added, liked status, artist, album, title, genre, year, duration, and media source), bound-argument-only SQL compilation, sorting, limits, and starter presets; added `SmartPlaylistBackup` export/import in `BackupModels` and `BackupManager`; added `SmartPlaylistViewModel`, `SmartPlaylistBuilderDialog`/`SmartPlaylistDetailSheet` in `LibraryScreen`, and full Cover Screen parity (`CoverScreenSmartPlaylistView`, `CoverScreenPlaylistPicker`, `CoverScreenLibraryMenu`); added unit tests in `SmartPlaylistEngineTest`, `TigerDatabaseMigrationTest`, and `BackupManagerTest`. (closes #68)
- **Stereophonic-to-Binaural Crossfeed Processor**: implemented a zero-allocation, 32-bit float linear-phase Bauer/Linkwitz crossfeed processor (`BinauralCrossfeedProcessor`) integrated into `AdaptiveDspEngine` (~700 Hz cutoff, -6 dB/octave roll-off, ~260–300 us ITD delay, zero center-channel phase distortion); added `CrossfeedPreset` (`OFF`, `SUBTLE`, `CLASSIC_STUDIO`) persisted in `SettingsDataStore`; added automatic built-in speaker bypass with live `AudioDeviceCallback` route tracking in `AudioPlayerService`; exposed controls in `AcousticSpaceView`, `SettingScreen`, and `CoverScreenSettingsView` with full cover-screen parity; added unit tests in `BinauralCrossfeedProcessorTest`, `AdaptiveDspEngineTest`, `SettingsDataStoreTest`, `EqualizerHubViewModelTest`, and `CoverScreenSettingsViewModelTest`. (closes #292)
- **Local Audio Tag Editor**: added single-file and multi-select batch tag editing for local MP3, FLAC, M4A, and OGG files via `LocalTagDataSource` (`jaudiotagger`), `MetadataEngine`, `AudioRepository.rescanEditedTracks`, `TagEditorViewModel`, and `TagEditorSheet`; supports title, artist, album, album artist, track number, disc number, year, genre, embedded artwork replacement/removal, pre-write file backup, explicit confirmation, Android 10/11+ Scoped Storage write consent (`MediaStore.createWriteRequest` / `RecoverableSecurityException`), and full Cover Screen parity across `CoverScreenSongPicker` and `CoverScreenTrackOverflowMenu`. (closes #63)
- **Glance Home Screen & Cover Screen Widgets**: added `TigerPlayerWidget` (`2x2` compact for home/cover screens, `4x1` slim, and `4x2` standard) and `DaylistShortcutWidget` (`Day List` / `Heavy Rotation` shortcut) in `com.tigerplayer.widget`, registered `TigerPlayerWidgetReceiver` and `DaylistShortcutWidgetReceiver` in `AndroidManifest.xml` with `home_screen|keyguard` provider metadata, integrated `DominantColorExtractor` neon accents with `GlanceTheme` light/dark/dynamic colors, wired `PlaybackWidgetUpdater` into `AudioPlayerService` for notification-driven sync, and added background/killed `MediaController` transport `ActionCallback`s plus unit tests in `TigerPlayerWidgetTest`. (closes #61)
- **Backup Restore Unresolved Track Visibility**: cross-reference restored playlist and history `trackId`s against `CachedTrackEntity` in `BackupManager.importFrom(...)`, populate `unresolvedTrackCount` and `unresolvedByPlaylist` on `BackupSummary`, and surface skipped unresolved track counts in the Settings and Cover Screen restore confirmation messages via `BackupUiEvent.ImportSucceeded`. (closes #149)
- **Last.fm Scrobbling & Now Playing**: implemented Last.fm OAuth web flow (`tigerplayer://callback/lastfm`) with encrypted session storage (`LastfmPrefs` via `SecurePrefsCipher`), `api_sig` MD5 signing (`LastfmSignature`), `track.updateNowPlaying` on track start, real-listened-time scrobbling driven by `StatsEngine.qualifiedPlays` (>= 50% or >= 4 min, track > 30s), durable Room offline scrobble queue (`PendingScrobbleEntity` / `PendingScrobbleDao`, DB v18) with exponential backoff and automatic flush on network reconnect (`ScrobbleEngine`), and Settings + Cover Screen parity controls (`SCROBBLE PLAYS`, `UPDATE NOW PLAYING`, `SCROBBLE REMOTE TRACKS`). (closes #62)
- **End-to-End Deezer Free API Integration**: added `DeezerApiService`, `DeezerModels`, `DeezerRateLimitInterceptor` (50 req / 5s sliding-window + HTTP 429 exponential backoff), `@DeezerRetrofit` DI bindings in `NetworkModule`, and `DeezerRepository` with TTL caching and `AudioTrack` mapping; wired zero-auth 1000x1000 artwork, artist imagery, and Infinite Play fallbacks into `MediaDataRepository`; added `PlaybackEngine.playPreview` for 30s Media3 preview streaming through the standard DSP/visualizer pipeline; added `DeezerDiscoveryViewModel`, `DeezerDiscoverySection` (trending charts, 300ms debounced tabbed search, and 30s preview bar) in `CloudScreen`, plus `CoverScreenDiscoverView` in `CoverScreenLibraryMenu` for cover screen parity; added unit tests in `DeezerModelsTest`, `DeezerRateLimitInterceptorTest`, `DeezerRepositoryTest`, and `MediaDataRepositoryDeezerFallbackTest`. (closes #309)

### Fixed
- **USB-C DAC & AUX Built-in Speaker EQ Leakage & Headphone Route Classification**: fixed `AdaptiveDspEngine.detectAndApplyDeviceProfile()` applying the built-in speaker compensation EQ (`-6 dB` low-shelf at `150 Hz` and `+3 dB` peaking at `2.5 kHz`) whenever `TYPE_BUILTIN_SPEAKER` was present alongside USB-C DACs, wired AUX headphones, or Bluetooth; restricted Bluetooth high-shelf compensation to active Bluetooth routes when no wired/USB route is active; expanded wired/USB headphone detection (`TYPE_USB_DEVICE`, `TYPE_USB_HEADSET`, `TYPE_WIRED_HEADSET`, `TYPE_WIRED_HEADPHONES`, `TYPE_LINE_ANALOG`, `TYPE_LINE_DIGITAL`, `TYPE_AUX_LINE`); and added unit tests in `AdaptiveDspEngineTest`. (closes #480)
- **MediaLibrarySession `onAddMediaItems` Fast Path & MediaController Reconnect Hardening**: added synchronous fast-path resolution (`resolvePlayableItemsSynchronously`) in `AudioPlayerService.onAddMediaItems` for tracks already carrying playable URIs and moved browse/voice expansion in `runAsyncFuture` onto `Dispatchers.IO`, eliminating the O(N^2) main-thread Room query storm introduced after v2.1.7; deferred background `onControllerDisconnected()` auto-reconnects until foreground resume and added a 5 s `CONNECT_TIMEOUT_MS` guard in `MediaControllerManager` so stalled futures cannot wedge playback commands; added regression tests in `MediaControllerManagerReconnectTest`. (closes #474)
- **Monotonic Beta VersionCode Floor & Beta Tag Trigger Isolation**: raised the `versionCode` floor past `v2.9.1` (`2090199`) in `app/build.gradle.kts`, `.github/workflows/beta-release.yml`, and `.github/workflows/release.yml` so `2.2.0-beta.24+` resolves to `2090200 + betaNum` (`2090224` for `beta.24`, strictly below the `2090299` stable floor) and installs cleanly over `v2.9.1`; excluded `v*-beta*` tags from `release.yml` so beta tag pushes no longer collide with release-candidate builds or overwrite pre-release metadata. (closes #470)
- **Backup Import Compatibility & SAF Picker/Stream Hardening**: normalized legacy and partial backup JSONs in `BackupManager.parseManifest` (filling missing `smartPlaylists`, `audioDevices`, `devicePresets`, `settings` defaults, UTF-8 BOM, and null nested lists) so pre-v2.2 backups import without `NullPointerException`; widened `OpenDocument` MIME filters in `SettingScreen` and `CoverScreenSettingsView` so `.json` files aren't greyed out on SAF providers; added `wt` -> `w` -> default `openOutputStream` fallback in `BackupManager.exportTo`; added regression tests in `BackupManagerTest`. (closes #472)
- **Sample-Accurate Gapless FLAC Transitions & ReplayGain Ramping**: short-circuited `AdaptiveDspEngine.configure` for unchanged sample rate and channel count (`lastInputFormat`) so Media3 reuses the single `DefaultAudioSink` in `AudioPlayerService` without flushing or reinitializing hardware buffers; replaced the 216-sample look-ahead delay buffer with zero-latency true-peak limiting so consecutive PCM streams preserve exact sample counts with zero inserted silence or dropped tails; ramped ReplayGain transitions per sample over a 5 ms slew window via lock-free `AtomicInteger` bit-packed targets (`replayGainTargetBits`) with zero hot-path allocations; added regression tests in `AdaptiveDspEngineTest` and `GaplessTransitionTest`. (closes #290)
- **Artist Portrait Cache Refresh**: `MediaDataRepository.getArtistDetails` now treats an `artist_cache` image equal to the local album-art fallback as stale and re-queries Spotify/Deezer/Last.fm, so artists previously stuck on their album cover pick up genuine Deezer `picture_xl` portraits; the fallback row is not rewritten when no portrait is found, avoiding a Room flow re-fetch loop. Added tests in `MediaDataRepositoryDeezerFallbackTest`. (closes #285)
- **MediaControllerManager Replay Coalescing, Reconnect State Sync & Test Hardening**: coalesced idempotent queued actions (`setPlaylistAndPlay`, `seekTo`, `setPlaybackParameters`, play/pause, route resume, and custom commands) in `MediaControllerManager`, removed the redundant `pause()` before `setPlaylistAndPlay` in `PlaybackEngine.playTrack`, synced `_currentPosition` and `_mediaControllerState` on live reconnect, guarded `restoreSavedPlaybackParameters` with a generation counter, deferred pending-action replay until cold queue restoration completes, captured `controllerFuture` locally with stale/cancelled guards, executed queued actions outside `connectionLock`, routed route-connect auto-resume and `AcousticEnvironmentViewModel.selectMode` through `withActiveController`, stubbed `isConnected = true` in `MediaControllerManagerTest`, and expanded `MediaControllerManagerReconnectTest` and `PlaybackEngineTest`. (closes #461)
- **MediaControllerManager Disconnect/Reconnect Action Replay & State Preservation**: moved connection retry state to instance-scoped synchronized fields, reset the retry budget on disconnect and foreground resume, routed playback/queue mutations through `withActiveController` to queue and replay actions after reconnection, guarded `restorePlaybackState` against overwriting an active or populated `MediaController`, and added unit tests in `MediaControllerManagerReconnectTest`. (closes #458)
- **Monotonic Beta VersionCode Floor & Release Tag Targeting**: shifted `2.2.0-beta.20+` version codes by `+11` (`2020011 + betaNum`) in `.github/workflows/beta-release.yml` and `app/build.gradle.kts` so `v2.2.0-beta.20` (`2020031`) cleanly supersedes `v2.1.9` (`2020030`) while remaining strictly below `v2.2.0` (`2020099`); passed `--target "${GITHUB_SHA}"` when creating beta pre-releases, added the `LASTFM_API_SECRET` placeholder, and appended `[Unreleased]` changelog highlights to published beta release notes. (closes #451)

### Changed
- **Concert Hall Reverb Tuning for Mobile Speakers**: parameterized `SchroederHallProcessor` with pre-allocated `HallTuning.SPEAKER` and `HallTuning.HEADPHONES` presets selected from `AdaptiveDspEngine`'s `isBuiltInSpeakerOutput` route, added a sample-rate-scaled pre-delay line (16 ms speaker / 22 ms headphones), RT60-derived comb feedback (1.4 s target RT60 on built-in speakers), a 200 Hz one-pole high-pass filter on the speaker reverb send, and denormal flushing while preserving `tanh`-bounded tank stability and zero per-frame allocations; added unit tests in `SchroederHallProcessorTest`. (closes #18)

## [2.1.9] - 2026-11-16

### Added
- **AutoEQ Configuration Disable/Remove & Full Cover Screen Feature Parity**: added `removeAutoEqProfile()` to `EqualizerHubViewModel` and `removeAutoEqFromDevice(deviceId)` across `AudioDeviceRepository`, `AudioDeviceEngine`, and `AudioDevicesViewModel` so applied AutoEQ profiles and device bindings can be disabled or removed cleanly from `EqualizerHubView` (Main & Cover Screen), `AutoEqSelectorSheet`, `CoverScreenEqHubCard`, `AudioDevicesHubSheet`, and `AutoEqHeadphoneSelectorDialog`; brought `CoverScreenEqualizerLayout` to full studio parity with `MainAppStudioEqualizerLayout` (interactive frequency curve node dragging, `DspSignalChainPill`, `5-Band`/`10-Band` mode switcher, `PREAMP` headroom slider, per-band `ON`/`BYP` toggles, `FrequencyBandsTuningOverlay` launcher, and clickable target device header opening `AudioDevicesHubSheet`); unified `CoverScreenEqPreset` alignments (including `Transparency (SpaceBuds Z)`) and `DspSignalChainPill` across `CoverScreenNexusView`, `SpatialNexusView`, and `AuralNexusScreen`; added `PrismPreset` selector chips and `Reset` action to `CoverScreenPrismView`; added `Visualizer & Waveform` and `Storage & Cache` management sections to `CoverScreenSettingsView`; added unit tests in `EqualizerHubViewModelTest` and `AudioDevicesViewModelTest`. (closes #433)
- **Notification Media Controls & SpaceBuds Preset Alignment**: added direct like toggle button to media notification playback controls and integrated custom SpaceBuds EQ preset into playback settings and Aural Nexus. (closes #430)

### Fixed
- **Sequential Active Lyric Line Viewport Centering**: fixed a coordinate-space mismatch in `PlayerLyrics` where sequential `n + 1` lyric line transitions computed the viewport center as half the viewport span (`(viewportEndOffset - viewportStartOffset) / 2`) rather than the true midpoint in padded `LazyListLayoutInfo` coordinates (`(viewportStartOffset + viewportEndOffset) / 2`); extracted `LyricsViewportCoordinator.calculateIncrementalScrollDelta` and added unit test coverage in `LyricsViewportCoordinatorTest`. (closes #431)

## [2.1.8.5] - 2026-11-14

### Added
- **Enhanced Word-Level Timing (ELRC), Dual-Line Translations & Pluggable Lyrics Providers**: renamed `LrcLine` to `LyricLine` and extended domain model with `LyricWord`, line `durationMs`, translations, romanization, and singer roles; updated `LrcParser` to parse Enhanced LRC (ELRC) syllable/word timestamps and merge dual-line translations within tight temporal tolerance; refactored `LyricsRepository` to use a pluggable `LyricsProvider` interface with priority-based resolution; added `NeteaseProvider` and `KugouProvider` for online lyrics, translations, and romanized pinyin; updated `LyricsViewportCoordinator` and `PlayerLyrics` with Apple Music-style progressive word fill animations, interlude detection chips, and center offset alignment. (closes #142)
- **Constellation Album Detail View & Physical Orbit Dynamics**: added comprehensive album detail navigation within Constellation, displaying track rings, metadata, and graph-mode playback; updated physics simulation with smooth spring damping and boundary attraction. (closes #369)
- **Cover Screen Atomic Artist Orbit View**: implemented `CoverScreenAtomicArtistView` with electron album orbits and asteroid belt track ring layout optimized for clamshell displays. (closes #415)
- **MediaLibraryService Migration & Android Auto / Wear OS Browse Tree**: migrated `AudioPlayerService` from `MediaSessionService` to `MediaLibraryService` (`MediaLibrarySession`), unlocking full browse tree integration for Android Auto, Wear OS, and voice commands ("Play X on TigerPlayer"); added `MediaBrowseTree` domain engine exposing structured two-tier navigation (`Albums`, `Artists`, `Playlists`, `Folders`, `Heavy Rotation`, and `Day List`) with full pagination, search, and container-to-track resolution; unified track-to-media-item serialization in `MediaItemConverter` with full queue preservation across IPC; registered `automotive_app_desc.xml` manifest descriptor and `MEDIA_PLAY_FROM_SEARCH` intent filters; added comprehensive unit test suites in `MediaBrowseTreeTest` and `MediaItemConverterTest`. (closes #60)
- **Curated Feeds Save Parity on Cover Screen**: added quick-action save-to-playlist button (`Icons.AutoMirrored.Rounded.PlaylistAdd`) and `SaveCuratedPlaylistDialog` in `CoverScreenDaylistDetailView` and `CoverScreenDiscoverWeeklyDetailView` with delegation to `playerViewModel.saveCuratedPlaylist`, establishing full feature parity with main app curation views; increased quick-action button heights to 42dp for accessible touch targets on compact cover displays. (closes #329)

### Improved
- **Active Lyrics Elevated Positioning & Manual Scroll Browsing**: elevated active lyric line positioning in viewport and added manual scrolling mode with smooth recenter timeout. (closes #411)
- **Waveform Animation Speed Tuning**: tuned waveform fluid phase animation speed to 400ms for more responsive and energetic musical visualization. (closes #65)
- **Fluid Visualizer Screen-Bound Containment, High-Contrast Black Surface & Dynamic Color Show**: recalibrated `FluidConfig` and `FluidRenderEngine` orbital radii and splat expansion scales to ensure fluid particles and vortices remain strictly contained within screen bounds with a safe ~8-10% boundary margin; implemented smooth aspect-aware containment falloff in `displayFrag` and `bloomCompositeFrag` rendering untouched real estate as pure high-contrast OLED black (`#000000`); amplified chromatic vibrance and dynamic audio-reactive spectral glow (warm amber bass drops and electric cyan presence) across album art palette swatches ($C_1, C_2, C_3$) and default neon tokens; eliminated Compose-level view blur in standard mode on `FullPlayerScreen` and `CoverScreenMiniHub` to maintain razor-sharp fluid eddy definition against the dark canvas; added unit test coverage in `FluidRendererTest`, `FullPlayerImmersiveVortexTest`, and `CoverScreenVortexVisualizerTest`. (closes #315)
- **Cover Screen Home & Equalizer Card and Button Layout Optimization**: promoted `CoverScreenEqHubCard` to a full-width studio hero banner card on `CoverScreenHomeContent`, eliminating device and preset label truncation against the master toggle switch; re-balanced visual/audio engine cards into an aligned 2×2 grid (`SpatialNexus` + `AcousticSpace` and `SonicFootprint` + `Constellation`), removing the orphaned full-width card; added `.verticalScroll(rememberScrollState())` to `MainAppStudioEqualizerLayout` to avoid screen cutoff on smaller displays; nested the AutoEq catalog/restore trigger and band mode selector into a compact side-by-side studio tier; restored translucent `glassEffect` default styling while supporting explicit `isOpaque` overrides on overlays/sheets; fixed `CoverScreenNexusView` navigation return from PEQ Hub mode. (closes #329)

### Refactored
- **Cover Screen Track Dashboard Modularization**: modularized track dashboard into `CoverScreenTrackDashboard` with clear playback telemetry, album artwork presentation, and unified button styling. (closes #425)
- **Cover Screen Visualizer Background & Shader Containment**: refined cover screen fluid visualizer backdrop and shader containment margins. (refs #269)
- **Waveform Engine Modularization & Composable Separation**: extracted common waveform mathematics and positive path generation algorithms (`calculateWaveformYWithEffectiveHeight`, `calculateWaveformY`, `populatePositiveWaveformPath`, and `calculateWaveformPoints`) from `CoverMicroWaveform.kt` into a shared domain computation engine `WaveformComputation` in `engine/graphics/`; exposed companion delegations in `WaveformEngine` for shared playback-waveform integration; created a dedicated main player composable `PlayerWaveform` in `ui/player/PlayerWaveform.kt` with full 3-tier harmonic wave hierarchies, non-destructive seeking, and Compose previews; configured staggered harmonic frequency multipliers (Wave 1 at `1.2x`, Wave 2 at `1.5x`, Wave 3 at `2.0x`) across both main and cover screen players for energetic, shimmering wave motion; streamlined `CoverMicroWaveform` and `FieryWavySeeker` to delegate to the modularized computation engine while maintaining full backward compatibility and zero per-frame heap allocations. (closes #337)

### Fixed
- **Seek While Paused Position Snapback**: resolved an issue where seeking the playback slider while paused caused the thumb to snap back to the previous position upon touch release; implemented immediate optimistic position updates in `PlaybackStateManager.seekTo()`, updated `_currentPosition` inside `MediaControllerManager.seekTo()`, and registered `onPositionDiscontinuity` on `Player.Listener` to capture seek events during paused playback states. (closes #337)

### Optimized
- **Audio Pipeline CPU & Battery Optimization**:
  - Gated FFT and real-time spectral analysis in `AdaptiveDspEngine` based on screen visibility and active visualizer presence; bypassed `FftSpectralAnalyzer.pushSample()` and paused `audioReactiveFrame` emissions when backgrounded or visualizers are inactive.
  - Decommissioned redundant `FftProcessor` from ExoPlayer's `DefaultAudioSink` chain in `AudioPlayerService`.
  - Introduced lifecycle-aware capture gating in `WaveformCaptureProcessor` to bypass buffer duplication and sample analysis when waveform UI is inactive or the app is backgrounded.
  - Transitioned `audioReactiveFrame` StateFlow subscriptions in `PlaybackStateManager`, `EqualizerHubViewModel`, and `PrismViewModel` to lifecycle-managed collections that pause when backgrounded.
  - Added "(saves battery)" indicator to the System Decoder / Hardware Offload DSP toggle in `SettingScreen` and `CoverScreenSettingsView`. (closes #416)

## [2.1.8] - 2026-11-08

### Added
- **Main Player In-Place Immersive Vortex Mode, Drag-to-Collapse & Transition Polish**: replaced the legacy graphic EQ header button in `FullPlayerScreen` with an in-place Immersive Fluid Visualizer toggle (`Icons.Rounded.Waves`), animating blur radius, scrim, and controls to 0 alpha while maintaining a tap-anywhere dismiss layer, floating hint pill, and back-press restore handler; added intuitive drag-down-to-collapse gesture on the player header; synchronized player sheet dismiss animation with background library scale using matching spring physics (`stiffness = 250f`, `dampingRatio = 0.85f`); replaced zoom/inflation scaling during artwork/lyrics/queue switches with directional horizontal slides; eliminated 300ms tap latency on `MiniPlayer` by scoping double-tap to like to the artwork thumbnail. (closes #400)
- **Smooth Anticipatory Lyrics Viewport & Cyclic Carousel Motion**: overhauled `PlayerLyrics` and `CoverScreenLyricsView` with `LyricsViewportCoordinator` to replace discrete, jerky snap scrolling with an anticipatory lead-in window (~750ms) and continuous sub-frame position extrapolation (`withFrameMillis`), eliminating the 250ms polling quantization lag; implemented dynamic multi-line item height caching to ensure exact vertical centering; calmed active line scale springs with non-bouncy damping (`Spring.DampingRatioNoBouncy`); introduced 3D cylindrical cyclic carousel projection (`rotationX`, perspective camera depth, and dynamic alpha/color transitions) for rolling lyrics movement; added unit test suite in `LyricsViewportCoordinatorTest`. (closes #393)
- **Application Storage Breakdown & Cache Management**: restored and enhanced the storage management matrix in `SettingScreen.kt` featuring real-time calculation of overall application storage and temporary cache footprint; added a sleek segmented Arcane Glass breakdown progress bar displaying proportions for album/artist artwork, synchronized lyrics, artist biographies, waveform peak analysis, and core database/DataStore records; provided targeted individual "Clear" actions per purgeable subsystem alongside a master "Purge All Temporary Archives" action with confirmation safety dialogs ensuring user playlists and listening history are never deleted. (closes #391)
- **Restored Curved Waveform Aesthetic & Glassmorphic Motion**: restored the fluid visual aesthetic, sweeping continuous sinusoidal curvature, and glassmorphic 2.5D specular glow to `CoverMicroWaveform` and `FieryWavySeeker`; configured unified 2.0 wave cycles and 1.0x fundamental frequency across tiers; removed artificial edge-pinching boundary tapering and discrete sample-stepped phase kinks; restored calm 820 ms hypnotic phase drift; reinstated static, unblurred stroke widths with crisp specular white cores; tightened vertical energy breathing dynamics; updated `CoverMicroWaveformTest` with natural curvature assertions. (closes #385)
- **Studio Parametric EQ Frequency Bands Tuning Overlay**: replaced the embedded `StudioFaderStrip` area on `EqualizerHubView` with a glowing action button matching preamp width; created dedicated dark opaque `FrequencyBandsTuningOverlay` dialog for precision band tuning; hosted side-scrollable `StudioFaderStrip` components with optimal 76dp width for touch accuracy; included interactive frequency curve preview and reset/done actions. (closes #376)
- **Constellation Engine Orbital Spacing**: increased base spiral arm radius from 680f to 950f, album orbital chain radii step from 180f + i*80f to 260f + i*110f, and track debris orbit step from 70f + i*30f to 110f + i*45f in `ConstellationLayout.kt`, significantly improving spatial separation and touch target clarity in Constellation view. (closes #377)
- **Dynamic Artwork Palette Binding & Shader Tone Refinement**: dynamically extracted vibrant, dominant, and muted swatches via `Palette` from album art in `FullPlayerScreen` and `CoverScreenMiniHub` to drive bass, mid, treble, and ambient fluid visualizer splat colors; refactored fluid fragment shaders in `Shaders.kt` to preserve native hue saturation, apply smooth highlight compression, and introduce dynamic audio-reactive spectral glow; added customizable visualizer sensitivity, waveform sensitivity, and palette modes (Album Art vs. Default Neon) to `SettingsDataStore` and `SettingScreen`. (closes #315)

### Refactored
- **Cover Screen Artist Detail Redesign & Declutter**: removed `CoverScreenArtistHeader` top bar to declutter compact cover screens and maximize vertical content area while retaining horizontal drag swipe gestures; redesigned `CoverScreenArtistHero` into a centered frosted glass card without redundant nested artwork, highlighting artist details and centered Play All / Shuffle buttons with improved spacing and breathing room. (closes #388)

### Fixed
- **Vinyl Warmth DSP Ring Buffer Glitch, Saturation Foldback & Headroom Staging**: resolved multiple critical signal processing flaws in `applyVinylWarmth()` within `DspEngine.kt`: corrected circular delay buffer indexing and backward linear interpolation math, eliminating periodic comb-filtering glitch spikes caused by wrapping into 23ms-old history when delay modulation dropped below 1.0 sample; recalibrated 0.55 Hz wow LFO depth to an authentic ~2–3 cents pitch flutter (~0.15% excursion); replaced discontinuous, folding polynomial saturation with a $C^1$-continuous cubic soft clipper ($f(x) = x - x^3 / 6.75$ for $|x| \le 1.5$) eliminating foldback distortion and boundary step jumps while introducing warm 2nd and 3rd harmonics; introduced stereo decorrelated noise generators with low-frequency platter rumble (~28 Hz), warm low-pass filtered surface friction, and dynamic envelope-tracked silence gating to silence noise floor during pauses; added -2.5 dB pre-attenuation auto-headroom before the RIAA low-shelf filter (+2.5 dB at 350 Hz) to guarantee unity gain and prevent digital clipping on hot signals; pre-allocated `vinylShelf` and updated its parameters upon sample-rate changes instead of allocating on the audio thread; added unit test suite in `AdaptiveDspEngineTest` validating wrap continuity, silence gating, headroom stability, and clean state resets. (closes #402)
- **Cover Screen Ambient Gesture Conflict Resolution & Child Viewport Isolation**: resolved collisions between root `coverScreenGestures` and interactive child surfaces by adding `controlsTouchBounds` and `mediaCycleTouchBounds` into `shouldIgnoreCoverScreenGesture`, eliminating accidental track skipping during lyrics scrolling and double-tap audio stutter; enabled symmetric 12% edge exclusion zones across all four display borders to preserve Android system shade pull-down; enforced pointer event consumption checks (`change.isConsumed`) to prevent gesture bleed-through; shielded root gestures during active modal overlays with back-stack sequential dismissal on downward swipe; added unit test coverage in `CoverScreenGesturesTest`. (closes #396)
- **Artist Detail Screen Crash on Glance LocalContext Import**: replaced incorrect `androidx.glance.LocalContext` import with standard Jetpack Compose `androidx.compose.ui.platform.LocalContext`, preventing `IllegalStateException: No default context` when navigating to `ArtistDetailsScreen`. (closes #379)
- **Fluid Renderer Render Loop Allocation Elimination & Idle Throttling**: refactored `applySplat` in `FluidRenderEngine.kt` to accept scalar RGB and force components directly, eliminating 3–7 per-frame heap allocations (`floatArrayOf(...)`) inside `injectForces()`; pre-allocated static fallback palette tokens (`DEFAULT_C1`, `DEFAULT_C2`, `DEFAULT_C3`) in `FluidRenderer.Companion` to prevent render-loop GC churn on missing swatches; introduced progressive idle energy decay gating that smoothly scales down ambient swirl power during prolonged silence to save battery and reduce mobile GPU thermals; added `FluidRendererTest` covering sensitivity clamping, palette mode selection, and safe teardown. (closes #394)
- **Cover Screen Album Detail Background & Hero Art Parity**: rectified `CoverScreenAlbumsView` background so the album artwork fills the entire screen with an ambient blurred layer and dark overlay matching `CoverScreenPlaylistDetailView`; added the dynamic 3D floating hero artwork card inside the scrollable list; removed blur (`blurRadius = 0f`) on the floating hero artwork in both `CoverScreenAlbumsView` and `CoverScreenPlaylistDetailView`. (closes #386)
- **Cover Screen Nexus Card Overlays & Navigation Parity**: mounted modal dialog overlays in `CoverScreenHomeView` for `CoverSonicFootprintCard` (`SonicFootprintScreen`), `CoverSpatialNexusCard` (`CoverScreenNexusView`), and `CoverAcousticSpaceCard` (`AcousticSpaceView`); added navigation callbacks (`onOpenFootprint`, `onOpenSpatialNexus`, `onOpenAcousticSpace`); centralized test tags in `CoverScreenTestTags` and added test coverage in `CoverScreenHomeViewTest`. (closes #383)
- **MetadataEngine Pre-Seed Timeout on Missing Artwork**: eliminated 5000 ms timeout stalls and repetitive `Pre-seed failed: Timed out waiting for 5000 ms` warnings in `MetadataEngine.preSeedArtistCache()` by taking the first emission from `mediaDataRepository.getArtistDetails(name)` instead of filtering on non-null `imageUrl` against an infinite Room flow; added unit test coverage in `MetadataEngineTest`. (closes #381)
- **EGL Thread Resource Release & Room DB Indexing**: queued renderer release on EGL thread in `FluidVortexView` to resolve background EGL context leaks; capped Coil `ImageLoader` memory cache to 12% heap and cleared cache in `AudioPlayerService.onDestroy()`; added `@Index` annotations on `PlaybackHistoryEntity` and `CachedTrackEntity` with Room auto-migration to version 17 and unit tests. (closes #374)

## [2.1.7] - 2026-11-06

### Added
- **Constellation Engine Motion Physics & Cover Screen Parity**: re-implemented dynamic orbital motion physics math in `ConstellationPhysics` (elliptical orbits with eccentricity, phase offsets, rotational speed variations, audio energy pulse modulation, and parent-child relative orbital positions); reeled in planet (artist node) orbital distances in `OrbitalLayoutEngine` by ~16x for a cohesive, dense galaxy view; updated main `ConstellationScreen` default camera zoom to `0.45f`; brought live 60 FPS motion physics rendering, interactive touch selection, and artist reading cards to `CoverScreenConstellationView`; added unit tests in `OrbitalLayoutEngineTest`. (closes #369)
- **Cover Screen Gesture Contracts, Like Overlay & Lyrics Sizing Continuity**: fixed double-tap like animation over album artwork in `CoverScreenMediaCycleViewport` with clean job cancellation (`heartAnimJob`) and test tag assertions (`CoverScreenTestTags.LIKE_HEART_OVERLAY`); matched lyrics container dimensions to album artwork size (`targetArtHeight`), eliminating viewport height jumps and layout shifts between swipe pages; enforced recurring Fluid Vortex long-press/press-and-hold toggle behavior on album artwork and media cycle viewport; added test coverage in `CoverScreenVortexVisualizerTest` verifying deterministic recurring toggle state transitions across consecutive cycles. (closes #362)
- **Full-Screen Immersive Visualizer Screen**: extracted `FluidRenderEngine` into a dedicated full-screen destination (`ImmersiveVisualizerScreen`) hosting interactive GPU fluid simulation and spatial audio nodes; added an easy entry-point launcher button on `FullPlayerScreen` header; implemented lifecycle-aware `DisposableEffect` engine switching to cleanly restore Parametric EQ audio processing upon exit. (closes #357)
- **Proactive AutoEq Smart Card & Acoustic Mood Carousel**: added a proactive AutoEq headphone detection smart card to `HomeScreen` for 1-tap profile calibration; extracted Acoustic Space spatial audio environments out of EQ tab into a dedicated `AcousticMoodCarousel` on `HomeScreen` with global `HomeViewModel` state plumbing. (closes #355, closes #356)
- **Harmonized Waveform Amplitudes & Data-Driven Motion**: harmonized 3-tier wave ratios (1x, 2x, 3x) across `FieryWavySeeker` and `CoverMicroWaveform` to reduce amplitude variance factor from 12x down to 3x; integrated real-time telemetry phase warping and energy modulation from `DspEngine` and `WaveformEngine`; maintained frozen phase (`0f`) with full data profile fidelity when paused (`shouldAnimate = false`) for seamless play/paused parity. (closes #360)

### Refactored
- **Domain Engine Compartmentalization & Architecture READMEs**: reorganized the monolithic `engine` package and its unit tests into clean domain subfolders (`dsp/`, `graphics/`, `playback/`, `library/`, `stats/`, `network/`); authored and updated comprehensive architectural `README.md` documentation guides across all `com.tigerplayer` package directories. (closes #367)
- **Studio Parametric EQ & Spectrum Analyzer**: refined `EqualizerHubView` into a pure studio PEQ tool following externalization of spatial nexus and acoustic mood panels; expanded frequency curve height from 180dp to 240dp; integrated a real-time 6-band spectrum analyzer driven by `AudioReactiveFrame`. (closes #353)
- **Decoupled DSP Navigation & Signal Chain Pill**: decoupled state-mutating side effects from `EqualizerHubViewModel.selectStudioTab()` so EQ tabs remain strictly navigational; added explicit `EngineSourceToggle` components and a persistent `DspSignalChainPill` badge visualizing active DSP pipeline blocks. (closes #354)

### Fixed
- **Detail View AsyncImage Optimization, Dynamic Scroll Transitions, Header Shade Removal & Cover Screen Alignment**: optimized `WetPaintingFadeImage` and `AsyncImage` background rendering with hardware bitmap caching and single-pass blur layers; fixed parallax scroll calculations (`offset`) in `PlaylistDetailScreen`, `CoverScreenPlaylistDetailView`, and `CoverScreenAlbumsView` to eliminate empty black background gaps; added dynamic 3D collapse, scale, and fade out scroll transitions for cover artwork headers; removed dark background shading (`Color.Black.copy(...)` overlays and top bar container colors) behind album and playlist titles; restored 3D floating cover artwork to `CoverScreenPlaylistDetailView`; aligned cover screen album and playlist detail views with main app `AlbumDetailScreen` design. (closes #352)
- **Lyrics Color Contrast & High-Precision Synchronization**: differentiated active lyric line color (`TigerNeonOrange`) from inactive lines with balanced opacity for enhanced readability; fixed active index tracking for timestamped lyrics reacting cleanly to playback position changes and handling pre-roll graceful defaults. (closes #350)
## [2.1.6] - 2026-11-05

### Added
- **Monotonic versionCode calculation & beta downgrade protection**: standardized `app/build.gradle.kts` and `.github/workflows/release.yml` to compute monotonic version codes dynamically using the SemVer multiplier formula with a historical floor of `2020020`, ensuring `v2.1.6` cleanly supersedes all preceding beta builds (`v2.2.0-beta.1`–`v2.2.0-beta.19`, peak versionCode `2020019`) and prevents Android OS `[INSTALL_FAILED_VERSION_DOWNGRADE]` errors during release installation. (closes #348)
- **Release Hardening & Stress Testing Suite**: implemented high-intensity algorithmic stress testing and fuzzing (`ReleaseHardeningStressTest`) verifying mathematical stability across 32-band parametric biquad configurations, 5,000-line chronological LRC parsing, standard RFC 8216 / extended M3U import under malformed inputs, strict zero-shift baseline waveform anchoring, and race-free concurrent audio device routing. (closes #343)
- **Cover Screen Cover Art Prominence & Press-and-Hold Immersive Interaction**: enlarged album artwork in `CoverScreenMediaCycleViewport` / `TrackInfoText` to prominent viewport proportions adaptively scaling to cover display dimensions (~165dp on compact displays, ~180dp on standard flip displays, and ~200dp on spacious screens); replaced double-tap immersive toggle with an intuitive press-and-hold (long-press) interaction on the root `CoverScreenMiniHub` container with haptic feedback; implemented a smooth 350ms crossfade transition for media controls, track info, and waveforms; introduced a subtle, non-obscuring bottom hint chip (`coverscreen_immersive_hint`) during immersive visualizer mode instructing the user to hold anywhere to restore controls; updated TalkBack semantics and custom actions across all 5 supported locales. (closes #335)
- **Cover Screen Settings Parity & Layout Optimization**: brought `CoverScreenSettingsView` to full functional parity with `SettingScreen` for compact displays; added toggles for online artwork lookup (`fetchOnlineArtwork`) and background lyrics auto-downloading (`autoDownloadLyrics`); added Studio Equalizer & AutoEQ shortcut to launch the Equalizer Nexus; integrated custom Music Folders management with SAF directory pickers (include/exclude actions, custom folder list, and deletion); added JSON Backup & Restore section with export, strategy selection (Add to Existing / Replace All), and import; added real-time haptics telemetry debugging panel for debug builds (`BuildConfig.DEBUG`); added safety confirmation dialogs prior to logging out of Spotify or Navidrome accounts; ensured all interactive controls comply with >= 48dp touch targets and compact screen legibility. (closes #336)
- **Offline AutoEq preset JSON assets**: bundled complete precomputed parametric and graphic AutoEq measurement profiles (`autoeq_parametric_presets.json`, `autoeq_presets.json`, `autoeq_graphic_presets.json`) directly into application assets (`app/src/main/assets/autoeq/`), sanitized with clean UTF-8 encoding (no BOM) to prevent parser malformed JSON exceptions; updated `.gitignore` to track production preset assets while ignoring raw intermediate text files; enhanced `AutoEqRepositoryImpl` with robust asset resolution supporting both `autoeq_graphic_presets.json` and fallback `autoeq_presets.json`. (closes #345)
- **Cover Screen Equalizer & AutoEq Hub with Responsive Studio Parametric Console**: developed an industry-standard Equalizer & AutoEq Hub (`EqualizerHubView`, `EqualizerHubViewModel`, `CoverScreenEqHubCard`) hosted directly on `CoverScreenHomeView` and accessible across the main application (`Screen.Equalizer`, `HomeScreen` Nexus section, `SettingScreen` Neural DSP, and `CoverScreenNexusView`); features 10-band ISO octave center frequencies (31 Hz - 16 kHz), 5-band compact mode, fine-tuning steppers (+/- 0.5 dB) and touch-friendly faders, draggable real-time frequency response curve (`BiquadDesigner.magnitudeAt`), composite peak headroom calculation to prevent digital overs (`BiquadDesigner.calculateCompositePeakGainDb`), master bypass toggle, 15 curated industry presets (Flat, Bass Boost, Vocal, Treble, Electronic, Rock, Jazz, etc.), direct AutoEq headphone database search (3000+ headphone models) with one-click profile application, and Peace / ParametricEQ text importing. (closes #281)
- **Cover Screen Curved Waveform & Playback Layout**: configured `CoverMicroWaveform` so that waves remain naturally curved across their entire horizontal span without boundary edge windowing or flattening; harmonized wave amplitude progression across tiers (Wave 2 at 2x Wave 1, Wave 3 at 1.5x Wave 2); introduced 2.5D render depth projection with zero-allocation canvas shadow offsets, multi-layer glitter glow and specular core highlights on Waves 1 & 3, and optimal glassmorphic fill transparency; clustered cover playback controls closer to the album art/lyrics section via `Arrangement.Center` in `CoverScreenMiniHub` for optimal lyrics rendering clearance. (#322)
- **Cover Screen Playlist Management**: enabled comprehensive playlist management directly on the Cover Screen; added a "New Playlist" button and creation dialog in `LocalPlaylistPicker` (both empty and carousel states); introduced dedicated `CoverScreenPlaylistDetailView` supporting playlist renaming, playlist deletion with confirmation (protecting singleton Liked Songs from deletion), drag-and-drop song reordering with move up/down controls and order persistence via `PlayerViewModel.savePlaylistOrder`, track removal, Play All, Shuffle Play, and custom cover photo updates. (#320)
- **Cover Screen M3U/M3U8 playlist import**: integrated M3U/M3U8 playlist importing directly into the Cover Screen Local Playlists picker (`CoverScreenPlaylistPicker` and `CoverScreenLibraryMenu`); supported both empty-state and filled-carousel import actions with a SAF system document picker and non-intrusive status notification overlay. (#318)
- **Standard-conforming M3U/M3U8 parsing**: upgraded `M3uParser` to strictly follow industry standards (RFC 8216 / extended M3U) by adding `#PLAYLIST:<name>` header parsing, supporting arbitrary `#EXTINF` inline attributes (e.g. `tvg-id`, `group-title`), stripping optional wrapping quotes around paths/URIs, normalizing Windows/Unix/Mac line endings (`\r\n`, `\n`, `\r`), and providing transparent ISO-8859-1 charset fallback on invalid UTF-8 sequences. (#318)
- **Save Daylist & Discover Weekly as Standalone Playlists**: added an "Add as Playlist" action button in both `DaylistDetailScreen` and `DiscoverWeeklyDetailScreen` allowing users to snapshot their dynamically generated curation feeds as standalone, unique playlists; presents a customizable confirmation dialog pre-filled with the default contextual descriptor and date (e.g., `Daylist - Morning Wave (Nov 1, 2026)` or `Discover Weekly (Nov 1, 2026)`) with automatic name deduplication on repeated saves. (#316)
- **README & v2.2 Beta showcase**: updated project README with prominent v2.2 Beta candidate release details (`v2.2.0-beta.13`), direct download links for Full and FOSS signed APKs, and highlighted feature showcases for synchronized lyrics, AutoEq device integration, harmonized waveform seeker, true-peak limiting, and cover screen enhancements. (#310)
- **Harmonized waveform seeker & cinematic background fluid visualizer**: ported the 3-tier harmonic wave hierarchy and unconfined apex amplitude styling from `CoverMicroWaveform` into the main player seekbar (`FieryWavySeeker`), with dynamic neon palette extraction (`DominantColorExtractor`), zero-allocation path reuse across 60/120 FPS render loops, continuous non-destructive drag seeking, and tabular monospace timestamps; detached card-level overlays from the album art card in `FullPlayerScreen` so it cleanly displays album art; made card taps toggle between Background Fluid Visualizer mode (`FluidVortexView` + `fluidRenderer`) and clean Artist Image mode with a smooth 400ms crossfade; implemented lifecycle-aware and modal-aware GPU rendering suspension (`isRenderingActive`) when obscured or backgrounded. (#306)
- **M3U / M3U8 playlist import and export**: added lossless M3U and M3U8 import/export engine via Storage Access Framework (SAF); supports `#EXTM3U` and `#EXTINF` metadata directives, UTF-8 character encoding (with BOM handling and non-ASCII character preservation), and Windows/Unix directory separators; resolves both absolute filesystem paths and relative paths against the local audio library; provides detailed import reports for matched and unmatched entries; adds export options for relative and absolute paths while preserving explicit track order; adds UI entry points in the Library screen playlists tab and Playlist Details screen. (#58)
- **Audio Devices module, AutoEq querying, preset persistence & UI hub**: added unified Audio Devices data models and Room database persistence (schema v15 with migration and tests) for tracking Phone Speaker, Wired Headphones, and Bluetooth endpoints; streamlined Bluetooth card with listening time, codec badge, and AutoEq status; added Audio Devices Hub bottom sheet with device history, wired profile creation, and AutoEq headphone model search; integrated AutoEq headphone measurement database indexing with offline fallback and parametric curve parsing; added per-device preset persistence; integrated audio devices and EQ presets into backup manifest export/restore. (#300)
- **Synchronized lyrics engine & interactive display**: introduced typed `Lyrics` domain model (`Synced`, `Plain`, `None`), background `LrcParser` with multi-timestamp tag support, comma decimal parsing, and chronologically sorted lines; added interactive tap-a-line-to-seek, smooth centered auto-scrolling with pre-song intro guard, manual offset tuning (+/- 0.5s), local companion `.lrc` sidecar file support, and embedded ID3 `USLT`/`SYLT` and FLAC Vorbis comments lyrics extraction taking precedence over remote lookups; added secondary free lyrics provider (`KugouApi` & `LrclibApi` search fallback), silent background lyrics crawler obeying rate-limiting (1 request/sec) with negative cache suppression, and a Settings toggle for auto-downloading lyrics. (#57)
- **Cover screen 3D playlist wheel carousel & photo editor**: redesigned cover screen playlist browsing (`CoverScreenLibraryMenu.kt`) with a horizontal 3D cylindrical wheel carousel styled after `CarouselComponents.kt`, a fast-scroll slider on the side, inline photo editing directly on each playlist card, and alphabetical playlist sorting with Liked Songs pinned first. (#298)
- **Cover screen double-tap to like**: double-tapping album artwork in the cover screen viewport (`CoverScreenMiniHub` / `CoverScreenTrackInfo`) immediately likes the active song and animates a popping neon heart. (#298)
- **Singleton Liked Songs playlist convergence**: consolidated all Liked Songs references to a dedicated singleton playlist (`playlistId = -1L`) in `PlaylistEntity` and `PlaylistDao`; automatically migrates and deduplicates tracks from legacy "Liked Songs" playlists on database queries or backup restore while preventing duplicate creations. (#298)
- **Graphics & Rendering Engine framework**: added `graphics-rendering-engine` workspace skill, `graphics-rendering-specialist` subagent, and engineering reference manuals covering OpenGL ES 3.0/3.2, Vulkan compute migration, and mobile GPU microarchitectures (Qualcomm Adreno GMEM, ARM Mali TBDR, PowerVR). (#293)
- **Graphics architecture & guardrails**: updated `AGENTS.md` with strict zero-allocation render loop invariants, mandatory shader compile/link assertions, and 16-bit half-float texture bandwidth optimizations. (#293)
- **Sandbox to Beta Promotion Pipeline**: Staging and promotion workflow (`promote-to-beta.yml`) linking `sandbox/experimentation` to the `beta` branch. (#283)
- **Beta Production Release Pipeline**: Automated build, sign (v2 scheme with release keystore), audit, and export of FOSS/Full release APKs and AAB as GitHub Pre-Releases (`beta-release.yml`). (#283)
- **Dynamic SemVer Version Coding**: Dynamic `versionCode` and `versionName` injection via Gradle properties with monotonic SemVer formula for beta releases. (#283)
- **System architecture & compartment documentation**: added comprehensive per-module `README.md` specifications across `engine/`, `service/`, `data/`, and `ui/` compartments using the `audio-pipeline-explainer` framework (plain-English mental models, class breakdowns, thread safety boundaries, active limitations, and tabulated jargon glossaries). (#286)
- **PlantUML architecture specifications**: added dedicated architectural diagrams for system compartment wiring (`system-compartments.puml`), Media3 `AudioProcessor` pipeline and mutex-guarded offload transition lifecycle (`audio-pipeline-lifecycle.puml`), and multi-source data convergence and dual-transport routing (`data-convergence-architecture.puml`). (#286)

### Changed

- **Playback slider waveform baseline anchoring**: anchored 3-tier sinusoidal harmonic waveforms across both the Main Player seeker (FieryWavySeeker) and Cover Screen mini player seeker (CoverMicroWaveform) to start at shift 0 on the baseline x-axis at x = 0 and smoothly intercept the track baseline at x = width; applied a raised-cosine boundary envelope W(x) with continuous first-derivative transitions to prevent edge detachment and mid-oscillation termination while preserving full dynamic audio reactivity, multi-harmonic turbulence, and zero heap allocations. (#337)
- **Android Gradle Plugin**: pinned AGP to 9.4.0 for Android Studio compatibility and refreshed dependency verification metadata.

### Fixed

- **AudioDeviceRepository race condition**: fixed race condition during Bluetooth disconnection events where rapid reconnect/disconnect could leave an incorrect active audio device route. (#339)
- **Spotify artwork negative cache & backoff**: prevented perpetual repeated Spotify artwork network requests for unmatched local tracks by recording misses with timestamps and attempt counts in Room (`TigerDatabase` version 16 migration), implementing a 7-day base cool-off with exponential backoff on repeated failures, preferring embedded artwork over network round-trips, and adding a user-visible "ONLINE ARTWORK LOOKUP" setting to disable online artwork fetching entirely. (#64)
- **Auto-headroom composite peak calculation**: replaced naive algebraic summation of positive EQ band gains in `AdaptiveDspEngine` with true composite filter response peak detection via `BiquadDesigner.calculateCompositePeakGainDb()`; avoids drastic Fletcher-Munson loudness drops on non-overlapping frequency bands while accurately calculating cumulative compounding on overlapping filters and cancellation on opposing boost/cut nodes. (#289)
- **Lossless dynamic compression & true-peak limiting**: removed hardcoded 0.82f (-1.72 dBFS) limiter threshold in `AdaptiveDspEngine`; bypassed AGC gain reduction completely on lossless streams (`audio/flac`, `audio/wav`, `audio/alac`, `audio/aiff`, and 24-bit/Float PCM) when EQ is flat (0 dB boost or negative cuts); tuned look-ahead limiter to transparent 1.0f (0.0 dBFS) true-peak protection with 0.8ms attack and 50ms release, preventing dynamic range squashing, transient dulling, and volume pumping. (#288)

## [2.1.6-beta.1] - 2026-10-27

### Added
- **Spotify diagnostics & setup dialog**: added `SpotifyAuthError` model and `SpotifyAuthErrorDialog`, converting cryptic OAuth callbacks and configuration omissions into actionable developer and setup guidance (missing `secrets.properties` keys, redirect URI whitelisting, account permissions, and offline state) with accessible 48dp dismiss and retry actions.
- **Cover screen settings**: added full `CoverScreenSettingsView` mirroring all primary app preferences, including Spotify authentication controls, AMOLED black toggles, neon accent swatches, PiP controls, and playback parameters.
- **Cover screen navigation**: wired interactive settings launcher button in `CoverScreenLibraryMenu` with haptic feedback and back-gesture handling.
- **Context extensions**: added `Context.findActivity()` utility for safe unnesting across wrapped UI contexts.

### Changed

- **Spotify authentication workflow**: replaced fleeting transient toasts with persistent, user-friendly Arcane Glass diagnostics dialogs across both normal and cover screen modes. Added explicit CONNECT buttons when disconnected and confirmation-guarded DISCONNECT buttons when authenticated.
- **Cover screen visual overhaul**: refreshed Album and Song tabs, artist detailed grids, and playback views to Arcane Glass visual standards.

### Fixed

- **Compose observable locale**: replaced non-observable `Locale.getDefault()` invocations with `Locale.ROOT` in `CoverScreenStatsView`, resolving Android Lint compiler errors.
- **Cover screen UI layout bindings**: resolved Button and ButtonDefaults import references, and aligned `rememberTigerAmbientGradient` parameter conventions.

## [2.1.5] - 2026-10-25

### Added
- **Cover screen preview**: added `coverScreenPreviewMode` preference in settings and an exit button in cover screen settings, enabling cover screen UI preview and testing on standard phone displays. (#275)

### Fixed

- **Cover screen detection**: resolved foldable outer display detection failure caused by `computeMaximumWindowMetrics` inflating window bounds to unfolded screen dimensions (1080x2640 px / 411x1005 dp) on Samsung Galaxy Z Flip and resize-model foldables. Reconstructed true un-insetted height directly from `configurationHeightDp` and `imeBottomDp`. (#275)
- **Cover screen display identity**: hardened secondary display resolution across `LocalView.current.display`, `LocalContext.current.display`, and `Activity.display` with `Display.INVALID_DISPLAY` guarding, ensuring Motorola Razr and external displays are detected reliably before and after window attachment. (#275)
- **Cover screen heuristics**: expanded short edge (180..440 dp), long edge (<= 480 dp), and aspect ratio (<= 1.55f) bounds to support edge-to-edge clamshell outer panels. (#275)

## [2.1.4] - 2026-10-24

### Added
- **Architecture & Documentation**: Added comprehensive PlantUML architectural design guide (docs/architecture/architecture-design.md) and essential inline code comments across core modules (service/, engine/, data/, ui/), documenting threading models, domain invariants, and Media3 audio pipelines while removing stale line-number comments and decorative emoji banners. (#268)
- **Cover screen**: added an artist grid for local and Spotify libraries, with artwork thumbnails,
  album counts, artist album lists, and swipe-back navigation. (#220)
- **Cover screen**: added album track browsing with play, add-to-queue, remove-from-queue swipe,
  and long-press track actions. (#221)
- **Cover screen**: added gesture-accessible library navigation for artists, albums, local playlists,
  and authenticated Spotify playlists. (#222)
- **Cover screen**: added a 300 ms debounced library search for artists, albums, tracks, and playlists,
  with top-edge swipe activation and optional voice input. (#223)
- **Cover screen**: added categorized search results for artists, albums, and tracks, with no-results
  feedback plus immediate play and queue actions for matching tracks. (#224)
- **Cover screen**: expanded queue browsing to the full queue with long-press reordering, confirmed
  swipe removal, and a confirmed persistent clear-queue action. (#225)
- **Cover screen**: added a cached listening-stats widget with today's listening time and play
  count, top artists, a seven-day history chart, and a shortcut to Sonic Footprint. (#226)
- **Cover screen**: surfaced Day List and Discover Weekly suggestions with artwork, play/queue
  actions, horizontal browsing, and refreshable empty-feed feedback. (#227)
- **Cover screen**: added Songs tab and Play All button to the cover screen library. (#253)
- **Cover screen**: integrated Spotify playlists with a 15-minute TTL cache on the cover screen. (#230)
- **Cover screen & UI**: accessibility semantics, TalkBack announcements, and localization support. (#231)
- **UI / Input**: keyboard options, IME actions, auto-focus, and insets padding across input fields. (#261)
- **Cover screen parity**: Arcane Glass UI, spatial 3D EQ nexus, constellation library view, and cover screen settings. (#269)

### Changed

- **Architecture**: Decomposed the monolithic `PlayerViewModel` god object into scoped ViewModels (`PlaybackViewModel`, `LibraryViewModel`, `StatsViewModel`) backed by an application-scoped `PlaybackStateManager` singleton, eliminating redundant recompositions and coroutine collector overhead. (#72)
- **Performance**: Decoupled raw search query input from global `PlayerUiState` to eliminate typing latency. (#262)
- **Cover screen performance**: Optimized rendering frame pacing and battery consumption on outer displays. (#232)

### Fixed

- **Cover screen**: Prevent lyrics display clipping on small foldable displays. (#252)
- **Cover screen**: Prevent playback controls overflow on compact screens. (#251)
- **Cover screen**: Prevent unmounting and viewport clipping during IME keyboard resize events. (#260)

## [2.1.3] - 2026-10-12

### Fixed

- **Spotify**: Surface actionable UI element for Spotify App Remote reauthorization in Cloud Archives
  and Full Player screens. Added a persistent reauth banner with one-tap "Re-authorize Spotify" button
  and clear status feedback on successful reauthorization. (#201)

### Added
- **F-Droid**: Reproducible builds support with binary verification metadata and allowed signing keys
  documentation. (#246)

## [2.1.2] - 2026-09-23

### Added
- **Full player**: the Speed/Pitch dialog has a restore-to-default action that resets both to
  `1.0x` in one tap. (#167)
- **Connected Accounts**: a new Settings section to log out of Spotify and Navidrome independently,
  with a confirm-before-logout prompt. Logging out of Navidrome also triggers a library rescan so
  its tracks disappear from the unified library immediately. (#162)
- **Constellation**: the bottom "Cosmic Insight" overlay panel is now collapsible, so the starfield
  can be viewed unobstructed. Added a two-layer parallax starfield with a subtle twinkle behind the
  orbiting nodes for a stronger sense of depth. (#162)
- **Constellation**: a clickable central "Sun" node now anchors the galaxy - tapping it shows the
  "Cosmic Insight" summary as scannable label/value rows instead of a paragraph. Tapping a song node
  now shows its title, artist, and play count (including in collapsed mode), and tapping an artist
  shows their top 3 songs in place of the bio snippet.

### Changed

- **CI/CD**: the `Release candidate` workflow now also builds an unsigned release APK
  (`assembleFullRelease`), and for a `v*` tag push attaches the APK/AAB/mapping/checksums/SBOM
  directly to the GitHub Release for that tag, in addition to the existing workflow-artifact
  upload. No signing keys are read; assets remain clearly labeled as unsigned evidence.
- **CI/CD**: the `Release candidate` workflow now additionally builds and attaches an unsigned
  `foss`-flavor APK (and its R8 mapping file) to the same GitHub Release, so both distribution
  flavors are available as release assets without any manual build/upload step.
- **CI/CD**: the GitHub Release publish step now also works on a manual `workflow_dispatch` run
  targeting an existing tag (via the `ref` input), so assets can be backfilled onto a release
  whose original tag push predates a workflow change — not just on a fresh `v*` tag push.
- **Constellation**: increased minimum node sizes so low-importance artist/album/track artwork
  stays legible at any zoom level, and artist/track name plates no longer clip the label to the
  node's own bounding box, so full names are always visible.
- **Sonic Prism**: the mixer moved from a cramped expandable Home dashboard card to its own
  full-screen destination, where the faders scale to the available height (up to 360 dp) instead of
  being clamped to 180 dp. The Home feed now shows a compact entry card with a quick enable toggle
  that opens the new screen on tap. Removed the dead, commented-out mixer block from the full
  player. (#173)
- **Sonic Prism**: removed the developer-only FFT-vs-Bandpass spectral analysis toggle and its
  profiler readout from the shipped Home screen card (still available in debug builds); hid dead,
  unreachable "Sonic Prism full-screen hub" and duplicate mixer code paths that had been superseding
  each other.
- **Sonic Footprint**: the acoustic/electronic/bass-heavy/vocal/atmospheric axes are now weighted by
  actual time listened instead of raw play count, and prefer cached Last.fm genre tags over
  guessing from track title text when genre data is available for the artist. (#162)
- **Cloud screen**: the YouTube search entry point now uses a distinct video icon instead of
  reusing the same magnifying-glass icon as the search field next to it. (#162)
- **Full player**: the Speed/Pitch controls are now a compact summary row (e.g. "Speed 1.25x -
  Pitch 1.00x") that opens a dedicated glass-styled dialog on tap, instead of permanently reserving
  space for two full-width sliders inline - fixes a layout overlap on shorter screens where the
  sliders used to always be expanded. (#162, #167)
- **Queue screens**: the drag-to-reorder handle now renders as a proper icon instead of a raw text
  glyph that had been mangled into mojibake. (#163)

### Fixed

- **Spotify**: the login flow now requests Spotify's `app-remote-control` permission alongside the
  existing library scopes, so a fresh sign-in authorizes App Remote playback instead of failing
  later with "Explicit user authorization is required". Sessions known to predate that scope now
  surface an actionable reauthorization message that points to Settings > Connected Accounts. 
- **Build (F-Droid)**: removed the `org.gradle.toolchains.foojay-resolver` plugin, scoped Google
  Play Services Location and the Spotify App Remote AAR to the `full` flavor only (via a new
  `LocationProvider` abstraction with a no-op `foss` implementation), and pinned
  `kotlinx-coroutines-android` so the `foss` and `full` flavors resolve the same coroutines runtime.
  The `v2.1.1` tag F-Droid attempted to build predates this fix and never produced a working build,
  so `versionCode`/`versionName` are bumped to 3 / `2.1.2` for a fresh, buildable tag. (#71)
- **Spotify**: starting a Spotify track no longer shows a meaningless string (the raw Spotify
  track ID) stuck at `0:00`. The player now shows the real title, artist, album art, and duration
  the moment playback is requested, because the metadata already on screen is passed through to
  the interim state instead of being re-derived from the URI. (#169)
- **Spotify**: a Spotify App Remote connection that fails — the Spotify app isn't installed or
  running, the account isn't Premium, or the IPC connection is refused — now shows an explanatory
  message instead of silently leaving the player parked at `0:00` forever. Playback that is never
  confirmed by the Spotify app is also timed out and reported rather than left hanging, and builds
  without App Remote support say so. (#170)
- **Lyrics**: LRCLIB lookups now retry with cleaned title/artist metadata and without placeholder
  album labels, so lyrics can still resolve when playback surfaces generic album names like
  `"Spotify"` or tracks carry noisy suffixes such as remaster/live tags.
- **Spotify playlist screen**: the header artwork is now centred and captioned with the playlist
  name and track count, and no longer draws its glow shadow twice. Both the playlist and album
  detail screens now show an explicit empty state, surface errors that occur while they are open,
  and can no longer crash on a collection that lists the same track ID more than once. Album track
  rows gained artwork and now follow the screen's extracted accent colour. (#171)

- **Sonic Prism**: fixed a bug where the isolation mix could be silently disabled (with playback
  continuing unaffected/unannounced) purely as a side effect of the controlling screen's ViewModel
  being torn down - e.g. when the system destroys the Activity in the background while a foreground
  playback service keeps the music going. The DSP engine's enabled/disabled state is now driven only
  by the user's persisted setting, never reset by UI lifecycle.
- **Sonic Prism**: fixed a layout bug where the Home screen mixer card clipped its own vertical
  fader and controls (the card was capped at a fixed height shorter than the fader itself). The
  card now sizes to its content and uses a more compact fader suited to a dashboard card.
- **Spotify connection**: the Spotify App Remote session is now actually opened after a successful
  login. Previously `isSpotifyRemoteConnected` stayed `false` indefinitely post-auth, leaving the
  Cloud screen stuck on "reconnecting". (#162)
- **Player/Spotify source switching**: fixed a race where the player UI could get stuck showing a
  Spotify track after the user started local playback, caused by stale Spotify state re-emissions
  clobbering the just-started local track. (#162)

[Unreleased]: https://github.com/tyejaedon/TigerPlayer/compare/v2.1.2...HEAD
[2.1.2]: https://github.com/tyejaedon/TigerPlayer/compare/v2.1...v2.1.2
