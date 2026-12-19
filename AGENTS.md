# Agent notes

Auto Eye (`com.senkrov.autoeye`) is a rear-camera vehicle HUD for a Samsung Galaxy S26 Ultra. `minSdk` 34, `targetSdk` 36, `arm64-v8a` only, 16 KB ELF page alignment. The default branch is `master`.

On a desktop checkout, `../insight-ref` is read-only. Do not modify it, and do not make the app build or CI depend on that checkout. It does not exist on the phone or in CI.

## Public repo hygiene

Never commit or publish:

- `keystore/`, `*.jks`, `*.keystore`
- `local.properties`
- `dist/`, `*.apk`, `*.aab`
- `logs/`, `*.log`
- `.env`, `.env.*`, `*.env`
- API keys, service-account JSON, and other credentials

Detector weights (`app/src/main/assets/*.tflite`) stay gitignored. CI assembles without them.

## Phone-first workflow (Omalauncher + GitHub Actions)

On the S26 Ultra inside Omalauncher (Arch Linux ARM proot), keep edits, fast unit checks that can run there, commits, and pushes local. Do not run a full Android SDK, AGP 9, or JDK 21 build inside proot unless the user explicitly asks.

GitHub Actions on `master` owns `assembleDebug`, `lintDebug`, the 16 KB (`0x4000`) ELF alignment check, and the downloadable `AutoEye-debug` APK artifact. Debug APKs are signed with the `AUTO_EYE_DEBUG_KEYSTORE_BASE64` secret so a later install updates the app already on the phone. The keystore stays out of git. The first install after that secret was introduced still replaces the older build, which was signed with a one-off runner key.

`yolo11n.tflite` is published by the Publish YOLO11n workflow to the `yolo11n` release. The app downloads it and checks the SHA-256 in `YoloWeights`. Do not commit the file.

`../insight-ref` does not exist on the phone or in CI. Never run `git push --force`. Every commit includes a `Model: <exact model name>` trailer.

## Verification

On a machine with the Android SDK, run these gates in order and wait for each one to finish. On the phone, leave the full gates to CI (see above).

```sh
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
```

When a debug APK exists, also run:

```sh
python3 scripts/check_elf_alignment.py app/build/outputs/apk/debug/AutoEye-debug.apk
```

## Commits

Do not commit or push unless the user asks. Do not force-push.

Every commit message needs a brief summary of what changed, then a trailer that names the exact model or agent that made the change:

```
Model: Grok 4.7
```

Use the real name (`Model: Gemini Helium`, and so on).
