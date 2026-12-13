import '../core/assets/palette_catalog_loader.dart';
import '../core/bridge/rust_bridge_service.dart';
import '../core/database/database_manager.dart';
import '../core/logging/app_logger.dart';
import 'environment.dart';

/// Holds initialized application-wide services for Phase 1 and downstream phases.
class AppDependencies {
  const AppDependencies({
    required this.environment,
    required this.logger,
    required this.databaseManager,
    required this.paletteLoader,
    required this.rustBridge,
    required this.databaseStatus,
    required this.bridgeStatus,
    required this.paletteCount,
  });

  final AppEnvironment environment;
  final AppLogger logger;
  final DatabaseManager databaseManager;
  final PaletteCatalogLoader paletteLoader;
  final RustBridgeClient rustBridge;
  final DatabaseStatus databaseStatus;
  final NativeBridgeStatus bridgeStatus;
  final int paletteCount;
}
