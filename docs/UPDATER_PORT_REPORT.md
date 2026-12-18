# Updater port report

The uploaded archive `lokeachess-android-updater.zip` contains a standalone Android app
(`com.lokeachess.updater` plus a `com.lokeachess.updaterdemo` host) that implements an
in-app updater for this repository. This report records what was inspected, what the
standalone app gets wrong, what was ported into Lokeachess, and what was deliberately left
out.

## What was inspected

* Every Kotlin file in the archive: `AppUpdater`, `UpdaterStateMachine`, `UpdateStore`,
  `PackageInstallerManager`, `InstallResultReceiver`, `ApkVerifier`, `Sha256Verifier`,
  `VersionParser`, `GitHubReleaseClient`, `UpdateDownloadService`, `UpdateCheckWorker`,
  `DiagnosticsLog`, `ForegroundTracker`, `UpdaterConfig`, `UpdaterModels`,
  `UpdaterNotifications`, `ReleaseNotesFormatter`, the Compose card
  (`ui/AppUpdateCard.kt`), `ui/MarkdownReleaseNotes.kt`, the demo host, and the four unit
  tests (`VersionParserTest`, `VersionComparisonTest`, `UpdaterStateMachineTest`,
  `Sha256VerifierTest`).
* The whole Lokeachess app: `:app` (screens, navigation, container), `:core:designsystem`,
  `:core:chess`, `:core:rust`, `:core:database`, `:core:stockfish`, `:core:navigation`,
  the manifest, the Gradle files and the CI workflows.
* The existing updater in `:app`, which predates the archive and already covered most of
  it. See "What the app already had" below.

## Audit of the standalone updater

The archive is a complete feature, but it is written as a demo app around a singleton, and
that choice breaks exactly the paths a self-update needs most: surviving process death.

1. **Install results are dropped in a fresh process.**
   `InstallResultReceiver.onReceive` starts with `val controller = AppUpdater.controllerOrNull()`
   and then `if (controller == null) return` (lines 24 and 32). The install status broadcast
   arrives in whatever process Android starts; if that is not the process that created the
   controller, the result — including `STATUS_PENDING_USER_ACTION` — is silently discarded.
   The receiver's own doc comment says to never abandon a session, but doing nothing has the
   same effect on the user: the card keeps saying "Installing" forever.

2. **Downloads and background checks are dropped the same way.**
   `UpdateDownloadService.onStartCommand` returns `START_NOT_STICKY` and calls `stopSelf()`
   when `controllerOrNull()` is null (lines 62-66), even though it returns
   `START_REDELIVER_INTENT` on the happy path (line 98). `UpdateCheckWorker.doWork` returns
   `Result.success()` without checking anything when the controller is null (lines 19-21), so
   a periodic check can "succeed" without ever contacting GitHub.

3. **The confirmation intent is memory only.**
   `PackageInstallerManager` keeps `pendingConfirmIntents` in a map (lines 69-74) and
   `hasValidPendingSession` requires `pendingConfirmIntents.containsKey(sessionId)` (lines
   89-92). After process death the session still exists in `PackageInstaller`, but the app
   can no longer open its confirmation, and the user has no way to resume it.

4. **It abandons a session when `commit` throws.**
   `PackageInstallerManager.startSessionInstall` calls
   `runCatching { packageInstaller.abandonSession(sessionId) }` on a commit failure (line
   209). If Android is already validating that session, abandoning it produces
   `INSTALL_FAILED_ABORTED: Session was abandoned` — the exact failure this repository
   already fixed on its own install path.

5. **It holds Activity references.**
   `ForegroundTracker.currentResumedActivity()` returns a strong `Activity?` that
   `AppUpdater` and `PackageInstallerManager` use to call `startActivity`. That leaks the
   Activity and relies on background activity starts that current Android versions refuse.

6. **The tag does not have to match the APK.**
   `VersionParser` accepts 2-4 numeric components and the update decision compares the tag's
   version with the installed version name. Nothing requires the downloaded APK's
   `versionCode` to equal the version the tag promises; only "newer than installed" is
   checked. Lokeachess derives the expected `versionCode` from the tag
   (`VersionCodes`) and rejects an APK that does not carry it.

7. **Verification deletes the file on every failure, including "not newer".**
   `ApkVerifier.verifyDownloadedApk` calls `deleteQuietly(apkFile)` on all seven failure
   paths. Deleting an unverified or wrongly signed file is right; deleting a file because a
   release was republished with the same `versionCode` throws away bytes the user may want
   to install by hand. Lokeachess deletes only on integrity and identity failures and keeps
   the file when an install fails, so "Install manually" and Retry always have something to
   work with.

8. **The state machine cannot be restored.**
   `UpdaterStateMachine` is memory only; `UpdateStore` persists records but not the phase, so
   after a restart the card is rebuilt from scratch. Combined with (1) that means a dropped
   install result is indistinguishable from a slow install.

What the archive does well, and what was kept: the single `UpdaterConfig`, the typed
handling of GitHub responses, the "cancel is not an error" rule, and the explicit
`getMySessions()`-only cleanup.

## What the app already had

The Lokeachess updater already implemented, before this port: typed phases and a
`UpdateRepository` state machine, persisted ready/pending/skipped/history/What's-new state,
foreground `dataSync` downloads with range resume, SHA-256 + package + version + signer
verification, `PackageInstaller` sessions with a persisted awaiting-confirmation set,
`getMySessions()`-only stale-session cleanup, install status mapping with a calm cancel
path, a plain-text release-notes renderer, an in-app diagnostics export, skip/unskip,
interval and Wi-Fi/battery settings, and notification permission handling. The port
therefore adds structure and fixes, not a second implementation.

## What was ported

1. **Package layout** (`fbc01e6`). `com.lokeachess.app.update` became
   `com.lokeachess.updater`, and the Compose card plus the release-notes renderer moved to
   `com.lokeachess.updater.ui`, which is the layout the archive uses. Behaviour unchanged:
   the same 106 updater tests passed afterwards.

2. **One configuration, typed GitHub outcomes** (`daca4ad`). `UpdaterConfig` now owns the
   repository owner, repository name, APK asset name, checksum asset name, FileProvider
   authority and timeouts. `GitHubReleaseClient` returns `ReleaseLookup.Found`,
   `NoRelease` or `Failed` instead of throwing, so a repository with no release reads as
   "no release yet" rather than a failed check, and a rate limit reports when checks may
   resume. Checksum files that list several files are read by preferring the line that
   names the APK being verified.

3. **Partial downloads carry their provenance** (`467b95d`). A `.part` file is resumed only
   when its sidecar matches the asset URL and size; anything else is discarded first, so a
   partial download of another build can never be stitched onto this one.

## What was not ported, and why

* The singleton controller (`AppUpdater`) and its `controllerOrNull()` callers. Lokeachess
  keeps the repository in `AppContainer`, and every process-facing entry point (receiver,
  service, worker) reads and writes persisted state instead of a live object.
* In-memory confirmation intents. The awaiting-confirmation session ids are persisted, and
  the prompt is re-created from `PackageInstaller` when the app returns.
* `abandonSession` after a failed `commit`.
* Activity references for foreground detection. `AppVisibility` counts started activities.
* 2-4 component version tags. `VersionCodes` maps a tag to the `versionCode` Android will
  install, and the APK must match it.

## Security posture

An APK is only offered to the installer when all of these hold: the asset is the configured
`lokeachess-release.apk` from the configured repository, the release is published (not draft
or prerelease), the file's SHA-256 equals the digest in the release's `.sha256` asset, the
APK's package name is this application, its `versionCode` equals the one derived from the
release tag and is higher than the installed one, and its signing certificate set equals the
installed one. No token, account or private endpoint is involved; nothing about the user
leaves the device except the release request itself.

## Verification

Local, in this container (JDK 17, Android SDK 35, Gradle wrapper):

* `:app:testDebugUnitTest` — 226 tests, 0 failures (updater package: 125).
* `:app:assembleDebug` — BUILD SUCCESSFUL, native libraries for arm64-v8a, armeabi-v7a and x86_64 inside the APK.
* `:app:lintDebug` — 0 errors, 52 warnings.
* Android Debug CI run `50316525499` on `fffe65e` — success, all steps green.

Not done: no Android device or emulator is attached to this container, so an update from one
published release to the next was **not** installed on hardware. The device steps to run are
listed in `PROGRESS.md`; until they pass on a phone, the install path is verified by unit
tests and by the code paths they cover, not by a completed update.
