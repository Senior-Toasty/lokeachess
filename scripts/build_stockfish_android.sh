#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SF_SRC_DIR="$ROOT_DIR/third_party/stockfish/src"
JNI_LIBS_DIR="$ROOT_DIR/core/stockfish/src/main/jniLibs"

if [[ ! -f "$SF_SRC_DIR/Makefile" ]]; then
  echo "Error: Stockfish source Makefile not found at $SF_SRC_DIR/Makefile" >&2
  exit 1
fi

if ! command -v make >/dev/null 2>&1; then
  echo "Error: 'make' is required to build Stockfish." >&2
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

case "$(uname -s)" in
  Linux*)  HOST_TAG="linux-x86_64" ;;
  Darwin*) HOST_TAG="darwin-x86_64" ;;
  *)
    echo "Error: Unsupported host OS '$(uname -s)' for Android NDK toolchain." >&2
    exit 1
    ;;
esac

NDK_BIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG/bin"
if [[ ! -d "$NDK_BIN" && -d "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/darwin-arm64/bin" ]]; then
  NDK_BIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/darwin-arm64/bin"
fi

if [[ ! -d "$NDK_BIN" ]]; then
  echo "Error: NDK LLVM toolchain directory not found under $ANDROID_NDK_HOME/toolchains/llvm/prebuilt" >&2
  exit 1
fi

JOBS="${JOBS:-$(nproc 2>/dev/null || sysctl -n hw.ncpu 2>/dev/null || echo 4)}"
echo "Using ANDROID_NDK_HOME=$ANDROID_NDK_HOME (jobs=$JOBS)"

# 1. Fetch & SHA-256 verify official Stockfish default NNUE networks into src/
make -C "$SF_SRC_DIR" net

mkdir -p "$JNI_LIBS_DIR"
rm -f "$JNI_LIBS_DIR"/*/libstockfish.so

build_abi() {
  local abi="$1"
  local sf_arch="$2"
  local compiler="$3"
  local compiler_path="$NDK_BIN/$compiler"
  local strip_bin="$NDK_BIN/llvm-strip"
  local out_dir="$JNI_LIBS_DIR/$abi"
  local out_bin="$out_dir/libstockfish.so"

  if [[ ! -x "$compiler_path" ]]; then
    echo "Error: Expected NDK C++ compiler at $compiler_path" >&2
    exit 1
  fi

  echo "=== Building Stockfish ($abi | ARCH=$sf_arch) ==="
  make -C "$SF_SRC_DIR" objclean
  PATH="$NDK_BIN:$PATH" make -C "$SF_SRC_DIR" -j"$JOBS" \
    build \
    ARCH="$sf_arch" \
    COMP=ndk \
    COMPCXX="$compiler_path" \
    AR="$NDK_BIN/llvm-ar" \
    STRIP="$strip_bin"

  if [[ ! -f "$SF_SRC_DIR/stockfish" ]]; then
    echo "Error: Stockfish binary missing after build for $abi" >&2
    exit 1
  fi

  "$strip_bin" "$SF_SRC_DIR/stockfish"
  mkdir -p "$out_dir"
  cp "$SF_SRC_DIR/stockfish" "$out_bin"
  chmod 0755 "$out_bin"

  # Verify ELF magic header
  local magic
  magic="$(od -An -tx1 -N4 "$out_bin" | tr -d ' \n')"
  if [[ "$magic" != "7f454c46" ]]; then
    echo "Error: $out_bin is not a valid ELF binary (magic=$magic)" >&2
    exit 1
  fi

  echo "Packaged $out_bin ($(wc -c < "$out_bin") bytes)"
}

build_abi "arm64-v8a" "armv8" "aarch64-linux-android24-clang++"
build_abi "armeabi-v7a" "armv7" "armv7a-linux-androideabi24-clang++"
build_abi "x86_64" "x86-64" "x86_64-linux-android24-clang++"

make -C "$SF_SRC_DIR" objclean
echo "Stockfish Android native build complete for arm64-v8a, armeabi-v7a, and x86_64."
