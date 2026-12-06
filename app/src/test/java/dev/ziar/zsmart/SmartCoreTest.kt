package dev.ziar.zsmart

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class SmartCoreTest {
    @Test fun catalogBootstrapOnlySelectsPreviouslyUnseenRoots() {
        val internal = "internal"
        val sd = "sd-card"
        assertEquals(emptySet<String>(), rootsNeedingBootstrap(listOf(internal), setOf(internal)))
        assertEquals(setOf(sd), rootsNeedingBootstrap(listOf(internal, sd), setOf(internal)))
        assertEquals(emptySet<String>(), rootsNeedingBootstrap(listOf(internal, sd), setOf(internal, sd)))
        assertEquals(setOf(sd), rootsNeedingBootstrap(listOf(sd, sd), emptySet()))
        assertEquals(emptySet<String>(), rootsNeedingBootstrap(emptyList(), setOf(internal)))
    }

    @Test fun sharedCatalogExcludesRestrictedFoldersAndPathsOutsideItsVolume() {
        val root = "/storage/emulated/0"
        assertTrue(allowedSharedPath(root, "$root/DCIM/Camera/IMG.jpg"))
        assertTrue(allowedSharedPath(root, "$root/Android/media/voice.opus"))
        assertTrue(allowedSharedPath(root, "$root/Download/.notes"))
        assertFalse(allowedSharedPath(root, "$root/Android/DATA/example/private.mp3"))
        assertFalse(allowedSharedPath(root, "$root/Android/obb/example"))
        assertFalse(allowedSharedPath(root, "$root/Documents/../DCIM/photo.jpg"))
        assertFalse(allowedSharedPath(root, "/storage/emulated/01/DCIM/photo.jpg"))
    }

    @Test fun hiddenCatalogEntriesAreDetectedInAnyPathSegment() {
        assertTrue(hiddenCatalogPath("Internal storage/Pictures/.thumbs/a.jpg"))
        assertTrue(hiddenCatalogPath("SD card/Download/.hidden.pdf"))
        assertFalse(hiddenCatalogPath("SD card/Download/lecture.1.pdf"))
    }

    @Test fun distinguishesCertificationsAndFilenameFromFolder() {
        val result = Organizer.classify("CCNP-ENCOR.pdf", "University/CCNA", "application/pdf", "", emptyList())
        assertEquals("CCNP", result.category)
        assertEquals(91, result.confidence)
    }

    @Test fun readsPashtoDariAndCustomRules() {
        assertEquals("Research", Organizer.classify("chapter.txt", "", "text/plain", "دا یوه څېړنه ده", emptyList()).category)
        assertEquals("Research", Organizer.classify("chapter.txt", "", "text/plain", "روش تحقیق", emptyList()).category)
        assertEquals("Lab", Organizer.classify("example.txt", "", "text/plain", "روتر مركزی", listOf(Rule("Lab", "مرکزی"))).category)
    }

    @Test fun doesNotMatchKeywordsInsideUnrelatedWords() {
        assertEquals(0, Organizer.classify("linuxer.txt", "", "text/plain", "", emptyList()).confidence)
    }

    @Test fun safeNamesRejectTraversalAndControlCharacters() {
        listOf("", ".", "..", "one/two", "one\\two", "bad\nname", "ښ".repeat(130)).forEach { unsafe ->
            assertThrows(InvalidName::class.java) { checkedName(unsafe) }
        }
        assertEquals("پوهنتون ۱.pdf", checkedName(" پوهنتون ۱.pdf "))
    }

    @Test fun verifiesContentAndSupportsCancellationCheck() {
        val original = "data".repeat(70000).toByteArray()
        val copy = ByteArrayOutputStream()
        var checks = 0
        val expected = digest(original.inputStream(), copy) { checks++ }
        assertTrue(checks > 3)
        assertArrayEquals(original, copy.toByteArray())
        assertArrayEquals(expected, digest(copy.toByteArray().inputStream()))
        assertFalse(expected.contentEquals(digest("changed".byteInputStream())))
    }

    @Test fun archiveMembersRejectUnsafePaths() {
        assertEquals(listOf("notes", "پښتو.txt"), safeArchiveSegments("notes/پښتو.txt"))
        listOf("../file", "/file", "C:/file", "dir/../file", "dir\\file", "dir//file", "dir/ file")
            .forEach { invalid -> assertThrows(InvalidName::class.java) { safeArchiveSegments(invalid) } }
    }

    @Test fun extractsBoundedOfficeTextAndPlainText() {
        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use { out ->
            out.putNextEntry(ZipEntry("word/document.xml"))
            out.write("<w:p><w:t>د څېړنې سند</w:t></w:p>".toByteArray())
            out.closeEntry()
        }
        assertTrue(documentText("test.docx", { zip.toByteArray().inputStream() }).contains("څېړنې"))
        assertEquals(65536, documentText("test.txt", { ByteArray(90000) { 'a'.code.toByte() }.inputStream() }).length)
    }
}
