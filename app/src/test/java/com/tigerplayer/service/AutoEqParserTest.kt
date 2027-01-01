package com.tigerplayer.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoEqParserTest {

    @Test
    fun parseWithDiagnostics_parsesValidProfileIncludingCommaDecimalsAndDefaultQ() {
        val raw = """
            # Sample AutoEq profile
            Preamp: -4,5 dB
            Filter 1: ON PK Fc 100 Hz Gain -2,5 dB Q 1,41
            Filter 2: ON LSC Fc 105 Hz Gain 5.0 dB
            Filter 3: ON HSC Fc 10000 Hz Gain -1.2 dB Q 0.707
        """.trimIndent()

        val result = AutoEqParser.parseWithDiagnostics(raw, "Test Cans")

        assertTrue("Expected zero warnings for valid profile: ${result.warnings}", result.warnings.isEmpty())
        assertEquals("Test Cans", result.profile.name)
        assertEquals(-4.5f, result.profile.preamp, 0.001f)
        assertEquals(3, result.profile.bands.size)

        assertEquals("PK", result.profile.bands[0].type)
        assertEquals(100f, result.profile.bands[0].frequency, 0.01f)
        assertEquals(-2.5f, result.profile.bands[0].gain, 0.01f)
        assertEquals(1.41f, result.profile.bands[0].q, 0.01f)

        assertEquals(1.0f, result.profile.bands[1].q, 0.001f)
        assertEquals(5.0f, result.profile.bands[1].gain, 0.01f)
    }

    @Test
    fun parseWithDiagnostics_reportsPerLineWarningsAndKeepsValidSiblingBands() {
        val raw = """
            Preamp: abc dB
            Filter 1: ON
            Filter 2: ON PK Fc 250 Hz Gain 3.0 dB Q 1.2
            Filter 3: ON PK Gain 2.0 dB Q 1.0
            Filter 4: ON PK Fc -50 Hz Gain 1.0 dB Q 1.0
            Filter 5: ON PK Fc 1000 Hz Q 1.0
            Filter 6: ON PK Fc 2000 Hz Gain bad dB Q 1.0
            Filter 7: ON PK Fc 4000 Hz Gain -1.5 dB Q zero
        """.trimIndent()

        val result = AutoEqParser.parseWithDiagnostics(raw, "Broken Profile")

        assertEquals(0f, result.profile.preamp, 0.001f)
        // Line 3 (Filter 2) and line 8 (Filter 7, Q defaulted to 1.0) should parse cleanly
        assertEquals(2, result.profile.bands.size)
        assertEquals(250f, result.profile.bands[0].frequency, 0.01f)
        assertEquals(4000f, result.profile.bands[1].frequency, 0.01f)
        assertEquals(1.0f, result.profile.bands[1].q, 0.001f)

        assertEquals(7, result.warnings.size)
        assertTrue(result.warnings.any { it.startsWith("Line 1:") && it.contains("preamp") })
        assertTrue(result.warnings.any { it.startsWith("Line 2:") && it.contains("truncated") })
        assertTrue(result.warnings.any { it.startsWith("Line 4:") && it.contains("missing Fc") })
        assertTrue(result.warnings.any { it.startsWith("Line 5:") && it.contains("invalid Fc") })
        assertTrue(result.warnings.any { it.startsWith("Line 6:") && it.contains("missing Gain") })
        assertTrue(result.warnings.any { it.startsWith("Line 7:") && it.contains("invalid Gain") })
        assertTrue(result.warnings.any { it.startsWith("Line 8:") && it.contains("defaulting to 1.0") })
    }

    @Test
    fun parseWithDiagnostics_handlesEmptyInputCleanly() {
        val result = AutoEqParser.parseWithDiagnostics("", "Empty")
        assertTrue(result.warnings.isEmpty())
        assertTrue(result.profile.bands.isEmpty())
        assertEquals(0f, result.profile.preamp, 0.001f)
    }
}
