package com.lokeachess.app.update

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.io.File

class UpdateFilesTest {
    private val directory: File = Files.createTempDirectory("lokeachess-updates").toFile()

    @After
    fun tearDown() {
        directory.deleteRecursively()
    }

    @Test
    fun deletesDownloadedApksForInstalledOrOlderVersions() {
        val old = File(directory, "lokeachess-1.7.apk").apply { writeText("old") }
        val current = File(directory, "lokeachess-1.8.apk").apply { writeText("current") }
        val newer = File(directory, "lokeachess-1.9.apk").apply { writeText("newer") }
        val unrelated = File(directory, "notes.txt").apply { writeText("keep") }

        val removed = UpdateFiles.cleanupInstalled(directory, "1.8", 10_800)

        assertEquals(setOf(old.name, current.name), removed.map { it.name }.toSet())
        assertFalse(old.exists())
        assertFalse(current.exists())
        assertTrue(newer.exists())
        assertTrue(unrelated.exists())
    }

    @Test
    fun oldZeroZeroBuildOnlyDeletesItsOwnDownload() {
        val installed = File(directory, "lokeachess-0.0.29.apk").apply { writeText("old") }
        val newer = File(directory, "lokeachess-1.8.apk").apply { writeText("newer") }

        val removed = UpdateFiles.cleanupInstalled(directory, "0.0.29", 29)

        assertEquals(listOf(installed.name), removed.map { it.name })
        assertFalse(installed.exists())
        assertTrue(newer.exists())
    }

    @Test
    fun deletesInterruptedPartsForInstalledOrOlderVersions() {
        val oldPart = File(directory, "lokeachess-1.7.apk.part").apply { writeText("old") }
        val newerPart = File(directory, "lokeachess-1.9.apk.part").apply { writeText("newer") }

        val removed = UpdateFiles.cleanupInstalled(directory, "1.8", 10_800)

        assertEquals(listOf(oldPart.name), removed.map { it.name })
        assertFalse(oldPart.exists())
        assertTrue(newerPart.exists())
    }

    @Test
    fun ignoresFilesWithoutAVersionName() {
        val invalid = File(directory, "lokeachess-release.apk").apply { writeText("invalid") }
        val removed = UpdateFiles.cleanupInstalled(directory, "1.8", 10_800)
        assertTrue(removed.isEmpty())
        assertTrue(invalid.exists())
    }
}
