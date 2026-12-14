package com.tigerplayer.data.backup

import com.google.gson.annotations.SerializedName

/**
 * On-disk JSON shape written/read by [BackupManager]. This is a public contract — a backup file
 * created by one app version must remain readable (or fail loudly, never silently corrupt data)
 * by a later version.
 *
 * Deliberately excluded:
 *  - Navidrome/Spotify credentials (`NavidromePrefs` / `SpotifyPrefs`). These are encrypted at
 *    rest via `SecurePrefsCipher` for a reason; writing them out to a plaintext JSON file the user
 *    can email or drop in a shared folder would defeat that. The user re-authenticates after a
 *    restore instead.
 *  - `CachedTrackEntity` / library scan cache. It is fully derived from the device's MediaStore
 *    and is rebuilt by the next library scan; shipping stale entries would only risk drift.
 *  - Artwork/lyrics/waveform caches — same rationale, purely derived data.
 *
 * Known limitation: [PlaylistTrackBackup.trackId] and [HistoryBackup.trackId] are MediaStore-
 * derived local track ids. Restoring onto a different device (or after files moved) can leave
 * cross-refs pointing at tracks that no longer exist; the UI already treats a missing track id as
 * "not found" and simply omits it, so this degrades gracefully rather than crashing.
 */
data class BackupManifest(
    @SerializedName("schemaVersion")
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    @SerializedName("appVersionName")
    val appVersionName: String,
    @SerializedName("createdAtEpochMs")
    val createdAtEpochMs: Long,
    @SerializedName("settings")
    val settings: SettingsBackup,
    @SerializedName("playlists")
    val playlists: List<PlaylistBackup>,
    @SerializedName("history")
    val history: List<HistoryBackup>,
    @SerializedName("audioDevices")
    val audioDevices: List<AudioDeviceBackup> = emptyList(),
    @SerializedName("devicePresets")
    val devicePresets: List<DevicePresetBackup> = emptyList(),
    @SerializedName("smartPlaylists")
    val smartPlaylists: List<SmartPlaylistBackup> = emptyList()
) {
    companion object {
        /** Bump whenever the shape below changes in a way older parsers can't ignore. */
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/**
 * Mirrors [com.tigerplayer.data.local.TigerSettingsState]. Enums are stored as their
 * `name` string (not ordinal) so reordering an enum's declaration never silently changes meaning,
 * and are parsed defensively on restore (unknown/blank -> default) rather than via unguarded
 * `enumValueOf`.
 */
data class SettingsBackup(
    @SerializedName("themeMode")
    val themeMode: String,
    @SerializedName("pureAmoledBlack")
    val pureAmoledBlack: Boolean,
    @SerializedName("disablePip")
    val disablePip: Boolean,
    @SerializedName("accentStyle")
    val accentStyle: String,
    @SerializedName("defaultPlayerView")
    val defaultPlayerView: String,
    @SerializedName("crossfadeDurationSec")
    val crossfadeDurationSec: Int,
    @SerializedName("gaplessPlayback")
    val gaplessPlayback: Boolean,
    @SerializedName("audioReactiveHaptics")
    val audioReactiveHaptics: Boolean,
    @SerializedName("audioReactiveHapticsProfile")
    val audioReactiveHapticsProfile: String,
    @SerializedName("skipShortAudio")
    val skipShortAudio: String,
    @SerializedName("routeToSystemDecoderDsp")
    val routeToSystemDecoderDsp: Boolean,
    @SerializedName("resumeOnBluetoothConnect")
    val resumeOnBluetoothConnect: Boolean,
    @SerializedName("resumeOnWiredHeadsetConnect")
    val resumeOnWiredHeadsetConnect: Boolean,
    @SerializedName("prismEnabled")
    val prismEnabled: Boolean,
    @SerializedName("prismVocals")
    val prismVocals: Float,
    @SerializedName("prismBeats")
    val prismBeats: Float,
    @SerializedName("prismInstruments")
    val prismInstruments: Float,
    @SerializedName("prismSpectralAnalysis")
    val prismSpectralAnalysis: String,
    @SerializedName("replayGainMode")
    val replayGainMode: String = "SMART",
    @SerializedName("replayGainPreampDb")
    val replayGainPreampDb: Float = 0f,
    @SerializedName("replayGainPreventClipping")
    val replayGainPreventClipping: Boolean = true,
    @SerializedName("crossfeedPreset")
    val crossfeedPreset: String = "OFF",
    @SerializedName("coverScreenVolume")
    val coverScreenVolume: Float = 1f,
    @SerializedName("coverScreenEqPreset")
    val coverScreenEqPreset: String = "NEURAL_ADAPTIVE",
    @SerializedName("coverScreenPreviewMode")
    val coverScreenPreviewMode: Boolean = false,
    @SerializedName("fetchOnlineArtwork")
    val fetchOnlineArtwork: Boolean = true,
    @SerializedName("autoApplyDeviceEq")
    val autoApplyDeviceEq: Boolean = true,
    @SerializedName("autoDetectAutoEq")
    val autoDetectAutoEq: Boolean = true,
    @SerializedName("preferredTargetCurve")
    val preferredTargetCurve: String = "Harman Over-Ear 2018",
    @SerializedName("autoDownloadLyrics")
    val autoDownloadLyrics: Boolean = false,
    @SerializedName("visualizerSensitivity")
    val visualizerSensitivity: Float = 1f,
    @SerializedName("visualizerPaletteMode")
    val visualizerPaletteMode: String = "ALBUM_ART",
    @SerializedName("waveformSensitivity")
    val waveformSensitivity: Float = 1f,
    @SerializedName("lastfmScrobbleEnabled")
    val lastfmScrobbleEnabled: Boolean = true,
    @SerializedName("lastfmNowPlayingEnabled")
    val lastfmNowPlayingEnabled: Boolean = true,
    @SerializedName("lastfmScrobbleRemote")
    val lastfmScrobbleRemote: Boolean = false
)

data class PlaylistBackup(
    @SerializedName("name")
    val name: String,
    @SerializedName("artworkUri")
    val artworkUri: String?,
    @SerializedName("createdAt")
    val createdAt: Long,
    @SerializedName("position")
    val position: Int,
    @SerializedName("tracks")
    val tracks: List<PlaylistTrackBackup>
)

data class PlaylistTrackBackup(
    @SerializedName("trackId")
    val trackId: String,
    @SerializedName("dateAdded")
    val dateAdded: Long,
    @SerializedName("position")
    val position: Int
)

data class HistoryBackup(
    @SerializedName("trackId")
    val trackId: String,
    @SerializedName("title")
    val title: String,
    @SerializedName("artist")
    val artist: String,
    @SerializedName("album")
    val album: String,
    @SerializedName("imageUrl")
    val imageUrl: String?,
    @SerializedName("durationListenedMs")
    val durationListenedMs: Long,
    @SerializedName("timestamp")
    val timestamp: Long,
    @SerializedName("source")
    val source: String
)

/** How an import reconciles restored rows against what is already on-device. */
enum class RestoreStrategy {
    /** Delete existing playlists/history first, then write the backup's rows. */
    REPLACE,

    /** Keep existing rows; restored playlists/history are added alongside them. */
    MERGE
}

data class BackupSummary(
    val playlistCount: Int,
    val trackRefCount: Int,
    val historyCount: Int,
    val audioDeviceCount: Int = 0,
    val devicePresetCount: Int = 0,
    val smartPlaylistCount: Int = 0,
    val unresolvedTrackCount: Int = 0,
    val unresolvedByPlaylist: Map<String, Int> = emptyMap()
)

data class SmartPlaylistBackup(
    @SerializedName("name") val name: String,
    @SerializedName("rulesJson") val rulesJson: String,
    @SerializedName("sortBy") val sortBy: String,
    @SerializedName("sortDescending") val sortDescending: Boolean,
    @SerializedName("limitCount") val limitCount: Int? = null,
    @SerializedName("createdAt") val createdAt: Long,
    @SerializedName("updatedAt") val updatedAt: Long
)

data class AudioDeviceBackup(
    @SerializedName("deviceId") val deviceId: String,
    @SerializedName("displayName") val displayName: String,
    @SerializedName("deviceType") val deviceType: String,
    @SerializedName("lastConnectedEpochMs") val lastConnectedEpochMs: Long,
    @SerializedName("assignedPresetId") val assignedPresetId: String? = null,
    @SerializedName("matchedAutoEqModel") val matchedAutoEqModel: String? = null,
    @SerializedName("matchedAutoEqSource") val matchedAutoEqSource: String? = null,
    @SerializedName("targetCurve") val targetCurve: String? = null,
    @SerializedName("formFactor") val formFactor: String? = null
)

data class DevicePresetBackup(
    @SerializedName("presetId") val presetId: String,
    @SerializedName("name") val name: String,
    @SerializedName("deviceId") val deviceId: String? = null,
    @SerializedName("preampDb") val preampDb: Float = 0f,
    @SerializedName("bandsJson") val bandsJson: String,
    @SerializedName("isAutoEq") val isAutoEq: Boolean = false,
    @SerializedName("autoEqModel") val autoEqModel: String? = null,
    @SerializedName("autoEqSource") val autoEqSource: String? = null,
    @SerializedName("targetCurve") val targetCurve: String? = null,
    @SerializedName("formFactor") val formFactor: String? = null
)

