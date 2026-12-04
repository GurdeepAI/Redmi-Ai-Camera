# AURAVEX — Commercial Release Readiness

This checklist tracks work still required before a production release. A successful cloud build is not equivalent to device validation or Play Store readiness.

## Stage 5 — Device validation and product quality
- [ ] Install and launch on the target Redmi Note 12 Pro 5G; record Android build, camera IDs and reported capabilities.
- [ ] Verify live preview, JPEG capture, orientation, front/rear switching and lifecycle recovery.
- [ ] Verify manual ISO, shutter, focus, white balance, exposure compensation and flash against Camera2 results and saved EXIF.
- [ ] Verify direct physical-sensor preview and JPEG capture for every exposed physical ID; test fallback and camera contention.
- [ ] Verify RAW/DNG metadata and file integrity; test physical-camera routing where supported.
- [ ] Verify HDR bracket exposures, fusion output and motion artefacts; verify Night capture exposure and motion artefacts.
- [ ] Verify portrait segmentation edges, GPU processing, LUT import, crop and saved output while preserving the source image.
- [ ] Record video with stabilisation enabled/disabled on supported and unsupported camera configurations.
- [ ] Verify microphone defaults to OFF, runtime permission is requested only after opt-in, denial produces silent video, and audio is present only after permission is granted.
- [ ] Measure capture latency, preview frame rate, memory pressure, thermal throttling and long-session stability.
- [ ] Test permission denial/revocation, rotation, app background/foreground, incoming calls and camera contention.
- [ ] Test accessibility, large text, contrast, touch targets and supported screen sizes.
- [ ] Add emulator/device UI instrumentation tests for critical flows and triage crashes/ANRs. JVM policy/math tests exist; this does not replace on-device tests.

## Stage 6 — Privacy, security and distribution
- [ ] Publish a public privacy policy that accurately describes permissions, data flows, included SDKs and retention.
- [ ] Add an in-app privacy page and a valid support contact.
- [ ] Complete Google Play Data safety from the final production build and all included SDKs.
- [ ] Confirm no photo, video, EXIF or device identifier is transmitted without clear user action and disclosure.
- [ ] Review backup, exported components, network security configuration and dependency vulnerabilities.
- [ ] Confirm the current Google Play target API requirement before submission.
- [ ] Create and securely back up a production upload keystore; never commit it to Git.
- [ ] Configure Play App Signing and protected CI secrets.
- [x] Add a reproducible CI workflow that runs JVM unit tests and builds the minified release APK/AAB. Latest successful run: [47360457921](https://github.com/GurdeepAI/Redmi-Ai-Camera/actions/runs/47360457921), commit `4447252333291bbd9601feeee5efbe570e612046`.
- [ ] Add artifact-level verification (inspect APK/AAB metadata, signing state, manifest and packaged SDK inventory) before release.
- [ ] Produce and validate a signed Android App Bundle (AAB).
- [ ] Prepare store listing, screenshots, feature graphic, app icon, category, contact details and content rating.
- [ ] Complete internal, closed and required pre-release testing tracks.
- [ ] Review Google Play Developer Program Policies, Camera/Photos and Videos permissions policy, and applicable consumer/privacy laws.
- [ ] Establish crash reporting, release monitoring, support and a security-update process.

## Current known limitations and release blockers
- Automated JVM tests, debug APK assembly, minified release APK assembly and release AAB assembly pass in CI (run 47360457921). No physical handset test result is available yet.
- Camera2 feature support and actual output quality vary by sensor, firmware and stream combination. The target handset must be tested before these features can be described as verified.
- HDR uses display-referred exposure fusion and does not align moving subjects; motion can cause ghosting.
- Night capture uses a bounded multi-frame temporal denoise strategy without motion alignment; movement can cause ghosting or blur.
- Portrait segmentation, GPU processing, LUT output and scene-adaptive enhancement require visual quality and performance review on-device.
- The current CI artifact bundle contains debug APK, minified release APK and release AAB outputs. The release outputs are unsigned; no production signing key or signed AAB is configured.
- Store assets, privacy policy, in-app privacy/support information, Data safety declarations and policy review remain outstanding.

## Permission and data-flow baseline
- Camera permission is required for preview and capture.
- Microphone permission is declared for optional video audio, is requested at runtime only after the user enables audio, and audio is OFF by default.
- Photos and videos are saved locally through MediaStore. The current camera path does not upload captures to a cloud service.
- Reassess this section against the final release build and every bundled SDK before completing Play Data safety.
