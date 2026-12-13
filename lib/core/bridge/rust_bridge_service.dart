import '../../src/rust/api/runtime.dart' as rust_runtime;
import '../../src/rust/frb_generated.dart';
import '../errors/app_exception.dart';
import '../logging/app_logger.dart';

/// Native runtime metadata surfaced through the Flutter/Rust bridge.
class NativeBridgeStatus {
  const NativeBridgeStatus({
    required this.initialized,
    required this.healthy,
    required this.crateVersion,
    required this.targetArch,
    required this.targetOs,
    required this.pointerWidthBits,
  });

  final bool initialized;
  final bool healthy;
  final String crateVersion;
  final String targetArch;
  final String targetOs;
  final int pointerWidthBits;
}

/// Contract for initializing and querying the Rust computational runtime.
abstract class RustBridgeClient {
  Future<NativeBridgeStatus> initialize();
}

/// Production `flutter_rust_bridge` client bound to `liblokeachess_rust.so`.
class FrbRustBridgeClient implements RustBridgeClient {
  FrbRustBridgeClient({required AppLogger logger}) : _logger = logger;

  final AppLogger _logger;
  bool _initialized = false;

  @override
  Future<NativeBridgeStatus> initialize() async {
    try {
      if (!_initialized) {
        await RustLib.init();
        _initialized = true;
      }

      final info = rust_runtime.getRuntimeInfo();
      final healthy = await rust_runtime.healthCheck();

      final status = NativeBridgeStatus(
        initialized: _initialized,
        healthy: healthy,
        crateVersion: info.crateVersion,
        targetArch: info.targetArch,
        targetOs: info.targetOs,
        pointerWidthBits: info.pointerWidthBits,
      );

      _logger.info(
        'bridge',
        'Rust bridge ready: v${status.crateVersion} '
            '(${status.targetArch}/${status.targetOs}, '
            '${status.pointerWidthBits}-bit, healthy=${status.healthy})',
      );
      return status;
    } catch (error, stackTrace) {
      throw BridgeException(
        'Failed to initialize flutter_rust_bridge runtime.',
        cause: error,
        stackTrace: stackTrace,
      );
    }
  }
}
