package com.lokeachess.app

import android.content.Context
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
import com.lokeachess.core.stockfish.ProcessStockfishEngine
import com.lokeachess.core.stockfish.StockfishEngine

/**
 * Manual dependency container for application-scoped backend services.
 */
class AppContainer(
    applicationContext: Context? = null,
    val chessCoreGateway: ChessCoreGateway = createChessCoreGateway(),
    val stockfishEngine: StockfishEngine? = applicationContext?.let { ctx ->
        ProcessStockfishEngine(binaryLocator = AndroidStockfishBinaryLocator(ctx))
    },
) {
    val gamePersistenceStore: GamePersistenceStore? by lazy {
        applicationContext?.let { LokeachessDatabaseFactory.createPersistenceStore(it) }
    }

    val openingCatalog: OpeningCatalog? by lazy {
        applicationContext?.let { SqliteOpeningCatalog(it) }
    }

    val puzzleCatalog: PuzzleCatalog? by lazy {
        applicationContext?.let { SqlitePuzzleCatalog(it) }
    }

    val chessGameEngine: ChessGameEngine? by lazy {
        gamePersistenceStore?.let { store ->
            LocalChessGameEngine(
                rustCore = chessCoreGateway,
                persistence = store,
                timeSource = AndroidMonotonicTimeSource(),
                stockfishEngine = stockfishEngine,
            )
        }
    }
}
