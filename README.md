# Car OS

A lightweight home screen launcher for aftermarket Android car displays, customized from the MIT-licensed **[Car Home v1.3.0](https://github.com/mrtanmaypandey/car-home/tree/v1.3.0)** by Tanmay Pandey.

## What's customized in this fork
- **iOS-style squircle vector icons:** All built-in icons regenerated via `icons.py` as flat rounded squircle vector drawables with clean white glyphs (zero PNGs, tiny APK).
- **Colourful AQI & Weather tiles:** Added green `ic_aqi` squircle icon and updated offline/fog weather icons to vibrant colours.
- **Matching music transport controls:** Previous, Play/Pause, and Next all use matching pink squircle buttons.
- **Metric default:** Defaults to kilometres (`km`, `km/h`, `°C`) regardless of system locale (still switchable in **Settings → Units**).
- **Fork branding & update URL:** App display name set to **Car OS**, and in-app **Update Car OS** points to `https://github.com/youknowom/car-os/releases/`.

## Features
- Speed while driving, with an optional warning above a limit you choose
- Optional fuel left, mileage, and monthly cost with [Fuel Log](https://github.com/mrtanmaypandey/fuel-log)
- One tap to your maps app, Work, and Home
- Optional Android Auto button powered by [Open Headunit](https://github.com/andreknieriem/open-headunit)
- Unified music control panel and large Mute button
- Air quality and weather with alerts for fog, rain, snow, ice, and storms
- Four customizable app shortcut buttons (long-press to change)
- Custom car shape & colour, or your own image
- Day (light) and night (dark) modes
- Optional welcome message on startup

## Build & test
Requires Android SDK (platform 36) and JDK 21.

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

Debug APK outputs to `build/outputs/apk/debug/CarHome-debug.apk`.

## Privacy
Car OS has no accounts, ads, analytics, or tracking. Location is sent only to Open-Meteo (rounded to ~1 km) for weather and air quality. GitHub is contacted only when you tap **Update Car OS** or **Install** for Open Headunit. See [PRIVACY.md](PRIVACY.md).

## Credits & Licence
Based on **[Car Home v1.3.0](https://github.com/mrtanmaypandey/car-home/tree/v1.3.0)** by **Tanmay Pandey**, licensed under the [MIT License](LICENSE).

Weather and air quality data by [Open-Meteo.com](https://open-meteo.com/) (CC BY 4.0).  
[Open Headunit](https://github.com/andreknieriem/open-headunit) by André Rinas (AGPL-3.0) is a separate app for Android Auto; Car OS contains none of its code.

# ios-car-launcher
