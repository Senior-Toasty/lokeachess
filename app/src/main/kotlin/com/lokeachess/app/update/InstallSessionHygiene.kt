package com.lokeachess.app.update

/**
 * `PackageInstaller.getMySessions()` only returns sessions owned by this app, so cleanup
 * never touches another app's install. Sessions the app is waiting on are kept: abandoning
 * a session Android holds for user confirmation is what produced
 * `INSTALL_FAILED_ABORTED: Session was abandoned`.
 *
 * `SessionInfo.isActive` is not used: it only describes staged sessions and reports `false`
 * for a normal session that is waiting for the user, which would abandon the live session.
 */
object InstallSessionHygiene {
    fun staleSessions(ownedSessionIds: List<Int>, keepSessionIds: Set<Int>): List<Int> =
        ownedSessionIds.asSequence()
            .filterNot { it in keepSessionIds }
            .distinct()
            .toList()
}
