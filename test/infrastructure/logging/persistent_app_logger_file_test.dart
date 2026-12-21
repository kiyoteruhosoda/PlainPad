import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:plainpad/infrastructure/logging/persistent_app_logger.dart';

void main() {
  late Directory base;

  setUp(() {
    base = Directory.systemTemp.createTempSync('persistent_app_logger_test');
  });

  tearDown(() {
    if (base.existsSync()) base.deleteSync(recursive: true);
  });

  Future<List<File>> logFilesIn(Directory dir) async =>
      Directory('${dir.path}/logs')
          .listSync()
          .whereType<File>()
          .where((f) => f.path.endsWith('.log'))
          .toList();

  test(
    'logging right after init does not throw an unhandled async error',
    () async {
      // Regression: the first write used to ask the file system for the log
      // file's length before the lazily opened sink had created the file,
      // which surfaced as an unhandled PathNotFoundException at startup.
      final logger = PersistentAppLogger(baseDirectory: () async => base);
      await logger.init();
      for (var i = 0; i < 20; i++) {
        logger.info('line $i');
      }
      // Give pending futures a chance to fail the test zone.
      await Future<void>.delayed(const Duration(milliseconds: 200));

      final files = await logFilesIn(base);
      expect(files, hasLength(1));
    },
  );

  test('rotates to a new file once the size limit is reached', () async {
    final logger = PersistentAppLogger(
      baseDirectory: () async => base,
      rotateAtBytes: 64,
    );
    await logger.init();
    // Rotation names files by the second, so wait to get a distinct name.
    await Future<void>.delayed(const Duration(milliseconds: 1100));
    logger.info('x' * 100);
    await Future<void>.delayed(const Duration(milliseconds: 200));

    final files = await logFilesIn(base);
    expect(files, hasLength(2));
  });
}
