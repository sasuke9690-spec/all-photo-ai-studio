# ALL Photo AI Studio

Android photo studio application. Polish interface. Existing modules and data formats are preserved across feature branches.

## Version 1.8.2 — realistic generative photo editing presets

- Generative photo-editing screen includes guided presets for realistic clothing changes, subtle body-shape adjustments, background replacement, combined edits and photo restoration.
- Prompts request identity/face preservation, natural anatomy, fabric detail, lighting and photographic texture. GPT Image-compatible edits request high input fidelity.
- Requires a user-configured compatible HTTPS image-edit API and API key; provider pricing, rate limits and policies still apply. The image is uploaded to that provider.
- This improves the editing workflow but does not make the feature local, free, unlimited or independent of the selected model/provider.

- MediaPipe Image Generator runtime integrated for on-device Stable Diffusion 1.5 text-to-image generation.
- The app includes a verified in-app download of a community-converted SD 1.5 model (about 2.07 GB, SHA-256 checked before extraction) and a model-directory importer with file-count, size and free-space safeguards.
- A compatible, legally obtained Stable Diffusion 1.5 model must be converted to the MediaPipe Image Generator directory format and imported by the user. The APK does not bundle model weights.
- Text-to-image generation is separate from editing an existing photograph. Image-to-image, inpainting, ControlNet conditioning and realistic clothing/body changes are not yet implemented in the local generator UI.
- Existing editor, segmentation, chatbot, media, backup, model library and remote retouch modules are retained.

See [AI model compatibility and setup notes](AI-MODEL-COMPATIBILITY-PL.md).

## Build

GitHub Actions builds a signed Android Release APK and publishes its SHA-256 checksum. A successful CI build verifies compilation, unit tests and APK signing; it does not replace a runtime test on a physical Android device.
