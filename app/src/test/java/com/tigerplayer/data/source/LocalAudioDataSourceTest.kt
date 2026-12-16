package com.tigerplayer.data.source

import android.content.ContentResolver
import android.content.Context
import android.database.MatrixCursor
import android.provider.MediaStore
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class LocalAudioDataSourceTest {

    private fun buildCursor(): MatrixCursor = MatrixCursor(
        arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED
        )
    ).apply {
        addRow(arrayOf<Any>(1L, "Track", "Artist", 180_000L, 10L, "audio/mpeg", "Album", 1002, "/music/a.mp3", 2024, 100L, 200L))
    }

    @Test
    @Config(sdk = [29])
    fun `getLocalAudioFiles omits API 30 bitrate and samplerate columns on Android 10`() = runTest {
        val context = mockk<Context>()
        val contentResolver = mockk<ContentResolver>()
        every { context.contentResolver } returns contentResolver
        val projectionSlot = slot<Array<String>>()
        every {
            contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                capture(projectionSlot),
                any(),
                isNull(),
                any()
            )
        } returns buildCursor()

        val status = LocalAudioDataSource(context).getLocalAudioFiles().last()

        assertTrue(status is LocalAudioDataSource.ScanStatus.Complete)
        val tracks = (status as LocalAudioDataSource.ScanStatus.Complete).tracks
        assertEquals(1, tracks.size)
        assertEquals(0, tracks.single().bitrate)
        assertEquals(0, tracks.single().sampleRate)
        assertEquals(2, tracks.single().trackNumber)
        assertFalse(MediaStore.Audio.Media.BITRATE in projectionSlot.captured)
        assertFalse(MediaStore.Audio.Media.SAMPLERATE in projectionSlot.captured)
    }

    @Test
    @Config(sdk = [34])
    fun `getLocalAudioFiles queries bitrate and samplerate columns on Android 11 plus`() = runTest {
        val context = mockk<Context>()
        val contentResolver = mockk<ContentResolver>()
        every { context.contentResolver } returns contentResolver
        val projectionSlot = slot<Array<String>>()
        every {
            contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                capture(projectionSlot),
                any(),
                isNull(),
                any()
            )
        } returns buildCursor()

        LocalAudioDataSource(context).getLocalAudioFiles().last()

        assertTrue(MediaStore.Audio.Media.BITRATE in projectionSlot.captured)
        assertTrue(MediaStore.Audio.Media.SAMPLERATE in projectionSlot.captured)
    }
}
