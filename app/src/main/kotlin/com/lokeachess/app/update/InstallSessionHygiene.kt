package com.lokeachess.app.update

/** One of this app's install sessions, as reported by `PackageInstaller.getMySessions()`. */
data class InstallSessionSnapshot(
    val sessionId: Int,
    val isActive: Boolean,
    val awaitingConfirmation: Boolean,
)

/**
 * `getMySessions()` only returns sessions owned by this app, so cleanup never touches another
 * app's install. A session Android still holds is never abandoned: `abandonSession` destroys it,
 * and the running install then reports `INSTALL_FAILED_ABORTED: Session was abandoned` or, once
 * validation has started, `INSTALL_FAILED_INTERNAL_ERROR: Session destroyed`.
 *
 * `SessionInfo.isActive` alone cannot decide. A session waiting for the user reports
 * `active=false` (measured on API 35, progress 0.8), so the sessions Android asked us to confirm
 * are tracked in preferences and kept until their result arrives.
 */
object InstallSessionHygiene {
    fun staleSessions(sessions: List<InstallSessionSnapshot>, keepSessionIds: Set<Int>): List<Int> =
        sessions.asSequence()
            .filterNot { it.sessionId in keepSessionIds || it.awaitingConfirmation || it.isActive }
            .map { it.sessionId }
            .distinct()
            .toList()
}
