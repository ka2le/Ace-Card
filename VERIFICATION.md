# GitHub release verification — 1 December 2026

- `build.ps1` completed successfully for the source prepared for the initial Ace Card GitHub release: debug APK, optimized release APK and 36 JVM tests (24 scoring/storage, 9 catalog, 3 layouts; zero failures, errors or skips).
- The release asset `Ace-Card.apk` is a byte-for-byte copy of the optimized `dist/Discgolf.apk`; SHA-256: `eec69a12992010e8a47ce9ff9f268afc13f71c81c99d152ca5422aa5c1bb8147`.
- Native instrumentation and live ChatGPT sign-in/image inference were not rerun for publication. Earlier native results below remain historical evidence.
- README screenshots are selected from existing course-layout and scorecard verification captures; they are illustrative fixture screens, not fresh release screenshots.

---
# Verification — 29 November 2026

## Verified pars for the remaining six courses

All 16 catalog entries now contain researched per-hole pars. The six updated layouts are Sigtuna Main (9 holes, par 27), Bålsta Blue 2024 (18, par 60), Bro Main (18, par 61), Ängsjö Main with 5a (9, par 27), Sollentuna Main (18, par 57), and Järva Main 1–18 Short Tees (18, par 56). Sources, per-hole values and the Järva seasonal-layout distinction are recorded in [COURSE_SOURCES.md](COURSE_SOURCES.md).

Sigtuna and Ängsjö were visually checked against the designer/operator's published course signs. All six complete UDisc scorecards were retrieved and extracted independently to the test resource `course-layouts-2026-11-29.json`. Catalog values are checked against that extraction. Järva's live per-hole table was used instead of an older cached caddie overview with a different total; its operator also documents changing basket positions.

Existing installations automatically receive these verified pars only for untouched original placeholders. Course names, stars, GPS pins and saved order are retained. User-reviewed layouts, changed pars/layout/source, edited drafts, and courses referenced in rounds are preserved. Deleted catalog entries stay deleted. An untouched matching draft upgrades with its course. No saved scorecard is rewritten.

Validation:

- `verification/course-pars/build.log`: debug and optimized release builds passed; **33 JVM checks** passed, including source-table equality, migration from an already-seeded scorebook, persistence, deleted entries, user edits, draft preservation, and active/history protection.
- `verification/course-pars/native.log`: **15 native checks** passed on the dedicated Discgolf emulator. The test starts from the six older placeholders, verifies upgrade on app launch, inspects all six named layouts/totals in the actual list, starts each with one tap, checks Bålsta hole 11 defaults to its published par 5, and reloads the saved courses.
- Rendered list evidence was inspected in `verification/course-pars/shots/pars-balsta.png` and `pars-jarva.png`; all six list screenshots and Bålsta hole 11 are retained there. The existing scoring header clips its far-right par at the emulator's narrow/larger-text configuration; the score itself and stored par are correct. No scoring-screen redesign was included in this course-data task.

The optimized `dist/Discgolf.apk` was installed in place on the connected Galaxy S26 (SM-S948B), preserving app data. Installation succeeded; launch returned `Status: ok` and the package update date was verified. No native fixtures were installed on the phone. SHA-256: `61A9C2B07797FDFB577CAF739BEEFC52F19341E1B8D09C37E636E8E08F597225`.

The following sections record the earlier catalog build and its earlier verification results.

## Uppsala course catalog and list priority

The optimized APK in `dist/Discgolf.apk` was installed in place on the connected Samsung Galaxy S26 (SM-S948B), using `install -r` to retain app data. Installation succeeded, the package update date was verified, and a cold launch returned `Status: ok` with a running app process. No instrumentation or fixture data was installed on the phone. APK SHA-256: `51C76AB07EE21680E0746611406DC0433BE5077FBD5F9C3C762C15C336C8F382`.

- Bundles 16 researched courses across Uppsala, Knivsta, Björklinge, Sigtuna, Bålsta, Bro, Upplands Väsby, Ängsjö, Sollentuna and Järva. Järva extends the approximate radius to about 53 km. Ten layouts have pars transcribed from published course signs; six explicitly require par review. See [sources and layout choices](COURSE_SOURCES.md).
- Created, starred, played (including partial rounds), active, and courses within 1,000 metres appear above the Explore courses divider. The active course is first. Accurate GPS promotion and demotion when moving away were exercised through Android's location service with an isolated mock provider. Missing or overly broad fixes do not promote courses, and the radius does not grow with accuracy uncertainty.
- Stars persist immediately. Search uses the same course list and survives navigation to a round and back. Add course remains above the catalog. Reordering is confined to each displayed group, retaining other saved slots. The existing reorder gesture itself was reused; new group ordering and unaffected slots are covered by JVM tests.
- Unverified courses show Check pars and link to their source. Editing an individual placeholder does not silently accept the rest; Use these pars explicitly enables starting. User revisions, stars, history, drafts and deleted catalog entries survive relaunch without duplicate reseeding.

Validation: the debug and optimized release builds passed, along with all **30 JVM checks** (`verification/course-catalog/delivery-build.log`). **13 catalog native checks** passed on the dedicated Discgolf emulator at 360 × 780 dp with 115% font size (`verification/course-catalog/native-delivery.log`). **14 existing overview native checks** also passed (`verification/course-catalog/overview-regression.log`), covering one-tap start/switch, keeping scores, live course edits, original history snapshots, continuing a round, and new-course defaults.

Rendered evidence was inspected for the actual course list, filtered/starred states, par review and GPS promotion. Final screenshots are in `verification/course-catalog/delivery-shots/`, particularly `catalog-01-divider.png`, `catalog-03-check-pars.png` and `catalog-06-nearby.png`. Course names and controls remained usable at the compact size and larger font. The phone's screen was off during attempted capture, so production-phone rendering was not visually confirmed; installation, launch and process checks succeeded. Live inference, sign-in and the external source websites opening in the phone browser were not retested by this change.

The initial catalog run exposed search being lost on navigation; search state was moved to the app's saved state and the corrected flow passed. Later test interruptions came from the harness sending Back while the keyboard was not yet visible; the harness now dismisses the IME directly. Final native logs above pass.

## Earlier verification — 28 November 2026

## Overview hierarchy and saved scorecard controls

The latest optimized APK is `dist/Discgolf.apk`, SHA-256 `321810F6814C06ACF8B388CA8FAD05DDAD8D1CAF5E1529AB8F7476FB98FBEB21`. Its release build passed (`verification/overview-history-release.log`). It was installed in place on the Samsung Galaxy S26 at 21:56 on 28 November, preserving app data; launch returned Status: ok and the package update time was verified. The working mDNS device connection was used after direct-IP connection attempts timed out.

- Course actions are now forest-green buttons with short labels: Start, Start new, Continue and End round. The active course uses its current hole's pastel colour and a more prominent hole number. All course rows retain the same structure, and switching still preserves scores and starts the selected course in one tap. Add course is a quieter footer action beside location lookup. The removed overview tick lines remain absent.
- Saved scorecards have a top-right settings menu with Delete round. Deletion preserves the current active round, returns to the original list/profile and offers a local Undo. Undo restores the exact edited scorecard at its previous position. No real phone rounds were deleted during testing.
- Unplayed historical cells now open the same inline score control as entered cells and support Record par. Entering one player leaves others unplayed; a hole is recorded after all players have scores. Completing every cell marks a partial round finished and updates statistics. Changes persist immediately, and finished-round timestamps remain stable during ordinary corrections.
- All 19 JVM checks passed (`verification/overview-history-build.log`, `app/build/test-results/testDebugUnitTest`). Fourteen focused overview/live-course native checks passed (`verification/overview-color-native.log`). Six saved-history checks passed against the final code (`verification/history-native.log`): entering missing scores, totals/played counts, reload persistence, selected-round deletion, Undo and persistent deletion. The final run cold-launched the app before instrumentation after earlier emulator startup/runner failures; it completed successfully with an empty crash buffer.

Rendered evidence: [active course and shorter actions](verification/overview-color/live-course-04-active-list.png), [filled historical hole](verification/history-edit/history-01-filled-hole.png), [top-right delete menu](verification/history-edit/history-02-delete-menu.png), [local deletion Undo](verification/history-edit/history-03-delete-undo.png). Earlier sections describe previous builds.

## Uniform course list and live course revisions

The latest release APK (`dist/Discgolf.apk`) was installed in place on the Galaxy S26 (SM-S948B), preserving app data. Cold launch returned Status: ok. SHA-256: `91E5F1F21D63BBDB3991D32C27DDD60117E327269ECED8CB495129A4210D5733`.

- Courses now share one row and outlined button style in their saved order. The active course appears once with Continue round and its existing end link underneath. Other rows offer Stop current round & start new; a single atomic save keeps the previous round and starts the selected course with the same group. There are no overview progress ticks, par-profile ticks, promoted course cards or duplicated active-course cards.
- Course edits apply immediately to a matching active round. Entered strokes retain their difference from par (a birdie remains a birdie), totals recalculate, and null/unplayed scores remain null. Completed rounds retain their snapshots. Removing scored holes or producing an invalid throw count preserves the active data and shows the issue beside the editor's course controls; incomplete drafts remain saved.
- Changed pars have an amber background and an asterisk; affected entered scores have an amber underline while retaining their birdie/bogey marks. Selecting a score shows its original and current par. Change markers persist through disk reloads, switching courses and finished/partial history. Editing from the round returns directly to its scorecard. The editor uses the latest saved course or retained draft, including rounds created before this update.
- All 18 JVM checks passed (`verification/live-course-final-build.log`, `app/build/test-results/testDebugUnitTest`). Fourteen focused native checks passed against the final source (`verification/live-course-native.log`), including matching course button presentation, direct course switching, live par edits, totals/classification, unplayed cells, historical snapshots, persistent highlights, nine-hole setup and compatibility with an older active snapshot. The optimized release build passed (`verification/live-course-final-release.log`).

Rendered checks: [uniform course list](verification/live-course/live-course-01-uniform-list.png), [live course editor](verification/live-course/live-course-02-editing.png), [highlighted scorecard](verification/live-course/live-course-03-highlighted-scorecard.png), [active course in the same list](verification/live-course/live-course-04-active-list.png). Fixtures ran only on the dedicated emulator. Older sections below describe superseded builds and behavior.

## Explicit round actions and course hole count

The latest optimized APK is `dist/Discgolf.apk`. It was installed in place on the Samsung Galaxy S26 (SM-S948B) at 21:19 on 28 November, preserving app data. Cold launch returned Status: ok; the app process and package update time were verified. APK SHA-256: `76CF0492B5C7CAA2545A974C2F568E73D3311B3D9679883FDAD47F1DE77F988E`. The release assembly passed (`verification/quick-add-release.log`), all 14 JVM checks passed (`verification/quick-add-build.log`), and ten focused native checks passed (`verification/quick-add-native.log`).

- Every course has its own Start round button; tapping the course body does not start a round. Both suggested and other courses were exercised. Starts are blocked while another round is active, including a store-level guard against replacing scores.
- The active-round overview has explicit Continue round and End round & start new actions. Ending keeps the displayed scores in history and leaves the overview ready to choose the next course, retaining the last group.
- New courses default to nine holes. Direct 9/18/27 single-choice controls replace the long common-count picker; Other retains counts 1–36. Tests switched 9 → 18 → 9 and verified that the retained pars were preserved.
- Round settings is now an anchored menu with a screen-on switch, full-width navigation/edit actions, a local explanation that course edits apply next round, and a separated End & keep scores action. It no longer pushes the scoring area down. Toggle persistence within the open menu and both overview/menu end paths were exercised.

Rendered evidence: [course start buttons](verification/quick-add/overview-01-course-buttons.png), [round menu](verification/quick-add/overview-02-round-menu.png), [overview with active round](verification/quick-add/overview-03-current-round.png), [direct nine-hole choice](verification/quick-add/overview-04-nine-hole-choice.png). Instrumentation used only the dedicated emulator; no test fixtures were added to the phone. Earlier installations described below refer to previous builds.

## UI consistency and live scorecard update

The final optimized APK was updated in place on the connected Samsung SM-S948B (Galaxy S26) on 28 November at 21:00, preserving existing app data. Package update time and successful activity launch were checked. No instrumentation fixtures were installed on the phone. APK SHA-256: `7B7E01A462DEE22BD194F459CFEAA3B05AC2160468DEBAAEEA05380AC4E02236`.

- Scoring still starts with one tap and records an all-par hole with one tap. Scorecard opens directly from a hole, retains live totals, circles the current hole number, and distinguishes unplayed dots from entered pars. Tap a score for inline minus/score/plus controls, or a hole number to play it. Arbitrary jumps preserve gaps; reaching the end offers the next unplayed hole. The overview and course editor retain fixed groups of nine holes, including compact layouts, per the user's explicit requirement.
- History and profiles share round rows. Lists retain their scroll position when an editor closes. Existing valid course edits complete when navigating back. New courses focus the name field; adding a player skips the chooser when no other saved player is available. Compact scoring gives names a full row when necessary.
- Dragging now belongs to the row rather than the enclosing scrolling list, which previously intercepted the gesture. Drag position tracks the finger across list updates. Course and player lists share this implementation.
- The final release build and all 14 JVM checks passed (`verification/ui-pass-final-release.log`). The complete native scoring flow passed 29 checks, including live corrections, recording par, arbitrary jumps, gap recovery, history corrections and persistence (`verification/ui-pass-native.log`). Seven focused native checks passed after the drag correction, covering consecutive keyboard entry, touch reordering, compact totals/navigation and partial rounds (`verification/ui-pass-compact.log`). The full flow preceded the final fixed-nine grouping and drag fix; those final changes received focused rendered/touch checks rather than another full-suite run.
- The 18-hole scorecard was visually checked with four players, a long name, birdie/par marks, unplayed cells and the current-hole circle. Both nine-hole blocks are visible at normal size: [final nine-column scorecard](verification/ui-pass-delivery/18-hole-nine-columns.png). Keyboard and compact evidence are in `verification/ui-pass-delivery`. A further 18-hole/130% text-size check was interrupted by an unresponsive development emulator and is not claimed as verified.

The earlier implementation verification below is retained as historical evidence; its references to no physical installation apply to that earlier delivery.

Delivered APK: `dist/Discgolf.apk`, optimized release, Android 9+, package `dev.kalle.discgolf`, version 0.1.0. The source and APK are in this project. Builds preserve the local development signing key for future updates.

## Completed

- Debug, Android-test and optimized release assembly passed. The final map fix was included in all three outputs (`verification/map-fix-build.log`). Ten focused JVM tests passed with zero failures/errors (`app/build/test-results/testDebugUnitTest`): par assumptions, corrections across revisited holes, roster rules, course snapshots, completed-round statistics, atomic data codec, nearby/last-layout preference, strict AI imports, image request content and sign-in callback validation.
- Twenty full-flow native checks passed on the dedicated Android 36 `DiscgolfChecks` emulator (`verification/final-native.log`): one-tap start with remembered players; par defaults; clear/Undo; saved-player change/removal/addition; all-par Next Hole; roster lock; live score/total editing; both swipe directions; back button; relaunch persistence; finishing; profile history and name editing; direct course/par edits; map cancellation preserving coordinates.
- The independent cleanup pass passed six additional native checks (`verification/cleanup-native.log`): keyboard focus and typing for consecutive new players, compact totals/Next Hole access, partial-round history, exclusion of partials from finished averages, and starting again after ending early. Minus/plus were separately operated in the compact layout and retained distinct accessible labels. Normal, keyboard and four-player layouts were rendered at 1080×2340 and 864×1536.
- A focused native map check caught a zero-height HTML map container. The fixed map fills the WebView viewport. Three native checks then passed (`verification/map-native.log`): visible map viewport, tap changes coordinates, Use this location returns the selected point. The complete flow run preceded this CSS-only fix; the map-specific checks verify the changed behavior afterward.
- The release APK was installed and cold-launched on the development emulator. Its map was reopened and visually checked after painting, with real OpenStreetMap tiles, zoom keys, pin and attribution visible. No physical phone was installed or operated. Fixture courses/players are seeded only by instrumentation and are not shipped as production records.

The create-new-ui implementation and independent cleanup stages are complete. This is a standalone app; no host-alignment stage applies. Git retains the initial implementation as a comparison/recovery point.

## Rendered evidence

- [Course overview](verification/final/01-courses.png)
- [Hole 1](verification/final/02-hole-one.png) and [hole 2](verification/final/03-hole-two.png)
- [Finished scorecard](verification/final/04-finished.png) and [player profile](verification/final/05-player.png)
- [Direct course editing with keyboard](verification/final/06-course-editor.png)
- [Working map in the final APK](verification/final/10-release-map-ready.png)
- [Compact group](verification/cleanup/cleanup-04-compact.png) and [new-player keyboard](verification/cleanup/cleanup-02-keyboard.png)

## Limits

Live ChatGPT authorization and image inference were not performed with an account. The app reuses LEGO Robot's existing OAuth/PKCE, Keystore credentials, model discovery and response parser, and the image payload/schema are checked locally. Real course signs, model availability, plan permissions and extraction accuracy still need account/device verification.

Real GPS arrival and the phone permission/settings flow were not field-tested. GPS matching uses saved course coordinates; it is not a global course catalogue. Approximate/unavailable location keeps manual course choice available. Map tiles require a network connection; offline/unavailable tiles have an in-map explanation. Map point selection and cancellation were verified independently of tile availability.

One final Gradle invocation failed on a local worker socket connection; the single-worker retry passed. The original shared emulator later became unavailable, so final checks ran on a dedicated emulator under this project's ignored `.tools/avd`. No shared AVD data was wiped. Earlier accessibility test-driver timing/field-ancestor issues were corrected; these were not app assertion failures.
# Course layouts — 30 November 2026

Implemented multiple layouts under a shared course name/location, with independent ordered pars and hole counts. The closed picker retains the existing plain details line and adds only a small down chevron; opening it shows each layout's name, hole count and total par, with a checkmark on the current selection. Domarringen and Ultuna each ship four researched options. Source details and exact layout totals are in `COURSE_SOURCES.md`.

- **JVM:** 36 checks passed (9 catalog, 3 multiple-layout, 24 scoring/model). `verification/layouts/check-build3.log` and the JUnit XML results record the successful run. Coverage includes an independent PDF extraction, legacy migration, edited layouts, persistence, shared metadata, new layouts and round snapshot protection. Later build attempts encountered intermittent Gradle localhost worker errors; APK assembly completed successfully in `verification/layouts/final-apks.log`.
- **Native:** all 12 dedicated rendered checks passed in `verification/layouts/native6.log`. Both menus show all options and correct totals; dismissal preserves selection; 9/18/20-hole selections follow through preview, persistence and Start; editing another layout preserves the active round; ended scores retain their layout; custom layout creation focuses the name, inherits the course/location and saves beside the researched routes. Earlier test runs exposed accessibility timing and keyboard handling in the test harness; the final run waits for actual screen transitions and hides the IME before scrolling.
- **Visual inspection:** checked the rendered closed selector, both expanded menus, long Swedish layout names, selection checkmarks, source PDF pages and the editor with its keyboard. Screenshots are in `verification/layouts/`. This was a focused layout workflow check, not a full app regression or live course visit.
- **S26 delivery:** the signed optimized release at `dist/Discgolf.apk` was installed with `adb install -r` on the connected SM-S948B and launched successfully. Package update time and installation output were verified; existing app data was retained. `verification/layouts/phone-install.log` records success. No test fixtures were installed on the phone. Its screen capture was black, so interactive phone verification remains for the user.


## Selected recovery, history and scorebook transfer changes — 2 December 2026

### Build and JVM checks

`testDebugUnitTest assembleDebug assembleDebugAndroidTest` passed. All 42 JVM tests passed (24 scoring/persistence, 9 catalogue, 3 layouts and 6 new archive/history/recovery cases). `assembleRelease` passed, including R8 and release vital lint. The final release was copied to `dist/Discgolf.apk` (SHA-256 `BC81C4FBE59556F1A6F0E1FA8FDF34EC19014E1355F08F39520DA5AE2C432DCA`). `git diff --check` passed.

The new JVM cases verify full declared archive fields, historical snapshots after course rename, null/partial scores, removed players, draft photos, staged unique photo names, missing/traversing photo rejection, malformed/unsupported/duplicate/dangling archives, fractional scores, response-vs-connection classification, and course/person alternatives across 200 rounds.

### Location recovery

Native checks run only on the dedicated `DiscgolfChecks` AVD at `emulator-5582`; the unrelated emulator and physical devices were not used. Verified fresh browsing without a permission prompt, the Nearby permission request, denied permission opening application settings, disabled location opening location settings, a real 20-second timeout offering Retry, approximate mock fixes offering app permissions, and a later precise fix invoking the original pending target exactly once without starting a round. GPS/network test providers were removed after the scenario.

### Reviewed transfer

Exercised the actual Android document pickers on the isolated emulator. Selecting a valid fixture showed a replacement review without changing the existing 200-round book. Cancelling preserved every field. Explicit Apply matched the fixture exactly, including its active partial round/hole; snackbar Undo recovered the original book exactly.

An actual picker export was pulled back and compared with the current local JSON: every scorebook field and the embedded JPEG bytes matched. Restoring that exported file preserved all fields while mapping its photo to a new private filename; the restored file bytes matched exactly. Undo recovered the original photo reference. Rendered review and settings captures are retained locally under `verification/`.

### History and photo recovery

All 16 focused native checks passed (`am instrument -w -e recovery true dev.kalle.discgolf.test/dev.kalle.discgolf.RoundChecks`). With 200 partial-round fixtures, comma-separated course/layout and person alternatives retained both queries and the visible history anchor through a scorecard visit; an unmatched person showed the local empty state. Missing and 21 MB photos offered photo repair without Connection or inference. Cancelling the photo picker retained the course draft, images and note without reading again. The existing settings surface exposed explicit export and reviewed restore. Rendered history, photo recovery, settings and replacement review were inspected at the emulator’s compact 360 dp width. The keyboard-open History state also retained two usable round rows beneath the inline filters, with bottom navigation above the IME.

### Limits

No real account sign-in or paid/live photo inference was performed. Account/transport versus invalid-output classification is covered with controlled failure types, and unreadable layout validation is covered by the existing import tests. External document-provider write failures, disk-full atomic-write faults, process death during transfer, OEM permission screens and TalkBack were not newly exercised. Restore review is intentionally transient across activity recreation; original drafts remain persisted. Files are unencrypted, limited to 24 MB total and 4 MB per selected draft photo, and whole-book replacement does not merge. Old private photo files remain available for Undo, consistent with the existing storage lifetime.


## Searchable history multiselects — 3 December 2026

Replaced the course/player text fields with anchored dropdowns containing search, independent checkboxes, Clear and Done. Options come from saved rounds and retain stable identities, including renamed/deleted courses and removed players. Course search includes saved names/layouts; selecting a course includes its layouts. Alternatives match within each category and the two categories narrow one another. Selection and menu-search state are held above scorecard navigation; the history list state is reused.

`testDebugUnitTest assembleDebug assembleDebugAndroidTest assembleRelease` passed; all 42 JVM tests passed. Updated identity-matching cases cover 200 rounds, course rename/deletion, removed players and separate same-named players. Seven native checks passed on the isolated `DiscgolfChecks` AVD (`emulator-5582`, 360 dp width): keyboard search and a menu staying open after selection, multiple players, filtered rows, selection/list-anchor retention across a scorecard visit, reopening search, Clear independent of query, empty cross-filter results and recovery by clearing a course selection. Rendered dropdown/keyboard and selected-result captures were inspected. No physical device was changed.

Release APK: `dist/Discgolf.apk`; SHA-256 `822D81FA2DB7B55DCFF3D58D07D800675F283D6434DFFF70FF7C57CD094D7E3A`. `git diff --check` passed. This supersedes the earlier comma-separated filter interaction documented above.
