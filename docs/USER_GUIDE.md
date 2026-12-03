# Ace Card user guide

A native Android app for quickly scoring a round. Kotlin, Jetpack Compose, Android 9+.

## Build and run

```powershell
.\build.ps1
.\install.ps1 -Device YOUR_DEVICE_SERIAL
```

The installable APK is `dist/Discgolf.apk`. Android Studio can open this folder directly. The build script uses the existing JDK 21 and Gradle cache on this computer, or `JAVA_HOME` / `GRADLE_USER_HOME` elsewhere. Set the Android SDK in `local.properties`. Keep `.signing/debug.keystore` to retain update compatibility. The install script updates the selected connected device while preserving app data.

## Playing

Courses can contain several layouts with a shared name and location. Domarringen offers Grön Slinga, Svart Slinga and both 18-hole Röbo combinations; Ultuna offers original and competition routes, each with an optional 20-hole X version. Tap the marked Layout dropdown on a course to see every option's hole count and total par. The selected holes, pars and preview follow immediately and are remembered for the next round. Active rounds and saved scorecards keep their own layout. Add layout in the course editor creates another route under that course; edits to its name, hole count and pars stay with that layout.

Courses include an offline catalog of 16 researched courses around Uppsala, Knivsta, Sigtuna and northern Stockholm. Created, played, starred and nearby courses appear above an Explore courses divider; the active course is first. A star toggles a course into or out of this group immediately. GPS promotes catalog courses only within 1 km with a usable location fix. Courses keep their saved order within each group, with drag reordering. Search filters the same list by name, area and layout. All 16 catalog layouts have verified published pars, with named layouts where tees or baskets differ. The six initial placeholders are upgraded automatically when untouched; personal layout edits, reviewed pars, drafts with edits and played scorecards are preserved. Custom unverified layouts still show Check pars and require explicit Use these pars before starting. Catalog additions preserve existing courses, drafts and scores, and deleted entries stay deleted. See [course sources and layout choices](../COURSE_SOURCES.md). Every course has the same green Start button, which opens hole 1 with the last group. Tapping the course body does not start a round. The active course appears once with Continue and an End round link underneath. Other courses offer Start new: one tap keeps the current scores in History and starts the selected course with the same group. When location is permitted, nearby courses are marked in the list. The bundled catalog works offline; it does not download a global course database. Android requires its normal location permission once.

All players start each hole on par. Tap minus or plus to adjust; Next Hole records everyone at once. Swipe left to record and advance, swipe right or tap the back chevron to revisit a hole. The final hole has an explicit Finish round button. Totals include recorded holes and the current hole's displayed score. Assumed future holes are excluded. Each adjacent hole has a different pastel background, paired with its visible number.

Before the first score, player names open the saved-player dropdown with "+ New player" and a red Delete (both set apart below the names); players already in the round are marked Swap, and choosing one swaps the two places (each keeps their own scores); the current player has a pen to rename them (same player and history, just a clearer name, e.g. a last name or nickname). The final row adds another player. Clear players has local Undo. A stroke adjustment or Next Hole locks the roster. To add someone later, choose Add & edit players in the round settings: the same picker opens under the group (choose a saved player or + New player with its name field; Delete removes a player from the round and the pen renames them), and anyone can be swapped: whoever takes a spot keeps that spot's scores, so a wrong name noticed after a few holes is fixed without losing them. New players start on par for every hole already played, which can be adjusted in the scorecard. Moving to another hole, or Done, closes the picker. Player names and statistics live in Players; finished rounds retain their original course layout even after course edits.

New players open a focused name field with the keyboard ready; Done returns to the roster. Compact screens and larger groups keep a compact totals strip visible above the scrolling score controls. Round settings opens an anchored menu with Keep screen on, Courses, Edit course and End & keep scores. It does not shift the scoring controls. Ending records the displayed hole and keeps a partial scorecard so another course can be started. Partial rounds show their recorded hole count and stay out of finished-round statistics.

## Look and icons

**The scorecard and the disc.** A near-white page in near-black ink, built for reading in the woods. Soft panels hold things together (from CloudBreak's cards), selections are pill segments (from ReadWings' Day | Night), and screen titles are large. Pastel appears only where it means something: the hole's band, a player's tint, and the colour of a score. Words are set in Barlow, every figure in Barlow Condensed (bundled, SIL Open Font License, `assets/licenses/barlow-OFL.txt`).

The yellow flying disc from the launcher icon (CloudBreak's disc) marks the throw. Start, Continue and Next hole are ink bars that end in the disc. The current hole is a disc above its tick on the hole ruler. Add buttons are discs seen from above. The chosen tab carries a small disc, and the player marked Me carries one on their avatar.

The overview has Courses, Players and History in a pill bar at the bottom, under the thumb. The course in play is a card in its hole's colour, with the ring pattern and the Continue bar attached. Every other course is a soft panel with its par profile and a compact Start.

On the hole, the band keeps the same layout on every hole, now rounded at the bottom: the big hole number on the left, then the course, settings, a Scorecard pill and the par on the right. Each player is a panel with a minus | score | plus control. The keys are white plates. The score sits in its scorecard mark on its result colour.

Every score has a colour as well as its mark (ring = birdie, double ring = eagle or better, box = bogey, double box = double bogey or worse). The colours are ace pastel blue, eagle mint, birdie pastel green, par a slight grey, bogey pastel red, double pastel purple, and triple or worse pastel brown. They appear on the hole screen, in the scorecard and in its editor, with a key under the scorecard. A player's profile counts eagles, birdies, pars and bogeys in the same colours.

Tap Scorecard from the hole screen for live totals and every player's scores. The current hole number is circled; tap any hole number to play it. Unplayed scores show muted dots, while a recorded par shows its stroke count. Tap a score to reveal the same minus/score/plus control directly under that player's row; changes save immediately. For an unplayed score, Record par enters the default without requiring a plus/minus correction. Totals match the hole screen and include its currently displayed score; explicitly entered scores on other holes also count. Jumping does not record skipped holes. Reaching the last hole with gaps offers Next unplayed hole before finishing.

Hold a row and drag to reorder: players in a round (the throwing order), players in Players, and courses in Courses. Rows also offer Move up/Move down accessibility actions. Courses keep their place when edited.

There is no built-in "You" player. Open any player and turn on the Me pill beside their name; that player is marked Me in the list and starts the first round when there is no earlier group.

Open a player and use the settings menu to delete them. They leave the Players list and new rounds; rounds they played keep their scores and name. A round still choosing its group drops them; a round already being scored keeps them. Undo restores them, including Me and their place in the last group. Courses are deleted from the course editor's settings menu, with Undo; played rounds keep their own copy of the layout. The course of the round in play can't be deleted.

History is its own tab next to Courses and Players: every played round, newest first, with each player's score to par. History and player profiles reuse the same round rows. Opening one shows the same scorecard used while playing, with hole numbers and par on top and one row per player in that player's pale tint, plus a total for each block. Scorecards keep exactly nine hole columns per row (1–9, 10–18, etc.). Tap any score or unplayed dot to reveal full-width adjustment controls in place. Changes save immediately and statistics follow. Back returns to the list and its previous scroll position.

Saved scorecards have a top-right settings menu with Delete round. Deletion returns to the previous list and offers Undo, which restores the scorecard and its edited values. Unplayed cells support Record par or the same minus/score/plus control; entering one player never fills another player's score. A hole counts as played once every player has a score. Filling the entire card marks a partial round complete and includes it in finished-round statistics. Edits save immediately.

The course editor picks 9, 18, 27 or Other holes with pill segments and uses the same fixed nine-hole grouping, with + above and − below each par and a par total per row. New courses default to nine holes. Visible 9, 18 and 27 choices change the hole count directly; Other supports the remaining counts from 1–36. New course names receive focus immediately. Valid edits to the active course apply immediately: entered scores keep their difference from par, total throws recalculate, and unplayed cells stay unplayed. For example, a birdie at 2 throws on a par-3 hole becomes 3 throws if that hole changes to par 4. Changed pars have an amber asterisk and affected scores have an amber underline; selecting a score shows the old and new par. These markers persist in History. Finished rounds keep their original saved layouts.

Editing from a round returns directly to its scorecard. Incomplete drafts are retained. Removing a hole with scores or changing par to produce fewer than 1 or more than 30 throws is rejected beside the course controls; scores are preserved until the draft is corrected. Adding or removing unplayed future holes remains supported.

The app draws its own line glyphs (`Theme.kt`, `Mark`): slider rails with disc knobs for settings, a flight-path arrow for Next hole, stacked discs for course actions. Long-press any icon button to see its name. The launcher icon is "Ace Card": a pastel scorecard torn by CloudBreak's disc (adaptive, with a monochrome layer); source and other concepts live in [the repository icon](images/ace-card.svg).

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

Instrumentation seeds isolated fixture courses and players on the chosen emulator. These are not shipped as production courses. Rendered evidence and final verification limits are recorded in [VERIFICATION.md](../VERIFICATION.md).


## Nearby courses and recovery

Location is optional. Ace Card first requests it when you tap **Find nearby courses** (or **Use current location** in a course draft). After opting in, returning to the app refreshes nearby suggestions. Denied permission and an excessively approximate fix offer **App permissions**; disabled phone location offers **Location settings**; a lookup timeout offers **Retry**. Manual course selection always remains available. None of these actions starts a round.

## Filtering History

Open **Courses** or **Players** above History. Search the available choices and tick as many as you want; the dropdown stays open for multiple selections. **Done** closes it and **Clear courses/players** removes that filter. Selections take effect immediately; choosing any selected course and any selected person matches a round. A course includes all its saved layouts. The menus include historical/deleted courses and removed players that still have rounds, and course search also matches historical names and layouts. Opening and returning from a scorecard retains selections and list position.

## Photo-import recovery

Missing, unreadable or oversized photos offer **Replace photos** beside the photo list. A successful replacement replaces the draft's selected photos; cancelling keeps them. Account and transport errors offer **Connection**. Unusable model output explains that the draft was kept, so you can edit the layout manually or explicitly choose **Read course** again. Opening or closing a repair flow never automatically reads the photos again.

## Exporting and restoring a scorebook

Open **Settings** and choose **Export scorebook** to select a JSON destination. Keep the exported file somewhere you can access after losing or replacing this phone. The exported snapshot contains:

- Saved courses, every layout, selected layout, pars, verification, sources, locations, favourites and ordering.
- All players, including removed players retained for historical names; the remembered roster and Me selection.
- Saved rounds, their historical course/layout snapshots, dates, scores (including unplayed/null entries), recorded holes and par changes.
- The active round, current hole and any player-entry state, without advancing or recording another hole.
- The course draft, optional import note and its selected photo files, embedded in the archive.
- Last-course and catalogue-migration bookkeeping.

It excludes ChatGPT accounts, credentials, connection/model settings, device permissions, cached maps, browsing filters and unattached/orphan photo files. Android automatic backup and cloud sync remain disabled. Archives are unencrypted, so store them appropriately.

**Restore scorebook…** opens a file and validates it before showing a replacement review, including saved/partial rounds, courses/layouts, players, drafts, attachments and both active-round positions. You can inspect round details before explicitly choosing **Replace scorebook**. Restore replaces the whole book; it does not merge or deduplicate by name. Cancelling or rejecting an invalid/incompatible file keeps current data. A failed atomic scorebook write retains the old book. Imported photos use new private filenames so existing photos remain available for Undo.

After applying, the temporary **Undo** restores the exact previous book and photo references, provided no subsequent scorebook edits have occurred. Undo is unavailable after a restart or after further edits. Old private photo files are retained, following the existing photo-storage behavior. Reopening the app can incorporate newly available bundled catalogue entries through the existing catalogue migration.

The archive limit is **24 MB**, with up to four embedded draft photos of **4 MB each**. Missing or larger photos must be replaced or removed before export. A review in progress closes on activity recreation; select the file again to review it. An export that loses its temporary snapshot during process interruption must be started again. A destination-provider write failure can leave an incomplete exported file; export again before relying on it.
