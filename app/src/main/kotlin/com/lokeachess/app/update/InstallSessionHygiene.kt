package com.lokeachess.app.update

data class InstallSessionSnapshot(
    val sessionId: Int,
    val isActive: Boolean,
)

/**
 * `PackageInstaller.getMySessions()` only returns sessions owned by this app, so cleanup
 * never touches another app's install. A session that is still active, or the session the
 * user is about to confirm, is kept: abandoning a committed session is what produced
 * `INSTALL_FAILED_ABORTED: Session was abandoned`.
 */
object InstallSessionHygiene {
    fun staleSessions(sessions: List<InstallSessionSnapshot>, keepSessionId: Int?): List<Int> =
        sessions.asSequence()
            .filter { it.sessionId != keepSessionId }
            .filterNot { it.isActive }
            .map { it.sessionId }
            .distinct()
            .toList()
}
