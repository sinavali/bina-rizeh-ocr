# Bina Rizeh OCR

Offline-first Persian document OCR for Android. Native Kotlin/Jetpack Compose client; models are downloaded once and intended to run locally.

> **Rebuild status:** clean implementation from scratch; this is not a Floot source migration. No source archive was available.
>
> **Licensing:** upstream model repositories specify non-commercial terms (CC BY-NC 4.0 or the Bina Rizeh license). This project targets personal, non-commercial use. Check the exact upstream license before redistribution.

## Planned features
- Rizeh, Koochik, Microscopy (LiteRT variant)
- Image import and PDF page rendering
- Model download manager with atomic install and offline availability
- Editable OCR text, local archive, Markdown/DOCX export
- Debug APK through GitHub Actions for direct sideloading

## Build
JDK 17, Android SDK 35. The **Android Debug APK** workflow builds on pushes to `main` or manual dispatch and uploads an APK artifact for 14 days.

## Models
Pinned model IDs/revisions are in `app/src/main/assets/model-catalog.json`. Microscopy LiteRT is the first Android-native target. Rizeh and Koochik upstream releases are Python pipelines; they must not be presented as native Android OCR until their full processing pipelines have been ported and validated.

## Privacy
Imported documents, OCR results and archive stay on-device. Hugging Face is contacted only to download model assets. No analytics, cloud OCR, account login or telemetry.
