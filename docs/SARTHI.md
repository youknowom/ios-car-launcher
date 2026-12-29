# Sarthi setup

Sarthi is part of the launcher. Open Settings → Sarthi assistant to enable it, choose a language and driver name, and adjust voice speed. The Sarthi button in the side dock starts a one-shot microphone session. Tap the pill to dismiss it.

For hands-free use, record three natural “Hey Sarthi” samples while parked, then turn on Wake word. The local detector uses mel cepstral features and dynamic time warping against these samples. It requires no key or network. Its accuracy and false-trigger rate need testing in the actual cabin. The microphone foreground service is active only while needed and releases capture when the display turns off.

Settings → App updates checks the Sarthi Launcher and can install or update Music Hub. The launcher reads version, size and SHA-256 from the download website, verifies the APK, then lets Android show its normal install confirmation. Allow Sarthi to install apps under Android's Install unknown apps page first. Both preview APKs must keep the same signing key for later updates.

Android supplies speech recognition and text-to-speech. The installed provider determines language availability and whether it uses the network. Navigation needs Google Maps and saved Home/Work places. Calling needs optional Contacts permission and opens the dialer for confirmation.

## Recorded replies

Add your own licensed recordings under `assets/sarthi/mr/` or `assets/sarthi/en/` before building. Use MP3, WAV or OGG and the following base names.

`welcome`, `morning`, `afternoon`, `evening`, `night`, `wake`, `map`, `music`, `unknown`, `volume_up`, `volume_down`, `mute`, `done`, `goodbye`.

The time-of-day clips are used for the default name Omkar. Other names and missing clips use Android TTS when a matching voice is installed. No premium recordings are bundled yet.

## Build and verification

Run `gradlew :assembleDebug :testDebugUnitTest :music-hub:assembleDebug`. The debug build contains a visual preview receiver for emulator demonstrations. Preview scenarios do not execute commands or use a microphone. The receiver is absent from release builds.
