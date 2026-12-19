# Auto Eye

Real-time vehicle recognition HUD for a phone camera. Package id `com.senkrov.autoeye`. The rear camera previews at 1080p, runs YOLO11n after the app downloads `yolo11n.tflite`, and draws tracking boxes. Make, model, and price are not wired up yet.

Target device: Samsung Galaxy S26 Ultra (`minSdk` 34, `targetSdk` 36, `arm64-v8a` only, 16 KB ELF page alignment for native libraries).

Toolchain pinned in `gradle/libs.versions.toml`: AGP 9.0.1, Kotlin 2.3.20, JDK 21, Compose BOM 2026.06.01, Gradle 9.1.0. Later phases add CameraX 1.6.2, LiteRT 2.3.2, OkHttp 5.3.2, kotlinx.serialization 1.10.0, coroutines 1.10.2, DataStore 1.2.1, and Tink 1.20.0 when those calls exist.

## Phone setup (Omalauncher)

On the S26 Ultra, clone and stay on `master`. Full Gradle, APK, and ELF builds run in GitHub Actions. Download the `AutoEye-debug` artifact from the workflow run (Actions UI, or `gh run download --repo senkrov/auto-eye --name AutoEye-debug` once a run has finished).

```sh
git clone https://github.com/senkrov/auto-eye.git
cd auto-eye
git switch master
```

## Build

JDK 21 and Android SDK 36, on a machine that has them or in GitHub Actions. Point the SDK at the machine with `ANDROID_HOME` or a gitignored `local.properties` (`sdk.dir=...`). Do not commit that file. Do not run this full build inside Omalauncher proot unless you mean to.

```sh
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
python3 scripts/check_elf_alignment.py app/build/outputs/apk/debug/AutoEye-debug.apk
```

The debug APK is `app/build/outputs/apk/debug/AutoEye-debug.apk`. CI signs it with the `AUTO_EYE_DEBUG_KEYSTORE_BASE64` secret. There is no keystore in this repo. Release signing is not configured.

GitHub Actions (`.github/workflows/android-ci.yml`) runs the same three Gradle tasks on pushes to `master` and on `workflow_dispatch`, checks ELF alignment, and uploads the debug APK as the `AutoEye-debug` artifact.

## Detector weights

`app/src/main/assets/*.tflite` stays gitignored. CI still assembles the APK without the file. The Publish YOLO11n workflow converts the pinned checkpoint and uploads `yolo11n.tflite` to the `yolo11n` release. On first launch the app downloads that asset into private storage, checks that it is larger than 1 MB, and checks the SHA-256 pinned in `YoloWeights`. A failed check leaves the preview up and the boxes off.

A published prebuilt `yolo11n.tflite` URL is still TBD. When one exists, `scripts/fetch_yolo11n.py` downloads it only if both `AUTO_EYE_YOLO_URL` and `AUTO_EYE_YOLO_SHA256` are set. The file must be larger than 1 MB, with input `[1, 640, 640, 3]` and output `[1, 84, 8400]`. Shape verification runs when `ai-edge-litert` or `tensorflow` is installed. The SHA-256 check always runs for a URL download.

Rebuild from the pinned Ultralytics checkpoint (no prebuilt URL):

```sh
python3 scripts/fetch_yolo11n.py --checkpoint
python3 scripts/fetch_yolo11n.py --convert
```

Checkpoint: `https://github.com/ultralytics/assets/releases/download/v8.3.0/yolo11n.pt`  
SHA-256: `0ebbc80d4a7680d14987a577cd21342b65ecfd94632bd9a8da63ae6417644ee1`  
Size: 5613764 bytes

`--convert` needs `ultralytics`, `onnx`, `onnx2tf`, and `tensorflow` in the active Python environment. It writes `app/src/main/assets/yolo11n.tflite` and prints the SHA-256 to publish as `AUTO_EYE_YOLO_SHA256`.

## What stays out of git

Keystores, `local.properties`, APKs, logs, `.env*`, API keys, and service-account JSON files. See `.gitignore`.
