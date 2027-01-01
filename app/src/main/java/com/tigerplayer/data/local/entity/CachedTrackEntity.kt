package com.tigerplayer.data.local.entity

import androidx.core.net.toUri
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.tigerplayer.data.model.AudioTrack

/**
 * THE VAULT RECORD
 * Represents a local high-fidelity track cached in the Room database
 * to prevent redundant MediaStore scans.
 */
@Entity(
    tableName = "cached_tracks",
    indices = [
        Index("artist"),
        Index("album"),
        Index("dateAdded")
    ]
)
data class CachedTrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val uriString: String,
    val artworkUriString: String,
    val durationMs: Long,
    val mimeType: String,
    val bitrate: Int,
    val sampleRate: Int,
    val trackNumber: Int,
    val year: String? = null,
    val dateAdded: Long = 0L,
    val isLiked: Boolean,

    // --- THE FIX: The Absolute Path ---
    // Critical for the LyricsRepository to locate .lrc files in the same folder
    val path: String?,

    // --- ReplayGain (issue #56) ---
    // Parsed from REPLAYGAIN_* tags at scan time. Null means "not tagged" -
    // distinct from 0.0 dB, so AdaptiveDspEngine can tell "no gain" apart from "untagged".
    val replayGainTrackDb: Double? = null,
    val replayGainAlbumDb: Double? = null,
    val replayGainTrackPeak: Double? = null,
    val replayGainAlbumPeak: Double? = null,

    // --- Incremental indexing (issue #49) ---
    // MediaStore.Audio.Media.DATE_MODIFIED, in seconds since epoch. The cheap identity fingerprint
    // used to diff the scanned library against the cache without a deep field comparison.
    @ColumnInfo(defaultValue = "0")
    val dateModified: Long = 0L,

    // --- Artwork Negative Cache & Embedded Detection (issue #64) ---
    @ColumnInfo(defaultValue = "0")
    val artworkLookupFailedAt: Long = 0L,
    @ColumnInfo(defaultValue = "0")
    val artworkLookupAttempts: Int = 0,
    val hasEmbeddedArtwork: Boolean? = null,

    // --- Album Artist (issue #600) ---
    val albumArtist: String? = null
)

fun CachedTrackEntity.toAudioTrack(): AudioTrack = AudioTrack(
    id = id,
    title = title,
    artist = artist,
    album = album,
    uri = uriString.toUri(),
    artworkUri = artworkUriString.toUri(),
    durationMs = durationMs,
    mimeType = mimeType,
    isLocal = true,
    bitrate = bitrate,
    sampleRate = sampleRate,
    trackNumber = trackNumber,
    path = path,
    year = year,
    dateAdded = dateAdded,
    isLiked = isLiked,
    replayGainTrackDb = replayGainTrackDb,
    replayGainAlbumDb = replayGainAlbumDb,
    replayGainTrackPeak = replayGainTrackPeak,
    replayGainAlbumPeak = replayGainAlbumPeak,
    dateModified = dateModified,
    artworkLookupFailedAt = artworkLookupFailedAt,
    artworkLookupAttempts = artworkLookupAttempts,
    hasEmbeddedArtwork = hasEmbeddedArtwork,
    albumArtist = albumArtist
)
