# Rust & `flutter_rust_bridge` Integration Guide

## Crate & Binding Layout
- **Rust crate**: `rust/` (`Cargo.toml`, `src/lib.rs`, `src/api/`)
- **Codegen config**: `flutter_rust_bridge.yaml`
- **Generated Dart output**: `lib/src/rust/`
- **Generated Rust glue**: `rust/src/frb_generated.rs`
- **Android JNI output**: `android/app/src/main/jniLibs/<abi>/liblokeachess_rust.so`

Supported Android ABIs:
- `arm64-v8a` (`aarch64-linux-android`)
- `armeabi-v7a` (`armv7-linux-androideabi`)
- `x86_64` (`x86_64-linux-android`)

## Prerequisites
```bash
cargo install flutter_rust_bridge_codegen --version "^2.9.0"
cargo install cargo-ndk
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
```

Ensure `ANDROID_NDK_HOME` points to the Android NDK (matching `ndkVersion` in `android/app/build.gradle.kts`).

## Regenerating Bridge Bindings
Whenever any public item under `rust/src/api/` changes:

```bash
./scripts/generate_bridge.sh
```

This ensures `lib/src/rust/` exists (required because `flutter_rust_bridge_codegen` canonicalizes `dart_output` before writing) and runs:
```bash
mkdir -p lib/src/rust
flutter_rust_bridge_codegen generate
```

## Compiling Rust for Android
Debug libraries:
```bash
./scripts/build_rust_android.sh debug
```

Release libraries (stripped, optimized):
```bash
./scripts/build_rust_android.sh release
```

## Testing Rust Logic
```bash
cargo test --manifest-path rust/Cargo.toml
cargo clippy --manifest-path rust/Cargo.toml --all-targets -- -D warnings
```
