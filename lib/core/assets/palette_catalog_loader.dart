import 'dart:convert';
import 'dart:ui';

import 'package:flutter/services.dart';

import '../errors/app_exception.dart';

/// Typed representation of a theme palette entry from `assets/themes/palettes.json`.
class ThemePalette {
  const ThemePalette({
    required this.name,
    required this.category,
    required this.primary,
    required this.accent,
    required this.background,
    required this.surface,
    required this.text,
  });

  factory ThemePalette.fromJson(Map<String, dynamic> json) {
    final name = _requireString(json, 'name');
    final category = _requireString(json, 'category');
    return ThemePalette(
      name: name,
      category: category,
      primary: _parseHexColor(_requireString(json, 'primary'), 'primary'),
      accent: _parseHexColor(_requireString(json, 'accent'), 'accent'),
      background: _parseHexColor(
        _requireString(json, 'background'),
        'background',
      ),
      surface: _parseHexColor(_requireString(json, 'surface'), 'surface'),
      text: _parseHexColor(_requireString(json, 'text'), 'text'),
    );
  }

  final String name;
  final String category;
  final Color primary;
  final Color accent;
  final Color background;
  final Color surface;
  final Color text;

  static String _requireString(Map<String, dynamic> json, String key) {
    final value = json[key];
    if (value is! String || value.trim().isEmpty) {
      throw AssetLoadException('Palette entry missing valid "$key" field.');
    }
    return value;
  }

  static Color _parseHexColor(String hex, String field) {
    final normalized = hex.trim().replaceFirst('#', '');
    if (normalized.length != 6 && normalized.length != 8) {
      throw AssetLoadException('Invalid hex color "$hex" for field "$field".');
    }
    final withAlpha = normalized.length == 6 ? 'FF$normalized' : normalized;
    final parsed = int.tryParse(withAlpha, radix: 16);
    if (parsed == null) {
      throw AssetLoadException('Unparseable hex color "$hex" for "$field".');
    }
    return Color(parsed);
  }
}

/// Loads and validates the bundled palette catalog without altering the dataset.
class PaletteCatalogLoader {
  const PaletteCatalogLoader({AssetBundle? bundle}) : _bundle = bundle;

  static const String assetPath = 'assets/themes/palettes.json';

  final AssetBundle? _bundle;

  Future<List<ThemePalette>> loadAll() async {
    try {
      final rawJson = await (_bundle ?? rootBundle).loadString(assetPath);
      final decoded = jsonDecode(rawJson);
      if (decoded is! List<dynamic>) {
        throw const AssetLoadException(
          'Palette catalog root JSON must be an array.',
        );
      }

      return decoded
          .map((item) {
            if (item is! Map<String, dynamic>) {
              throw const AssetLoadException(
                'Each palette catalog entry must be a JSON object.',
              );
            }
            return ThemePalette.fromJson(item);
          })
          .toList(growable: false);
    } on AssetLoadException {
      rethrow;
    } catch (error, stackTrace) {
      throw AssetLoadException(
        'Failed to load palette catalog from $assetPath.',
        cause: error,
        stackTrace: stackTrace,
      );
    }
  }
}
