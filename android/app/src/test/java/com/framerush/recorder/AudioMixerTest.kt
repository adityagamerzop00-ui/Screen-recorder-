package com.framerush.recorder

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioMixerTest {
    @Test fun combinesWithoutClipping() {
        assertEquals(32767, AudioMixer.mix(32767, 32767, true, true).toInt())
        assertEquals(-32768, AudioMixer.mix(-32768, -32768, true, true).toInt())
        assertEquals(5000, AudioMixer.mix(10000, 0, true, true).toInt())
    }
    @Test fun preservesSingleSource() {
        assertEquals(12000, AudioMixer.mix(12000, 0, true, false).toInt())
        assertEquals(-12000, AudioMixer.mix(0, -12000, false, true).toInt())
    }
}
