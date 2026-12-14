package com.lokeachess.app

import android.content.Context
import com.lokeachess.app.data.LichessTokenStore
import com.lokeachess.app.data.PaletteAssetLoader
import com.lokeachess.app.data.PlaySessionRepository
import com.lokeachess.app.data.PuzzleProgressStore
import com.lokeachess.app.data.ThemePreferencesRepository
import com.lokeachess.app.data.TimeControlPreferences
import com.lokeachess.app.data.openings.ExplorerPreferencesRepository
import com.lokeachess.app.data.openings.OpeningExplorerApi
import com.lokeachess.app.data.openings.OpeningExplorerRepository
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.catalog.PuzzleCatalog
import com.lokeachess.core.chess.clock.AndroidMonotonicTimeSource
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.chess.game.GamePersistenceStore
import com.lokeachess.core.chess.game.LocalChessGameEngine
import com.lokeachess.core.database.LokeachessDatabaseFactory
import com.lokeachess.core.database.catalog.SqliteOpeningCatalog
import com.lokeachess.core.database.catalog.SqlitePuzzleCatalog
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.createChessCoreGateway
import com.lokeachess.core.stockfish.AndroidStockfishBinaryLocator
import com.lokeachess.core.stockfish.EngineConfiguration
import com.lokeachess.core.stockfish.ProcessStockfishEngine
import com.lokeachess.core.stockfish.StockfishEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Manual dependency container for application-scoped backend services.
 */
class AppContainer(
    private val applicationContext: Context,
    val chessCoreGateway: ChessCoreGateway = createChessCoreGateway(),
    val stockfishEngine: StockfishEngine = ProcessStockfishEngine(
        binaryLocator = AndroidStockfishBinaryLocator(applicationContext),
    ),
) {
    val gamePersistenceStore: GamePersistenceStore by lazy {
        LokeachessDatabaseFactory.createPersistenceStore(applicationContext)
    }

    val openingCatalog: OpeningCatalog by lazy {
        SqliteOpeningCatalog(applicationContext)
    }

    val puzzleCatalog: PuzzleCatalog by lazy {
        SqlitePuzzleCatalog(applicationContext)
    }

    val chessGameEngine: ChessGameEngine by lazy {
        LocalChessGameEngine(
            rustCore = chessCoreGateway,
            persistence = gamePersistenceStore,
            timeSource = AndroidMonotonicTimeSource(),
            stockfishEngine = stockfishEngine,
        )
    }

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        chessGameEngine.startClockTicker(applicationScope)
        // Engine startup is slow on cold process start; warm it in the
        // background so the first computer move does not wait for the handshake.
        applicationScope.launch { stockfishEngine.initialize(EngineConfiguration.CASUAL) }
    }

    val themePreferences: ThemePreferencesRepository = ThemePreferencesRepository(applicationContext)

    val paletteLoader: PaletteAssetLoader = PaletteAssetLoader(applicationContext)

    val playSessionRepository: PlaySessionRepository = PlaySessionRepository(applicationContext)

    val timeControlPreferences: TimeControlPreferences = TimeControlPreferences(applicationContext)

    val puzzleProgressStore: PuzzleProgressStore = PuzzleProgressStore(applicationContext)

    val lichessTokenStore: LichessTokenStore = LichessTokenStore(applicationContext)

    val explorerPreferences: ExplorerPreferencesRepository =
        ExplorerPreferencesRepository(applicationContext)

    val openingExplorerRepository: OpeningExplorerRepository = OpeningExplorerRepository(
        api = OpeningExplorerApi(),
        tokenProvider = { lichessTokenStore.read() },
    )
}
