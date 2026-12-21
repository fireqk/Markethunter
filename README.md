# Market Hunter — Android prototype v0.2

## Added in v0.2
- Calibrated sticker-lane color scan based on the supplied 1536×674 market screenshots.
- Scans the visible offer rows and looks for compact, saturated color components in the lane between item name and price.
- Logs candidate rows for diagnostic testing.
- Keeps the inspection-screen OCR hint and guarded Back tap.

## Important limitations
- Color contrast alone is a heuristic, not proof of a sticker. UI particles, badges, effects, and other colored details may cause false positives; low-contrast stickers may be missed.
- Calibration currently assumes a landscape layout similar to the supplied screenshots. Different resolutions, aspect ratios, UI scaling, or game updates require recalibration.
- The prototype does not buy anything. No purchase or confirmation taps are implemented.
- Inspection-screen detection is also heuristic and needs real-device validation before relying on it.

## Build
Open this project in Android Studio, sync Gradle, then choose Build → Build Bundle(s) / APK(s) → Build APK(s).

Requirements: Android 11 (API 30) or newer. Enable the Market Hunter accessibility service manually in Android Settings.

## Safety
Test only with non-purchasing diagnostics first. Automated game interactions may violate game rules and may risk account restrictions.


## Build APK without installing Android Studio locally
1. Create a private GitHub repository and upload the contents of this project.
2. Open the repository's Actions tab.
3. Run the workflow named "Build Market Hunter APK" (or push to main/master).
4. When it completes, download the `MarketHunter-debug-apk` artifact.
5. Extract it and install `app-debug.apk` on an Android 11+ test device.

This workflow builds a debug APK in GitHub Actions. It does not add purchase automation.
