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
3. **Android ABI cross-compilation**: `cargo ndk` compiles `arm64-v8a`, `armeabi-v7a`, and `x86_64` shared libraries (targeting API 24) into `core/rust/src/main/jniLibs/`.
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

## Release Signing Configuration

Debug builds use automatic Android debug signing. Release builds (`app/build.gradle.kts`) remain unsigned unless all four environment variables are supplied (used exclusively in `.github/workflows/android-release.yml` via GitHub Secrets):

- `ANDROID_KEYSTORE_BASE64` -> decoded temporarily to `LOKEACHESS_RELEASE_STORE_FILE`
- `ANDROID_KEYSTORE_PASSWORD` -> `LOKEACHESS_RELEASE_STORE_PASSWORD`
- `ANDROID_KEY_ALIAS` -> `LOKEACHESS_RELEASE_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD` -> `LOKEACHESS_RELEASE_KEY_PASSWORD`

The release workflow verifies the output APK with `apksigner verify --verbose --print-certs` and fails if the debug certificate is detected.
