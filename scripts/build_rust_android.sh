#!/usr/bin/env bash
set -euo pipefail

PROFILE="${1:-debug}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUST_DIR="$ROOT_DIR/rust"
JNI_OUT="$ROOT_DIR/android/app/src/main/jniLibs"

if ! command -v cargo-ndk >/dev/null 2>&1; then
  echo "Error: cargo-ndk is not installed. Install with: cargo install cargo-ndk"
  exit 1
fi

if [[ -z "${ANDROID_NDK_HOME:-}" && -z "${NDK_HOME:-}" ]]; then
  echo "Error: ANDROID_NDK_HOME (or NDK_HOME) must be set to the Android NDK directory."
  exit 1
fi

mkdir -p "$JNI_OUT"

CARGO_FLAGS=()
if [[ "$PROFILE" == "release" ]]; then
  CARGO_FLAGS+=(--release)
elif [[ "$PROFILE" != "debug" ]]; then
  echo "Usage: $0 [debug|release]"
  exit 1
fi

cd "$RUST_DIR"
cargo ndk \
  -t arm64-v8a \
  -t armeabi-v7a \
  -t x86_64 \
  -o "$JNI_OUT" \
  build "${CARGO_FLAGS[@]}"

echo "Built Android Rust JNI libraries ($PROFILE) into $JNI_OUT"
