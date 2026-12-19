package com.lokeachess.app.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.lokeachess.app.AppContainer
import com.lokeachess.app.audio.ChessSoundPlayer
import com.lokeachess.app.ui.screens.analysis.AnalysisScreen
import com.lokeachess.app.ui.screens.analysis.AnalysisViewModel
import com.lokeachess.app.ui.screens.clock.ClockScreen
import com.lokeachess.app.ui.screens.clock.ClockViewModel
import com.lokeachess.app.ui.screens.game.GameScreen
import com.lokeachess.app.ui.screens.game.GameViewModel
import com.lokeachess.app.ui.screens.home.HomeScreen
import com.lokeachess.app.ui.screens.home.HomeViewModel
import com.lokeachess.app.ui.screens.more.ThemeScreen
import com.lokeachess.app.ui.screens.more.ThemeViewModel
import com.lokeachess.app.ui.screens.openings.OpeningsScreen
import com.lokeachess.app.ui.screens.repertoire.RepertoireActions
import com.lokeachess.app.ui.screens.repertoire.RepertoireScreen
import com.lokeachess.app.ui.screens.repertoire.RepertoireViewModel
import com.lokeachess.app.ui.screens.openings.OpeningsViewModel
import com.lokeachess.app.ui.screens.play.PlaySetupScreen
import com.lokeachess.app.ui.screens.play.PlaySetupViewModel
import com.lokeachess.app.ui.screens.puzzles.PuzzleScreen
import com.lokeachess.app.ui.screens.puzzles.PuzzleViewModel
import com.lokeachess.app.ui.viewModelFactory
import com.lokeachess.core.designsystem.components.LokeFloatingNavBar
import com.lokeachess.core.designsystem.components.LokeNavItem
import com.lokeachess.core.navigation.LokeachessDestination

private val tabs = listOf(
    LokeachessDestination.Home,
    LokeachessDestination.Play,
    LokeachessDestination.Puzzles,
    LokeachessDestination.Analyse,
    LokeachessDestination.More,
)

private val navItems = listOf(
    LokeNavItem("Home", Icons.Outlined.Home, Icons.Filled.Home),
    LokeNavItem("Play", Icons.Outlined.PlayCircle, Icons.Filled.PlayCircle),
    LokeNavItem("Puzzles", Icons.Outlined.Extension, Icons.Filled.Extension),
    LokeNavItem("Analyse", Icons.Outlined.Analytics, Icons.Filled.Analytics),
    LokeNavItem("More", Icons.Outlined.MoreHoriz, Icons.Filled.MoreHoriz),
)

@Composable
fun LokeachessNavHost(
    appContainer: AppContainer,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val selectedTab = tabs.indexOfFirst { tab ->
        backStackEntry?.destination?.hasRoute(tab::class) == true
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        NavHost(
            navController = navController,
            startDestination = LokeachessDestination.Home,
            modifier = Modifier.fillMaxSize(),
        ) {
            composable<LokeachessDestination.Home> {
                val vm: HomeViewModel = viewModel(
                    factory = viewModelFactory {
                        HomeViewModel(
                            engine = appContainer.chessGameEngine,
                            chessCore = appContainer.chessCoreGateway,
                            puzzleCatalog = appContainer.puzzleCatalog,
                            progressStore = appContainer.puzzleProgressStore,
                            sessionRepository = appContainer.playSessionRepository,
                            timeControlPreferences = appContainer.timeControlPreferences,
                        )
                    },
                )
                LaunchedEffect(Unit) { vm.refresh() }
                val state by vm.state.collectAsStateWithLifecycle()
                HomeScreen(
                    state = state,
                    onSelectTimeControl = vm::selectTimeControl,
                    onStartQuickMatch = {
                        vm.startQuickMatch { navController.navigate(LokeachessDestination.Game) }
                    },
                    onContinueGame = {
                        vm.continueGame { navController.navigate(LokeachessDestination.Game) }
                    },
                    onOpenComputer = { navController.selectTab(LokeachessDestination.Play) },
                    onOpenOverTheBoard = { variant ->
                        vm.startOverTheBoard(variant) { navController.navigate(LokeachessDestination.Game) }
                    },
                    onOpenPuzzles = { navController.selectTab(LokeachessDestination.Puzzles) },
                    onOpenClock = { navController.navigate(LokeachessDestination.ChessClock) },
                    onOpenOpenings = { navController.navigate(LokeachessDestination.Openings) },
                    onOpenRepertoires = { navController.navigate(LokeachessDestination.Repertoires) },
                )
            }

            composable<LokeachessDestination.Play> {
                val vm: PlaySetupViewModel = viewModel(
                    factory = viewModelFactory {
                        PlaySetupViewModel(
                            engine = appContainer.chessGameEngine,
                            chessCore = appContainer.chessCoreGateway,
                            sessionRepository = appContainer.playSessionRepository,
                            timeControlPreferences = appContainer.timeControlPreferences,
                        )
                    },
                )
                val state by vm.state.collectAsStateWithLifecycle()
                PlaySetupScreen(
                    state = state,
                    onSelectSide = vm::selectSide,
                    onSelectTime = vm::selectTime,
                    onSelectVariant = vm::selectVariant,
                    onSelectDifficulty = vm::selectDifficulty,
                    onPracticeMode = vm::setPracticeMode,
                    onCasual = vm::setCasual,
                    onFromPositionFen = vm::setFromPositionFen,
                    onStartMatch = {
                        vm.startMatch { navController.navigate(LokeachessDestination.Game) }
                    },
                )
            }

            composable<LokeachessDestination.Puzzles> {
                val vm: PuzzleViewModel = viewModel(
                    factory = viewModelFactory {
                        PuzzleViewModel(
                            catalog = appContainer.puzzleCatalog,
                            chessCore = appContainer.chessCoreGateway,
                            progressStore = appContainer.puzzleProgressStore,
                        )
                    },
                )
                val state by vm.state.collectAsStateWithLifecycle()
                PuzzleScreen(
                    state = state,
                    onSquareClick = vm::onSquareClick,
                    onChoosePromotion = vm::choosePromotion,
                    onCancelPromotion = vm::cancelPromotion,
                    onHint = vm::requestHint,
                    onNextPuzzle = vm::loadNext,
                    onOpenThemes = vm::openThemes,
                    onOpenDashboard = vm::openDashboard,
                    onOpenHistory = vm::openHistory,
                    onStartStreak = vm::startStreak,
                    onStartStorm = vm::startStorm,
                    onStartTheme = vm::startTheme,
                    onBackToMenu = vm::backToMenu,
                    onRetry = vm::loadMenu,
                )
            }

            composable<LokeachessDestination.Analyse> {
                val vm: AnalysisViewModel = viewModel(
                    factory = viewModelFactory {
                        AnalysisViewModel(
                            engine = appContainer.chessGameEngine,
                            chessCore = appContainer.chessCoreGateway,
                            stockfishEngine = appContainer.stockfishEngine,
                            openingCatalog = appContainer.openingCatalog,
                            openingRecognizer = appContainer.openingRecognizer,
                        )
                    },
                )
                LaunchedEffect(Unit) { vm.load() }
                DisposableEffect(vm) {
                    onDispose { vm.stopEngine() }
                }
                val state by vm.state.collectAsStateWithLifecycle()
                AnalysisScreen(
                    state = state,
                    onSquareClick = vm::onSquareClick,
                    onChoosePromotion = vm::choosePromotion,
                    onCancelPromotion = vm::cancelPromotion,
                    onBackMove = vm::back,
                    onForwardMove = vm::forward,
                    onReset = vm::reset,
                    onGoToNode = vm::goToNode,
                    onFlip = vm::toggleFlip,
                    onToggleEvaluation = vm::toggleEvaluation,
                    onAnalyzePosition = vm::analyzeCurrentPosition,
                    onSelectVariant = vm::setVariant,
                    onRefresh = { vm.load(force = true) },
                    onImportPgn = vm::importPgn,
                    onImportFen = vm::importFen,
                    onExport = vm::exportCurrent,
                    onDismissExport = vm::dismissExportDialog,
                    onBack = { navController.popBackStack() },
                    onPlayUci = vm::playUci,
                )
            }

            composable<LokeachessDestination.More> {
                val vm: ThemeViewModel = viewModel(
                    factory = viewModelFactory {
                        ThemeViewModel(
                            preferencesRepository = appContainer.themePreferences,
                            paletteLoader = appContainer.paletteLoader,
                            chessCore = appContainer.chessCoreGateway,
                            engine = appContainer.chessGameEngine,
                            updateRepository = appContainer.updateRepository,
                        )
                    },
                )
                val state by vm.state.collectAsStateWithLifecycle()
                ThemeScreen(
                    state = state,
                    onSelectPalette = vm::selectPalette,
                    onShowCoordinates = vm::setShowCoordinates,
                    onHighlightLegalMoves = vm::setHighlightLegalMoves,
                    onPremoveMode = vm::setPremoveMode,
                    onMoveSounds = vm::setMoveSounds,
                    onExplosionSounds = vm::setExplosionSounds,
                    onSoundVolume = vm::setSoundVolume,
                    onSetOrientation = vm::setBoardOrientationMode,
                    onSymmetricPieces = vm::setSymmetricPieceOrientation,
                    onReset = vm::reset,
                    onCheckForUpdates = vm::checkForUpdates,
                    onAutoCheck = vm::setAutoCheck,
                    onWifiOnly = vm::setWifiOnly,
                    onDownloadUpdate = vm::downloadUpdate,
                    onInstallUpdate = vm::installUpdate,
                    onRetryUpdate = vm::retryUpdate,
                    onInstallManually = vm::installManually,
                    onSkipUpdate = vm::skipUpdate,
                    onUnskipUpdate = vm::unskipUpdate,
                    onBatteryNotLow = vm::setBatteryNotLow,
                    onCheckInterval = vm::setCheckIntervalHours,
                    onOpenInstallSettings = vm::openInstallSettings,
                )
            }

            composable<LokeachessDestination.Game> {
                val context = LocalContext.current
                val vm: GameViewModel = viewModel(
                    factory = viewModelFactory {
                        GameViewModel(
                            engine = appContainer.chessGameEngine,
                            sessionRepository = appContainer.playSessionRepository,
                            preferences = appContainer.themePreferences,
                            openingRecognizer = appContainer.openingRecognizer,
                            soundPlayer = ChessSoundPlayer(context),
                        )
                    },
                )
                val state by vm.state.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) { vm.resumeComputerIfNeeded() }
                GameScreen(
                    state = state,
                    onSquareClick = vm::onSquareClick,
                    onPocketClick = vm::onPocketClick,
                    onChoosePromotion = vm::choosePromotion,
                    onCancelPromotion = vm::cancelPromotion,
                    onUndo = vm::undo,
                    onRedo = vm::redo,
                    onHint = vm::hint,
                    onResign = vm::resign,
                    onAcceptDraw = vm::acceptDraw,
                    onClaimThreefold = vm::claimThreefold,
                    onClaimFiftyMove = vm::claimFiftyMove,
                    onStartNewGame = vm::startNewGame,
                    onFlipBoard = vm::toggleFlip,
                    onBack = { navController.popBackStack() },
                    onAppBackgrounded = vm::onAppBackgrounded,
                    onAppForegrounded = vm::onAppForegrounded,
                    onOpenSettings = { navController.selectTab(LokeachessDestination.More) },
                    onShowImport = vm::showImportDialog,
                    onExportPgn = vm::exportPgn,
                    onImportPgn = vm::importPgn,
                    onImportFen = vm::importFen,
                    onDismissImport = vm::dismissImportDialog,
                    onDismissPgn = vm::dismissPgnDialog,
                )
            }

            composable<LokeachessDestination.ChessClock> {
                val context = LocalContext.current
                val vm: ClockViewModel = viewModel(
                    factory = viewModelFactory {
                        ClockViewModel(
                            preferences = appContainer.themePreferences,
                            timeControlPreferences = appContainer.timeControlPreferences,
                            soundPlayer = ChessSoundPlayer(context),
                        )
                    },
                )
                val state by vm.state.collectAsStateWithLifecycle()
                val clock by vm.clock.collectAsStateWithLifecycle(
                    initialValue = vm.clockInitialValue,
                )
                ClockScreen(
                    state = state,
                    clock = clock,
                    onTogglePause = vm::togglePause,
                    onReset = vm::reset,
                    onTapClock = vm::tapClock,
                    onSelectTime = vm::selectTime,
                    onToggleSound = vm::toggleSound,
                    onBack = { navController.popBackStack() },
                )
            }

            composable<LokeachessDestination.Openings> {
                val vm: OpeningsViewModel = viewModel(
                    factory = viewModelFactory {
                        OpeningsViewModel(
                            catalog = appContainer.openingCatalog,
                            chessCore = appContainer.chessCoreGateway,
                            openingRecognizer = appContainer.openingRecognizer,
                            repertoireStore = appContainer.repertoireStore,
                        )
                    },
                )
                val state by vm.state.collectAsStateWithLifecycle()
                OpeningsScreen(
                    state = state,
                    onBack = { navController.popBackStack() },
                    onNavigateBack = { vm.navigateBack() },
                    onSection = vm::selectSection,
                    onSelectVolume = vm::selectVolume,
                    onOpenFamily = vm::openFamily,
                    onCloseFamily = vm::closeFamily,
                    onLoadMoreFamilies = vm::loadMoreFamilies,
                    onLoadMoreFamilyOpenings = vm::loadMoreFamilyOpenings,
                    onQueryChange = vm::onQueryChange,
                    onSubmitSearch = vm::submitSearch,
                    onLoadMoreSearch = vm::loadMoreSearch,
                    onOpenOpening = vm::openOpening,
                    onExploreOpening = vm::exploreOpening,
                    onSelectContinuation = vm::selectContinuation,
                    onStepBack = vm::back,
                    onStepForward = vm::forward,
                    onReset = vm::resetLine,
                    onFlip = vm::toggleFlip,
                    onPreviewMove = vm::previewMove,
                    onSquareClick = vm::onSquareClick,
                    onRetry = vm::retry,
                    onOpenSaveDialog = vm::openSaveDialog,
                    onDismissSaveDialog = vm::dismissSaveDialog,
                    onSaveToRepertoire = vm::saveToRepertoire,
                    onDismissSaveMessage = vm::dismissSaveMessage,
                )
            }

            composable<LokeachessDestination.Repertoires> {
                val vm: RepertoireViewModel = viewModel(
                    factory = viewModelFactory {
                        RepertoireViewModel(
                            store = appContainer.repertoireStore,
                            chessCore = appContainer.chessCoreGateway,
                            games = appContainer.gamePersistenceStore,
                        )
                    },
                )
                val state by vm.state.collectAsStateWithLifecycle()
                val actions = remember(vm, navController) {
                    RepertoireActions(
                        onBack = { navController.popBackStack() },
                        onNavigateBack = vm::navigateBack,
                        onDismissMessage = vm::dismissMessage,
                        onRetry = vm::retry,
                        onOpenRepertoire = vm::openRepertoire,
                        onSetDefault = vm::setDefaultRepertoire,
                        onCreateRepertoire = vm::openCreateDialog,
                        onEditRepertoire = vm::openEditDialog,
                        onDeleteRepertoire = vm::openDeleteDialog,
                        onFilterQuery = vm::onFilterQuery,
                        onToggleFavourites = vm::toggleFavouritesOnly,
                        onSelectLabel = vm::selectLabel,
                        onSelectState = vm::selectState,
                        onToggleFavourite = vm::toggleFavourite,
                        onOpenDeleteEntry = vm::openDeleteEntryDialog,
                        onOpenMoveEntry = vm::openMoveEntryDialog,
                        onOpenReview = vm::openReview,
                        onReviewBack = vm::reviewBack,
                        onReviewForward = vm::reviewForward,
                        onReviewReset = vm::reviewReset,
                        onReviewFlip = vm::reviewFlip,
                        onReviewSquareClick = vm::onReviewSquareClick,
                        onReviewNotes = vm::onReviewNotesChange,
                        onReviewLabels = vm::onReviewLabelsChange,
                        onSaveReview = vm::saveReviewDetails,
                        onSetStudyState = vm::setStudyState,
                        onOpenEditor = vm::openEditor,
                        onEditorName = vm::onEditorNameChange,
                        onEditorNotes = vm::onEditorNotesChange,
                        onEditorLabels = vm::onEditorLabelsChange,
                        onEditorFen = vm::onEditorFenChange,
                        onApplyFen = vm::applyEditorFen,
                        onEditorBack = vm::editorBack,
                        onEditorRedo = vm::editorRedo,
                        onEditorReset = vm::editorReset,
                        onEditorFlip = vm::editorFlip,
                        onEditorSquareClick = vm::onEditorSquareClick,
                        onSaveLine = vm::saveEditorLine,
                        onOpenCompare = vm::openCompare,
                        onCompareGame = vm::compareGame,
                        onDismissDialog = vm::dismissDialog,
                        onCreate = vm::createRepertoire,
                        onUpdate = vm::updateRepertoire,
                        onConfirmDeleteRepertoire = vm::deleteRepertoire,
                        onConfirmDeleteEntry = vm::deleteEntry,
                        onMoveEntry = vm::moveEntry,
                    )
                }
                RepertoireScreen(state = state, actions = actions)
            }
        }

        if (selectedTab >= 0) {
            LokeFloatingNavBar(
                items = navItems,
                selectedIndex = selectedTab,
                onSelect = { index -> navController.selectTab(tabs[index]) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .widthIn(max = 420.dp),
            )
        }
    }
}

private fun NavHostController.selectTab(destination: LokeachessDestination) {
    navigate(destination) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
