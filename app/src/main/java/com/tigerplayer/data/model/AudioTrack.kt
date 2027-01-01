package com.tigerplayer.data.model

import android.net.Uri

data class AudioTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val uri: Uri,
    val artworkUri: Uri,
    val durationMs: Long,
    val mimeType: String,
    val isLocal: Boolean = false,
    val isRemote: Boolean = false,
    val bitrate: Int = 0,
    val sampleRate: Int = 0,
    val trackNumber: Int = 0,
    val serverPath: String? = null,
    val year: String? = null,
    val dateAdded: Long = 0L,
    var isLiked: Boolean = false,

    // --- THE MISSING LINK ---
    // This must exist for track.path to work in the LyricsRepository!
    val path: String? = null,

    // --- Album Artist (issue #600) ---
    // Optional tag used as the primary album-grouping identity so featured-artist credits
    // on individual tracks do not fragment an album.
    val albumArtist: String? = null,

    // --- ReplayGain (issue #56) ---
    val replayGainTrackDb: Double? = null,
    val replayGainAlbumDb: Double? = null,
    val replayGainTrackPeak: Double? = null,
    val replayGainAlbumPeak: Double? = null,

    // --- Incremental indexing (issue #49) ---
    // MediaStore.Audio.Media.DATE_MODIFIED, in seconds since epoch. Used as the cheap identity
    // fingerprint for library-cache diffing instead of a deep field-by-field comparison.
    val dateModified: Long = 0L,

    // --- Artwork Negative Cache & Embedded Detection (issue #64) ---
    val artworkLookupFailedAt: Long = 0L,
    val artworkLookupAttempts: Int = 0,
    val hasEmbeddedArtwork: Boolean? = null,

    // --- Queue ownership boundary (issue #518) ---
    val isAutoQueued: Boolean = false
) {
    constructor(
        id: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        artworkUri: Uri?
    ) : this(
        id = id,
        title = title,
        artist = artist,
        album = album,
        uri = Uri.EMPTY,
        artworkUri = artworkUri ?: Uri.EMPTY,
        durationMs = durationMs,
        mimeType = "audio/mpeg"
    )
}

/**
 * THE PLAYLIST MANIFEST:
 * Refactored to support dynamic counts from the database,
 * and added artworkUri to support custom covers set by the user.
 */
data class Playlist(
    val id: Long,           // Maps to 'AS id'
    val name: String,       // Maps to 'p.name'
    val trackCount: Int,    // Maps to 'COUNT(...) AS trackCount'
    val artworkUri: String?,// Maps to 'p.artworkUri'
    val createdAt: Long     // Maps to 'p.createdAt'
)
