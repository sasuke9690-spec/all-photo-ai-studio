# ALL PHOTO AI STUDIO 3.0.0

Android project, package `pl.allphotoaistudio`, Polish UI, minSdk 26, Java 17, Android SDK 35.

## Included implementation

- Offline bitmap editor: brightness, contrast, saturation, monochrome/sepia/negative filters, rotate, flip, crop, text overlay, undo/redo, export and share.
- On-device MediaPipe multiclass selfie segmentation: person/background, clothing, hair and skin masks; transparent PNG extraction and solid-colour background replacement. Model is downloaded once, SHA-256 checked, then reused offline.
- Generative image edit screen using a user-configured HTTPS image-edit API compatible with the documented OpenAI Images Edits request shape. API key is encrypted with Android Keystore. Availability and charges depend on the selected provider.
- Local chat model support, remote OpenAI-compatible chat endpoints, model library/import and ONNX/LiteRT inspection/runtime adapters.
- GIF and MP4 photo/video sequence tools, basic OpenGL ES scene viewer, backups and maintenance tools.

## Important scope limits

This release is not a universal offline generative editor. The bundled MediaPipe model segments existing pixels; it does not invent replacement clothes, reshape bodies, synthesize new backgrounds or perform diffusion inpainting. Generative edits require a compatible external HTTPS provider and the user's own API key. Provider limits, safety rules and fees are outside this app's control. GGUF files are not executable without a llama.cpp runtime; importing a model does not make it runnable. The 3D view is a basic scene viewer, not a full 3D modelling suite.

No application can promise that every arbitrary image/model format or every requested transformation will work on every phone. The app must preserve safeguards against non-consensual intimate imagery and sexual content involving minors.

## Build

- Android Gradle Plugin 8.7.3
- Gradle 8.9
- Java 17
- compileSdk 35

Run:
```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```

GitHub Actions workflow `.github/workflows/android-3.0.0.yml` builds the debug test APK and runs unit tests. To produce the installable production Release APK signed with the project's persistent key, configure repository secret `ANDROID_SIGNING_BUNDLE_BASE64`. It must be a Base64-encoded ZIP containing `all-photo-release.jks`, `store-password.txt`, `key-password.txt`, and `key-alias.txt`. Never commit the keystore or passwords. The Release workflow verifies the APK with apksigner and uploads its SHA-256 checksum.

The debug APK is a separate package (`pl.allphotoaistudio.debug`) and is intended for testing. A release signed with a different certificate cannot update an already installed copy; Android will require uninstalling the old app first. Do not uninstall the existing app until you have a backup.

A successful CI build proves compilation and unit tests only. It does not replace installation and functional testing on a physical Android device.
