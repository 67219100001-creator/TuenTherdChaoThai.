# TuenTherdChaoThai

Android project written in Kotlin.

## Build APK automatically with GitHub Actions
1. Upload/push the contents of this project to the repository's `main` branch.
2. Open the repository's **Actions** tab.
3. Select **Build Android APK** and wait for the workflow to finish.
4. Open the successful run and download the `TuenTherdChaoThai-debug-apk` artifact.
5. Extract the downloaded artifact ZIP to get `app-debug.apk`.

You can also start a build manually from Actions > Build Android APK > Run workflow.

## Important: missing original web interface
The original Kotlin `MainActivity` loads `file:///android_asset/www/index.html`.
The supplied ZIP did not contain that HTML page or its JavaScript/CSS/assets.
A small placeholder page is included so the WebView does not open to a blank screen.
**This is not the original app interface and does not implement the alarm UI.**
Restore the original `index.html` and its related files under `app/src/main/assets/www/`
to recover the intended app experience.

## Project layout
- `app/src/main/java/...`: Kotlin source files
- `app/src/main/assets/www/`: WebView files
- `app/src/main/AndroidManifest.xml`: Android manifest
- `.github/workflows/build-apk.yml`: automatic APK build
