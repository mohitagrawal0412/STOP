# STOP

**Pause the temptation. Reconnect with yourself. Choose what matters.**

STOP is a private, supportive Android self-control companion. It helps people pause, revisit their own reasons, choose a personal alternative, and contact someone they trust. It does not shame users or claim to treat addiction.

## MVP included

- Manual temptation check-in for digital, physical, or custom habits.
- Progressive intervention tone, using only reminders the user wrote.
- Local My Why reminders and activity alternatives, stored in Room.
- A trusted-person list with a user-written message. Calls open the dialer; texts open the SMS app for review. STOP never sends messages or places calls itself.
- Honest support-action history that records only that an external dialer or messaging app was opened.
- Supportive alcohol-withdrawal notice.

All profile information stays in the app's local Room database. No account, analytics, backend, or network permission is included.

## Build and run

Open this directory in Android Studio, or run:

```powershell
cd stop
.\gradlew.bat :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Next implementation phases

1. My Reset: SAF and Photo Picker imports, persisted media URI grants, local playback, playlists, and collections.
2. Block: voluntary commitment sessions with persisted expiry/recovery and an explicitly user-enabled AccessibilityService. It will never prevent emergency access, Settings, or uninstalling STOP.
3. Habit assignments, data export/delete, migration and recovery hardening, and focused unit/UI coverage.

App blocking is not part of this MVP. Physical cravings are always user initiated; opening an app is never treated as evidence of a physical habit. External contacts are not notified unless the user reviews and confirms in another app.

For alcohol dependence, abrupt withdrawal can be medically dangerous. Users should seek professional medical advice; STOP is not a substitute for supervised care or emergency services.
