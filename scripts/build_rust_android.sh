#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUST_DIR="$ROOT_DIR/rust"
MANIFEST_PATH="$RUST_DIR/Cargo.toml"
UNIFFI_CONFIG="$RUST_DIR/lokeachess_core/uniffi.toml"
UNIFFI_OUT_DIR="$ROOT_DIR/core/rust/build/generated/uniffi/kotlin"
JNI_LIBS_DIR="$ROOT_DIR/core/rust/src/main/jniLibs"

if ! command -v cargo >/dev/null 2>&1; then
  echo "Error: cargo is not installed or not in PATH." >&2
  exit 1
fi

if ! cargo ndk --version >/dev/null 2>&1; then
  echo "Error: cargo-ndk is required. Install with: cargo install cargo-ndk" >&2
  exit 1
fi

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  if [[ -n "${ANDROID_HOME:-}" && -d "$ANDROID_HOME/ndk" ]]; then
    LATEST_NDK="$(ls -1 "$ANDROID_HOME/ndk" | sort -V | tail -n 1)"
    if [[ -n "$LATEST_NDK" ]]; then
      export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/$LATEST_NDK"
    fi
  fi
fi

if [[ -z "${ANDROID_NDK_HOME:-}" || ! -d "$ANDROID_NDK_HOME" ]]; then
  echo "Error: ANDROID_NDK_HOME is not set and could not be resolved from ANDROID_HOME/ndk." >&2
  exit 1
fi

echo "Using ANDROID_NDK_HOME=$ANDROID_NDK_HOME"

# 1. Build host shared library so uniffi-bindgen can inspect proc-macro metadata.
cargo build \
  --manifest-path "$MANIFEST_PATH" \
  -p lokeachess_core \
  --release

case "$(uname -s)" in
  Linux*)  HOST_LIB="$RUST_DIR/target/release/liblokeachess_core.so" ;;
  Darwin*) HOST_LIB="$RUST_DIR/target/release/liblokeachess_core.dylib" ;;
  MINGW*|MSYS*|CYGWIN*) HOST_LIB="$RUST_DIR/target/release/lokeachess_core.dll" ;;
  *)
    echo "Error: Unsupported host OS '$(uname -s)' for host UniFFI library inspection." >&2
    exit 1
    ;;
esac

if [[ ! -f "$HOST_LIB" ]]; then
  echo "Error: Expected host shared library at $HOST_LIB" >&2
  exit 1
fi

# 2. Generate Kotlin UniFFI bindings into core/rust/build/generated/uniffi/kotlin.
rm -rf "$UNIFFI_OUT_DIR"
mkdir -p "$UNIFFI_OUT_DIR"

# uniffi-bindgen runs `cargo metadata` in its working directory, so run it from
# the Rust workspace root rather than the repository root.
(
  cd "$RUST_DIR"
  cargo run \
    --manifest-path "$MANIFEST_PATH" \
    -p uniffi-bindgen \
    -- generate \
    --library "$HOST_LIB" \
    --language kotlin \
    --config "$UNIFFI_CONFIG" \
    --out-dir "$UNIFFI_OUT_DIR"
)

# 3. Cross-compile Android native shared libraries via cargo-ndk (minSdk 24).
#    The symbol tables are stripped here, and only here: the host library built in step 1 is
#    handed to uniffi-bindgen, which finds the UNIFFI_META_* statics through the symbol table
#    and cannot read a stripped library.
rm -rf "$JNI_LIBS_DIR"
mkdir -p "$JNI_LIBS_DIR"

(
  cd "$RUST_DIR"
  RUSTFLAGS="-C strip=symbols" cargo ndk \
    -t arm64-v8a \
    -t armeabi-v7a \
    -t x86_64 \
    --platform 24 \
    -o "$JNI_LIBS_DIR" \
    build \
    -p lokeachess_core \
    --release
)

for lib in "$JNI_LIBS_DIR"/*/liblokeachess_core.so; do
  echo "  ${lib#"$ROOT_DIR"/}: $(wc -c < "$lib") bytes"
done

echo "Rust Android build and UniFFI Kotlin binding generation complete."
