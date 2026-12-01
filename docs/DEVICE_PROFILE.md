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
