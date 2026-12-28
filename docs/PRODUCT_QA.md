# Product QA

## Reviewed on the 1024 × 600 emulator

| Area | Result |
| --- | --- |
| Home and side dock | Checked page swipes, dock, settings and All apps. Sheets leave space for the dock. |
| Settings | Checked explicit choices, selection, return to the previous scroll position and unit conversion. |
| Parking | Checked start, pause, resume and reset. A drive clears the timer. |
| Appearance | Checked light and dark switching. Status-bar icon contrast follows the theme. |
| Weather | Checked the no-permission state and permission request entry. No forecast is shown without data. |
| Music | Opened Music Hub, searched the local library and opened the player. External services require their own installed apps. |
| Sarthi | Reviewed command and wake-detector tests and the existing permission and animation flows. Real speech and wake accuracy need a car display. |

## Automated checks

Run `:testDebugUnitTest`, `:lintDebug`, `:assembleDebug` and `:music-hub:assembleDebug` with Gradle. The launcher lint report is in `build/reports/lint-results-debug.html`.

## Remaining device checks

- Test touch targets, sunlight readability, night brightness and audio focus on the target display.
- Drive with a GPS fix to verify speed, warning threshold, trip distance and wheel animation.
- Test location and notification permissions, online weather, navigation and external music apps on the display.
- Train and test the wake word in cabin noise. Verify Marathi and English speech providers, microphone routing and installed voice packs.
- Check memory and frame pacing during a long drive on the 1 GB device. Emulator checks cannot establish these limits.
