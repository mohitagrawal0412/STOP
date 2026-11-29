# STOP

**Pause the temptation. Reconnect with yourself. Choose what matters.**

STOP is a private, supportive Android self-control companion. It helps people pause, revisit their own reasons, choose a personal alternative, and contact someone they trust. It does not shame users or claim to treat addiction.

## MVP included

- Manual temptation check-in for digital, physical, or custom habits.
- Progressive intervention tone, using only reminders the user wrote.
- Local My Why reminders can be global or assigned to a specific habit; intervention prefers the current habit's reminder and falls back to a global one. Lists can be filtered by category.
- Early-session reflections can also be categorized by habit or marked Global · all habits, then filtered in reflection history.
- A trusted-person list with a user-written message. Calls open the dialer; texts open the SMS app for review. STOP never sends messages or places calls itself.
- Honest support-action history that records only that an external dialer or messaging app was opened.
- My Reset imports local audio and video with the Storage Access Framework and photos with Android Photo Picker. It saves persisted URI references in Room, supports favourites and playlists/collections, plays music with Media3 background controls, and previews local photos and videos.
- Block Apps lets users choose launchable apps, start an explicitly voluntary one-hour session, and see an accessibility overlay pause on selected app window changes. Continuing to a selected app opens a one-minute feeling and breathing pause, then saves the categorized reflection locally and launches that app while leaving the session active. Ending a session early uses the same one-minute reflection pause and saves the note before ending. Reflections are viewable and filterable from Block; canceling keeps the session active and does not save the draft.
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

1. More session duration choices and session history; device-specific AccessibilityService verification.
2. Habit assignments, data export/delete, playback-state restoration, migration and recovery hardening, and focused unit/UI coverage.

App blocking depends on the user enabling the STOP accessibility service in Android Settings. It observes window state changes only, reads no screen content, and stores app choices and session state locally. It is voluntary rather than tamper-proof: users may continue to a selected app, end the session, or turn the service off. STOP does not block emergency access, Settings, phone flows, or uninstalling itself. Physical cravings are always user initiated; opening an app is never treated as evidence of a physical habit. External contacts are not notified unless the user reviews and confirms in another app.

For alcohol dependence, abrupt withdrawal can be medically dangerous. Users should seek professional medical advice; STOP is not a substitute for supervised care or emergency services.
