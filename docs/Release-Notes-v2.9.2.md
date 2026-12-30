# TigerPlayer v2.9.2 Release Notes

**Release Date:** December 30, 2026  
**Version Code:** `2090390`  
**Editions:** Full (`app-full-release-signed.apk`), FOSS (`app-foss-release-signed.apk`), and Play-style Bundle (`app-full-release.aab`)

---

## Highlights

### Audio Engine & Hi-Res Signal Path
- **Zero-Cost Bit-Perfect Bypass & Signal-Path Telemetry:** Native PCM byte-copy fast path with live `SignalPathState` telemetry (`#282`).
- **Direct Hi-Res AudioTrack Output:** Sample-rate negotiation (44.1–192 kHz) across USB DAC, wired, Bluetooth, and speaker routes with automatic mixed-path fallback (`#291`).
- **Sample-Accurate Gapless FLAC & ReplayGain Controls:** Zero-latency true-peak limiting, ReplayGain mode/preamp/clipping-prevention controls on both Main and Cover Screen, and DSP headroom pooling with softer fatigue tuning (`#290`, `#581`, `#585`).
- **Concert Hall Reverb & Filter Hardening:** Speaker/headphone-tuned `SchroederHallProcessor` and fixed `StateVariableFilter` / `MonoBiquad` math (`#18`, `#486`, `#500`, `#501`).

### Library, Queue & Smart Features
- **Smart Playlists & Rules Engine:** Room DB v19 with composable `AND`/`OR`/`NOT` predicates, starter presets, JSON backup/restore, and full Cover Screen parity (`#68`).
- **Multi-Signal Session Radio (Autoplay):** Parallel Spotify/Deezer/Last.fm recommendations with artist/spacing caps, `AUTOPLAY` boundary header, promote-to-queue, and ON/OFF controls (`#521`, `#522`, `#526`, `#527`).
- **Queue & Album Controls:** Rewind-first Previous button, album queue toggle (`i..n-1` vs in-place replacement), Play Next/Add/Shuffle album menu, and ordered multi-album selection (`#518`, `#519`, `#520`, `#523`, `#524`, `#525`).
- **Cover Flow & Full Cover Screen Parity:** 3D Cover Flow album carousel (`#536`, `#537`), glassmorphic Cover Screen 3-dot overflow menu (`#516`, `#517`), Navidrome sign-in dialog, `Folders` tab, lyrics timing offset, Track Technical Specs dialog, and API Health + Storage Breakdown dashboards (`#544`, `#547`, `#585`).

### Performance, Security & Release Hardening
- **UI State Isolation & Performance:** Split high-frequency playback/waveform/audio-reactive/spectral telemetry out of monolithic UI state (`#594`, `#595`), migrated 67 `collectAsState()` calls to `collectAsStateWithLifecycle()`, removed dead UI code, raised undersized touch targets, and fixed Light Mode contrast across both Main and Cover Screen views (`#583`, `#584`, `#586`, `#587`).
- **HTTPS-by-Default & Backup Hygiene:** Strict HTTPS for cloud APIs with exact host:port consented Navidrome cleartext gating (`#549`, `#573`) and `lastfm_secure_prefs.xml` excluded from Auto Backup / device transfer (`#596`).
- **R8 Release-Build & Supply-Chain Hardening (`#596`):** Added `@Keep` + `@SerializedName` across `NavidromeApiService`, `YouTubeApi`, `NeteaseApi`, and `ITunesApi` DTOs so R8 full mode never strips API fields; injected API keys strictly into the `full` release build while keeping `foss` secretless; pinned all GitHub Actions in `sign-release.yml` and `setup-android-build`; added OAuth `state` CSRF validation to Spotify PKCE; gated debug/info logs and removed user search queries/URIs from logs; rethrew `CancellationException` across `MainActivity`, `NavidromeRepository`, and `SpotifyRepository`.

---

## Verification & Known Notes
- **Edition parity:** `foss` builds remain completely free of proprietary dependencies and embedded API keys for F-Droid reproducibility.
- **Full edition keys:** Requires `SPOTIFY_CLIENT_ID`, `LASTFM_API_KEY`, and `LASTFM_API_SECRET` configured in GitHub Secrets (`YOUTUBE_API_KEY` is optional and defaults to placeholder when omitted).
- **Android SDK note:** `CheckAarMetadataTask` remains temporarily disabled until `platforms;android-37.1` is published for `composeBom = 2026.12.00` (`#551`).
- **Full changelog:** See [`CHANGELOG.md`](../CHANGELOG.md) for the complete itemized list of changes since `v2.9.1`.
