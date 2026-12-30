package org.mazistorrent.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MagnetSupportTest {

    @Test
    fun magnetUriDetection() {
        assertTrue(MagnetSupport.isMagnetUri("magnet:?xt=urn:btih:abc"))
        assertTrue(MagnetSupport.isMagnetUri("  MAGNET:?xt=urn:btih:abc  "))
        assertFalse(MagnetSupport.isMagnetUri("https://example.com/file.torrent"))
    }

    @Test
    fun mergesFallbackTrackersWithoutDuplicates() {
        val merged = MagnetSupport.mergeTrackers(listOf("udp://tracker.opentrackr.org:1337/announce"))
        assertTrue(merged.size >= MagnetSupport.DEFAULT_TRACKERS.size)
        assertEquals(merged.size, merged.toSet().size)
        assertTrue(merged.contains("udp://open.stealth.si:80/announce"))
    }

    @Test
    fun listenInterfacesIncludeFallbackPorts() {
        val value = MagnetSupport.listenInterfaces(6881)
        assertTrue(value.contains("0.0.0.0:6881"))
        assertTrue(value.contains("[::]:6881"))
        assertTrue(value.contains("0.0.0.0:0"))
    }
}
