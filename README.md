# Discgolf Score Keeper

A native Android app for quickly scoring a round. Kotlin, Jetpack Compose, Android 9+.

## Build and run

```powershell
.\build.ps1
.\install.ps1 -Device YOUR_DEVICE_SERIAL
```

The installable APK is `dist/Discgolf.apk`. Android Studio can open this folder directly. The build script uses the existing JDK 21 and Gradle cache on this computer, or `JAVA_HOME` / `GRADLE_USER_HOME` elsewhere. Set the Android SDK in `local.properties`. Keep `.signing/debug.keystore` to retain update compatibility. No physical phone installation is performed by the development workflow.

## Playing

Courses and Players use a compact overview inspired by Readwing. Tap a course to start immediately at hole 1 with the last group. When location is permitted, the nearest saved course is suggested; among nearby layouts the last played one wins. GPS matches courses you have added, rather than downloading a global course database. Without a usable location it falls back to the last course. Android requires its normal location permission once.

All players start each hole on par. Tap minus or plus to adjust; Next Hole records everyone at once. Swipe left to record and advance, swipe right or tap the back chevron to revisit a hole. The final hole has an explicit Finish round button. Totals include recorded holes and the current hole's displayed score. Assumed future holes are excluded. Each adjacent hole has a different pastel background, paired with its visible number.

Before the first score, player names open the saved-player dropdown with NEW PLAYER and No player. The final row adds another player. Clear players has local Undo. A stroke adjustment or Next Hole locks the roster. Player names and statistics live in Players; finished rounds retain their original course layout even after course edits.

New players open a focused name field with the keyboard ready; Done returns to the roster. Compact screens and larger groups keep a compact totals strip visible above the scrolling score controls. Round settings includes End & keep scores, which records the displayed hole and keeps a partial scorecard so another course can be started. Partial rounds show their recorded hole count and stay out of finished-round statistics.

## Courses and Codex

Add course opens one page with course/layout names, 1–36 holes, individual pars, and location. Use current location or position the pin on the map. The map needs internet and uses OpenStreetMap tiles with attribution. Cancel preserves the old coordinates. Existing valid course edits save as you type; incomplete drafts are kept separately. Add course makes a new draft available in the overview.

Add up to four photos of a scorecard or course sign. Connect Codex using Continue with ChatGPT, choose an available model, then explicitly Read course. Selected images are copied into app storage, bounded in size, oriented and scaled, then sent as Responses image content. The resulting JSON populates the same editable layout. Unreadable pars reject the import and preserve the draft; successful imports have Undo. GPS coordinates are never guessed from images. Manual setup needs no account.

The integration adapts LEGO Robot's actual OAuth/PKCE flow, encrypted Android Keystore credential storage, model discovery, cancellation and bounded Responses parsing. It registers Discgolf as its own app; it does not read another app's credentials. A browser sign-in is required for live requests. The completed build does not imply that live account authorization or image inference has been verified.

All courses, player profiles, rounds and drafts save atomically to local app storage. There is no cloud sync. App data is excluded from Android backup, and uninstalling clears it.

## Development checks

`build.ps1` runs focused JVM checks and builds debug and optimized release APKs. Native emulator checks exercise one-tap start, all-par recording, player changes, clear/Undo, score edits, swipe/back navigation, relaunch persistence, finishing, profiles, direct course edits and map cancellation.

```powershell
# Use the same JDK/cache environment as build.ps1
.\gradlew.bat assembleDebugAndroidTest
adb -s EMULATOR_SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
adb -s EMULATOR_SERIAL install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s EMULATOR_SERIAL shell am instrument -w dev.kalle.discgolf.test/dev.kalle.discgolf.RoundChecks
```

Instrumentation seeds isolated fixture courses and players on the chosen emulator. These are not shipped as production courses. Rendered evidence and final verification limits are recorded in `VERIFICATION.md`.
