import 'dart:collection';
import 'dart:developer' as developer;

/// Severity levels for application diagnostics.
enum LogLevel {
  debug(0, 'DEBUG'),
  info(1, 'INFO'),
  warning(2, 'WARN'),
  error(3, 'ERROR');

  const LogLevel(this.severity, this.label);

  final int severity;
  final String label;
}

/// Immutable diagnostic log entry retained in the bounded ring buffer.
class LogEntry {
  const LogEntry({
    required this.timestamp,
    required this.level,
    required this.tag,
    required this.message,
    this.error,
    this.stackTrace,
  });

  final DateTime timestamp;
  final LogLevel level;
  final String tag;
  final String message;
  final Object? error;
  final StackTrace? stackTrace;
}

/// Structured application logger backed by `dart:developer` and a bounded ring buffer.
class AppLogger {
  AppLogger({
    LogLevel minimumLevel = LogLevel.info,
    int maxBufferedEntries = 200,
  })  : _minimumLevel = minimumLevel,
        _maxBufferedEntries = maxBufferedEntries;

  final LogLevel _minimumLevel;
  final int _maxBufferedEntries;
  final ListQueue<LogEntry> _entries = ListQueue<LogEntry>();

  List<LogEntry> get recentEntries => List<LogEntry>.unmodifiable(_entries);

  void debug(String tag, String message) => _log(LogLevel.debug, tag, message);

  void info(String tag, String message) => _log(LogLevel.info, tag, message);

  void warning(
    String tag,
    String message, {
    Object? error,
    StackTrace? stackTrace,
  }) =>
      _log(
        LogLevel.warning,
        tag,
        message,
        error: error,
        stackTrace: stackTrace,
      );

  void error(
    String tag,
    String message, {
    Object? error,
    StackTrace? stackTrace,
  }) =>
      _log(
        LogLevel.error,
        tag,
        message,
        error: error,
        stackTrace: stackTrace,
      );

  void _log(
    LogLevel level,
    String tag,
    String message, {
    Object? error,
    StackTrace? stackTrace,
  }) {
    if (level.severity < _minimumLevel.severity) {
      return;
    }

    final entry = LogEntry(
      timestamp: DateTime.now().toUtc(),
      level: level,
      tag: tag,
      message: message,
      error: error,
      stackTrace: stackTrace,
    );

    if (_maxBufferedEntries > 0) {
      if (_entries.length >= _maxBufferedEntries) {
        _entries.removeFirst();
      }
      _entries.addLast(entry);
    }

    developer.log(
      '[${level.label}] $message',
      name: 'lokeachess.$tag',
      time: entry.timestamp,
      level: level.severity * 300,
      error: error,
      stackTrace: stackTrace,
    );
  }
}
