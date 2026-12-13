import 'dart:io';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lokeachess/core/assets/palette_catalog_loader.dart';

class _DiskAssetBundle extends CachingAssetBundle {
  @override
  Future<ByteData> load(String key) async {
    final file = File(key);
    final bytes = await file.readAsBytes();
    return ByteData.sublistView(bytes);
  }
}

void main() {
  group('PaletteCatalogLoader', () {
    test(
      'loads and validates all 340 palettes from assets/themes/palettes.json',
      () async {
        final loader = PaletteCatalogLoader(bundle: _DiskAssetBundle());
        final palettes = await loader.loadAll();

        expect(palettes.length, 340);
        expect(palettes.first.name, isNotEmpty);
        expect(palettes.first.category, isNotEmpty);
      },
    );
  });
}
