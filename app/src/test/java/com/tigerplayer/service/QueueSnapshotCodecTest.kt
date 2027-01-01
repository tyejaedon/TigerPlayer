package com.tigerplayer.service

import android.net.Uri
import com.tigerplayer.data.model.AudioTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QueueSnapshotCodecTest {

    @Test
    fun roundTrip_preservesAll23FieldsForLocalAndRemoteTracks() {
        val localTrack = AudioTrack(
            id = "local-1",
            title = "Nightfall in 東京 🌙",
            artist = "Björk & مرحبا",
            album = "Été 2026",
            uri = Uri.parse("content://media/external/audio/media/42"),
            artworkUri = Uri.parse("content://media/external/audio/albumart/9"),
            durationMs = 245_678L,
            mimeType = "audio/flac",
            isLocal = true,
            isRemote = false,
            bitrate = 1_411_000,
            sampleRate = 96_000,
            trackNumber = 7,
            serverPath = null,
            year = "2026",
            dateAdded = 1_700_000_000L,
            isLiked = true,
            path = "/storage/emulated/0/Music/Nightfall.flac",
            replayGainTrackDb = -6.25,
            replayGainAlbumDb = -5.1,
            replayGainTrackPeak = 0.98,
            replayGainAlbumPeak = 0.99,
            isAutoQueued = false
        )
        val remoteTrack = AudioTrack(
            id = "navidrome_abc",
            title = "Sep\u001EField\u001FItem %20 = &",
            artist = "Artist\u001EOne",
            album = "Album\u001FTwo",
            uri = Uri.parse("navidrome://stream/abc?foo=1&bar=2"),
            artworkUri = Uri.EMPTY,
            durationMs = 180_000L,
            mimeType = "audio/mpeg",
            isLocal = false,
            isRemote = true,
            bitrate = 320_000,
            sampleRate = 44_100,
            trackNumber = 1,
            serverPath = "/srv/music/a%b.mp3",
            year = null,
            dateAdded = 0L,
            isLiked = false,
            path = null,
            replayGainTrackDb = null,
            replayGainAlbumDb = null,
            replayGainTrackPeak = null,
            replayGainAlbumPeak = null,
            isAutoQueued = true
        )

        val encoded = QueueSnapshotCodec.serialize(
            listOf(
                MediaItemConverter.toMediaItem(localTrack),
                MediaItemConverter.toMediaItem(remoteTrack)
            )
        )
        val decoded = QueueSnapshotCodec.deserialize(encoded)

        assertEquals(2, decoded.size)
        val d0 = decoded[0]
        assertEquals(localTrack.id, d0.id)
        assertEquals(localTrack.title, d0.title)
        assertEquals(localTrack.artist, d0.artist)
        assertEquals(localTrack.album, d0.album)
        assertEquals(localTrack.uri, d0.uri)
        assertEquals(localTrack.artworkUri, d0.artworkUri)
        assertEquals(localTrack.durationMs, d0.durationMs)
        assertEquals(localTrack.mimeType, d0.mimeType)
        assertTrue(d0.isLocal)
        assertFalse(d0.isRemote)
        assertEquals(localTrack.bitrate, d0.bitrate)
        assertEquals(localTrack.sampleRate, d0.sampleRate)
        assertEquals(localTrack.trackNumber, d0.trackNumber)
        assertNull(d0.serverPath)
        assertEquals("2026", d0.year)
        assertEquals(1_700_000_000L, d0.dateAdded)
        assertTrue(d0.isLiked)
        assertEquals(localTrack.path, d0.path)
        assertEquals(-6.25, d0.replayGainTrackDb!!, 0.0001)
        assertEquals(-5.1, d0.replayGainAlbumDb!!, 0.0001)
        assertEquals(0.98, d0.replayGainTrackPeak!!, 0.0001)
        assertEquals(0.99, d0.replayGainAlbumPeak!!, 0.0001)
        assertFalse(d0.isAutoQueued)

        val d1 = decoded[1]
        assertEquals(remoteTrack.id, d1.id)
        assertEquals(remoteTrack.title, d1.title)
        assertEquals(remoteTrack.artist, d1.artist)
        assertEquals(remoteTrack.album, d1.album)
        assertEquals(remoteTrack.uri, d1.uri)
        assertEquals(Uri.EMPTY, d1.artworkUri)
        assertEquals(remoteTrack.serverPath, d1.serverPath)
        assertNull(d1.year)
        assertNull(d1.path)
        assertNull(d1.replayGainTrackDb)
        assertTrue(d1.isAutoQueued)
    }

    @Test
    fun deserialize_supportsLegacy6FieldAnd18FieldSnapshots() {
        val f = QueueSnapshotCodec.QUEUE_FIELD_SEPARATOR
        val legacy6 = listOf(
            "id-6",
            Uri.encode("https://example.com/a.mp3"),
            "Legacy Title",
            "Legacy Artist",
            "Legacy Album",
            ""
        ).joinToString(f)

        val decoded6 = QueueSnapshotCodec.deserialize(legacy6)
        assertEquals(1, decoded6.size)
        assertEquals("id-6", decoded6[0].id)
        assertEquals("Legacy Title", decoded6[0].title)
        assertEquals("audio/unknown", decoded6[0].mimeType)
        assertTrue(decoded6[0].isRemote)
        assertFalse(decoded6[0].isAutoQueued)

        val legacy18 = listOf(
            "id-18", "file%3A%2F%2F%2Fsong.flac", "T18", "A18", "Alb18", "",
            "true", "false", "200000", "audio%2Fflac", "1000", "48000", "3",
            "", "2020", "123", "true", Uri.encode("/music/song.flac")
        ).joinToString(f)
        val decoded18 = QueueSnapshotCodec.deserialize(legacy18)
        assertEquals(1, decoded18.size)
        assertEquals("/music/song.flac", decoded18[0].path)
        assertTrue(decoded18[0].isLiked)
        assertNull(decoded18[0].replayGainTrackDb)
        assertFalse(decoded18[0].isAutoQueued)
    }

    @Test
    fun deserialize_ignoresBlankCorruptAndShortEntries() {
        assertTrue(QueueSnapshotCodec.deserialize(null).isEmpty())
        assertTrue(QueueSnapshotCodec.deserialize("   ").isEmpty())

        val f = QueueSnapshotCodec.QUEUE_FIELD_SEPARATOR
        val sep = QueueSnapshotCodec.QUEUE_ITEM_SEPARATOR
        val shortEntry = listOf("a", "b", "c").joinToString(f)
        val blankId = listOf("", "uri", "Title", "Artist", "Album", "").joinToString(f)
        val garbageNumbers = listOf(
            "ok-1", "", "", "", "", "",
            "notbool", "notbool", "NaN", "", "oops", "bad", "x",
            "", "", "nope", "maybe", "", "nope", "nope", "nope", "nope", "maybe"
        ).joinToString(f)

        val decoded = QueueSnapshotCodec.deserialize(listOf(shortEntry, blankId, garbageNumbers).joinToString(sep))
        assertEquals(1, decoded.size)
        assertEquals("ok-1", decoded[0].id)
        assertEquals("Unknown", decoded[0].title)
        assertEquals("Unknown Artist", decoded[0].artist)
        assertEquals("Unknown Album", decoded[0].album)
        assertEquals(0L, decoded[0].durationMs)
        assertNull(decoded[0].replayGainTrackDb)
    }
}
