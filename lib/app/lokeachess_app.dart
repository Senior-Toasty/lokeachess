import 'package:material_ui/material_ui.dart';

import 'app_dependencies.dart';

/// Phase 1 root application shell verifying wired foundation services.
/// Phase 2 UI screens and Google Stitch themes will replace this shell.
class LokeachessApp extends StatelessWidget {
  const LokeachessApp({
    required this.dependencies,
    super.key,
  });

  final AppDependencies dependencies;

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Lokeachess',
      debugShowCheckedModeBanner: !dependencies.environment.isProduction,
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: const Color(0xFF1B4FE4)),
        useMaterial3: true,
      ),
      home: _FoundationVerifyScreen(dependencies: dependencies),
    );
  }
}

class _FoundationVerifyScreen extends StatelessWidget {
  const _FoundationVerifyScreen({required this.dependencies});

  final AppDependencies dependencies;

  @override
  Widget build(BuildContext context) {
    final env = dependencies.environment;
    final db = dependencies.databaseStatus;
    final bridge = dependencies.bridgeStatus;

    return Scaffold(
      appBar: AppBar(title: const Text('Lokeachess')),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          ListTile(
            title: const Text('Environment'),
            subtitle: Text('${env.flavor.name} (${env.applicationId})'),
          ),
          ListTile(
            title: const Text('Rust Bridge'),
            subtitle: Text(
              'v${bridge.crateVersion} · ${bridge.targetArch} · '
              '${bridge.healthy ? "connected" : "unhealthy"}',
            ),
          ),
          ListTile(
            title: const Text('Database Infrastructure'),
            subtitle: Text(
              'app_state v${db.appStateSchemaVersion} · '
              'openings: ${db.openingsCount} · '
              'puzzles present: ${db.puzzlesAvailable}',
            ),
          ),
          ListTile(
            title: const Text('Palette Catalog'),
            subtitle: Text('${dependencies.paletteCount} palettes loaded'),
          ),
        ],
      ),
    );
  }
}
