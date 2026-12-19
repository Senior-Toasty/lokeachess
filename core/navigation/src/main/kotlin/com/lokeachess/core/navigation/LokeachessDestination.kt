package com.lokeachess.core.navigation

import kotlinx.serialization.Serializable

/**
 * Type-safe destination contracts for the Lokeachess app.
 *
 * The five bottom-bar destinations mirror the Stitch reference: Home, Play,
 * Puzzles, Analyse and More (theme picker). Focused play routes hide the bar.
 */
@Serializable
sealed interface LokeachessDestination {
    @Serializable
    data object Foundation : LokeachessDestination

    @Serializable
    data object Home : LokeachessDestination

    @Serializable
    data object Play : LokeachessDestination

    @Serializable
    data object Puzzles : LokeachessDestination

    @Serializable
    data object Analyse : LokeachessDestination

    @Serializable
    data object More : LokeachessDestination

    /** Active game surface used by both over-the-board and computer matches. */
    @Serializable
    data object Game : LokeachessDestination

    @Serializable
    data object OverTheBoard : LokeachessDestination

    @Serializable
    data object ChessClock : LokeachessDestination

    @Serializable
    data object Openings : LokeachessDestination

    /** The player's own repertoires: preparation, saved lines and custom lines. */
    @Serializable
    data object Repertoires : LokeachessDestination
}
