# QA report

Debug and unsigned release builds succeeded. All 19 unit tests passed. The launcher was installed and captured on the 1024×600 emulator. The initial capture predates the final pink music icon adjustment. See comparison-initial.png and emulator-initial.png.

The three scene backgrounds and wheel layers were extracted from the supplied video. Scene crossfades, GPS-driven wheel rotation and road markings are implemented. The wheel layers use the reference pixels and may show slight seams at high rotation. Background gradients are approximations. The reference does not include a speed sweep.

A 60 FPS target has not been measured on physical hardware. A real head unit still needs testing. The release APK is unsigned. The earlier debug APK was 749,064 bytes. The current debug APK is 1,648,357 bytes.

## Wheel motion update

Live emulator captures at 0, 20, 40 and 80 km/h are in wheel-motion-comparison.png. Wheel centers were fitted to the source images and speed-dependent shutter exposures were added. The final exposure uses a 1/180-second shutter to retain visible spokes. Debug build and unit tests passed. Physical head-unit performance remains unmeasured.
