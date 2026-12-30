package org.mazistorrent.app.storage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class StorageManagerTest {

    @Test
    fun writableDirectoryProbeSucceeds() {
        val dir = createTempDirectory("mazis-storage").toFile()
        try {
            assertTrue(StorageManager.ensureWritable(dir))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun missingParentThatCannotBeCreatedFails() {
        val dir = File("/proc/mazis-does-not-exist/out")
        assertFalse(StorageManager.ensureWritable(dir))
    }
}
