package com.lokeachess.app.data

import android.content.Context
import com.lokeachess.core.designsystem.theme.LokeachessColors
import com.lokeachess.core.designsystem.theme.defaultBoardColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import androidx.compose.ui.graphics.Color
import kotlin.math.abs

enum class PieceStyle(val id: String, val label: String) {
    MINIMAL("minimal", "Minimal Staunton"),
    CLASSIC_WOOD("classic", "Classic Wood"),
    PLAYFUL_NEO("neo", "Playful Neo"),
    ;

    companion object {
        fun fromId(id: String?): PieceStyle = entries.firstOrNull { it.id == id } ?: MINIMAL
    }
}

data class AppPreferences(
    val boardPaletteId: String = "mint_club",
    val pieceStyle: PieceStyle = PieceStyle.MINIMAL,
    val showCoordinates: Boolean = true,
    val highlightLegalMoves: Boolean = true,
    val moveSounds: Boolean = true,
    val botId: String = "clara",
)

class ThemePreferencesRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppPreferences> = _state.asStateFlow()

    fun setBoardPalette(paletteId: String) = update { it.copy(boardPaletteId = paletteId) }

    fun setPieceStyle(style: PieceStyle) = update { it.copy(pieceStyle = style) }

    fun setShowCoordinates(enabled: Boolean) = update { it.copy(showCoordinates = enabled) }

    fun setHighlightLegalMoves(enabled: Boolean) = update { it.copy(highlightLegalMoves = enabled) }

    fun setMoveSounds(enabled: Boolean) = update { it.copy(moveSounds = enabled) }

    fun setBot(botId: String) = update { it.copy(botId = botId) }

    fun reset() {
        prefs.edit().clear().apply()
        _state.value = AppPreferences()
    }

    private fun update(transform: (AppPreferences) -> AppPreferences) {
        val next = transform(_state.value)
        prefs.edit()
            .putString(KEY_BOARD_PALETTE, next.boardPaletteId)
            .putString(KEY_PIECE_STYLE, next.pieceStyle.id)
            .putBoolean(KEY_COORDINATES, next.showCoordinates)
            .putBoolean(KEY_LEGAL_MOVES, next.highlightLegalMoves)
            .putBoolean(KEY_SOUNDS, next.moveSounds)
            .putString(KEY_BOT, next.botId)
            .apply()
        _state.value = next
    }

    private fun read(): AppPreferences = AppPreferences(
        boardPaletteId = prefs.getString(KEY_BOARD_PALETTE, null) ?: "mint_club",
        pieceStyle = PieceStyle.fromId(prefs.getString(KEY_PIECE_STYLE, null)),
        showCoordinates = prefs.getBoolean(KEY_COORDINATES, true),
        highlightLegalMoves = prefs.getBoolean(KEY_LEGAL_MOVES, true),
        moveSounds = prefs.getBoolean(KEY_SOUNDS, true),
        botId = prefs.getString(KEY_BOT, null) ?: "clara",
    )

    private companion object {
        const val PREFS_NAME = "lokeachess_preferences"
        const val KEY_BOARD_PALETTE = "board_palette"
        const val KEY_PIECE_STYLE = "piece_style"
        const val KEY_COORDINATES = "show_coordinates"
        const val KEY_LEGAL_MOVES = "highlight_legal_moves"
        const val KEY_SOUNDS = "move_sounds"
        const val KEY_BOT = "bot_id"
    }
}

@Serializable
data class ThemePalette(
    val name: String,
    val category: String = "Palette",
    val primary: String,
    val accent: String,
    val background: String,
    val surface: String,
    val text: String,
    @SerialName("_meta") val meta: String? = null,
)

data class BoardPalette(
    val id: String,
    val name: String,
    val category: String,
    val lightSquare: Color,
    val darkSquare: Color,
    val highlight: Color,
    val accent: Color,
)

object BoardPalettes {
    val builtIn: List<BoardPalette> = listOf(
        BoardPalette(
            id = "mint_club",
            name = "Mint Club",
            category = "Active",
            lightSquare = LokeachessColors.BoardLightDefault,
            darkSquare = LokeachessColors.BoardDarkDefault,
            highlight = LokeachessColors.BoardHighlightDefault,
            accent = LokeachessColors.LightPrimary,
        ),
        BoardPalette(
            id = "sky_mist",
            name = "Sky Mist",
            category = "Cool",
            lightSquare = LokeachessColors.LightSurfaceContainerLowest,
            darkSquare = LokeachessColors.LightTertiaryContainer,
            highlight = LokeachessColors.BoardHighlightDefault,
            accent = LokeachessColors.LightTertiary,
        ),
        BoardPalette(
            id = "sunny_oak",
            name = "Sunny Oak",
            category = "Warm",
            lightSquare = LokeachessColors.LightSurfaceContainerLowest,
            darkSquare = LokeachessColors.LightSurfaceContainerHighest,
            highlight = LokeachessColors.BoardHighlightDefault,
            accent = LokeachessColors.LightOnSurfaceVariant,
        ),
        BoardPalette(
            id = "coral_clay",
            name = "Coral Clay",
            category = "Playful",
            lightSquare = LokeachessColors.LightSurfaceContainerLowest,
            darkSquare = LokeachessColors.LightSecondaryContainer,
            highlight = LokeachessColors.BoardHighlightDefault,
            accent = LokeachessColors.LightSecondary,
        ),
    )

    fun resolve(paletteId: String, available: List<BoardPalette>): BoardPalette =
        available.firstOrNull { it.id == paletteId } ?: builtIn.first()

    fun fromThemePalettes(palettes: List<ThemePalette>): List<BoardPalette> =
        palettes.mapNotNull { palette ->
            val background = parseHexColor(palette.background) ?: return@mapNotNull null
            val surface = parseHexColor(palette.surface) ?: return@mapNotNull null
            val primary = parseHexColor(palette.primary) ?: return@mapNotNull null
            val accent = parseHexColor(palette.accent) ?: return@mapNotNull null
            val highlight = accent

            var light = if (relativeLuminance(background) >= relativeLuminance(surface)) background else surface
            var dark = if (light == background) surface else background
            if (abs(relativeLuminance(light) - relativeLuminance(dark)) < 0.06f) {
                dark = primary
            }
            if (relativeLuminance(light) < relativeLuminance(dark)) {
                val swap = light
                light = dark
                dark = swap
            }
            BoardPalette(
                id = "palette_${slug(palette.name)}",
                name = palette.name,
                category = palette.category,
                lightSquare = light,
                darkSquare = dark,
                highlight = highlight,
                accent = accent,
            )
        }

    fun parseHexColor(hex: String): Color? {
        val cleaned = hex.trim().removePrefix("#")
        val value = when (cleaned.length) {
            6 -> cleaned.toLongOrNull(16)?.let { it or 0xFF000000L }
            8 -> cleaned.toLongOrNull(16)
            else -> null
        } ?: return null
        return Color(value)
    }

    fun relativeLuminance(color: Color): Float =
        0.2126f * linearize(color.red) + 0.7152f * linearize(color.green) + 0.0722f * linearize(color.blue)

    private fun linearize(channel: Float): Float =
        if (channel <= 0.03928f) channel / 12.92f else Math.pow(((channel + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()

    private fun slug(name: String): String =
        name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "palette" }
}

class PaletteAssetLoader(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(): List<ThemePalette> = withContext(Dispatchers.IO) {
        runCatching {
            context.applicationContext.assets.open("themes/palettes.json").bufferedReader().use { reader ->
                json.decodeFromString<List<ThemePalette>>(reader.readText())
            }
        }.getOrElse { emptyList() }
    }
}

fun AppPreferences.toBoardColors(palette: BoardPalette): com.lokeachess.core.designsystem.theme.BoardColors {
    val base = defaultBoardColors(darkTheme = false)
    val lightLuminance = BoardPalettes.relativeLuminance(palette.lightSquare)
    val darkLuminance = BoardPalettes.relativeLuminance(palette.darkSquare)
    return base.copy(
        lightSquare = palette.lightSquare,
        darkSquare = palette.darkSquare,
        highlight = palette.highlight,
        lastMove = palette.highlight.copy(alpha = 0.55f),
        selection = palette.accent.copy(alpha = 0.32f),
        legalDestination = palette.accent.copy(alpha = 0.48f),
        coordinateOnLight = if (lightLuminance > 0.4f) Color(0x99000000) else Color(0xCCFFFFFF),
        coordinateOnDark = if (darkLuminance > 0.4f) Color(0x99000000) else Color(0xCCFFFFFF),
        pieceOutline = Color(0xFF1E2024),
        blackPieceOutline = Color(0xFFF8FAF7),
    )
}

val LocalAppPreferences = androidx.compose.runtime.staticCompositionLocalOf { AppPreferences() }

val LocalBoardPalettes = androidx.compose.runtime.staticCompositionLocalOf { BoardPalettes.builtIn }
