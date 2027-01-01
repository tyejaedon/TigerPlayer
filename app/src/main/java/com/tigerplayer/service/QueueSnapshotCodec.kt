package com.tigerplayer.service

import android.net.Uri
import androidx.media3.common.MediaItem
import com.tigerplayer.data.model.AudioTrack

/**
 * Serializes and deserializes playback queue snapshots for persistence across process death.
 * Preserves the exact 23-field wire format (0..22) and tolerates legacy 6..18-field snapshots.
 */
internal object QueueSnapshotCodec {

    const val QUEUE_ITEM_SEPARATOR = "\u001F"
    const val QUEUE_FIELD_SEPARATOR = "\u001E"

    fun serialize(queue: List<MediaItem>): String {
        return queue.joinToString(QUEUE_ITEM_SEPARATOR) { item ->
            val metadata = item.mediaMetadata
            val extras = metadata.extras
            listOf(
                Uri.encode(item.mediaId),
                Uri.encode(item.localConfiguration?.uri?.toString().orEmpty()),
                Uri.encode(metadata.title?.toString().orEmpty()),
                Uri.encode(metadata.artist?.toString().orEmpty()),
                Uri.encode(metadata.albumTitle?.toString().orEmpty()),
                Uri.encode(metadata.artworkUri?.toString().orEmpty()),
                Uri.encode((extras?.getBoolean(MediaControllerManager.META_IS_LOCAL, false) ?: false).toString()),
                Uri.encode((extras?.getBoolean(MediaControllerManager.META_IS_REMOTE, false) ?: false).toString()),
                Uri.encode((extras?.getLong(MediaControllerManager.META_DURATION_MS, 0L) ?: 0L).toString()),
                Uri.encode(extras?.getString(MediaControllerManager.META_MIME_TYPE).orEmpty()),
                Uri.encode((extras?.getInt(MediaControllerManager.META_BITRATE, 0) ?: 0).toString()),
                Uri.encode((extras?.getInt(MediaControllerManager.META_SAMPLE_RATE, 0) ?: 0).toString()),
                Uri.encode((extras?.getInt(MediaControllerManager.META_TRACK_NUMBER, 0) ?: 0).toString()),
                Uri.encode(extras?.getString(MediaControllerManager.META_SERVER_PATH).orEmpty()),
                Uri.encode(extras?.getString(MediaControllerManager.META_YEAR).orEmpty()),
                Uri.encode((extras?.getLong(MediaControllerManager.META_DATE_ADDED, 0L) ?: 0L).toString()),
                Uri.encode((extras?.getBoolean(MediaControllerManager.META_IS_LIKED, false) ?: false).toString()),
                Uri.encode(extras?.getString(MediaControllerManager.META_PATH).orEmpty()),
                Uri.encode(
                    if (extras?.containsKey(MediaControllerManager.META_REPLAYGAIN_TRACK_DB) == true) {
                        extras.getDouble(MediaControllerManager.META_REPLAYGAIN_TRACK_DB).toString()
                    } else ""
                ),
                Uri.encode(
                    if (extras?.containsKey(MediaControllerManager.META_REPLAYGAIN_ALBUM_DB) == true) {
                        extras.getDouble(MediaControllerManager.META_REPLAYGAIN_ALBUM_DB).toString()
                    } else ""
                ),
                Uri.encode(
                    if (extras?.containsKey(MediaControllerManager.META_REPLAYGAIN_TRACK_PEAK) == true) {
                        extras.getDouble(MediaControllerManager.META_REPLAYGAIN_TRACK_PEAK).toString()
                    } else ""
                ),
                Uri.encode(
                    if (extras?.containsKey(MediaControllerManager.META_REPLAYGAIN_ALBUM_PEAK) == true) {
                        extras.getDouble(MediaControllerManager.META_REPLAYGAIN_ALBUM_PEAK).toString()
                    } else ""
                ),
                Uri.encode((extras?.getBoolean(MediaControllerManager.META_IS_AUTO_QUEUED, false) ?: false).toString())
            ).joinToString(QUEUE_FIELD_SEPARATOR)
        }
    }

    fun deserialize(snapshot: String?): List<AudioTrack> {
        if (snapshot.isNullOrBlank()) return emptyList()

        return snapshot.split(QUEUE_ITEM_SEPARATOR)
            .filter { it.isNotBlank() }
            .mapNotNull { encodedItem ->
                val fields = encodedItem.split(QUEUE_FIELD_SEPARATOR)
                if (fields.size < 6) return@mapNotNull null

                val id = Uri.decode(fields[0]).orEmpty()
                if (id.isBlank()) return@mapNotNull null

                val uriString = Uri.decode(fields[1]).orEmpty()
                val title = Uri.decode(fields[2]).orEmpty().ifBlank { "Unknown" }
                val artist = Uri.decode(fields[3]).orEmpty().ifBlank { "Unknown Artist" }
                val album = Uri.decode(fields[4]).orEmpty().ifBlank { "Unknown Album" }
                val artworkString = Uri.decode(fields[5]).orEmpty()
                val isLocal = fields.getOrNull(6)?.let(Uri::decode)?.toBooleanStrictOrNull() ?: false
                val isRemote = fields.getOrNull(7)?.let(Uri::decode)?.toBooleanStrictOrNull()
                    ?: uriString.isNotBlank()
                val durationMs = fields.getOrNull(8)?.let(Uri::decode)?.toLongOrNull() ?: 0L
                val mimeType = fields.getOrNull(9)?.let(Uri::decode).orEmpty().ifBlank { "audio/unknown" }
                val bitrate = fields.getOrNull(10)?.let(Uri::decode)?.toIntOrNull() ?: 0
                val sampleRate = fields.getOrNull(11)?.let(Uri::decode)?.toIntOrNull() ?: 0
                val trackNumber = fields.getOrNull(12)?.let(Uri::decode)?.toIntOrNull() ?: 0
                val serverPath = fields.getOrNull(13)?.let(Uri::decode)?.ifBlank { null }
                val year = fields.getOrNull(14)?.let(Uri::decode)?.ifBlank { null }
                val dateAdded = fields.getOrNull(15)?.let(Uri::decode)?.toLongOrNull() ?: 0L
                val isLiked = fields.getOrNull(16)?.let(Uri::decode)?.toBooleanStrictOrNull() ?: false
                val path = fields.getOrNull(17)?.let(Uri::decode)?.ifBlank { null }
                val replayGainTrackDb = fields.getOrNull(18)?.let(Uri::decode)?.toDoubleOrNull()
                val replayGainAlbumDb = fields.getOrNull(19)?.let(Uri::decode)?.toDoubleOrNull()
                val replayGainTrackPeak = fields.getOrNull(20)?.let(Uri::decode)?.toDoubleOrNull()
                val replayGainAlbumPeak = fields.getOrNull(21)?.let(Uri::decode)?.toDoubleOrNull()
                val isAutoQueued = fields.getOrNull(22)?.let(Uri::decode)?.toBooleanStrictOrNull() ?: false

                AudioTrack(
                    id = id,
                    title = title,
                    artist = artist,
                    album = album,
                    uri = uriString.takeIf { it.isNotBlank() }?.let(Uri::parse) ?: Uri.EMPTY,
                    artworkUri = artworkString.takeIf { it.isNotBlank() }?.let(Uri::parse) ?: Uri.EMPTY,
                    durationMs = durationMs,
                    mimeType = mimeType,
                    isLocal = isLocal,
                    isRemote = isRemote,
                    bitrate = bitrate,
                    sampleRate = sampleRate,
                    trackNumber = trackNumber,
                    serverPath = serverPath,
                    year = year,
                    dateAdded = dateAdded,
                    isLiked = isLiked,
                    path = path,
                    replayGainTrackDb = replayGainTrackDb,
                    replayGainAlbumDb = replayGainAlbumDb,
                    replayGainTrackPeak = replayGainTrackPeak,
                    replayGainAlbumPeak = replayGainAlbumPeak,
                    isAutoQueued = isAutoQueued
                )
            }
    }
}
