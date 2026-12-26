package com.mcode.grammarkey.version

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionInfoTest {

    @Test
    fun parsesTheBuildStamp() {
        val v = VersionInfo.parse("1.0.0-build-20261226-090507Z")
        assertEquals("1.0.0", v.base)
        assertEquals("20261226-090507Z", v.build)
        assertEquals("1.0.0 · build 20261226-090507Z", v.display)
    }

    @Test
    fun handlesAVersionWithoutAStamp() {
        val v = VersionInfo.parse("1.2.3")
        assertEquals("1.2.3", v.base)
        assertEquals("", v.build)
        assertEquals("1.2.3", v.display)
    }

    @Test
    fun aLaterStampIsANewerVersion() {
        val older = VersionInfo.parse("1.0.0-build-20261226-060750Z")
        val newer = VersionInfo.parse("1.0.0-build-20261226-090507Z")
        assertTrue(newer.isNewerThan(older))
        assertFalse(older.isNewerThan(newer))
        assertFalse(newer.isNewerThan(newer))
    }

    @Test
    fun fallsBackToTheNumberedPartWithoutStamps() {
        assertTrue(VersionInfo.parse("1.1.0").isNewerThan(VersionInfo.parse("1.0.9")))
        assertFalse(VersionInfo.parse("1.0.0").isNewerThan(VersionInfo.parse("1.0.0")))
        assertTrue(VersionInfo.parse("2.0.0").isNewerThan(VersionInfo.parse("1.99.99")))
    }

    @Test
    fun comparesVersionsPartByPart() {
        assertEquals(0, VersionInfo.compareBase("1.0.0", "1.0.0"))
        assertTrue(VersionInfo.compareBase("1.2.0", "1.10.0") < 0)
        assertTrue(VersionInfo.compareBase("1.10.0", "1.9.9") > 0)
        assertEquals(0, VersionInfo.compareBase("1.0", "1.0.0"))
    }

    @Test
    fun comparesTwoVersionNames() {
        assertTrue(VersionInfo.isNewer("1.0.0-build-20261226-090507Z", "1.0.0-build-20261226-060750Z"))
        assertFalse(VersionInfo.isNewer("1.0.0-build-20261226-060750Z", "1.0.0-build-20261226-090507Z"))
    }
}
