# PocketMedic

Private health answers, offline. Point the camera at a wound or symptom, type a question, or ask out
loud. MedGemma 2 E4B runs on the phone with LiteRT-LM, so photos and questions never leave it.

There are two native apps with the same screens and behaviour:

| | iOS | Android |
|---|---|---|
| Folder | `iOS/` | `Android/` |
| UI | SwiftUI | Jetpack Compose |
| Model runtime | LiteRT-LM Swift package 0.20.x | `litertlm-android` 0.20.x |
| ID | `com.roopesh.pocketmedic` | `com.roopesh.pocketmedic` |
| Minimum OS | iOS 18 | Android 12 (API 31) |
| Build check | `.github/workflows/build.yml` | `.github/workflows/android.yml` |

Both download the same model file (`medgemma-2-e4b-it.litertlm`, about 4.7 GB) on first launch.

## Branches and versions

- `v1.0` is the working branch for the 1.0 release. Open pull requests against it.
- `main` holds the latest released code. When 1.0 ships, `v1.0` is merged into `main`, tagged
  `v1.0.0`, and work on the next version starts on a new `v2.0` branch cut from `main`.

## iOS

### Build
1. `brew install xcodegen` (once), then `cd iOS && xcodegen` to create `iOS/PocketMedic.xcodeproj`.
2. Open it in Xcode. Under Signing & Capabilities pick your Team, and change the
   bundle ID if Xcode asks (it must be unique).
3. Plug in the iPhone, choose it as the run destination, and press Run.

### Get the model onto the phone without the in-app download
1. Accept the terms at https://huggingface.co/litert-community/medgemma-2-e4b-it-litert-lm
2. On the Mac: `pip install -U huggingface_hub && hf auth login` (paste your token there, not in chat),
   then `hf download litert-community/medgemma-2-e4b-it-litert-lm medgemma-2-e4b-it.litertlm --local-dir ~/Models`
3. Finder > your iPhone > Files > PocketMedic: drag `medgemma-2-e4b-it.litertlm` in.
4. In the app tap "Check again", then "Load MedGemma 2".

## Android

### Build
1. Install Android Studio (it brings the Android SDK and JDK).
2. File > Open, and pick the `Android/` folder. Let Gradle sync.
3. Turn on USB debugging on the phone, plug it in, choose it and press Run.

From a terminal: `cd Android && ./gradlew assembleDebug`, then
`adb install app/build/outputs/apk/debug/app-debug.apk`.

Every push that touches `Android/` also builds a debug APK on GitHub. Download it from the
"Android build check" run under Actions > Artifacts and install it with `adb install`.

### Get the model onto the phone without the in-app download
Download the file as in the iOS steps, then either:
- `adb push medgemma-2-e4b-it.litertlm /sdcard/Android/data/com.roopesh.pocketmedic/files/`
  and reopen the app, or
- copy it anywhere on the phone and use "Already have the file? Pick it from Files" in the app.

### Phones
The model needs about 4–5 GB of RAM while it runs, so use a phone with 12 GB or more
(for example Pixel 9 Pro, Galaxy S24/S25 Ultra). It may load on 8 GB phones but can be closed by Android.

## What to record on the diagnostics screen
Load time, peak memory, free memory, time to first words, tokens/s, and whether the system closes
the app. Try GPU on/off and context 2,048 / 4,096 / 8,192. On iOS it is the gauge icon on the home
screen; on Android the speedometer icon.
