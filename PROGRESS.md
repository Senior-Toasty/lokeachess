# PROGRESS

## Phase 0: Setup
- [x] Private repo created
- [x] Palettes, puzzle and opening databases added
- [x] Agent documents added
- [ ] Stitch designs added

## Phase 1: Foundation
- [ ] Kotlin (Jetpack Compose) project and Rust bridge (UniFFI)
- [ ] Debug and release CI, as in rulestofollow.md
- [ ] Release keystore stored in GitHub secrets

## Phase 2: Play
- [ ] Board and over-the-board play
- [ ] Themes
- [ ] Chess clock

## Phase 3: Engine
- [ ] Stockfish opponent
- [ ] Game analysis

## Phase 4: Training
- [ ] Puzzles
- [ ] Opening explorer
- [ ] Variants

## Log
- 2026-12-13: A trial starter app was built, then removed at the owner's request. It remains in git history only; do not restore it.
- 2026-12-13 (Gem): Authored Phase 1 foundation structure (Flutter app shell & core infrastructure, Rust crate with `flutter_rust_bridge` config, Android Gradle & separate debug/release signing setup, automated tests, docs, and `.github/workflows/android-debug.yml` + `android-release.yml`). Verification (bridge codegen, compilation, tests, APK builds, CI runs, and PR creation) could not be executed in the AI Studio container due to missing Flutter/Rust/Android SDK toolchains and `.git`/GitHub access; items remain unchecked until verified.
- 2026-12-13 (Gem — CI Repair): Could not retrieve private `Senior-Toasty/lokeachess` GitHub Actions run logs (HTTP 404 without auth; no `.git`/`gh` in container). Audited all workflow, Gradle, Rust, and Dart files and fixed static defects that would fail CI (`bootstrap.dart` unused import + `prefer_const_declarations`, test `require_trailing_commas`, `rust/src/lib.rs` generated module warning suppression, `setup-gradle@v4` + `gradlew` bootstrap in both workflows, `cargo-binstall` for `flutter_rust_bridge_codegen@2.9.0`, and `ANDROID_NDK_HOME` check in `build_rust_android.sh`). Live `flutter`/`cargo` execution and CI re-run remain blocked until pushed/run on GitHub Actions or with local SDKs.
- 2026-12-13 (Gem — Bridge Output Path Fix): Fixed `scripts/generate_bridge.sh` to run `mkdir -p "$ROOT_DIR/lib/src/rust"` before `flutter_rust_bridge_codegen generate` (preventing `Fail to canonicalize path=".../lib/src/rust": No such file or directory (os error 2)` on fresh CI checkouts) and updated `docs/RUST_BRIDGE.md`. Codegen execution remains unverified in this container because `flutter_rust_bridge_codegen` and Rust/Flutter are not installed here.
- 2026-12-13 (Gem — Flutter 3.50 Analyzer Fixes): Confirmed bridge codegen and Rust Android compilation succeeded on GitHub Actions (`flutter 3.50.3`). Fixed all 5 `flutter analyze --fatal-infos` issues: added `material_ui: ^1.13.0` (`lib/app/lokeachess_app.dart` -> `package:material_ui/material_ui.dart`), switched `lib/app/bootstrap.dart` to `package:flutter/widgets.dart`, removed redundant `dart:ui` import in `lib/core/assets/palette_catalog_loader.dart`, and imported `package:flutter/foundation.dart` in `test/app/lokeachess_app_test.dart` and `test/core/database_manager_test.dart`. Pending CI re-run.
- 2026-12-13: Stack changed to Kotlin + Rust at the owner's request. Flutter foundation removed from main (saved on backup/flutter-foundation).
- 2026-12-13 (Gem — Kotlin + Rust Phase 1 Foundation): Authored modular native Android Gradle Kotlin DSL project (`:app`, `:core:designsystem`, `:core:navigation`, `:core:rust`), Jetpack Compose + Material 3 + Navigation Compose foundation, Rust workspace (`rust/lokeachess_core` + workspace-pinned `rust/uniffi-bindgen` 0.28.3), `scripts/build_rust_android.sh`, unit tests (Rust + Kotlin), `docs/NATIVE_BUILD.md`, and separate `.github/workflows/android-debug.yml` and `.github/workflows/android-release.yml` workflows. Kept Phase 1 checkboxes unchecked because this AI Studio container lacks Rust/Cargo, Android NDK, and `.git`/GitHub auth (private repo `Senior-Toasty/lokeachess` returns HTTP 404 without auth), so `cargo test`, UniFFI codegen, `gradle testDebugUnitTest`/`lintDebug`/`assembleDebug`, release signing, branch commit, and PR creation await execution on `feature/phase-1-foundation` via GitHub Actions. Audit correction: `assets/data/puzzles.db` exists in the GitHub repository's `assets/data/` (per owner confirmation) and was only omitted from the AI Studio container's import snapshot; do not recreate or replace it (`palettes.json` 340 palettes and `chess_openings.db` 3,690 openings were also verified in the snapshot).
- 2026-12-13 (OpenHands — CI repair): Repaired both Android workflows and verified the build locally. Changes: `android-actions/setup-android@v4` with only `platform-tools`, `cargo-ndk` 4.1.2 installed with `cargo install --locked`, `uniffi-bindgen`/`cargo-ndk` run from the Rust workspace root, `cargo-ndk --platform 24`, Android-aware UniFFI bindings (`android = true`) plus `androidx.annotation`, committed `rust/Cargo.lock`, and release keystore validation/truncation checks. Local evidence: `cargo test` passed; Rust Android `.so` files built for arm64-v8a/armeabi-v7a/x86_64; UniFFI Kotlin bindings generated; `testDebugUnitTest`, `lintDebug`, `assembleDebug` (27.2 MB APK), `testReleaseUnitTest`, `lintRelease`, and `assembleRelease` all passed; the release APK was signed with a temporary local test keystore and verified by `apksigner` with APK Signature Scheme v2. CI evidence: Android Debug CI passed on `a769e47` (run 49127308712). Android Release CI reaches keystore validation but fails because `ANDROID_KEYSTORE_BASE64` decodes to a truncated PKCS12 file: 4455 bytes decoded, DER header declares 4464 bytes (9 bytes missing). The complete base64 output of the release keystore must be re-uploaded to that secret. Closed PR #2 and deleted `fix/phase-1-ci-cargo-ndk`; other branches left untouched.
- 2026-12-13 (OpenHands — Release CI verification): Latest `main` (`7d928e0`) added `core/rust/src/uniffiMain/.../UniFFiChessCoreGateway.kt` but left the original copy in `core/rust/src/main/.../UniFFiChessCoreGateway.kt`, causing Kotlin redeclaration errors in both Debug and Release compilation. Removed the `src/main` copy in `e47afa3`; Android Debug CI passed on that commit (run 49129985354). Local verification with `LOKEACHESS_REQUIRE_RUST=true`: `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `testReleaseUnitTest`, `lintRelease`, and `assembleRelease` all passed; the release APK was signed with a temporary test keystore and `apksigner verify` reported APK Signature Scheme v2 valid. Android Release CI (run 49129993065) still fails at “Materialize and validate release keystore”: `ANDROID_KEYSTORE_BASE64` decodes to 4,455 bytes while the PKCS12 DER header declares 4,464 bytes, so 9 bytes are missing. The secret must be replaced with the complete base64 output of the production keystore (`base64 -w0 <keystore>`); no workflow or signing check has been weakened.
