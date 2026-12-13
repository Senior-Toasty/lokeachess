import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lokeachess/app/app_dependencies.dart';
import 'package:lokeachess/app/environment.dart';
import 'package:lokeachess/app/lokeachess_app.dart';
import 'package:lokeachess/core/assets/palette_catalog_loader.dart';
import 'package:lokeachess/core/bridge/rust_bridge_service.dart';
import 'package:lokeachess/core/database/database_manager.dart';
import 'package:lokeachess/core/logging/app_logger.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

class _TestRustBridgeClient implements RustBridgeClient {
  @override
  Future<NativeBridgeStatus> initialize() async {
    return const NativeBridgeStatus(
      initialized: true,
      healthy: true,
      crateVersion: '0.1.0',
      targetArch: 'x86_64',
      targetOs: 'linux',
      pointerWidthBits: 64,
    );
  }
}

class _DiskAssetBundle extends CachingAssetBundle {
  @override
  Future<ByteData> load(String key) async {
    final file = File(key);
    if (!await file.exists()) {
      throw FlutterError('Asset not found: $key');
    }
    final bytes = await file.readAsBytes();
    return ByteData.sublistView(bytes);
  }
}

void main() {
  sqfliteFfiInit();

  testWidgets(
    'LokeachessApp displays foundation diagnostics from dependencies',
    (WidgetTester tester) async {
      final tempDir = await Directory.systemTemp.createTemp('lokeachess_app_');
      final logger = AppLogger();
      final dbManager = DatabaseManager(
        logger: logger,
        databaseFactoryOverride: databaseFactoryFfi,
        directoryProvider: () async => tempDir,
        assetBundle: _DiskAssetBundle(),
      );
      final paletteLoader = PaletteCatalogLoader(bundle: _DiskAssetBundle());
      final rustBridge = _TestRustBridgeClient();

      try {
        final dbStatus = await dbManager.initialize();
        final palettes = await paletteLoader.loadAll();
        final bridgeStatus = await rustBridge.initialize();

        final deps = AppDependencies(
          environment: const AppEnvironment(
            flavor: AppFlavor.dev,
            enableVerboseLogs: true,
            applicationId: 'com.lokeachess.app.debug',
          ),
          logger: logger,
          databaseManager: dbManager,
          paletteLoader: paletteLoader,
          rustBridge: rustBridge,
          databaseStatus: dbStatus,
          bridgeStatus: bridgeStatus,
          paletteCount: palettes.length,
        );

        await tester.pumpWidget(LokeachessApp(dependencies: deps));

        expect(find.text('Lokeachess'), findsOneWidget);
        expect(find.textContaining('340 palettes loaded'), findsOneWidget);
        expect(find.textContaining('openings: 3690'), findsOneWidget);
        expect(find.textContaining('connected'), findsOneWidget);
      } finally {
        await dbManager.close();
        if (await tempDir.exists()) {
          await tempDir.delete(recursive: true);
        }
      }
    },
  );
}
