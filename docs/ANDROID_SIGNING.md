# Android signing

Lokeachess uses separate signing paths for debug and release builds.

## Debug builds

Debug builds use Android Gradle's automatically generated debug keystore. No manual keystore or GitHub secret is needed.

Build locally with:

```bash
flutter build apk --debug
```

The debug application ID has the `.debug` suffix and is separate from the production application.

## Local release signing

1. Keep the release keystore outside the repository, in a secure backup location.
2. Copy the template:

   ```bash
   cp android/key.properties.example android/key.properties
   ```

3. Edit `android/key.properties` and set:
   - `storeFile`: absolute path to your private `.jks` file.
   - `storePassword`: keystore password.
   - `keyAlias`: release key alias.
   - `keyPassword`: key password.

4. Build:

   ```bash
   flutter build apk --release
   ```

The Gradle configuration reads these values from `android/key.properties`. It also supports the local environment variables `LOKEACHESS_KEYSTORE_PATH`, `LOKEACHESS_KEYSTORE_PASSWORD`, `LOKEACHESS_KEY_ALIAS`, and `LOKEACHESS_KEY_PASSWORD`.

Never commit `android/key.properties`, a keystore, passwords, or Base64 keystore data. The repository `.gitignore` already excludes these files.

## GitHub Actions release signing

The release workflow `.github/workflows/android-release.yml` expects these repository Actions secrets:

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | One-line Base64 encoding of the release JKS file |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Exact release alias |
| `ANDROID_KEY_PASSWORD` | Private-key password |

Add them under **Repository → Settings → Secrets and variables → Actions → New repository secret**.

Generate the Base64 value locally without printing it into chat or committing it:

```bash
base64 -w 0 /absolute/path/to/lokeachess-release.jks
```

Paste that output directly into the GitHub secret value field. Do not put it in a tracked file, terminal transcript, issue, pull request, or workflow log.

The release workflow decodes the keystore into the runner's temporary directory, signs the APK, verifies the signature, and removes the temporary keystore. Debug CI does not require release credentials.

## Key safety and continuity

A release keystore is the app's long-term signing identity. Keep at least one encrypted offline backup and store its passwords separately. Losing the key can prevent updates to an app distributed under that signing identity.

If a keystore or its Base64 contents are exposed, treat that key as compromised. Create a replacement before publishing. Do not reuse the exposed key for a production release.
