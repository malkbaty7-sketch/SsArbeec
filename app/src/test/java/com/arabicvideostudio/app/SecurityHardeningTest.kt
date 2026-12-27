package com.arabicvideostudio.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SecurityHardeningTest {

    @Test
    fun sanitizeFileName_blocksTraversalAndControlChars() {
        val raw = "../../etc/passwd\u0000\r\n"
        val cleaned = sanitizeFileName(raw, fallback = "video")
        assertFalse(cleaned.contains(".."))
        assertFalse(cleaned.contains("/"))
        assertFalse(cleaned.contains("\\"))
        assertFalse(cleaned.contains('\u0000'))
        assertFalse(cleaned.contains('\n'))
        assertFalse(cleaned.contains('\r'))
        assertTrue(cleaned.isNotBlank())
    }

    @Test
    fun sanitizeFileName_fallsBackWhenEmptyOrDotsOnly() {
        assertEquals("project", sanitizeFileName("   ", fallback = "project"))
        assertEquals("project", sanitizeFileName(".../..", fallback = "project"))
    }

    @Test
    fun sanitizeFileName_capsLength() {
        val longName = "أ".repeat(150)
        assertTrue(sanitizeFileName(longName, maxLength = 80).length <= 80)
    }

    @Test
    fun exportFileName_sanitizesProjectTitle() {
        val project = VideoProject(title = "../evil:name*?.mp4", platform = "YouTube 16:9")
        val name = exportFileName(project, "project", "20261227")
        assertFalse(name.contains(".."))
        assertFalse(name.contains("/"))
        assertFalse(name.contains(":"))
        assertFalse(name.contains("*"))
        assertFalse(name.contains("?"))
    }

    @Test
    fun isFileInsideDir_blocksParentTraversalAndBaseDirItself() {
        val base = Files.createTempDirectory("avs_test_base").toFile()
        val outside = Files.createTempDirectory("avs_test_outside").toFile()
        try {
            val validChild = File(base, "arabic_video_123.mp4")
            val escaped = File(base, "../${outside.name}/secret.json")
            assertTrue(isFileInsideDir(validChild, base))
            assertFalse(isFileInsideDir(base, base))
            assertFalse(isFileInsideDir(escaped, base))
            assertFalse(isFileInsideDir(File(outside, "secret.json"), base))
        } finally {
            base.deleteRecursively()
            outside.deleteRecursively()
        }
    }
}
