# Ace Card for the web

A static GitHub Pages app. No build, account, API key, application server or runtime package download is required. All URLs are relative and navigation uses fragments, so it works under `/Ace-Card/`.

## Outcome contract

Play a real round with a saved group on a bundled or manually entered course; adjust from par, record the group together, revisit holes, correct the card, keep a partial round, resume it, finish it and find it in player history. Courses open Android's Course layout editor; players open their profile. Valid edits persist immediately, incomplete course drafts survive leaving, and live course corrections retain entered results relative to par. The Android app's 16-course / 22-layout catalog, Barlow fonts, score symbols, near-black actions, pastel hole bands and amber disc supply the identity and data.

Scores, layout snapshots, players, active rounds and course drafts persist in an app-specific IndexedDB database (`acecard-web-scorebook-v1`). Small browsing and input drafts use `acecard-web-ui-v1` in localStorage. Browser storage is device-local and can be evicted; there is no phone sync. An atomic revision check rejects stale writes from another tab. Failed saves keep the previously persisted scorebook.

## Run and check

Requires Node 22+ for development checks only:

```text
cd web
npm run serve
npm test
```

The preview is at `http://127.0.0.1:4187/Ace-Card/`. `PORT` can override the local port. Any static HTTPS host can serve the directory. Publish only the website assets; Android files, credentials, signing files and local data are not required.

## Transfer contracts

- Export and restore use Android’s `acecard-scorebook` version 1 JSON archive. It retains the full book, including each course draft, its note and up to four JPEGs per draft. Restore validates before offering a replacement review. You choose whether to apply it. Exports are also validated. Archives are unencrypted and limited to 24 MB, with up to 4 MB per photo.
- UDisc import implements the current Android `UDiscCsv.kt` contract: UTF-8 / BOM, quoted comma or semicolon CSV, 1–36 consecutive hole columns, per-hole pars or a unique verified matching layout, strict totals, partial/null scores, name matching and review before merge. Limits: 8 MB and 50,000 rows. Failed groups leave no orphan courses or players.
- Imported round IDs use the same Java name-based UUID (MD5) over normalized source course, layout and canonical start date. Reimport skips these IDs even after score corrections. Identical source names and start times cannot distinguish separate cards. Local date/times use the browser timezone, as Android uses its device timezone.
- Replacement and destructive local actions offer Undo until the next successful scorebook edit. Export/import is manual between devices. The website preserves imported Android draft photos for re-export; it does not read them with AI.

## Browser behavior

`Fullscreen` / `Exit fullscreen` is one action within the existing settings surfaces. There is no permanent website header, fullscreen toolbar or added menu solely for fullscreen. Actual `fullscreenchange` events update its state without rerendering editors or losing selection. Unsupported or restricted requests report the specific failure and retain scores. `Keep screen on` uses the browser's Screen Wake Lock API while the live round is visible; browser support and permission policy govern availability. Layout reflows with window / orientation changes while retaining scores and drafts. A manifest supports browsers that offer home-screen installation.

History offers searchable course and player filters. Select two or more players and use **Together** to see rounds shared by everyone selected. With two players, **Compare** shows wins, ties and changes in the margin across finished rounds. Each layout and set of pars has its own results. Open a match to review its scorecard.

Courses, players and throwing order support hold-and-drag reordering, with Alt+ArrowUp/Down on the focused item as a keyboard alternative. Colours stay with the player. Tap initials or a shortened name to see the full name. **Add another** keeps the player name field ready for the next person.

The live screen counts par for an unentered current hole. Tap the stroke total to see the breakdown. The scorecard counts entered scores only. An open circle on the hole ruler marks a hole left incomplete. When ending early or changing courses, you can leave missing scores on the current hole blank or fill them with par. Resume a partial card at the first unplayed hole after ending any other active round. The original course layout stays with the card. **Clear score** on a saved partial round offers Undo for just that score, keeping corrections made to other players.

After the first successful online load, a service worker caches only the app shell at its own project path. It neither intercepts other Pages projects nor deletes their caches. Updates use network-first retrieval, with cached files as an offline fallback. Browser offline/storage support varies.

## Language, scoring and location

Use Settings → App language for English or Svenska. Interface language persists in this browser separately from the scorebook. Catalog layout translations apply only to known bundled defaults. Original names remain the basis for transfers and UDisc matching.

The numbered hole ruler shows relative par heights. Player history dots open scored holes and show the result on hover, focus or long press. A short swipe previews a neighbouring hole without saving a score. A committed forward swipe records the group. If saving a score fails, the affected score can be retried while the original player, round, hole, par and cell still match. Pending retries last only for this open page. Stale writes from other tabs still require reloading.

Find nearby courses requests browser location on demand. A fix with accuracy of 1 km or better promotes courses within 1 km for this session. Use current location or Pick on map in the course editor to save coordinates with a course. Opening the picker requests the visible tiles from OpenStreetMap, revealing the viewed area to that provider. Map tiles require connectivity and are outside the offline shell. A course can be scored without granting permission or opening the map.

Each unfinished course has its own photos and note. Add JPEG, PNG or WebP images in the course editor. The browser converts them to JPEG, up to 2048 pixels on the longest side. Export before completing setup to carry those draft images into Android. Completing setup removes the draft and its attachments. The website has no AI extraction, account connection, background integration or automatic sync.

The bundled catalog comes from `app/src/main/java/dev/kalle/discgolf/CourseCatalog.kt`; course attribution is retained in Course layout. Fonts are bundled under `assets/barlow-OFL.txt`.

## Reusable Android references

The durable local library is [Ace Card UI reference README](<E:/Codex/App UI Reference/ace-card/README.md>). It indexes original Android PNGs, source/APK/device provenance, reproduction steps and separate before/after web captures for portfolio and future project reuse. It records actual rendered state when an early capture's filename preceded a completed transition. No APK, emulator data, real account content or test fixture is shipped with the website.

See [VERIFICATION.md](VERIFICATION.md) for the actual checks and their limits.
