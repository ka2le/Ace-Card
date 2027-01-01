# Ace Card website verification

## 1 January 2027

All 29 Node model and transfer tests passed. New coverage includes separate draft photos, player identity, comparison groupings and margins, gaps and counted totals, resuming a layout snapshot, clearing and restoring a single score, ending early, archive validation and duplicate UDisc imports while a card is active.

An isolated headless Chrome session used synthetic players, bundled courses and a local copy of the static web app. Checks covered archive restore, photo upload and export across two drafts, an immediate reload after completing setup, changing hole counts, adding players repeatedly, duplicate names, live par correction, incomplete holes, ending with or without par, switching courses and undoing, clearing and undoing one score after another correction, history comparisons, opening a match, returning to the comparison, resuming a saved round, and reloading offline. Mobile and landscape views were inspected between 320 and 844 CSS pixels wide.

These are browser checks. They do not establish device-to-device transfer on a physical phone, native photo recognition, or behavior in Safari or Firefox. Earlier verification below describes previous versions.

## 4 December 2026

## Scope and comparison point

Focused correction of the existing static GitHub Pages website. Android is the authority for the already agreed web scope. The previous deployed website is retained in Git at `eddf772`; publication uses the existing clean `E:/Codex/Ace-Card-web-publish` checkout and Pages workflow. Only owned web files and that workflow are staged. Pre-existing Android edits are untouched.

Implementation was followed sequentially by a new independent Android alignment agent and a different new independent cleanup agent. They implemented their bounded changes and did not launch more reviewers. The owner then compared the final rendered website with the actual captured native screens and performed the final interaction check.

## Current native evidence

The owner started a fresh task-owned `AceCardParity` AVD under the shared exclusive FileShare.None capture lease. Package `dev.kalle.discgolf`, version 0.1.0/code 1, current debug APK SHA-256 `B1DDB6D71D93F86540F437F5E2B4C9A878089BE81309AD1154DBFCCE92B1D9DB`. APK built 4 December at 09:15 after the relevant UI source changes. Source checkout base `31258b5` plus the dirty UI and transfer/filter additions is recorded with source hashes in the reference library.

Actual device measurements: Android API 36 Google APIs x86_64; 1080 × 2400 pixels, density 420, font scale 1.0, portrait, light app theme. Only generic bundled courses and synthetic players Alex/Sam were used. No personal device, account, user browser or existing AVD was operated. A capture stall required restarting only the owned emulator without wiping its data. It was stopped, its process exit verified, and the shared lease released before final web-only work.

Exercised in the running native app: course par edit and Back persistence; layout selection and return; player creation/profile/Me; initial group selection; scoring; swipe to next hole; scorecard adjustment; end and retain a partial round; history checkbox selection while its menu stays open; app/course settings; direct UDisc picker launch and cancellation returning to History. Saved scores and selected layouts survived emulator recovery.

Durable original screenshots, per-image actual-state descriptions, reproduction steps and provenance: [local reference README](<E:/Codex/App UI Reference/ace-card/README.md>). The library preserves early transition/diagnostic captures but explicitly marks them as such; they are not claimed as editor/menu evidence. The settled Course layout, picker, scoring, correction, Settings and History/filter images are separately indexed. Web images are comparison evidence, not Android truth. Portfolio reuse suitability is recorded there.

## Focused model and transfer checks

`node --test web/tests/*.test.mjs`: **15 passed**. Covers the existing catalog/scoring/archive/UDisc contracts plus active-course par correction, protection of recorded holes, recoverable existing-course drafts, unsafe active-round drafts, and course/layout/player history filter semantics. JavaScript module/service-worker syntax checks pass.

The owner read the fresh emulator's synthetic scorebook and restored it through the real web file input. Browser export was downloaded and compared with that complete native archive: exact equality, including course layouts, players, historical/null scores and remembered selections. Fixture data and APK/emulator files are not included in the published website.

## Rendered browser checks

All checks used isolated task-owned Playwright Chromium contexts with fresh temporary profiles, served at the actual `/Ace-Card/` repository subpath. No personal browser profile, extensions or settings were used.

- Owner final journey: native archive restore/export equality; course/layout selection and editor; player/profile/Me and player-specific history; group scoring; hole advance and local scorecard correction; saved state after reload; compact 360 × 780 and wide 980 × 600 reflow; end and retain scores returning to Courses; history filters; real UDisc filechooser selection, review and merge; offline reload. No horizontal page overflow at the checked viewports.
- Alignment check: searchable multi-selection, layout snapshot grouping, OR within a filter/AND across filters, clear and Escape/focus; keyboard, mouse and touch hold reorder with persisted order; reorder after scoring; native end-round and profile-return navigation.
- Cleanup check: continuing an imported existing-course draft without duplicate IDs, retaining an incomplete draft across Back/reopen, native course/player confirmation/cancellation/Undo, long-press tool-name help without executing, direct UDisc chooser, cancellation handler and retained review. The browser cancel handler was tested with dispatched cancellation events, not claimed as an operating-system picker dismissal.
- Final ordinary screens were visually inspected against native originals. Native controls/relationships were retained: overview-only bottom tabs, course editor, profile, contextual round settings, separate stepper cells, printed nine-hole scorecard blocks with local adjustment, date-stub history rows and anchored filters. GPS/maps/photo AI and ChatGPT connection remain outside the agreed web scope.
- The native Keep screen on control acquired a real browser Screen Wake Lock, toggled it off and on, then released it on return to Courses. This was an actual API grant/release check, not a mocked switch state.

Reproducible local verification scripts are in ignored `verification/web-parity/`: `owner-final.js`, `alignment-check.js`, `cleanup-check.js`. The durable final local comparison run is `web/final-1796376884216/` under the reference set, with a machine-readable result file. Earlier incomplete test runs are retained separately and are not the final result.

## Fullscreen and platform limits

One `Fullscreen` / `Exit fullscreen` action lives within an existing settings surface. No new menu is added solely for fullscreen. Actual entry and button exit succeeded; a real browser `document.exitFullscreen()` transition updated the menu's state. Course input value and selected text survived both transitions. A real iframe permission policy denying fullscreen produced an actionable failure while scores remained intact. No browser security flags or personal-browser settings were changed.

Headless Playwright's synthetic Escape key closed the open menu but did not exit browser fullscreen. Physical Escape/browser-chrome dismissal remains unverified; the implementation listens to actual `fullscreenchange`, and external exit state was verified through the real browser API. OS file-dialog dismissal is likewise unverified. Touch devices or browsers without Fullscreen/Screen Wake Lock support retain normal scoring and report the specific unsupported/denied action. Device transfers remain manual; no automatic phone sync, backend, proxy or auth project was added.

## Publication

Existing destination: https://ka2le.github.io/Ace-Card/ . The deployed revision and live smoke check are recorded in the local reference README after publication.

## 8 December 2026 reload recovery

An immediate reload between committing Done and its navigation could reopen an empty course-draft route. Startup now reconnects that route to the saved course, or returns to Courses if no target exists. Fifteen model contracts pass. Fresh isolated Chromium verifies immediate Done→reload, retained par edits and a deterministic durable stale-route reproduction at360×640, with no page errors. Existing incomplete drafts keep their original path.

