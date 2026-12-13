package com.lokeachess.core.navigation

import kotlinx.serialization.Serializable

/**
 * Type-safe top-level destination contract for Navigation Compose.
 *
 * Phase 1 defines only the foundation entry route; Phase 2-4 screens register here
 * without introducing placeholder routes ahead of implementation.
 */
@Serializable
sealed interface LokeachessDestination {
    @Serializable
    data object Foundation : LokeachessDestination
}
