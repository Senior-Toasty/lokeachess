import 'package:flutter_test/flutter_test.dart';
import 'package:lokeachess/core/logging/app_logger.dart';

void main() {
  group('AppLogger', () {
    test('filters entries below minimumLevel', () {
      final logger = AppLogger(minimumLevel: LogLevel.warning);
      logger.debug('test', 'debug ignored');
      logger.info('test', 'info ignored');
      logger.warning('test', 'warning kept');
      logger.error('test', 'error kept');

      expect(logger.recentEntries.length, 2);
      expect(logger.recentEntries.first.level, LogLevel.warning);
      expect(logger.recentEntries.last.level, LogLevel.error);
    });

    test('caps ring buffer at maxBufferedEntries', () {
      final logger = AppLogger(
        minimumLevel: LogLevel.debug,
        maxBufferedEntries: 3,
      );
      for (var i = 0; i < 5; i++) {
        logger.info('test', 'msg-$i');
      }

      expect(logger.recentEntries.length, 3);
      expect(
        logger.recentEntries.map((e) => e.message).toList(),
        ['msg-2', 'msg-3', 'msg-4'],
      );
    });
  });
}
