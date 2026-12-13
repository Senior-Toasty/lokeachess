#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if ! command -v flutter_rust_bridge_codegen >/dev/null 2>&1; then
  echo "Error: flutter_rust_bridge_codegen is not installed."
  echo "Install with: cargo install flutter_rust_bridge_codegen --version 2.9.0 --locked"
  exit 1
fi

# flutter_rust_bridge_codegen canonicalizes dart_output before writing files,
# so the directory must exist on fresh checkouts.
mkdir -p "$ROOT_DIR/lib/src/rust"

flutter_rust_bridge_codegen generate
echo "Generated flutter_rust_bridge bindings successfully into lib/src/rust."
