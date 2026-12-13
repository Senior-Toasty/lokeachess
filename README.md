# Lokeachess

Start with `HANDOFF.md`, `PROGRESS.md`, and `rulestofollow.md`.

## Tech Stack
- **UI**: Flutter / Dart (Android)
- **Compute**: Rust via `flutter_rust_bridge`
- **Database**: SQLite (`sqflite`)
- **Engine (Phase 3)**: Native C++ Stockfish

## Quick Setup (Phase 1)
1. Install Flutter (stable), Android SDK + NDK, Java 17, Rust (`rustup`), `cargo-ndk`, and `flutter_rust_bridge_codegen`.
2. Add Android Rust targets:
   ```bash
   rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
   ```
3. Generate `flutter_rust_bridge` bindings (see `docs/RUST_BRIDGE.md`):
   ```bash
   ./scripts/generate_bridge.sh
   ```
4. Compile Rust shared libraries for Android ABIs:
   ```bash
   ./scripts/build_rust_android.sh
   ```
5. Run checks and build debug APK:
   ```bash
   flutter pub get
   flutter analyze --fatal-infos
   flutter test
   cargo test --manifest-path rust/Cargo.toml
   flutter build apk --debug
   ```

## Android signing

See [docs/ANDROID_SIGNING.md](docs/ANDROID_SIGNING.md) for local release signing, debug signing, and GitHub Actions secret setup. Never commit keystores or signing credentials.
