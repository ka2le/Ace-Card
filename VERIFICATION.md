# Verification — 28 November 2026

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
