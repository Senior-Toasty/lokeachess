package com.lokeachess.core.stockfish

internal sealed class UciMessage {
    data class Id(val field: String, val value: String) : UciMessage()
    data class Option(val name: String) : UciMessage()
    data object UciOk : UciMessage()
    data object ReadyOk : UciMessage()
    data class InfoPv(val pv: PrincipalVariation) : UciMessage()
    data class BestMove(
        val bestMoveUci: String,
        val ponderMoveUci: String?,
        val rawLine: String,
    ) : UciMessage()
    data class Other(val line: String) : UciMessage()
}

internal object UciProtocolCodec {

    private val whitespaceRegex = Regex("\\s+")
    private val uciMoveRegex = Regex("^[a-h][1-8][a-h][1-8][qrbn]?$")

    fun formatSetOption(name: String, value: String): String {
        sanitizeToken(name, "UCI option name")
        sanitizeToken(value, "UCI option value")
        return "setoption name $name value $value"
    }

    fun formatOptions(
        config: EngineConfiguration,
        includeVariantOption: Boolean = false,
    ): List<String> = buildList {
        add(formatSetOption("Threads", config.threads.toString()))
        add(formatSetOption("Hash", config.hashMb.toString()))
        add(formatSetOption("MultiPV", config.multiPv.toString()))
        add(formatSetOption("Skill Level", config.skillLevel.toString()))
        add(formatSetOption("UCI_LimitStrength", config.limitStrength.toString()))
        if (config.limitStrength && config.uciElo != null) {
            add(formatSetOption("UCI_Elo", config.uciElo.toString()))
        }
        if (includeVariantOption || config.uciVariant != "chess") {
            add(formatSetOption("UCI_Variant", config.uciVariant))
        }
        if (config.chess960) {
            add(formatSetOption("UCI_Chess960", "true"))
        }
    }

    fun formatPosition(fen: String, movesUci: List<String> = emptyList()): String {
        val cleanFen = sanitizeToken(fen, "FEN").trim()
        require(cleanFen.isNotEmpty()) { "FEN must not be blank" }
        val base = "position fen $cleanFen"
        if (movesUci.isEmpty()) return base
        val cleanMoves = movesUci.map { raw ->
            val clean = sanitizeToken(raw, "UCI move").trim().lowercase()
            require(uciMoveRegex.matches(clean)) { "Invalid UCI move token '$raw'" }
            clean
        }
        return "$base moves ${cleanMoves.joinToString(" ")}"
    }

    fun formatGo(limits: EngineSearchLimits): String = buildList {
        add("go")
        limits.depth?.let { add("depth"); add(it.toString()) }
        limits.moveTimeMs?.let { add("movetime"); add(it.toString()) }
        limits.nodes?.let { add("nodes"); add(it.toString()) }
        limits.whiteTimeMs?.let { add("wtime"); add(it.coerceAtLeast(1L).toString()) }
        limits.blackTimeMs?.let { add("btime"); add(it.coerceAtLeast(1L).toString()) }
        limits.whiteIncrementMs?.let { add("winc"); add(it.coerceAtLeast(0L).toString()) }
        limits.blackIncrementMs?.let { add("binc"); add(it.coerceAtLeast(0L).toString()) }
    }.joinToString(" ")

    fun parseLine(rawLine: String): UciMessage {
        val line = rawLine.trim()
        if (line.isEmpty()) return UciMessage.Other(rawLine)
        if (line == "uciok") return UciMessage.UciOk
        if (line == "readyok") return UciMessage.ReadyOk

        if (line.startsWith("id ")) {
            val rest = line.removePrefix("id ").trimStart()
            val spaceIdx = rest.indexOf(' ')
            if (spaceIdx > 0) {
                val field = rest.substring(0, spaceIdx)
                val value = rest.substring(spaceIdx + 1).trim()
                return UciMessage.Id(field, value)
            }
        }

        if (line.startsWith("option name ")) {
            val afterName = line.removePrefix("option name ")
            val typeIdx = afterName.indexOf(" type ")
            val name = if (typeIdx > 0) afterName.substring(0, typeIdx).trim() else afterName.trim()
            if (name.isNotEmpty()) {
                return UciMessage.Option(name)
            }
        }

        if (line == "bestmove" || line.startsWith("bestmove ")) {
            val tokens = line.split(whitespaceRegex)
            val rawBest = tokens.getOrNull(1)
                ?: throw StockfishError.InvalidResponse("Malformed bestmove line: '$line'")
            val best = if (rawBest == "(none)") {
                "(none)"
            } else {
                val normalized = rawBest.lowercase()
                if (!uciMoveRegex.matches(normalized)) {
                    throw StockfishError.InvalidResponse("Malformed bestmove token '$rawBest' in line: '$line'")
                }
                normalized
            }
            val ponder = when {
                tokens.size == 2 -> null
                tokens.size >= 4 && tokens[2] == "ponder" -> {
                    val rawPonder = tokens[3]
                    if (rawPonder == "(none)") {
                        null
                    } else {
                        val normalizedPonder = rawPonder.lowercase()
                        if (!uciMoveRegex.matches(normalizedPonder)) {
                            throw StockfishError.InvalidResponse(
                                "Malformed ponder token '$rawPonder' in line: '$line'",
                            )
                        }
                        normalizedPonder
                    }
                }
                else -> throw StockfishError.InvalidResponse("Malformed bestmove line: '$line'")
            }
            return UciMessage.BestMove(
                bestMoveUci = best,
                ponderMoveUci = ponder,
                rawLine = line,
            )
        }

        if (line.startsWith("info ")) {
            val parsedPv = parseInfoPv(line)
            if (parsedPv != null) {
                return UciMessage.InfoPv(parsedPv)
            }
        }

        return UciMessage.Other(line)
    }

    private fun parseInfoPv(line: String): PrincipalVariation? {
        val tokens = line.split(whitespaceRegex)
        if (tokens.contains("string")) return null

        var depth: Int? = null
        var selDepth: Int? = null
        var multiPv = 1
        var multiPvValid = true
        var score: EngineScore? = null
        var nodes: Long? = null
        var nps: Long? = null
        var timeMs: Long? = null
        var pvMoves: List<String> = emptyList()

        var i = 1
        while (i < tokens.size) {
            when (tokens[i]) {
                "depth" -> {
                    depth = tokens.getOrNull(i + 1)?.toIntOrNull()
                    i += 2
                }
                "seldepth" -> {
                    selDepth = tokens.getOrNull(i + 1)?.toIntOrNull()?.takeIf { it >= 0 }
                    i += 2
                }
                "multipv" -> {
                    val parsedMultiPv = tokens.getOrNull(i + 1)?.toIntOrNull()
                    if (parsedMultiPv == null || parsedMultiPv < 1) {
                        multiPvValid = false
                        break
                    }
                    multiPv = parsedMultiPv
                    i += 2
                }
                "score" -> {
                    val kind = tokens.getOrNull(i + 1)
                    val value = tokens.getOrNull(i + 2)?.toIntOrNull()
                    if (kind == "cp" && value != null) {
                        score = EngineScore.Centipawns(value)
                        i += 3
                    } else if (kind == "mate" && value != null) {
                        score = EngineScore.Mate(value)
                        i += 3
                    } else {
                        i += 1
                    }
                }
                "nodes" -> {
                    nodes = tokens.getOrNull(i + 1)?.toLongOrNull()?.takeIf { it >= 0L }
                    i += 2
                }
                "nps" -> {
                    nps = tokens.getOrNull(i + 1)?.toLongOrNull()?.takeIf { it >= 0L }
                    i += 2
                }
                "time" -> {
                    timeMs = tokens.getOrNull(i + 1)?.toLongOrNull()?.takeIf { it >= 0L }
                    i += 2
                }
                "pv" -> {
                    val rawMoves = tokens.subList(i + 1, tokens.size).filter { it.isNotBlank() }
                    if (rawMoves.isEmpty() || rawMoves.any { !uciMoveRegex.matches(it.lowercase()) }) {
                        return null
                    }
                    pvMoves = rawMoves.map { it.lowercase() }
                    break
                }
                else -> i += 1
            }
        }

        if (!multiPvValid) return null
        val resolvedDepth = depth?.takeIf { it >= 1 } ?: return null
        val resolvedScore = score ?: return null
        if (pvMoves.isEmpty()) return null

        return PrincipalVariation(
            multiPvIndex = multiPv,
            depth = resolvedDepth,
            selectiveDepth = selDepth,
            score = resolvedScore,
            nodes = nodes,
            nps = nps,
            timeMs = timeMs,
            pvMovesUci = pvMoves,
        )
    }

    private fun sanitizeToken(value: String, label: String): String {
        require(!value.contains('\n') && !value.contains('\r') && !value.contains('\u0000')) {
            "$label contains illegal control characters"
        }
        return value
    }
}
