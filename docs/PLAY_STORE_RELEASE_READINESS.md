# AURAVEX — Commercial Release Readiness

This is an engineering checklist, not a claim that the app is already ready for Google Play production.

## Product and device validation
- [ ] Verify live preview and JPEG capture on every supported Android version (CameraX baseline implemented; handset validation pending).
- [ ] Verify manual ISO and shutter against Camera2 capture results and saved-image EXIF (Camera2 interop controls implemented; handset validation pending).
- [ ] Verify manual white balance against preview and saved-image output across the Kelvin range (gain conversion is approximate; calibration pending).
- [ ] Verify that unsupported controls are disabled and automatic exposure/white balance can be restored (defensive bounds and reset path implemented; device validation pending).
- [ ] Test front/rear camera switching, selector recovery and camera lifecycle changes.
- [ ] Implement and validate dedicated physical-ID live preview; current direct physical-ID still JPEG capture is implemented, but preview remains logical CameraX.
- [ ] Test manual focus distance against real focus results, autofocus restoration, tap-to-focus, exposure compensation, flash, orientation and low-light capture.
- [ ] Test image quality, memory pressure, thermal throttling, lifecycle changes, incoming calls and camera contention on Redmi Note 12 Pro 5G.
- [ ] Test accessibility, small screens, large text, dark mode and permission denial/revocation.
- [ ] Expand automated coverage from current JVM unit tests to UI/instrumentation tests; triage crashes and ANRs.

## Privacy and security
- [ ] Publish a public privacy policy that accurately describes every permission, data flow, SDK and retention period.
- [ ] Complete the Google Play Data safety form from the final production build and all included SDKs.
- [ ] Request only permissions used by shipped features. Microphone permission has been removed until video audio capture is implemented.
- [ ] Confirm no photo, video, EXIF or device identifier is transmitted without a clear user action and disclosure.
- [ ] Add a user-facing privacy page and support contact before production.
- [ ] Review backup, exported components, network security and dependency vulnerabilities.

## Google Play distribution
- [ ] Confirm the current Play target API requirement before submission.
- [ ] Create and securely back up the production upload keystore; never commit it to Git.
- [ ] Configure Play App Signing and protected CI secrets.
- [ ] Produce a signed Android App Bundle (AAB), not only a debug APK.
- [ ] Prepare store listing, screenshots, feature graphic, app icon, category, contact details and content rating.
- [ ] Complete internal, closed and required pre-release testing tracks.
- [ ] Review Google Play Developer Program Policies, Camera/Photos and Videos permissions policy, and applicable consumer/privacy laws.
- [ ] Establish crash reporting, release monitoring, support and a process for security updates.

## Current known limitations
- Manual ISO, shutter, white-balance and focus requests are implemented through CameraX Camera2 interop. Device-specific operation and the actual saved-photo result still require physical-device verification.
- Front/rear camera selection uses Camera2 camera IDs through CameraX filtering. Physical camera IDs are enumerated for diagnostics; independently selectable physical-lens binding is not yet implemented or validated.
- The app currently has a basic JPEG capture path; RAW/DNG, HDR, night stacking, portrait segmentation, video, gallery/editor and AI processing are not complete.
- The existing debug build is not a signed production release.
