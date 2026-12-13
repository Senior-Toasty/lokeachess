import 'dart:async';
import 'dart:ui';

import 'package:flutter/material.dart';

import '../core/assets/palette_catalog_loader.dart';
import '../core/bridge/rust_bridge_service.dart';
import '../core/database/database_manager.dart';
import '../core/logging/app_logger.dart';
import 'app_dependencies.dart';
import 'environment.dart';
import 'lokeachess_app.dart';

/// Initializes global error handling, logging, database, assets, and Rust FFI
/// before mounting the Flutter widget tree.
Future<void> bootstrapApp(AppEnvironment environment) async {
  WidgetsFlutterBinding.ensureInitialized();

  final logger = AppLogger(
    minimumLevel:
        environment.enableVerboseLogs ? LogLevel.debug : LogLevel.info,
  );

  FlutterError.onError = (FlutterErrorDetails details) {
    logger.error(
      'flutter',
      details.exceptionAsString(),
      error: details.exception,
      stackTrace: details.stack,
    );
    FlutterError.presentError(details);
  };

  PlatformDispatcher.instance.onError = (Object error, StackTrace stack) {
    logger.error(
      'platform',
      'Uncaught asynchronous error: $error',
      error: error,
      stackTrace: stack,
    );
    return true;
  };

  final databaseManager = DatabaseManager(logger: logger);
  final paletteLoader = const PaletteCatalogLoader();
  final rustBridge = FrbRustBridgeClient(logger: logger);

  final databaseStatus = await databaseManager.initialize();
  final palettes = await paletteLoader.loadAll();
  final bridgeStatus = await rustBridge.initialize();

  final dependencies = AppDependencies(
    environment: environment,
    logger: logger,
    databaseManager: databaseManager,
    paletteLoader: paletteLoader,
    rustBridge: rustBridge,
    databaseStatus: databaseStatus,
    bridgeStatus: bridgeStatus,
    paletteCount: palettes.length,
  );

  runApp(LokeachessApp(dependencies: dependencies));
}
