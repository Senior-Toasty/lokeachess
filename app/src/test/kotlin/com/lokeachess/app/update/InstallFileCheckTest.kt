package com.lokeachess.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class InstallFileCheckTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun aMissingFileIsReportedBeforeASessionIsCreated() {
        val problem = InstallFileCheck.problem(
            file = File(folder.root, "gone.apk"),
            expectedSize = null,
            expectedSha256 = null,
        )
        assertTrue(problem!!.contains("missing"))
    }

    @Test
    fun aTruncatedFileIsReported() {
        val file = folder.newFile("partial.apk").apply { writeBytes(ByteArray(4)) }
        val problem = InstallFileCheck.problem(file, expectedSize = 100, expectedSha256 = null)
        assertTrue(problem!!.contains("incomplete"))
        assertTrue(problem.contains("4 of 100"))
    }

    @Test
    fun aFileThatNoLongerMatchesTheReleaseChecksumIsReported() {
        val file = folder.newFile("changed.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val problem = InstallFileCheck.problem(
            file = file,
            expectedSize = null,
            expectedSha256 = "0".repeat(64),
        )
        assertTrue(problem!!.contains("checksum"))
    }

    @Test
    fun aFileThatMatchesSizeAndChecksumPasses() {
        val file = folder.newFile("ok.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertNull(
            InstallFileCheck.problem(
                file = file,
                expectedSize = 3,
                expectedSha256 = Checksums.sha256(file),
            ),
        )
    }

    @Test
    fun anUnrecordedChecksumSkipsTheChecksumComparison() {
        val file = folder.newFile("unsigned.apk").apply { writeBytes(byteArrayOf(9)) }
        assertNull(InstallFileCheck.problem(file, expectedSize = 1, expectedSha256 = null))
    }

    @Test
    fun theIncompleteMessageNamesBothSizes() {
        val file = folder.newFile("short.apk").apply { writeBytes(ByteArray(2)) }
        assertEquals(
            "The downloaded update file is incomplete: 2 of 10 bytes.",
            InstallFileCheck.problem(file, expectedSize = 10, expectedSha256 = null),
        )
    }
}
