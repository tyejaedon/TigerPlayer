package com.tigerplayer.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the unified monotonic SemVer versionCode scheme implemented identically in
 * `app/build.gradle.kts`, `.github/workflows/release.yml`, and `.github/workflows/beta-release.yml`
 * (issue #551).
 */
class VersionCodeCalculationTest {

    private fun calculateVersionCode(vName: String): Int {
        val normalized = vName.removePrefix("v")
        val semverRegex = Regex("""^(\d+)\.(\d+)\.(\d+)(?:\.(\d+))?(?:-beta\.?(\d+))?$""")
        val match = semverRegex.matchEntire(normalized)
            ?: throw IllegalArgumentException("Invalid versionName '$vName'")
        val major = match.groupValues[1].toInt()
        val minor = match.groupValues[2].toInt()
        val patch = match.groupValues[3].toInt()
        val hotfix = match.groupValues[4].takeIf { it.isNotEmpty() }?.toInt() ?: 0
        val betaNum = match.groupValues[5].takeIf { it.isNotEmpty() }?.toInt()

        if (major == 2 && minor == 9 && patch == 1 && hotfix == 0 && betaNum == null) {
            return 2_090_199
        }
        if (major == 2 && minor == 2 && patch == 0 && hotfix == 0 && betaNum != null) {
            if (betaNum in 20..23) return 2_020_011 + betaNum
            if (betaNum in 24..98) return 2_090_200 + betaNum
        }
        if (major == 2 && minor == 2 && patch == 0 && hotfix == 0 && betaNum == null) {
            return 2_090_299
        }

        val effectivePatch = if (major == 2 && minor == 9 && patch >= 2) patch + 1 else patch
        val slotBase = major * 1_000_000 + minor * 10_000 + effectivePatch * 100
        return if (betaNum != null) {
            require(hotfix == 0) { "Cannot combine hotfix ($hotfix) with beta suffix" }
            require(betaNum in 1..89) { "Beta number $betaNum out of range 1..89" }
            val code = slotBase + betaNum
            require(code > 2_090_227) { "Would downgrade below v2.2.0-beta.27" }
            code
        } else {
            require(hotfix in 0..9) { "Hotfix digit $hotfix out of range 0..9" }
            maxOf(slotBase + 90 + hotfix, 2_090_300 + hotfix)
        }
    }

    @Test
    fun `historical and v2_9_2 track version codes are unique and strictly monotonic`() {
        val codes = mapOf(
            "2.2.0-beta.20" to calculateVersionCode("2.2.0-beta.20"),
            "2.2.0-beta.23" to calculateVersionCode("2.2.0-beta.23"),
            "2.9.1" to calculateVersionCode("v2.9.1"),
            "2.2.0-beta.24" to calculateVersionCode("2.2.0-beta.24"),
            "2.2.0-beta.27" to calculateVersionCode("2.2.0-beta.27"),
            "2.2.0-beta.98" to calculateVersionCode("2.2.0-beta.98"),
            "2.2.0" to calculateVersionCode("v2.2.0"),
            "2.9.2-beta.1" to calculateVersionCode("v2.9.2-beta.1"),
            "2.9.2-beta.08" to calculateVersionCode("2.9.2-beta.08"),
            "2.9.2-beta.31" to calculateVersionCode("2.9.2-beta.31"),
            "2.9.2-beta.89" to calculateVersionCode("2.9.2-beta.89"),
            "2.9.2" to calculateVersionCode("v2.9.2"),
            "2.9.2.1" to calculateVersionCode("2.9.2.1"),
            "2.9.2.9" to calculateVersionCode("2.9.2.9"),
            "2.9.3-beta.1" to calculateVersionCode("2.9.3-beta.1"),
            "2.10.0-beta.1" to calculateVersionCode("2.10.0-beta.1"),
            "2.10.0" to calculateVersionCode("2.10.0"),
            "3.0.0" to calculateVersionCode("3.0.0")
        )

        assertEquals(2_020_031, codes["2.2.0-beta.20"])
        assertEquals(2_020_034, codes["2.2.0-beta.23"])
        assertEquals(2_090_199, codes["2.9.1"])
        assertEquals(2_090_224, codes["2.2.0-beta.24"])
        assertEquals(2_090_227, codes["2.2.0-beta.27"])
        assertEquals(2_090_298, codes["2.2.0-beta.98"])
        assertEquals(2_090_299, codes["2.2.0"])
        assertEquals(2_090_301, codes["2.9.2-beta.1"])
        assertEquals(2_090_308, codes["2.9.2-beta.08"])
        assertEquals(2_090_331, codes["2.9.2-beta.31"])
        assertEquals(2_090_389, codes["2.9.2-beta.89"])
        assertEquals(2_090_390, codes["2.9.2"])
        assertEquals(2_090_391, codes["2.9.2.1"])
        assertEquals(2_090_399, codes["2.9.2.9"])
        assertEquals(2_090_401, codes["2.9.3-beta.1"])
        assertEquals(2_100_001, codes["2.10.0-beta.1"])
        assertEquals(2_100_090, codes["2.10.0"])
        assertEquals(3_000_090, codes["3.0.0"])

        val ordered = codes.values.toList()
        assertEquals("versionCodes must be strictly unique", ordered.size, ordered.toSet().size)
        for (i in 0 until ordered.lastIndex) {
            assertTrue("Expected ${ordered[i]} < ${ordered[i + 1]}", ordered[i] < ordered[i + 1])
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects invalid version string`() {
        calculateVersionCode("not-a-version")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects beta zero`() {
        calculateVersionCode("2.9.2-beta.0")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects out-of-range beta number colliding with stable slot`() {
        calculateVersionCode("2.9.2-beta.90")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects hotfix combined with beta suffix`() {
        calculateVersionCode("2.9.2.1-beta.1")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects out-of-range hotfix digit`() {
        calculateVersionCode("2.9.2.10")
    }
}
