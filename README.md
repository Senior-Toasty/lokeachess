# Lokeachess

Start with `HANDOFF.md`, `PROGRESS.md`, and `rulestofollow.md`.

## Tech Stack
- **UI & Android**: Kotlin, Jetpack Compose, Material 3, Navigation Compose
- **Build System**: Gradle Kotlin DSL + Version Catalog (`gradle/libs.versions.toml`)
- **Core Compute**: Rust (`rust/lokeachess_core`) via UniFFI (`0.28.3`) and JNA
- **Engine (Phase 3)**: Native C++ Stockfish (not yet integrated)

## Module Structure
- `:app` — Application entry point, `MainActivity`, `AppContainer`, Navigation host, and Phase 1 runtime check screen
- `:core:designsystem` — Material 3 theme and typography foundation
- `:core:navigation` — Type-safe `@Serializable` destination contracts
- `:core:rust` — UniFFI Kotlin gateway (`ChessCoreGateway`), domain models, error mapping, and generated bindings

## Quick Setup (Phase 1)
See `docs/NATIVE_BUILD.md` for full toolchain and release signing details.

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk
cargo test --manifest-path rust/Cargo.toml
./scripts/build_rust_android.sh
gradle testDebugUnitTest lintDebug assembleDebug
```
