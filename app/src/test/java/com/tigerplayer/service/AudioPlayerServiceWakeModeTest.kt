package com.tigerplayer.service

import android.net.Uri
import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioPlayerServiceWakeModeTest {

    @Test
    fun resolveWakeModeForUri_usesLocalWakeModeForOfflineAndNullUris() {
        assertEquals(C.WAKE_MODE_LOCAL, resolveWakeModeForUri(null))
        assertEquals(C.WAKE_MODE_LOCAL, resolveWakeModeForUri(Uri.parse("content://media/external/audio/media/42")))
        assertEquals(C.WAKE_MODE_LOCAL, resolveWakeModeForUri(Uri.parse("file:///storage/emulated/0/Music/track.flac")))
    }

    @Test
    fun resolveWakeModeForUri_usesNetworkWakeModeForRemoteStreams() {
        assertEquals(C.WAKE_MODE_NETWORK, resolveWakeModeForUri(Uri.parse("https://example.com/stream.mp3")))
        assertEquals(C.WAKE_MODE_NETWORK, resolveWakeModeForUri(Uri.parse("http://nas.local:4533/rest/stream")))
        assertEquals(C.WAKE_MODE_NETWORK, resolveWakeModeForUri(Uri.parse("navidrome://track/123")))
        assertEquals(C.WAKE_MODE_NETWORK, resolveWakeModeForUri(Uri.parse("rtsp://example.com/live")))
        assertEquals(C.WAKE_MODE_NETWORK, resolveWakeModeForUri(Uri.parse("rtmp://example.com/live")))
    }
}
