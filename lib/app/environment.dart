import 'package:flutter/foundation.dart';

/// Supported build and runtime flavors for Lokeachess.
enum AppFlavor {
  dev,
  prod;

  static AppFlavor parse(String raw) {
    switch (raw.trim().toLowerCase()) {
      case 'prod':
      case 'production':
      case 'release':
        return AppFlavor.prod;
      case 'dev':
      case 'development':
      case 'debug':
      default:
        return AppFlavor.dev;
    }
  }
}

/// Immutable environment configuration compiled via `--dart-define`.
@immutable
class AppEnvironment {
  const AppEnvironment({
    required this.flavor,
    required this.enableVerboseLogs,
    required this.applicationId,
  });

  factory AppEnvironment.fromDartDefines() {
    const rawEnv = String.fromEnvironment(
      'APP_ENV',
      defaultValue: kReleaseMode ? 'prod' : 'dev',
    );
    final flavor = AppFlavor.parse(rawEnv);
    const verboseLogs = bool.fromEnvironment(
      'ENABLE_VERBOSE_LOGS',
      defaultValue: !kReleaseMode,
    );

    return AppEnvironment(
      flavor: flavor,
      enableVerboseLogs: verboseLogs,
      applicationId: flavor == AppFlavor.dev
          ? 'com.lokeachess.app.debug'
          : 'com.lokeachess.app',
    );
  }

  final AppFlavor flavor;
  final bool enableVerboseLogs;
  final String applicationId;

  bool get isProduction => flavor == AppFlavor.prod;
}
