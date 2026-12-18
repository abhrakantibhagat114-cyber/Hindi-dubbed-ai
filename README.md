# HindiDub AI (Android)

Native Kotlin & Jetpack Compose Android application (`minSdk 24` / Android 7.0+ including Android 8.0+, `targetSdk 37`) for AI Hindi video translation, editable SRT subtitles, expressive Hindi voice dubbing, direct MP4 export to `Downloads/HindiDubAI`, and optional self-hosted LatentSync GPU lip-sync.

## Features
- **Video Picker & Preview**: Supports MP4, MOV, MKV, and WEBM up to 2 hours using Android Photo Picker & SAF (Play Policy compliant, no broad storage permissions).
- **Automatic Language Detection & Hindi Translation**: On-device `MediaExtractor` / `MediaCodec` audio chunking paired with Firebase AI Logic (`gemini-4-hydrogen` with `gemini-3.5-flash-lite` failover) for chronological transcription and natural Hindi translation.
- **Multi-Speaker Hindi Voice Dubbing & MP4 Rendering**: Android `TextToSpeech` (`hi-IN`) voice synthesis with gender/emotion pacing, optional ducked background audio, and `MediaMuxer` H.264/AAC MP4 rendering.
- **Optional Self-Hosted GPU Lip-Sync**: Connect your own FastAPI backend (`faster-whisper` + `IndicTrans2` + `LatentSync` + `FFmpeg`) via the **GPU Server** tab for neural lip-sync.

---

## Local Build & APK Generation

### Prerequisites
- JDK 17
- Android SDK (API 37)

### Build Debug APK
```bash
./gradlew :app:assembleDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk`

### Build Signed Release APK
1. Generate an upload keystore (keep it private, never commit it):
   ```bash
   keytool -genkeypair -v -keystore my-upload-key.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
   ```
2. Export environment variables and run Gradle:
   ```bash
   export KEYSTORE_PATH="$(pwd)/my-upload-key.jks"
   export STORE_PASSWORD="your_store_password"
   export KEY_PASSWORD="your_key_password"
   ./gradlew :app:assembleRelease
   ```
Output: `app/build/outputs/apk/release/app-release.apk`

---

## Automated GitHub Actions APK Builds & Releases

Every push to `main` runs `.github/workflows/android-apk.yml`:
1. Runs unit tests (`./gradlew :app:testDebugUnitTest`).
2. Builds `app-debug.apk` and uploads it as the **`hindidub-ai-debug-apk`** workflow artifact.
3. If you add the following **Repository Secrets** (`Settings -> Secrets and variables -> Actions`), it also builds a signed **`app-release.apk`**:
   - `RELEASE_KEYSTORE_BASE64`: `base64 -w 0 my-upload-key.jks`
   - `STORE_PASSWORD`: Your keystore password
   - `KEY_PASSWORD`: Your `upload` alias key password
4. Triggering **Run workflow** manually or pushing a version tag (e.g. `git tag v1.0.0 && git push origin v1.0.0`) automatically publishes a **GitHub Release** with the APK files attached.

---

## Installing the APK on Your Android Phone
1. Download `app-debug.apk` (or `app-release.apk`) from **GitHub Actions -> Artifacts** or **GitHub Releases** on your Android phone.
2. Tap the downloaded `.apk` file in your **Files** or **Downloads** app.
3. If prompted, enable **Install unknown apps** for your browser or Files app.
4. Tap **Install** and open **HindiDub AI**.

## Updating the App in the Future
1. Pull the latest changes or edit code in Google AI Studio.
2. Increment `versionCode` and `versionName` in `app/build.gradle.kts` before releasing an update.
3. Push to `main` (or push a new tag `v1.1.0`) — GitHub Actions automatically builds and publishes the updated APK.
