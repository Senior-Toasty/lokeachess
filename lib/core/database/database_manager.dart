import 'dart:io';

import 'package:flutter/services.dart';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';
import 'package:sqflite/sqflite.dart' hide DatabaseException;

import '../errors/app_exception.dart';
import '../logging/app_logger.dart';

/// Snapshot of database readiness verified during foundation startup.
class DatabaseStatus {
  const DatabaseStatus({
    required this.appStateSchemaVersion,
    required this.openingsAvailable,
    required this.openingsCount,
    required this.puzzlesAvailable,
  });

  final int appStateSchemaVersion;
  final bool openingsAvailable;
  final int openingsCount;
  final bool puzzlesAvailable;
}

/// Manages local writable application state (`app_state.db`) and read-only
/// bundled datasets (`chess_openings.db`, `puzzles.db`).
class DatabaseManager {
  DatabaseManager({
    required AppLogger logger,
    DatabaseFactory? databaseFactoryOverride,
    Future<Directory> Function()? directoryProvider,
    AssetBundle? assetBundle,
  })  : _logger = logger,
        _databaseFactoryOverride = databaseFactoryOverride,
        _directoryProvider =
            directoryProvider ?? getApplicationSupportDirectory,
        _assetBundle = assetBundle;

  static const int currentAppSchemaVersion = 1;
  static const String appStateDbFile = 'app_state.db';
  static const String openingsAssetPath = 'assets/data/chess_openings.db';
  static const String openingsDbFile = 'chess_openings.db';
  static const String puzzlesAssetPath = 'assets/data/puzzles.db';
  static const String puzzlesDbFile = 'puzzles.db';

  final AppLogger _logger;
  final DatabaseFactory? _databaseFactoryOverride;
  final Future<Directory> Function() _directoryProvider;
  final AssetBundle? _assetBundle;

  Database? _appDb;
  Database? _openingsDb;
  bool _puzzlesAvailable = false;

  DatabaseFactory get _factory => _databaseFactoryOverride ?? databaseFactory;

  bool get isInitialized => _appDb != null;

  Database get appDatabase {
    final db = _appDb;
    if (db == null) {
      throw const DatabaseException(
        'DatabaseManager has not been initialized.',
      );
    }
    return db;
  }

  Database? get openingsDatabase => _openingsDb;

  Future<DatabaseStatus> initialize() async {
    if (_appDb != null) {
      return readStatus();
    }

    try {
      final supportDir = await _directoryProvider();
      await supportDir.create(recursive: true);

      final appDbPath = p.join(supportDir.path, appStateDbFile);
      _appDb = await _factory.openDatabase(
        appDbPath,
        options: OpenDatabaseOptions(
          version: currentAppSchemaVersion,
          onConfigure: (db) async {
            await db.execute('PRAGMA foreign_keys = ON');
          },
          onCreate: _onCreateAppDatabase,
          onUpgrade: _onUpgradeAppDatabase,
        ),
      );

      final openingsPath = await _copyBundledAssetIfPresent(
        assetPath: openingsAssetPath,
        targetPath: p.join(supportDir.path, openingsDbFile),
      );
      if (openingsPath != null) {
        _openingsDb = await _factory.openDatabase(
          openingsPath,
          options: OpenDatabaseOptions(readOnly: true),
        );
      }

      final puzzlesPath = await _copyBundledAssetIfPresent(
        assetPath: puzzlesAssetPath,
        targetPath: p.join(supportDir.path, puzzlesDbFile),
      );
      _puzzlesAvailable = puzzlesPath != null;

      final status = await readStatus();
      _logger.info(
        'db',
        'Initialized app_state v${status.appStateSchemaVersion}; '
            'openings=${status.openingsCount}; '
            'puzzlesAvailable=${status.puzzlesAvailable}',
      );
      return status;
    } on DatabaseException {
      rethrow;
    } catch (error, stackTrace) {
      throw DatabaseException(
        'Failed to initialize SQLite infrastructure.',
        cause: error,
        stackTrace: stackTrace,
      );
    }
  }

  Future<DatabaseStatus> readStatus() async {
    final db = appDatabase;
    final versionRows = await db.rawQuery('PRAGMA user_version');
    final version = versionRows.isNotEmpty
        ? (versionRows.first.values.first as int? ?? currentAppSchemaVersion)
        : currentAppSchemaVersion;

    var openingsCount = 0;
    final openings = _openingsDb;
    if (openings != null) {
      final countRows =
          await openings.rawQuery('SELECT COUNT(*) AS cnt FROM openings');
      if (countRows.isNotEmpty) {
        openingsCount = (countRows.first['cnt'] as int?) ?? 0;
      }
    }

    return DatabaseStatus(
      appStateSchemaVersion: version,
      openingsAvailable: openings != null,
      openingsCount: openingsCount,
      puzzlesAvailable: _puzzlesAvailable,
    );
  }

  Future<void> close() async {
    await _openingsDb?.close();
    _openingsDb = null;
    await _appDb?.close();
    _appDb = null;
  }

  Future<void> _onCreateAppDatabase(Database db, int version) async {
    await db.execute('''
      CREATE TABLE user_preferences (
        key TEXT PRIMARY KEY,
        value TEXT NOT NULL,
        updated_at INTEGER NOT NULL
      )
    ''');

    await db.execute('''
      CREATE TABLE saved_games (
        id TEXT PRIMARY KEY,
        pgn TEXT NOT NULL,
        white_player TEXT NOT NULL,
        black_player TEXT NOT NULL,
        result TEXT NOT NULL,
        played_at INTEGER NOT NULL
      )
    ''');

    await db.execute('''
      CREATE INDEX idx_saved_games_played_at ON saved_games(played_at DESC)
    ''');
  }

  Future<void> _onUpgradeAppDatabase(
    Database db,
    int oldVersion,
    int newVersion,
  ) async {
    _logger.info(
      'db',
      'Upgrading app_state schema from v$oldVersion to v$newVersion',
    );
  }

  Future<String?> _copyBundledAssetIfPresent({
    required String assetPath,
    required String targetPath,
  }) async {
    final bundle = _assetBundle ?? rootBundle;
    ByteData data;
    try {
      data = await bundle.load(assetPath);
    } catch (_) {
      _logger.warning(
        'db',
        'Optional bundled database "$assetPath" was not found in asset bundle.',
      );
      return null;
    }

    final targetFile = File(targetPath);
    final bytes = data.buffer.asUint8List(
      data.offsetInBytes,
      data.lengthInBytes,
    );

    if (await targetFile.exists()) {
      final existingLength = await targetFile.length();
      if (existingLength == bytes.length) {
        return targetPath;
      }
    }

    final tempFile = File('$targetPath.tmp');
    await tempFile.writeAsBytes(bytes, flush: true);
    await tempFile.rename(targetPath);
    return targetPath;
  }
}
