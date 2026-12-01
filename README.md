# AURAVEX Camera

**AURAVEX** is a native Android computational-photography camera project, initially targeted at the **Redmi Note 12 Pro 5G (8 GB RAM, Dimensity 1080)**.

> Capture with intent. Process with intelligence.

## Product direction

- Camera2-first hardware access and capability discovery
- Professional capture controls, subject to device-reported support
- GPU live colour pipeline and 3D LUTs
- Multi-frame HDR, low-light processing and AI denoising
- On-device super-resolution with tiled high-resolution export
- JPEG/HEIF, DNG and metadata-aware MediaStore export
- Thermal- and memory-aware scheduling

## Engineering principles

1. Never claim a camera capability until Camera2 reports it.
2. Keep preview rendering independent from expensive AI inference.
3. Preserve the original capture; enhancement creates a separate output.
4. Treat AI upscaling as reconstruction, not genuine sensor resolution.
5. Degrade enhancement quality gracefully under thermal or memory pressure.
6. Preserve facial texture and avoid destructive beauty processing by default.

## Initial implementation status

This repository starts with the Android application foundation, product branding, build automation and camera capability discovery. Camera streaming, capture, GPU filters and AI models are staged milestones; they are not represented as complete until implemented and tested.

## Build

Open the project in Android Studio (Koala or newer) and sync Gradle. Or use the GitHub Actions workflow in `.github/workflows/android.yml`.

- Application ID: `com.auravex.camera`
- Minimum Android: API 29
- Compile/target SDK: 35
- Language: Kotlin
- UI: Jetpack Compose
- Initial device: Redmi Note 12 Pro 5G, 8 GB RAM

## Device validation

A successful cloud build does not prove camera compatibility or 60 FPS performance. Final validation requires installation and testing on the target handset with each physical lens and supported capture mode.

## Privacy

Camera and microphone access are requested only for relevant features. The initial app does not upload photographs. Any future cloud enhancement must be opt-in and clearly disclosed.
