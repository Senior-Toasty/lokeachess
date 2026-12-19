package com.lokeachess.core.chess.repertoire

/** Failures a repertoire operation can report to the player, with a message fit to show. */
sealed class RepertoireError(message: String) : Exception(message) {
    data object BlankName : RepertoireError("Give the repertoire a name.")

    data object DuplicateName : RepertoireError("A repertoire with this name already exists.")

    data object NotFound : RepertoireError("That repertoire no longer exists.")

    data object SameRepertoire : RepertoireError("The line is already in this repertoire.")

    data object BlankLineName : RepertoireError("Give the line a name.")

    data object EmptyLine : RepertoireError("Play at least one move before saving the line.")
}
