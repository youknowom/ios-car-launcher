# Sarthi Car OS

A lightweight Android launcher for landscape car displays. The home screen keeps a side dock and two swipeable widget pages. Sarthi voice controls are part of the launcher. Music Hub is a separate companion app in `music-hub/`.

## Features

- Map, saved Home and Work destinations, music controls, car clock, GPS speed and trip distance, and mute.
- A second page with weather and air quality, a parking timer, fuel search, and shortcuts for radio, appearance, settings and mute.
- Day and night themes, configurable units and speed warning, car appearance, and an idle clock.
- Sarthi push-to-talk, optional locally trained wake word, voice commands and configurable greetings. See [Sarthi setup](docs/SARTHI.md) for requirements and limitations.
- Settings → App updates checks the hosted launcher build and installs or updates the separate Music Hub companion.

## Build and test

Use JDK 21 and Android SDK platform 36.

```powershell
.\gradlew.bat :assembleDebug :testDebugUnitTest :lintDebug :music-hub:assembleDebug
```

The launcher APK is at `build/outputs/apk/debug/CarHome-debug.apk`. Install the Music Hub debug APK from `music-hub/build/outputs/apk/debug/` if you want the companion app. The debug launcher includes a visual preview receiver for emulator demonstrations. Release builds exclude it.

## Permissions and external services

Location supports speed, trips and weather. Weather requests send a rounded position to Open-Meteo. Notification access provides media-session details and available Google Maps navigation text. Microphone and optional Contacts access support Sarthi. Android speech providers may process voice or text online. See the [privacy policy](PRIVACY.md) for details.

Maps and Android Auto depend on separately installed apps. Test speech recognition, wake accuracy, GPS and audio routing on the actual car display before relying on them.

## Credits

Based on [Car Home v1.3.0](https://github.com/mrtanmaypandey/car-home/tree/v1.3.0) by Tanmay Pandey. The original MIT notice is in [Third-party notices](THIRD_PARTY_NOTICES.md). Weather and air quality data are from [Open-Meteo](https://open-meteo.com/). Open Headunit by Andre Rinas is a separate optional app.
