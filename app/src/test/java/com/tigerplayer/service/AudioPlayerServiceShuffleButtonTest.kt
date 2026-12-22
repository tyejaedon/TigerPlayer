package com.tigerplayer.service

import com.tigerplayer.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AudioPlayerServiceShuffleButtonTest {

    @Test
    fun `resolveShuffleButtonSpec returns distinct drawables and labels for on and off`() {
        val (onIcon, onLabel) = AudioPlayerService.resolveShuffleButtonSpec(shuffleEnabled = true)
        val (offIcon, offLabel) = AudioPlayerService.resolveShuffleButtonSpec(shuffleEnabled = false)

        assertEquals(R.drawable.ic_material_shuffle_on, onIcon)
        assertEquals("Shuffle on", onLabel)
        assertEquals(R.drawable.ic_material_shuffle_off, offIcon)
        assertEquals("Shuffle off", offLabel)
        assertNotEquals(onIcon, offIcon)
        assertNotEquals(onLabel, offLabel)
    }
}
