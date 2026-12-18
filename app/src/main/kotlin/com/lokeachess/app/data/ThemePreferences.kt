package com.lokeachess.app.data

import android.content.Context
import com.lokeachess.app.audio.ChessSoundPlayer
import com.lokeachess.core.chess.game.PremoveMode
import com.lokeachess.core.designsystem.theme.LokeTheme
import com.lokeachess.core.designsystem.theme.LokeachessColors
import com.lokeachess.core.designsystem.theme.defaultBoardColors
import com.lokeachess.core.designsystem.theme.lokeThemeFromTokens
import com.lokeachess.core.designsystem.theme.withPremoveColors
import com.lokeachess.core.designsystem.theme.withThemedPieces
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import androidx.compose.ui.graphics.Color
import kotlin.math.abs

data class AppPreferences(
    val themeId: String = "mint_club",
    val showCoordinates: Boolean = true,
    val highlightLegalMoves: Boolean = true,
    val premoveMode: PremoveMode = PremoveMode.ONE,
    val moveSounds: Boolean = true,
    val soundVolume: Float = ChessSoundPlayer.DEFAULT_VOLUME,
    val explosionSounds: Boolean = true,
) {
    val boardPaletteId: String get() = themeId

    val premoves: Boolean get() = premoveMode != PremoveMode.OFF
}

class ThemePreferencesRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val paletteMigrations: Map<String, String> = runCatching {
        appContext.assets.open("themes/palette_dedup_map.json").bufferedReader().use { reader ->
            Json.decodeFromString<Map<String, String>>(reader.readText())
        }
    }.getOrDefault(emptyMap())

    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppPreferences> = _state.asStateFlow()

    init {
        prefs.edit()
            .remove(KEY_PIECE_SET)
            .remove(KEY_PIECE_STYLE)
            .apply()
    }

    fun setBoardPalette(paletteId: String) = update { it.copy(themeId = paletteId) }

    fun setShowCoordinates(enabled: Boolean) = update { it.copy(showCoordinates = enabled) }

    fun setHighlightLegalMoves(enabled: Boolean) = update { it.copy(highlightLegalMoves = enabled) }

    fun setPremoveMode(mode: PremoveMode) = update { it.copy(premoveMode = mode) }

    fun setPremoves(enabled: Boolean) =
        setPremoveMode(if (enabled) PremoveMode.ONE else PremoveMode.OFF)

    fun setMoveSounds(enabled: Boolean) = update { it.copy(moveSounds = enabled) }

    fun setSoundVolume(volume: Float) = update { it.copy(soundVolume = volume.coerceIn(0f, 1f)) }

    fun setExplosionSounds(enabled: Boolean) = update { it.copy(explosionSounds = enabled) }

    fun reset() {
        prefs.edit().clear().apply()
        _state.value = AppPreferences()
    }

    private fun update(transform: (AppPreferences) -> AppPreferences) {
        val next = transform(_state.value)
        prefs.edit()
            .putString(KEY_THEME, next.themeId)
            .putBoolean(KEY_COORDINATES, next.showCoordinates)
            .putBoolean(KEY_LEGAL_MOVES, next.highlightLegalMoves)
            .putBoolean(KEY_PREMOVES, next.premoves)
            .putString(KEY_PREMOVE_MODE, next.premoveMode.name)
            .putBoolean(KEY_SOUNDS, next.moveSounds)
            .putFloat(KEY_SOUND_VOLUME, next.soundVolume)
            .putBoolean(KEY_EXPLOSION_SOUNDS, next.explosionSounds)
            .apply()
        _state.value = next
    }

    private fun read(): AppPreferences = AppPreferences(
        themeId = migratePaletteId(
            prefs.getString(KEY_THEME, null)
                ?: prefs.getString(KEY_BOARD_PALETTE, null)
                ?: "mint_club",
            paletteMigrations,
        ),
        showCoordinates = prefs.getBoolean(KEY_COORDINATES, true),
        highlightLegalMoves = prefs.getBoolean(KEY_LEGAL_MOVES, true),
        premoveMode = readPremoveMode(prefs),
        moveSounds = prefs.getBoolean(KEY_SOUNDS, true),
        soundVolume = prefs.getFloat(KEY_SOUND_VOLUME, ChessSoundPlayer.DEFAULT_VOLUME)
            .coerceIn(0f, 1f),
        explosionSounds = prefs.getBoolean(KEY_EXPLOSION_SOUNDS, true),
    )

    private fun readPremoveMode(prefs: android.content.SharedPreferences): PremoveMode {
        val stored = prefs.getString(KEY_PREMOVE_MODE, null)
        val parsed = PremoveMode.entries.firstOrNull { it.name == stored }
        if (parsed != null) return parsed
        // Builds before the three-way setting only stored a switch.
        return if (prefs.getBoolean(KEY_PREMOVES, true)) PremoveMode.ONE else PremoveMode.OFF
    }

    private companion object {
        const val PREFS_NAME = "lokeachess_preferences"
        const val KEY_THEME = "theme_id"
        const val KEY_PIECE_SET = "piece_set_id"
        const val KEY_BOARD_PALETTE = "board_palette"
        const val KEY_PIECE_STYLE = "piece_style"
        const val KEY_COORDINATES = "show_coordinates"
        const val KEY_LEGAL_MOVES = "highlight_legal_moves"
        const val KEY_PREMOVES = "premoves"
        const val KEY_PREMOVE_MODE = "premove_mode"
        const val KEY_SOUNDS = "move_sounds"
        const val KEY_SOUND_VOLUME = "sound_volume"
        const val KEY_EXPLOSION_SOUNDS = "explosion_sounds"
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
    val primary: Color = accent,
    val background: Color = LokeachessColors.LightBackground,
    val surface: Color = LokeachessColors.LightSurface,
    val text: Color = LokeachessColors.LightOnSurface,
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
            primary = LokeachessColors.LightPrimary,
            background = LokeachessColors.LightBackground,
            surface = LokeachessColors.LightSurface,
            text = LokeachessColors.LightOnSurface,
        ),
        BoardPalette(
            id = "sky_mist",
            name = "Sky Mist",
            category = "Cool",
            lightSquare = LokeachessColors.LightSurfaceContainerLowest,
            darkSquare = LokeachessColors.LightTertiaryContainer,
            highlight = LokeachessColors.BoardHighlightDefault,
            accent = LokeachessColors.LightTertiary,
            primary = LokeachessColors.LightTertiary,
            background = LokeachessColors.WashLilacLight,
            surface = LokeachessColors.LightSurfaceContainerLowest,
            text = LokeachessColors.LightOnSurface,
        ),
        BoardPalette(
            id = "sunny_oak",
            name = "Sunny Oak",
            category = "Warm",
            lightSquare = LokeachessColors.LightSurfaceContainerLowest,
            darkSquare = LokeachessColors.LightSurfaceContainerHighest,
            highlight = LokeachessColors.BoardHighlightDefault,
            accent = LokeachessColors.LightOnSurfaceVariant,
            primary = LokeachessColors.LightSecondary,
            background = LokeachessColors.WashButterLight,
            surface = LokeachessColors.LightSurfaceContainerLowest,
            text = LokeachessColors.LightOnSurface,
        ),
        BoardPalette(
            id = "coral_clay",
            name = "Coral Clay",
            category = "Playful",
            lightSquare = LokeachessColors.LightSurfaceContainerLowest,
            darkSquare = LokeachessColors.LightSecondaryContainer,
            highlight = LokeachessColors.BoardHighlightDefault,
            accent = LokeachessColors.LightSecondary,
            primary = LokeachessColors.LightSecondary,
            background = LokeachessColors.WashBlushLight,
            surface = LokeachessColors.LightSurfaceContainerLowest,
            text = LokeachessColors.LightOnSurface,
        ),
    )

    private val NON_ALPHANUMERIC = Regex("[^a-z0-9]+")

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
                primary = primary,
                background = background,
                surface = surface,
                text = parseHexColor(palette.text) ?: LokeachessColors.LightOnSurface,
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
        name.lowercase().replace(NON_ALPHANUMERIC, "_").trim('_').ifBlank { "palette" }
}

class PaletteAssetLoader(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var cached: List<ThemePalette>? = null

    /**
     * Parses the bundled palette catalogue once per process. Every caller (activity
     * recreation, the theme screen, tests) shares the same list instead of paying for
     * another JSON decode of ~300 palettes.
     */
    suspend fun load(): List<ThemePalette> {
        cached?.let { return it }
        return mutex.withLock {
            cached ?: withContext(Dispatchers.IO) {
                runCatching {
                    context.applicationContext.assets.open("themes/palettes.json").bufferedReader().use { reader ->
                        json.decodeFromString<List<ThemePalette>>(reader.readText())
                    }
                }.getOrElse { emptyList() }
            }.also { loaded ->
                if (loaded.isNotEmpty()) cached = loaded
            }
        }
    }
}

internal fun migratePaletteId(id: String, migrations: Map<String, String>): String {
    var current = id
    val seen = mutableSetOf<String>()
    while (current in migrations && current !in seen) {
        seen += current
        current = migrations.getValue(current)
    }
    return current
}

fun AppPreferences.toLokeTheme(palette: BoardPalette, darkTheme: Boolean): LokeTheme =
    lokeThemeFromTokens(
        id = palette.id,
        name = palette.name,
        category = palette.category,
        isDark = darkTheme,
        primary = palette.primary,
        accent = palette.accent,
        background = if (darkTheme) LokeachessColors.DarkBackground else palette.background,
        surface = if (darkTheme) LokeachessColors.DarkSurface else palette.surface,
        text = if (darkTheme) LokeachessColors.DarkOnSurface else palette.text,
        boardLight = palette.lightSquare,
        boardDark = palette.darkSquare,
    )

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
    ).withThemedPieces(palette.primary).withPremoveColors()
}

val LocalAppPreferences = androidx.compose.runtime.staticCompositionLocalOf { AppPreferences() }

val LocalBoardPalettes = androidx.compose.runtime.staticCompositionLocalOf { BoardPalettes.builtIn }
