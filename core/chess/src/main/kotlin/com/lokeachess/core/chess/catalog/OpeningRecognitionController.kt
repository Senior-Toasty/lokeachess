package com.lokeachess.core.chess.catalog

import com.lokeachess.core.rust.ChessVariant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Runs recognition for a screen that keeps changing position: every [update] supersedes the
 * previous request, so a slow answer for an old position can never overwrite the name of a newer
 * one, and only the newest request reaches [onResult].
 */
class OpeningRecognitionController(
    private val recognizer: OpeningRecognizer,
    private val scope: CoroutineScope,
    private val onResult: (RecognizedOpening?) -> Unit,
) {
    private var job: Job? = null
    private var latestRequest = 0

    fun update(fens: List<String>, variant: ChessVariant = ChessVariant.STANDARD) {
        val request = ++latestRequest
        job?.cancel()
        job = scope.launch {
            val result = recognizer.recognize(fens, variant).getOrNull()
            // Cancellation is not enough on its own: a job cancelled after its last suspension
            // point still runs to completion, so the token decides who may publish.
            if (request == latestRequest) {
                onResult(result)
            }
        }
    }

    fun clear() {
        latestRequest++
        job?.cancel()
        job = null
        onResult(null)
    }
}
