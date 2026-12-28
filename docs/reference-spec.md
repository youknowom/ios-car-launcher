# Reference specification

Source: user-supplied car-widget-day-evening-night-final.mp4, 1280×720, 24 fps, 12.00 s. Reviewed frames at 0.5 s intervals and full-size morning, evening and night frames. Coordinates below are approximate pixel bounds measured on the reference, inclusive of the system bars.

## Geometry

Android status bar occupies y=0–26. The launcher occupies y=27–655. The Android navigation/task bar occupies y=656–719 and is system UI. Keep it controlled by Android. Subtract 27 from y values for launcher coordinates.

| Element | Reference bounds (x, y, width, height) |
| --- | --- |
| Dock | 14, 41, 102, 602 |
| Map | 132, 41, 630, 295 |
| Music | 777, 41, 470, 295 |
| Car and clock | 132, 350, 784, 246 |
| Mute | 933, 350, 315, 246 |
| Car silhouette | 167, 424, 297, 118 |
| Clock | approximately 620, 378, 155, 65 |
| Date | approximately 579, 453, 235, 25 |
| Trip chips | 495, 500, 128, 74; 633, 500, 128, 74; 772, 500, 128, 74 |
| Page indicator | 653, 614, 51, 12 |

Dock labels are small, centered, and use rounded square icons about 50 px wide. Preserve the Clock shortcut. Map has a dark navy road grid, a blue curved route and a white-ring endpoint. Work is bright blue and Home is outlined. Music uses a pink gradient icon, small muted READY text, bold white title and subdued subtitle. The main play control is a white circle. Mute uses a green speaker icon. Cards have approximately 24 px outer corner radii, subtle translucent outlines and dark navy/purple surfaces. Text is a clean sans serif, with a large bold white clock and lighter date.

## Scene and motion

Morning is visible near 1 s, the sunset is dominant near 5 s, and night near 8 s through the end. The white left-facing compact crossover stays at the same position. Morning has pale blue sky and a blue-gray road. Evening has orange sky and warm window reflections. Night uses navy surroundings, a leftward headlight beam and a red rear glow. The road has bright white dashed markings. The scene blends across the dashboard, strongest behind the car and fading to purple near the clock.

Use the same vehicle position and scale in every scene. Source pixels may be taken from the supplied reference for the scenery and wheels. The video does not demonstrate a speed sweep, so speed-dependent motion must be implemented and evaluated separately. Wheel angular velocity uses a 1.95 m circumference. Debug controls must be excluded from release builds.

## Existing implementation

The launcher already has a similar two-page dashboard and native services. Its current fixed palette, car scene and scaling differ from the reference. The current clock widget shows a speed overlay while driving and its demo bar can suppress it. Existing unit tests cover the old grid and pure logic, not rendered layout. Verify the actual launcher on the available CarHeadUnit emulator and compare against the reference.
