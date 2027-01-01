<p align="center">

## Android 0.1.4

Edit scores, recover cleared throws, compare players and review rounds with an updated course editor and more flexible scorebook imports.

[Download the latest release](https://github.com/ka2le/Ace-Card/releases/latest)

### Earlier release — 8 December 2026

Numbered hole ruler using Barlow Condensed ExtraLight, player score-history dots with direct hole navigation, compact four-player spacing, and the maintained UDisc import/gallery/scorebook workflow. See [verified 0.1.2 source and APK notes](RELEASE-2026-12-08.md).
  <img src="docs/images/ace-card.svg" width="112" alt="Ace Card icon">
</p>

<h1 align="center">Ace Card</h1>

<p align="center">Less tapping. More throwing.<br>A native Android scorecard for your next round of disc golf.</p>

<p align="center">
  <a href="https://github.com/ka2le/Ace-Card/releases/latest"><img alt="Download APK" src="https://img.shields.io/badge/Download-Android_APK-FFBF00?style=for-the-badge&logo=android&logoColor=141713"></a>
  <img alt="Requires Android 9 or newer" src="https://img.shields.io/badge/Android-9%2B-141713?style=for-the-badge">
  <img alt="Built with Kotlin and Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack_Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white">
</p>

Ace Card keeps the group, the hole and the score within easy reach. Start with your usual players, adjust from par, and move on together. Courses, rounds and player history stay on your phone, ready when reception disappears.

## Download and install

**[Download the latest Ace Card APK](https://github.com/ka2le/Ace-Card/releases/latest/download/Ace-Card.apk)** · [All releases and checksums](https://github.com/ka2le/Ace-Card/releases)

1. Download `Ace-Card.apk` on an Android phone running **Android 9 or later**.
2. Open the download. If Android asks, allow your browser or file manager to **install unknown apps**, then tap **Install**.
3. Open **Ace Card**, choose a course and tap **Start**.

For updates, install the new APK over the existing app to keep your rounds. Use **Settings → Export scorebook** to keep a portable copy before uninstalling. Uninstalling clears local data; Android backup and cloud sync are currently disabled. Published APKs use the project's existing development signing key, retained privately for update compatibility.

## A scorecard made for the course

- **Quick group scoring.** Everyone starts on par. Large minus/plus controls adjust throws; Next hole records the group together. Swipe between holes or jump from the scorecard.
- **A familiar group, every round.** Saved players, remembered rosters, drag ordering, player profiles and finished-round statistics.
- **Readable at a glance.** Big figures, soft hole colours and familiar rings and boxes for birdies, eagles and bogeys.
- **Editable scorecards.** Live totals, inline corrections, partial rounds, history and Undo for deletions. Finished rounds retain the layout they were played on.
- **Courses that fit your round.** Custom courses with 1–36 holes, individual pars, multiple layouts, favourites and optional nearby suggestions.
- **An offline local catalog.** Sixteen researched courses around Uppsala, Knivsta, Sigtuna and northern Stockholm, with published pars and selectable routes for Domarringen and Ultuna. [Course sources and layout details](COURSE_SOURCES.md).
- **Optional photo import.** Add course-sign or scorecard photos, connect through Continue with ChatGPT and explicitly ask Codex to read the course into an editable layout. Manual setup needs no account.

## A look inside

<p align="center">
  <img src="docs/images/courses.png" width="280" alt="Ace Card course list with selectable Domarringen and Ultuna layouts">
  &nbsp;&nbsp;
  <img src="docs/images/scorecard.png" width="280" alt="Live scorecard with player totals, hole pars and coloured score marks">
</p>

## Your first round

Choose a saved course and layout, or use **Add course** to create your own. Tap **Start**, choose the group, then adjust each player's score from par. Tap **Next hole** to record everyone's scores. Open **Scorecard** whenever you want to review totals or correct a throw; **Finish round** saves the completed card to History.

You can end early and keep a partial round, return to a round in progress, or edit saved scores later. See the [full user guide](docs/USER_GUIDE.md) for roster changes, layouts, course editing and scorecard behaviour.

## Offline use and permissions

Scoring, saved courses, the bundled catalog, profiles and history work offline. There is no cloud sync. Location is optional and used for nearby courses and course positioning. The map loads OpenStreetMap tiles over the internet.

Photo import is optional and needs internet and ChatGPT sign-in. Selected photos are sent only when you choose **Read course**; credentials are encrypted with Android Keystore. Live sign-in and image inference have not been verified end to end. Scores and custom courses are stored locally and are excluded from Android backup.

## Build from source

Built with **Kotlin**, **Jetpack Compose** and **Material 3**. Minimum SDK 28; compile/target SDK 36. Gradle 8.13 is included through the wrapper.

### Prerequisites

- JDK 21, with `JAVA_HOME` pointing to its installation.
- Android SDK, including Android 36 and platform tools.
- PowerShell for the build/install scripts, or Android Studio.

Clone the repository and configure your SDK using `ANDROID_HOME` or an untracked `local.properties` file containing `sdk.dir=PATH_TO_YOUR_ANDROID_SDK`. Android Studio can also configure this when opening the project.

```powershell
git clone https://github.com/ka2le/Ace-Card.git
Set-Location Ace-Card
.\build.ps1
```

The script runs the JVM tests and builds debug and optimized release APKs. The installable release is copied to `dist/Discgolf.apk`. A local development keystore is created in `.signing/` on the first build; keep it private and retain it for updates to your own builds. A self-built APK uses a different signing key from the downloadable release and cannot update an installation of that release.

```powershell
# Build just the debug APK for a quicker iteration
.\build.ps1 -SkipChecks

# Install the locally built APK to a selected ADB device
.\install.ps1 -Device YOUR_DEVICE_SERIAL
```

After the first build has created the local key, Android Studio can build the app directly. The package ID remains `dev.kalle.discgolf`, preserving compatibility with earlier local installations.

### Checks

`build.ps1` runs the JVM checks for scoring, persistence, course catalog migrations and researched layouts. Native instrumentation also lives in `app/src/androidTest`; use a dedicated emulator because those checks replace its app data with test fixtures. Historical device checks and their limits are recorded in [VERIFICATION.md](VERIFICATION.md).

## Credits

Typography uses **Barlow** and **Barlow Condensed** by the Barlow Project Authors, bundled under the [SIL Open Font License](app/src/main/assets/licenses/barlow-OFL.txt). Map data is credited to [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). Course data references and layout decisions are listed in [COURSE_SOURCES.md](COURSE_SOURCES.md).

Found a problem or have an idea? [Open an issue](https://github.com/ka2le/Ace-Card/issues).

## Latest update — 3 December 2026

Scorebook import/export and recovery, retained history context, and searchable course/player multiselect filters.

[Download the latest APK](https://github.com/ka2le/Ace-Card/releases/latest/download/Ace-Card.apk) · [Changes and verification](docs/RELEASE-2026-12-03.md)
