import 'package:flutter_test/flutter_test.dart';
import 'package:lokeachess/app/environment.dart';

void main() {
  group('AppFlavor.parse', () {
    test('parses production variants', () {
      expect(AppFlavor.parse('prod'), AppFlavor.prod);
      expect(AppFlavor.parse('PRODUCTION'), AppFlavor.prod);
      expect(AppFlavor.parse('release'), AppFlavor.prod);
    });

    test('defaults unknown or dev values to dev', () {
      expect(AppFlavor.parse('dev'), AppFlavor.dev);
      expect(AppFlavor.parse('debug'), AppFlavor.dev);
      expect(AppFlavor.parse(''), AppFlavor.dev);
    });
  });

  group('AppEnvironment', () {
    test('fromDartDefines returns valid defaults', () {
      final env = AppEnvironment.fromDartDefines();
      expect(env.applicationId, startsWith('com.lokeachess.app'));
    });
  });
}
