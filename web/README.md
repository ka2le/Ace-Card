# Ace Card for the web

A static GitHub Pages app. No build, account, API key, application server or runtime package download is required. All URLs are relative and navigation uses fragments, so it works under `/Ace-Card/`.

## Outcome contract

Play a real round with a saved group on a bundled or manually entered course; adjust from par, record the group together, revisit holes, correct the card, keep a partial round, resume it, finish it and find it in player history. Courses and layouts are editable in place. The Android app’s researched 16-course / 22-layout catalog, Barlow fonts, score symbols, amber disc and green actions supply the identity and data.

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

- Export / restore uses Android’s `acecard-scorebook`, version 1 JSON archive. It retains the full book, optional course draft, note and up to four embedded draft JPEGs. Restore validates first and displays a replacement review; apply is explicit. Export validates its own snapshot. Limit: 24 MB, 4 MB per photo. Archives are unencrypted.
- UDisc import implements the current Android `UDiscCsv.kt` contract: UTF-8 / BOM, quoted comma or semicolon CSV, 1–36 consecutive hole columns, per-hole pars or a unique verified matching layout, strict totals, partial/null scores, name matching and review before merge. Limits: 8 MB and 50,000 rows. Failed groups leave no orphan courses or players.
- Imported round IDs use the same Java name-based UUID (MD5) over normalized source course, layout and canonical start date. Reimport skips these IDs even after score corrections. Identical source names and start times cannot distinguish separate cards. Local date/times use the browser timezone, as Android uses its device timezone.
- Replacement and destructive local actions offer Undo until the next successful scorebook edit. Export/import is manual between devices. The website preserves imported Android draft photos for re-export; it does not read them with AI.

## Browser behavior

`Screen / Fullscreen` explains touch and keyboard use, requests fullscreen directly, and tracks actual `fullscreenchange` events, including Esc. Unsupported browsers retain normal scoring. Layout reflows with window / orientation changes; scoring and input drafts are independent of viewport size. A manifest supports browsers that offer home-screen installation.

After the first successful online load, a service worker caches only the app shell at its own project path. It neither intercepts other Pages projects nor deletes their caches. Updates use network-first retrieval, with cached files as an offline fallback. Browser offline/storage support varies.

## Intentionally omitted

Location suggestions, map UI and photo / ChatGPT AI are outside this web pass. No server, worker backend, proxy or embedded secret is used. Core manual course entry and scoring work without these capabilities. There is no automatic cloud sync or background Android integration.

The bundled catalog comes from `app/src/main/java/dev/kalle/discgolf/CourseCatalog.kt`; course attribution is retained in each course’s options. Fonts are bundled under `assets/barlow-OFL.txt`.

See [VERIFICATION.md](VERIFICATION.md) for the actual checks and their limits.
