/// Base exception for typed application and infrastructure failures.
abstract class AppException implements Exception {
  const AppException(this.message, {this.cause, this.stackTrace});

  final String message;
  final Object? cause;
  final StackTrace? stackTrace;

  @override
  String toString() => '$runtimeType: $message';
}

/// Raised when local SQLite initialization, migration, or query fails.
class DatabaseException extends AppException {
  const DatabaseException(super.message, {super.cause, super.stackTrace});
}

/// Raised when loading or parsing bundled assets fails.
class AssetLoadException extends AppException {
  const AssetLoadException(super.message, {super.cause, super.stackTrace});
}

/// Raised when initializing or calling the Rust FFI bridge fails.
class BridgeException extends AppException {
  const BridgeException(super.message, {super.cause, super.stackTrace});
}

/// Raised when required environment or build configuration is invalid.
class ConfigurationException extends AppException {
  const ConfigurationException(super.message, {super.cause, super.stackTrace});
}
