package com.lokeachess.core.chess.catalog

import com.lokeachess.core.rust.ChessVariant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import kotlin.math.abs

/**
 * The named opening a game position belongs to.
 *
 * @property matchedPly index in the FEN list whose position matched (0 is the first position)
 * @property inBook whether that position is the last one, i.e. the game is still on a named line
 * @property alternatives other names the database gives the same position
 */
data class RecognizedOpening(
    val eco: String,
    val name: String,
    val pgn: String,
    val plies: Int,
    val matchedPly: Int,
    val inBook: Boolean,
    val alternatives: List<String> = emptyList(),
)

/**
 * Names the opening of a game from the positions it reached.
 *
 * The input is the FEN list the app already has — the initial position followed by every move's
 * `fenAfter` — so recognition needs no replay and no second rules engine. Positions are matched
 * on [PositionKeys], never on the move order, so two lines that transpose are the same position.
 */
interface OpeningRecognizer {
    suspend fun recognize(
        fens: List<String>,
        variant: ChessVariant = ChessVariant.STANDARD,
    ): Result<RecognizedOpening?>

    companion object {
        /** Recognises nothing and touches no catalog; for tests that are about other things. */
        val Disabled: OpeningRecognizer = object : OpeningRecognizer {
            override suspend fun recognize(
                fens: List<String>,
                variant: ChessVariant,
            ): Result<RecognizedOpening?> = Result.success(null)
        }
    }
}

/**
 * Position identity shared with the catalog generator: SHA-256 of "placement side castling",
 * truncated to 128 bits, en passant and the move counters dropped.
 *
 * The database stores the same key in `openings.pos_key`, so a game position can be looked up
 * through `idx_openings_pos` instead of replaying every catalog line. Castling is kept because
 * it changes what is legal; en passant is dropped because it describes the last move, not the
 * position (see docs/OPENINGS_DATA_PIPELINE.md §4, where the one merged pair is proven to
 * differ by nothing but an en passant capture).
 */
object PositionKeys {

    /** A position reduced to what identifies it, plus the en passant field kept for tie-breaks. */
    data class Description(val key: String, val enPassant: String)

    /** The 32-character lower-case hex key of [fen], or null when it is not a position. */
    fun of(fen: String): String? = describe(fen)?.key

    fun describe(fen: String): Description? {
        val fields = fen.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        if (fields.size < 4) return null
        val placement = fields[0]
        val turn = fields[1]
        if (!placement.contains('/') || (turn != "w" && turn != "b")) return null
        val castling = canonicalCastling(fields[2]) ?: return null
        val enPassant = normalizeEnPassant(fields[3]) ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$placement $turn $castling".toByteArray(Charsets.US_ASCII))
        return Description(digest.copyOf(KEY_BYTES).toHex(), enPassant)
    }

    /** The en passant field of a position description, "-" when it carries none. */
    fun enPassantOf(epd: String): String =
        epd.trim().split(WHITESPACE).filter { it.isNotEmpty() }.getOrNull(3)
            ?.let { normalizeEnPassant(it) } ?: "-"

    /**
     * `KQkq` order, duplicates and unknown letters dropped, "-" when nothing is left. The core
     * and the generator already emit this order; a typed FEN may not, and the key must not
     * depend on how the rights were written.
     */
    private fun canonicalCastling(field: String): String? {
        if (field == "-") return "-"
        val kept = CASTLING_ORDER.filter { field.contains(it) }
        if (field.any { it != '-' && it !in CASTLING_ORDER }) return null
        return if (kept.isEmpty()) "-" else kept
    }

    private fun normalizeEnPassant(field: String): String? = when {
        field == "-" -> "-"
        field.length == 2 && field[0] in 'a'..'h' && field[1] in '1'..'8' -> field
        else -> null
    }

    private const val KEY_BYTES = 16
    private const val CASTLING_ORDER = "KQkq"
    private val WHITESPACE = Regex("\\s+")
}

private fun ByteArray.toHex(): String {
    val digits = "0123456789abcdef"
    val out = StringBuilder(size * 2)
    for (byte in this) {
        val value = byte.toInt() and 0xff
        out.append(digits[value ushr 4]).append(digits[value and 0x0f])
    }
    return out.toString()
}

/**
 * [OpeningRecognizer] backed by the shipped catalog.
 *
 * Walks the game backwards and stops at the first position the database knows, so the deepest
 * named line wins and a game that later leaves the book keeps the name of the last position it
 * shared with the book. Only positions not seen before reach SQLite, and the answer is cached
 * per position key, so a game that grows by one move costs one key lookup.
 */
class CatalogOpeningRecognizer(
    private val catalog: OpeningCatalog,
    private val maxCachedPositions: Int = 4096,
) : OpeningRecognizer {

    private val cacheMutex = Mutex()
    private val cache = object : LinkedHashMap<String, List<OpeningPositionMatch>>(256, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, List<OpeningPositionMatch>>,
        ): Boolean = size > maxCachedPositions
    }

    override suspend fun recognize(
        fens: List<String>,
        variant: ChessVariant,
    ): Result<RecognizedOpening?> {
        if (variant != ChessVariant.STANDARD && variant != ChessVariant.FROM_POSITION) {
            return Result.success(null)
        }
        return try {
            Result.success(classify(fens))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    private suspend fun classify(fens: List<String>): RecognizedOpening? {
        if (fens.isEmpty()) return null
        val positions = fens.map { PositionKeys.describe(it) }
        val keys = positions.mapNotNull { it?.key }.distinct()
        if (keys.isEmpty()) return null
        val matches = matchesFor(keys)
        for (index in positions.indices.reversed()) {
            val position = positions[index] ?: continue
            val rows = matches[position.key].orEmpty()
            if (rows.isEmpty()) continue
            return pick(rows, position.enPassant, matchedPly = index, lastPly = fens.lastIndex)
        }
        return null
    }

    private suspend fun matchesFor(keys: List<String>): Map<String, List<OpeningPositionMatch>> {
        val cached = cacheMutex.withLock { keys.associateWith { cache[it] } }
        val missing = keys.filter { cached[it] == null }
        val fetched = if (missing.isEmpty()) {
            emptyMap()
        } else {
            catalog.findByPositionKeys(missing, limit = missing.size * 4).getOrThrow()
                .groupBy { it.posKey }
        }
        if (missing.isNotEmpty()) {
            cacheMutex.withLock {
                for (key in missing) {
                    cache[key] = fetched[key].orEmpty()
                }
            }
        }
        return keys.associateWith { key -> cached[key] ?: fetched[key].orEmpty() }
    }

    private fun pick(
        rows: List<OpeningPositionMatch>,
        enPassant: String,
        matchedPly: Int,
        lastPly: Int,
    ): RecognizedOpening {
        // The one position the key merges (an en passant square that cannot be captured) is
        // told apart by the field the key drops, so a King's Gambit line is not labelled with
        // the Van Geet name that reaches the same placement.
        val exact = rows.filter { PositionKeys.enPassantOf(it.epd) == enPassant }
        val pool = exact.ifEmpty { rows }
        val best = pool.minWith(
            compareBy<OpeningPositionMatch> { abs(it.plies - matchedPly) }
                .thenByDescending { it.plies }
                .thenBy { it.eco }
                .thenBy { it.name },
        )
        return RecognizedOpening(
            eco = best.eco,
            name = best.name,
            pgn = best.pgn,
            plies = best.plies,
            matchedPly = matchedPly,
            inBook = matchedPly == lastPly,
            alternatives = pool.map { it.name }.distinct().filter { it != best.name },
        )
    }
}
