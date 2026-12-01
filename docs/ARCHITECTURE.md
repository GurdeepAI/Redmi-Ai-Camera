# AURAVEX architecture

## Modules

- `app`: application entry point, permissions and navigation
- `camera`: Camera2 discovery, sessions, request builders and capture
- `gpu`: preview renderer, LUT texture management and overlays
- `compute`: HDR alignment/fusion, denoising and super-resolution
- `storage`: MediaStore, DNG, EXIF and export
- `feature`: viewfinder, pro controls, modes and enhancement screens

## Thread ownership

- Main thread: Compose UI only
- Camera handler thread: CameraDevice and CameraCaptureSession callbacks
- Image worker: copy/convert frames and promptly close ImageReader images
- GPU thread: GL context, textures, shaders and preview composition
- AI worker: bounded background inference and tiled export

## Data flow

Camera sensor -> Camera2 capture session -> preview surface + optional ImageReader
-> frame analysis/capture pipeline -> optional computational processing -> MediaStore.

Preview and capture must remain responsive if AI processing is busy. AI enhancement is asynchronous and never blocks the camera repeating request.
