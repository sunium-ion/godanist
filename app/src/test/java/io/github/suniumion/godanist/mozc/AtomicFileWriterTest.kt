package io.github.suniumion.godanist.mozc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AtomicFileWriterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun overwritesExistingFileAtomicallyWithoutLeavingTempFile() {
        val target = tempFolder.newFile("data.txt")
        target.writeText("original")

        AtomicFileWriter.write(target) { out ->
            out.write("updated".toByteArray(Charsets.UTF_8))
        }

        assertEquals("updated", target.readText(Charsets.UTF_8))
        assertFalse(File(target.parentFile, "${target.name}.tmp").exists())
    }

    @Test
    fun preservesOriginalFileAndCleansTempFileWhenWriterThrows() {
        val target = tempFolder.newFile("data.txt")
        target.writeText("original")

        var caught = false
        try {
            AtomicFileWriter.write(target) { out ->
                out.write("partial".toByteArray(Charsets.UTF_8))
                throw IllegalStateException("simulated crash")
            }
        } catch (_: IllegalStateException) {
            caught = true
        }

        assertEquals(true, caught)
        assertEquals("original", target.readText(Charsets.UTF_8))
        assertFalse(File(target.parentFile, "${target.name}.tmp").exists())
    }
}
