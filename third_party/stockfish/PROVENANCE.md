# Stockfish Provenance and License

- **Engine**: Stockfish `sf_17.1` (Stockfish 17.1)
- **Upstream Repository**: https://github.com/official-stockfish/Stockfish
- **Release Tag / Commit**: `sf_17.1` (`03e27488f3d21d8ff4dbf3065603afa21dbd0ef3`)
- **Tarball SHA-256**: `0cfd9396438798cc68f5c0d5fa0bb458bb8ffff7de06add841aaeace86bec1f1`
- **License**: GNU General Public License v3.0 (see `Copying.txt` and `AUTHORS`)
- **Default Embedded NNUE Nets (verified by `scripts/net.sh` via SHA-256 prefix)**:
  - `nn-1c0000000000.nnue` (`EvalFileDefaultNameBig`)
  - `nn-37f18f62d772.nnue` (`EvalFileDefaultNameSmall`)
- **Modifications**: None to engine chess search or evaluation source code. Compiled unaltered via upstream `src/Makefile` (`COMP=ndk`) into PIE executables packaged at `core/stockfish/src/main/jniLibs/<abi>/libstockfish.so` (`arm64-v8a`, `armeabi-v7a`, `x86_64`).
