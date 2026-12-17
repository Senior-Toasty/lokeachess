package com.lokeachess.app.update

import java.io.File

/**
 * Integrity guard for the file a PackageInstaller session is about to be created for. The full
 * check (checksum, package name, version code, signer) runs in [UpdateRepository] before the
 * install is requested; this one catches a file that changed or was truncated since then, because
 * a session committed for a broken file only fails later with a raw status.
 */
object InstallFileCheck {
    fun problem(file: File, expectedSize: Long?, expectedSha256: String?): String? {
        if (!file.isFile) {
            return "The downloaded update file is missing. Download it again."
        }
        if (expectedSize != null && expectedSize > 0 && file.length() != expectedSize) {
            return "The downloaded update file is incomplete: ${file.length()} of $expectedSize bytes."
        }
        if (!expectedSha256.isNullOrBlank()) {
            val actual = Checksums.sha256(file)
            if (!expectedSha256.equals(actual, ignoreCase = true)) {
                return "The downloaded update file no longer matches the release checksum."
            }
        }
        return null
    }
}
