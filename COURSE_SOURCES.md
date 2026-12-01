# Uppsala-area course catalog

## Multiple layouts — 30 November 2026

Domarringen and Ultuna now each appear once, with four selectable layouts sharing their course name, location, star and ordering. Each menu option shows its hole count and total par. Selecting a layout changes the preview and the next round; active and historical scorecards retain their own selected layout. The editor supports additional layouts under the same course.

| Course | Layout | Holes | Par |
| --- | --- | --- | --- |
| Domarringen | Grön Slinga | 9 | 27 |
| Domarringen | Svart Slinga | 9 | 27 |
| Domarringen | Grön + Röbo | 18 | 55 |
| Domarringen | Svart + Röbo | 18 | 55 |
| Ultuna | Originalslingan | 18 | 57 |
| Ultuna | Tävlingsslingan | 18 | 58 |
| Ultuna | Originalslingan + X | 20 | 63 |
| Ultuna | Tävlingsslingan + X | 20 | 64 |

Domarringen's [2025 caddie book](https://www-static.uppsalafrisbee.se/wp-content/uploads/2026/03/CADDIEBOOK_DOMARRINGEN_2025-1.pdf) verifies nine par-3 holes for both regular routes (not the alternative X baskets). The combined routes play Domarringen 1–9 followed by Röbo 9, then Röbo 1–8, as specified by [the club's combined-route event instructions](https://discgolfmetrix.com/2364637). Röbo 5 is par 4, so it becomes hole 15 in the combined scorecard; all other holes are par 3. Röbo's current [club course page](https://www.uppsalafrisbee.se/robo/) and its 2026 caddie book supply those pars.

Ultuna's [June 2026 caddie book](https://www-static.uppsalafrisbee.se/wp-content/uploads/2026/06/CADDIE-BOOK_ULTUNA_2026_JUNI.pdf) supplies both routes, with X1 and X2 inserted after hole 14. Original has par 4 on 3, 6 and 14; competition has par 4 on 2, 5, 10 and 14. All remaining holes, including X1/X2, are par 3. The app numbers the 20 played holes sequentially, so X1/X2 become 15/16 and the original 15–18 become 17–20. A separate extraction of the caddie-book pars is retained in `app/src/test/resources/course-layouts-2026-11-30.json`.

Existing installs gain missing layout IDs without replacing selected names, pars, stars, order, drafts or saved scorecards. Catalog migration remains idempotent and respects deleted courses.

Researched 29 November 2026. Bundled offline in `CourseCatalog.kt`: 16 courses, covering Uppsala and roughly 50 km around it, with Järva in northern Stockholm as a small extension (about 53 km straight-line). Coordinates come from operator map links, DiscGolfPark map markers, PDGA first-tee locations, and UDisc's course location for Sollentuna. Distances are straight-line, not driving distances.

| Course | Layout / holes | Pars | Source |
| --- | --- | --- | --- |
| Domarringen | Grön slinga, 9 | 3 3 3 3 3 3 3 3 3 | [Club and 2025 course map](https://www.uppsalafrisbee.se/domarringen/) |
| Röbo | Standard, 9 | 3 3 3 3 4 3 3 3 3 | [Club and 2026 course map](https://www.uppsalafrisbee.se/robo/) |
| Kristallen | Orange slinga, 9 | 3 3 3 3 4 3 3 3 4 | [Club and 2025 course map](https://www.uppsalafrisbee.se/arsta/) |
| Rosendal | Standard, 9 | 3 3 3 3 3 3 4 3 3 | [Club course map](https://www.uppsalafrisbee.se/rosendal/) |
| Malmaskolan | Standard, 6 | 3 3 3 3 3 3 | [Club course map](https://www.uppsalafrisbee.se/malma/) |
| Gipen | Standard, 9 | 3 3 3 3 3 3 3 3 3 | [Club course map](https://www.uppsalafrisbee.se/gipen/) |
| Ultuna | Original 18, without optional X1/X2 | 3 3 4 3 3 4 3 3 3 3 3 3 3 4 3 3 3 3 | [Club, June 2026 map](https://www.uppsalafrisbee.se/ultuna/) |
| Sandviksbadet | Standard, 9 | 3 3 3 3 3 3 3 3 3 | [Club course map](https://www.uppsalafrisbee.se/sandviksbadet/) |
| Knivsta Discgolfpark | Standard, 9 | 3 3 4 3 3 3 3 3 3 | [Municipality and course sign](https://knivsta.se/uppleva-och-gora/idrott-och-motion/discgolf) |
| Sigtuna DiscGolfPark | Main, 9 | 3 3 3 3 3 3 3 3 3 (27) | [Designer course sign](https://www.discgolfpark.com/course/sigtuna-discgolfpark/), [UDisc scorecard](https://udisc.com/courses/sigtuna-discgolfpark-b4P0) |
| Bålsta Frisbeegolfbana | Blue 2024, 18 | 3 3 3 3 3 3 3 4 3 · 4 5 4 3 3 3 4 3 3 (60) | [Published Blue 2024 scorecard](https://udisc.com/courses/balsta-frisbeegolfbana-msQ8) |
| Bro Discgolfbana | Bro Main, 18 | 3 3 4 3 4 3 3 3 5 · 5 3 4 3 3 3 3 3 3 (61) | [Published Bro Main scorecard](https://udisc.com/courses/bro-discgolf-XRUA) |
| Upplands Väsby DiscGolfPark | Smedby, 9 | 3 3 3 3 3 3 3 3 3 | [Designer course map](https://www.discgolfpark.com/sv/course/upplands-vasby-discgolfpark/) |
| Ängsjö MultiGolfPark | Main with 5a, 9 | 3 3 3 3 3 3 3 3 3 (27) | [Designer sign](https://www.discgolfpark.com/course/angsjo-multigolfpark/), [café map](https://lakelifestockholm.com/discgolfbana/), [UDisc scorecard](https://udisc.com/courses/aengsjoe-multi-golf-park-0zGg) |
| Sollentuna Discgolfbana | Main, 18 | 3 3 3 4 3 3 3 3 3 · 3 3 3 3 3 3 3 3 5 (57) | [Published Main scorecard](https://udisc.com/courses/sollentuna-discgolfbana-3MGR) |
| Järva Discgolf Park | Main 1–18, Short Tees | 3 3 3 3 3 3 3 3 3 · 3 4 3 3 3 3 3 4 3 (56) | [Published short-tee scorecard](https://udisc.com/courses/jaerva-discgolf-park-xgc5), [operator’s 2026 map](https://jarvadiscgolfpark.com/bankarta/) |

The old five-hole Gränbyparken course is excluded: [the club reports it dismantled in 2023](https://www.uppsalafrisbee.se/banor/granbyparken/). Its replacement multi-disc park has not been verified here. Järva's current operator map covers 27 holes. This catalog entry specifically uses Main 1–18 with short tees; the additional nine holes are not part of that scorecard. Layouts and access can change; each catalog course links to its source in the editor.

All 16 catalog layouts now have verified published per-hole pars. Sigtuna and Ängsjö were checked against the designer/operator course-sign images, and all six formerly incomplete courses were checked against their named UDisc scorecards. The app no longer ships a placeholder layout for any of these courses. Custom unverified layouts still require **Use these pars** before starting.

Catalog migration adds unseen IDs once, preserving existing names/layouts/order, drafts and scores. A matching normalized course name suppresses a duplicate catalog entry. Catalog IDs remain recorded after deletion, preventing reinstatement on relaunch. Catalog courses never overwrite user revisions. A later verified-par update upgrades only the six original unverified par-3 placeholders with their original hole count, layout and source. Names, stars, coordinates and order are kept. Matching untouched drafts upgrade too; edited drafts, changed pars/layouts/sources, reviewed layouts, and courses referenced by an active or saved round are preserved.

The active course comes first. Created, starred, played (including partial history), active, and accurately located courses within 1,000 m appear above **Explore courses**. The location radius does not grow with reported uncertainty; missing coordinates, absent fixes and accuracy worse than 1,000 m do not promote courses. A new location request clears the old fix. The remaining catalog stays below the divider. Both groups retain their saved order and support reordering within the group. Search filters the same list by course, area and layout; Add course stays above the catalog.


## Follow-up verification of the six layouts

All sources were retrieved on 29 November 2026. Exact live per-hole tables were saved under `verification/course-pars/`; an independent extraction becomes `app/src/test/resources/course-layouts-2026-11-29.json`, against which the catalog is checked. This also checks that the full ordered pars sum to the source total.

- **Sigtuna:** The designer’s `DiscGolfPark_Infoboard_Sigtuna2.jpg` shows nine par-3 holes, total 27. UDisc’s Main scorecard agrees.
- **Ängsjö:** Both the designer’s `Angsjo-MGP-1200x800.png` and the café’s full course sign show nine par-3 holes using 5a, total 27. The six-hole multigolf/5b route is a different layout and is excluded.
- **Bålsta:** Use Blue 2024, not Green 2024 or older tournament layouts. In particular, holes 8/10/12/16 are par 4 and hole 11 is par 5, total 60. The exact named layout and all 18 per-hole values come from the published UDisc table.
- **Bro:** Use Bro Main 18 Hål, not Pro or the nine-hole route. Holes 3/5/12 are par 4 and 9/10 are par 5, total 61.
- **Sollentuna:** Main has par 4 on hole 4 and par 5 on hole 18; all others are par 3, total 57.
- **Järva:** The live Main 1–18 Short Tees table shows par 4 on 11 and 17 and par 3 elsewhere, total 56. An older cached caddie-book overview reports 58, so it was not used in place of the complete live per-hole table. The operator’s [30 March 2026 update](https://jarvadiscgolfpark.com/banandringar/) confirms new holes 11 (par 4) and 15 (par 3). Its [2026 basket schedule](https://jarvadiscgolfpark.com/korgplacering/) changes between green, blue and yellow positions; yellow/winter is listed from 29 October. The named short-tee layout is the researched choice, not a claim that every tee, pin position or winter routing has these same pars. Check the source/signs if playing a different setup.
