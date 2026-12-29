# Maps ETA widget

Enable notification access under Sarthi Settings → Music and navigation. The Map widget keeps its idle layout when no navigation notification is detected. During navigation it shows the ETA duration, remaining distance, destination and next turn when those fields are available. Tap the widget to return to Maps.

The listener checks Google Maps notifications on connection and on notification changes. It reads standard title, text, expanded text, subtitle, information and text-line fields. It does not poll, inspect custom notification views, or persist notification text.

## Limits

- Google Maps does not publish a stable notification schema for other apps. Fields may be absent or change with Maps version, device, locale or navigation mode.
- Parsing covers common English text and some Marathi/Hindi units and turn words. Destination names require an explicit destination label. An arrival clock time alone is not converted into a duration.
- If Maps exposes only a custom view or hides the notification, the widget cannot recover those details. A navigation-category notification with no readable details shows “Navigating”.
- Notification access must be enabled and supported by the device. Android restricts notification listeners on some low-RAM devices running Android 10 or older.
- Real Maps behavior and the visual layout still need verification on the target display. No emulator screenshots or video were captured for this change.
