# Initial device profile

Target handset: Redmi Note 12 Pro 5G, 8 GB RAM.

Known target platform assumptions:
- MediaTek Dimensity 1080 SoC
- Mali-G68 MC4 GPU
- Android Camera2 API
- Main rear camera commonly specified as 50 MP Sony IMX766 with OIS

These are planning assumptions, not runtime guarantees. The installed device may expose logical/physical camera IDs and capabilities differently depending on firmware. AURAVEX must query Camera2 characteristics and stream configurations at runtime.

## Performance policy

- Keep preview rendering on a dedicated, bounded graphics path.
- Do not run full-resolution neural inference on every preview frame.
- Use reduced-resolution scene analysis and throttle inference under load.
- Process high-resolution images in tiles with overlap.
- Bound all image queues and release ImageReader images promptly.
- Observe Android thermal status and reduce optional AI work before preview cadence is affected.
- Preserve the unmodified source capture separately from enhanced exports.

## First hardware validation checklist

- [ ] Enumerate logical and physical camera IDs
- [ ] Verify main, ultra-wide and macro camera exposure
- [ ] Query JPEG and RAW output sizes
- [ ] Verify MANUAL_SENSOR and RAW capability flags
- [ ] Query sensitivity and exposure-time ranges
- [ ] Query OIS/EIS support
- [ ] Enumerate supported preview and video output combinations
- [ ] Measure preview cadence and thermal behaviour on device


## Runtime stream diagnostics

AURAVEX reports the output stream sizes exposed by each logical camera:
- RAW_SENSOR output sizes, which are required before a DNG capture path can be offered.
- MediaRecorder-compatible video sizes (largest eight are shown for compact diagnostics).
- Advertised auto-exposure target FPS ranges.

These are camera-service capability declarations, not a guarantee that every combination can be configured in one capture session. The eventual RAW implementation must still validate RAW + preview stream combinations and confirm DNG output on the target handset.


## Experimental RAW/DNG capture

The app contains a dedicated Camera2 still-capture path for cameras that advertise both the RAW capability and RAW_SENSOR output sizes. It temporarily releases the CameraX controller, opens a Camera2 session with a RAW_SENSOR ImageReader, pairs the resulting TotalCaptureResult with the RAW image, and writes a DNG container through Android's DngCreator into Pictures/AURAVEX.

This is intentionally separate from the normal JPEG path. A RAW-capable flag alone is insufficient: capture-session configuration, image/result pairing, DNG metadata validity, storage completion, camera rebind and thermal/memory behaviour must be tested on the target handset. The RAW button is only shown when Camera2 reports a RAW output path for the selected camera. If the device rejects the session, the app reports the failure and rebinds the normal camera controller.
