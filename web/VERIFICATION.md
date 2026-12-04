# Website verification — 2026-12-04

## Scope and implementation passes

Static Ace Card website only. The Android working tree and its pre-existing edits were read as a reference and left untouched. Implementation followed independent host alignment and cleanup passes. Publication is from a clean checkout, staging only `web/` and `.github/workflows/web-pages.yml`.

## Scoring and transfer checks

`node --test web/tests/*.test.mjs`: **11 passed**. Covers the 16-course / 22-layout catalog, individual pars, displayed versus future-hole totals, jumping and returning to gaps, group recording, partial and finished rounds, historical snapshots, player replacement and additions, complete archive round trips including null scores / active / drafts / embedded photos, rejection of corrupt score contracts, native-compatible MD5 UUIDs, UDisc duplicate detection after corrections, partial imports, failed-group atomicity, quoted / BOM / semicolon CSV and Java-compatible timestamp canonicalization. Node syntax checks pass for all JavaScript modules and service worker.

No Android build, APK or emulator was used. Archive/UDisc compatibility was checked against the current Android `Model.kt`, `ScorebookArchive.kt` and `UDiscCsv.kt` contracts and focused web tests; a physical Android-to-browser-to-Android transfer was not performed.

## Rendered browser journey

Checked a task-owned Chrome tab at the real repository subpath `/Ace-Card/`:

- Created two saved players with repeated entry and retained focus; created a course from actual typed content, with no sample rounds supplied by the app.
- Started a group round, added both saved players, adjusted from par and reloaded to verify persisted scores.
- Edited the course's future hole count from 9 to 4 to 3; checked the par grid updated and the active round still retained its nine-hole snapshot. Added and deleted a layout, used Undo, then deleted it again. The active tile kept its historical layout/profile and Continue action.
- Ended early into a partial scorecard, resumed at the next unrecorded hole, kept the partial round, and started a three-hole round with the remembered group. Recorded all three holes and finished it. Finished totals were 9 / 9 at par.
- Corrected Alex's second-hole score from 3 to 2 on the saved card; total changed to 8 / −1. Reload retained the correction.
- Independent alignment browser check verified correction controls under their player row, plus/minus keyboard focus retention and roster dismissal after scoring.
- Checked 360×780 portrait and 900×440 landscape transitions with the correction editor open, returned to portrait and reloaded. State was retained. No page-level horizontal overflow was observed; long scorecards scroll inside their own region. A wrapping issue in compact navigation was corrected with non-wrapping labels and reduced mobile padding.
- Checked fullscreen discoverability and touch/keyboard explanation. This automation session refused fullscreen requests; its error appeared locally and scores remained intact. Successful fullscreen entry / exit and real mobile fullscreen remain unverified. Standard `fullscreenchange`, rejection and unsupported-browser branches are implemented.
- The service worker reported offline shell readiness. A disconnected browser reload and installation lifecycle were not exercised.

## Transfer UI limit

The CSV file chooser opens, but automated `setFiles` was blocked by the ChatGPT Chrome extension's file access permission. The native picker fallback could open but input automation was unreliable. The owned QA tab was closed to release the picker. Therefore CSV file selection/review/application, archive download/restore and Undo after replacement were **not** verified end to end through the browser UI; their model contracts pass the tests above.

To enable file upload, open chrome://extensions, click Details under the ChatGPT browser extension, and enable "Allow access to file URLs." See [here](https://developers.openai.com/codex/app/chrome-extension#upload-files) for details.

This permission is needed by automated extension-based file selection; the static app uses the browser's normal local file picker.

## Material limits

Browser-local data is not automatically synchronized with Android or another device. Users should export portable scorebooks. Maps, location suggestions and photo AI are omitted; imported draft photos are preserved for export. Large groups, other browser engines, storage exhaustion, and a real mobile device were not exercised in this pass.

## Publication

The GitHub Pages workflow runs the focused checks and publishes an explicit runtime asset allowlist. It does not publish test fixtures, development tools, source Android files, accounts, credentials or local scorebooks. The verified deployment result is recorded in the delivery report.
