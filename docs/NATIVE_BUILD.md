# Native Rust + UniFFI + Android Build Guide

Lokeachess bridges Kotlin (`:core:rust`) to Rust (`rust/lokeachess_core`) using **UniFFI 0.28.3** and **JNA** (`net.java.dev.jna:jna:5.15.0@aar`).

## Toolchain Prerequisites

- **JDK**: 17 (Temurin)
- **Android SDK**: Platform 35, Build-Tools 35.0.0, NDK `27.2.12479018`
- **Gradle**: 8.11.1 (or generate local wrapper with `gradle wrapper --gradle-version 8.11.1`)
- **Rust**: stable toolchain with Android targets:
  ```bash
  rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
  cargo install cargo-ndk
  ```

## How the Bridge Build Works

1. **Host inspection (`cdylib`)**: `scripts/build_rust_android.sh` compiles `lokeachess_core` for the host OS (`liblokeachess_core.so` / `.dylib`).
2. **UniFFI Kotlin codegen**: The workspace-pinned `uniffi-bindgen` crate (`rust/uniffi-bindgen`) inspects the host library and `rust/lokeachess_core/uniffi.toml` to emit `com/lokeachess/rust/uniffi/lokeachess_core.kt` into `core/rust/build/generated/uniffi/kotlin`.
3. **Android ABI cross-compilation**: `cargo ndk` compiles `arm64-v8a`, `armeabi-v7a`, and `x86_64` shared libraries (targeting API 24) into `core/rust/src/main/jniLibs/`, stripped with `-C strip=symbols`. The strip applies to this step only: the host library from step 1 is read by `uniffi-bindgen`, which locates the `UNIFFI_META_*` statics through the symbol table and cannot read a stripped library.
4. **Kotlin facade**: `core/rust` exposes `ChessCoreGateway` (`UniFFiChessCoreGateway`) and typed `CoreError` models, keeping generated UniFFI types isolated from UI modules.

## Local Build & Verification Commands

```bash
# 1. Run Rust unit tests
cargo test --manifest-path rust/Cargo.toml

# 2. Compile Rust Android libraries and generate UniFFI Kotlin bindings
./scripts/build_rust_android.sh

# 3. Run Android JVM unit tests, Lint, and Debug APK build
gradle testDebugUnitTest lintDebug assembleDebug
```

## Stockfish Integration & Native Compilation

Lokeachess integrates Stockfish 17.1 and Fairy-Stockfish 14 via the UCI protocol (`:core:stockfish`, `ProcessStockfishEngine`, `AndroidStockfishBinaryLocator`).

- **ABIs Supported**: `arm64-v8a`, `armeabi-v7a`, `x86_64` (target API 24).
- **Cross-Compilation Scripts**: `scripts/build_stockfish_android.sh` and `scripts/build_fairy_stockfish_android.sh` use Android NDK r27 `COMP=ndk` with API 24 clang++ compilers and `llvm-strip`. Run the official build first, then the Fairy build.
- **Binary Selection**: `AndroidStockfishBinaryLocator` picks `libfairy_stockfish.so` for negative Skill Levels (levels 1–2) or non-standard variants, and `libstockfish.so` for standard levels 3–12.
- **Packaging Rule**: `app/build.gradle.kts` enforces `packaging { jniLibs { useLegacyPackaging = true } }` so AGP extracts both engine binaries into `applicationInfo.nativeLibraryDir` with execute permissions.
- **Verification**: `UciProtocolCodecTest` and `ProcessStockfishEngineTest` provide deterministic JVM unit tests for UCI codec formatting, difficulty configuration presets, multi-PV analysis, cancellation, and crash recovery.

