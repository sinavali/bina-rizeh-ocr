# Bina Rizeh OCR

Offline-first Persian document OCR for Android. Native Kotlin/Jetpack Compose client; downloaded model assets and document processing are intended to remain on-device.

> **Rebuild status:** clean implementation from scratch; this is not a Floot source migration. No source archive was available.
>
> **Licensing:** upstream model repositories specify non-commercial terms (CC BY-NC 4.0 or the Bina Rizeh license). This project targets personal, non-commercial use. Check each upstream license before redistribution.

## Implemented application features

- Image import and PDF page rendering with page navigation
- Microscopy LiteRT model download, structural validation and local installation
- Initial native Microscopy detector + CTC recognizer integration
- Editable OCR text, local archive, Markdown and DOCX export
- Debug APK built by GitHub Actions for direct sideloading

## Current OCR scope

Microscopy is the only Android OCR runtime currently integrated. Its first native implementation uses axis-aligned connected-component boxes and approximate RTL codepoint reversal; it is not yet parity-tested against the upstream pipeline. Do not treat recognition quality as validated until comparison against reference outputs and physical-device tests are complete.

Rizeh and Koochik are not implemented as Android OCR engines. Their upstream releases are Python pipelines and require their complete processing pipelines to be ported and validated.

## Build

JDK 17, Android SDK 35. The **Android Debug APK** workflow builds on pushes to `main` or manual dispatch and uploads an APK artifact for 14 days.

## Models

Pinned model IDs/revisions are in `app/src/main/assets/model-catalog.json`. Microscopy LiteRT is the first Android-native target.

## Privacy

Imported documents, OCR results and archive stay on-device. Hugging Face is contacted only to download model assets. No analytics, cloud OCR, account login or telemetry.
