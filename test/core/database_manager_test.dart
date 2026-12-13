import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lokeachess/core/database/database_manager.dart';
import 'package:lokeachess/core/logging/app_logger.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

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

  group('DatabaseManager', () {
    late Directory tempDir;
    late DatabaseManager manager;

    setUp(() async {
      tempDir = await Directory.systemTemp.createTemp('lokeachess_db_test_');
      manager = DatabaseManager(
        logger: AppLogger(minimumLevel: LogLevel.debug),
        databaseFactoryOverride: databaseFactoryFfi,
        directoryProvider: () async => tempDir,
        assetBundle: _DiskAssetBundle(),
      );
    });

    tearDown(() async {
      await manager.close();
      if (await tempDir.exists()) {
        await tempDir.delete(recursive: true);
      }
    });

    test(
      'creates app_state schema and mounts chess_openings.db read-only',
      () async {
        final status = await manager.initialize();

        expect(manager.isInitialized, isTrue);
        expect(
          status.appStateSchemaVersion,
          DatabaseManager.currentAppSchemaVersion,
        );
        expect(status.openingsAvailable, isTrue);
        expect(status.openingsCount, 3690);

        await manager.appDatabase.insert('user_preferences', {
          'key': 'theme_name',
          'value': 'Electric',
          'updated_at': DateTime.now().millisecondsSinceEpoch,
        });

        final rows = await manager.appDatabase.query(
          'user_preferences',
          where: 'key = ?',
          whereArgs: ['theme_name'],
        );
        expect(rows.length, 1);
        expect(rows.first['value'], 'Electric');
      },
    );
  });
}
