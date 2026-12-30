package org.mazistorrent.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {

    @Test
    fun testFormatBytes() {
        assertEquals("0 B", Formatters.formatBytes(0))
        assertEquals("512 B", Formatters.formatBytes(512))
        assertEquals("1.0 KB", Formatters.formatBytes(1024))
        assertEquals("1.5 MB", Formatters.formatBytes(1572864))
        assertEquals("2.0 GB", Formatters.formatBytes(2147483648L))
    }

    @Test
    fun testFormatSpeed() {
        assertEquals("0 B/s", Formatters.formatSpeed(0))
        assertEquals("1.0 MB/s", Formatters.formatSpeed(1048576))
    }

    @Test
    fun testFormatEta() {
        assertEquals("∞", Formatters.formatEta(-1))
        assertEquals("45s", Formatters.formatEta(45))
        assertEquals("5m 30s", Formatters.formatEta(330))
        assertEquals("2h 15m", Formatters.formatEta(8100))
        assertEquals("1d 2h", Formatters.formatEta(93600))
    }

    @Test
    fun testFormatRatio() {
        assertEquals("0.00", Formatters.formatRatio(0f))
        assertEquals("1.50", Formatters.formatRatio(1.5f))
        assertEquals("0.85", Formatters.formatRatio(0.8523f))
    }
}
