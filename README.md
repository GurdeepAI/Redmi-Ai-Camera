# AURAVEX Camera

**AURAVEX** is a native Android camera application project, initially targeted at the **Redmi Note 12 Pro 5G (8 GB RAM, Dimensity 1080)**.

> Capture with intent. Process with intelligence.

## Current implementation

- Native Jetpack Compose camera interface with a clear, unobstructed viewfinder.
- CameraX live preview and JPEG capture to the device's Pictures/AURAVEX folder.
- Camera2 hardware capability discovery, including manual sensor, manual post-processing, minimum focus distance and logical-to-physical camera IDs.
- CameraX camera selection filtered by Camera2 camera ID, with front/rear switching where both are exposed to the app.
- Camera2 interop controls for manual ISO, shutter time, white-balance gains and lens focus distance, subject to hardware support.
- Tap-to-focus, exposure compensation, flash modes and digital zoom bounded by detected camera capability.
- Runtime diagnostics showing detected camera capabilities, physical sensor counts, focal lengths, RAW_SENSOR output dimensions, video output dimensions and advertised AE frame-rate ranges.
- Camera module selector for separately enumerated CameraX camera IDs, plus a direct physical-sensor selector for preview and still JPEG capture from physical members of a logical multi-camera. The dedicated Camera2 preview uses a bounded SurfaceTexture stream routed with OutputConfiguration.setPhysicalCameraId; CameraX is unbound while that preview is active and automatically resumes when the user returns to the automatic/logical path. If the device rejects the physical preview configuration, the UI falls back to CameraX and reports the reason. The still JPEG path uses the same physical output routing and restores the selected-sensor preview afterward.
- Experimental Camera2 RAW_SENSOR-to-DNG capture checks the selected sensor's RAW capability and output sizes. A selected physical member is routed with a physical OutputConfiguration; DNG writing requires matching physical capture metadata and reports an error if the device does not return it.
- Three-frame Camera2 AE-bracket HDR capture uses the selected sensor's AE compensation range and routes JPEG output to a selected physical member through OutputConfiguration.setPhysicalCameraId before local exposure fusion.
- Four-frame low-light capture checks the selected sensor's MANUAL_SENSOR capability, clamps exposure and ISO to that sensor's ranges, and routes JPEG output to a selected physical member before bounded-resolution temporal denoising.
- Portrait capture mode using bundled on-device ML Kit selfie segmentation. It derives a soft foreground mask, feathers mask edges, applies a background defocus pass and saves a separate portrait JPEG while preserving the original capture.
- OpenGL ES 2.0 off-screen still-image engine using an EGL pbuffer, GPU texture upload, framebuffer rendering and fragment-shader exposure, contrast, saturation and sharpening. Photo review exposes a GPU ENHANCE action that saves a new JPEG while preserving the source; processing is bounded to 8 MP and 4096 pixels per side and does not block the live preview.
- One-touch reset of manual focus, exposure, white balance, exposure compensation, zoom and flash to automatic defaults.
- Combined local media library with separate photo and video tabs; photo thumbnails open EXIF review, while video thumbnails launch a compatible installed Android player using a read-granted MediaStore URI.
- Photo and RAW/DNG review with available EXIF metadata plus MediaStore file name, size, dimensions, format and saved-time details; RAW files use the correct MIME type in Android Sharesheet sharing.
- Centralised defensive bounds for ISO, shutter time, white balance, zoom and focus values, with JVM unit tests.
- Physical-sensor JPEG orientation is isolated as a pure policy with JVM coverage for front/rear cameras across all four display rotations; orientation uses the selected physical sensor's facing metadata. JPEG output selection is memory-bounded to the highest advertised mode at or below 12 MP (or the smallest available mode when every mode exceeds that budget), with JVM policy tests; failed or cancelled still captures clean up any partially created MediaStore output.
- GitHub Actions runs unit tests before assembling the debug APK.

Manual Camera2 request options are configured to flow into CameraX repeating and still capture requests. The handset's actual supported ranges, resulting image appearance and saved-photo metadata still require physical-device validation. The white-balance Kelvin-to-gain conversion is an approximation and needs calibration against device output.

## Product roadmap

- Camera2 direct physical-sensor preview and still JPEG capture are implemented for physical IDs exposed by a logical multi-camera, using OutputConfiguration.setPhysicalCameraId. Preview stream size is bounded to Full HD where possible. Device-specific support still requires validation. RAW, HDR and Night still capture share physical-output validation and Camera2 session routing. The physical preview is paused during still capture and resumed afterward. Portrait and Video remain on their existing logical-camera paths.
- Stage 5: physical-device validation, focus/exposure calibration, camera-switch lifecycle testing, image-quality checks, memory/thermal profiling, accessibility and UI/instrumentation coverage.
- Validate gallery thumbnail performance and EXIF/DNG metadata field availability across target devices.
- Night multi-frame capture has an experimental four-frame implementation with temporal outlier rejection and requires target-device validation for exposure tuning, motion artefacts and image quality. Portrait segmentation is implemented as an on-device still-photo effect; hair, fine edges, low light and complex backgrounds require device/image-quality validation.
- Expand GPU rendering with device-specific benchmarking, advanced denoise and colour-management validation; add LUT pipeline.
- Video capture with a user-selectable electronic stabilisation control that is enabled only when Camera2 advertises support; optional microphone recording is off by default and requests runtime permission only when enabled.
- Gallery, metadata viewer and non-destructive editing.
- On-device AI scene understanding, denoising and enhancement.
- Production signing, automated tests, performance and thermal optimisation.

Features are not exposed as working modes until their implementation and validation are complete.

## Engineering principles

1. Never claim a camera capability until Camera2 reports it.
2. Disable unsupported manual controls rather than pretending they work.
3. Keep preview rendering independent from expensive AI inference.
4. Preserve original captures; enhancement creates a separate output.
5. Treat AI upscaling as reconstruction, not genuine sensor resolution.
6. Preserve facial texture and avoid destructive beauty processing by default.

## Build

Open the project in Android Studio and sync Gradle, or use the GitHub Actions workflow in `.github/workflows/android.yml`.

- Application ID: `com.auravex.camera`
- Minimum Android: API 29
- Compile/target SDK: 36
- Language: Kotlin
- UI: Jetpack Compose
- Camera framework: CameraX 1.6.2 with Camera2 interop
- Initial device: Redmi Note 12 Pro 5G, 8 GB RAM

## Device validation and commercial release

A successful cloud build does not prove camera compatibility, image quality, performance or stability on a physical handset. Final validation requires testing on the target phone and additional supported devices.

The current CI artifact is a **debug APK**, not a signed production release. Commercial release work—including signed Android App Bundle, privacy policy, Google Play Data safety declaration, store listing, policy review, automated testing and staged rollout—is tracked in [docs/PLAY_STORE_RELEASE_READINESS.md](docs/PLAY_STORE_RELEASE_READINESS.md).

## Privacy

The experimental RAW and HDR capture paths use bounded timeouts, capture-failure reporting and cleanup of temporary Camera2 resources. HDR currently performs display-referred exposure fusion rather than calibrated radiance reconstruction, and does not yet align moving subjects; camera or subject movement can cause ghosting. Night mode uses fixed-exposure temporal trimmed averaging without motion alignment; moving subjects can ghost and handheld movement can blur. Portrait mode uses ML Kit's beta selfie-segmentation model and a soft confidence mask; edge halos or missed fine details may occur in difficult scenes. The GPU still-image engine runs GLES2 shaders off-screen and reads rendered pixels back for JPEG encoding. LUT selection, AI scene-adaptive processing and manual non-destructive editing update previews in photo review; the live camera viewfinder remains unprocessed. AI image labeling and face detection run on-device. Scene classification can be uncertain, and adaptive denoising is a conventional edge-aware shader rather than a learned denoising model. GPU performance, colour accuracy, scene recommendations and image quality require validation on the target handset.

The current build requests camera access for preview and capture. The manifest declares microphone permission for the optional video-audio feature; runtime permission is requested only when the user enables the microphone, and audio is disabled by default. Captures are saved locally; the current camera path does not include a cloud upload feature. Any future analytics, cloud processing or additional permission will require clear disclosure and policy review.
