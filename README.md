# yoreader

An Android RSS reader with a dark UI, user-managed source groups, text-to-speech
reading (15 languages, as the phone's voices allow), and a one-tap "clean up" that
turns a cluttered web page into readable article text.

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1-list.png" width="200" alt="Article list of a group">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2-reader.png" width="200" alt="A cleaned-up article in the reader">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3-aloud.png" width="200" alt="Reading aloud: the current paragraph is highlighted, controls and minutes left at the bottom">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4-options.png" width="200" alt="Options: text size and read-aloud languages">
</p>

## Install

Needs an Android phone with Android 8.0 or newer.

1. On the phone, download
   **[yoreader-0.20.2.apk](https://github.com/jorgonzalez/yoreader/raw/main/releases/yoreader-0.20.2.apk)**.
2. Open the downloaded file. Android asks to allow installing apps from that
   source (the browser or Files app): allow it, go back and tap **Install**.
3. Open yoreader and add a source: the menu (☰) → **Add source**, then a site or
   feed address.

To update, install a newer APK the same way; your sources and articles are kept.
What's in each version: [CHANGELOG.md](CHANGELOG.md). All versions are in
[releases/](releases/).

SHA-256 of `yoreader-0.20.2.apk`:

```
ff0fc484a858bfc87690d04706819aa8611f914a224ad5ca6f61d50ca63219e9
```

To check a download, compare it with the output of `shasum -a 256 yoreader-0.20.2.apk`
(macOS), `sha256sum yoreader-0.20.2.apk` (Linux) or
`Get-FileHash yoreader-0.20.2.apk` (Windows PowerShell).

## Features

- **Dark only.** One dark Material 3 scheme, no light theme.
- **Groups.** Sources can be in any number of groups; groups can be created,
  renamed and deleted.
- **Read aloud.** Android `TextToSpeech` in Czech, Dutch, English, Finnish, French,
  German, Italian, Polish, Portuguese (Brazil and Portugal), Romanian, Slovak,
  Spanish, Swedish and Turkish (those with a voice on the phone, chosen in
  Options), language detected per article, with a speed
  control; the paragraph being read is highlighted and kept in view, and the
  minutes left are shown; keeps reading with the screen off, with controls in the
  notification panel and on the lock screen.
- **Clean up.** Main-content extraction for any article or page you open, in the
  spirit of trafilatura, using Readability4J.
- **Sharing.** Share a link to any app, or over Nostr with a comment, and follow
  what other people share.
- **Desktop page.** Read the same articles in a browser on your computer
  (Chrome, Edge or Brave), with read and saved kept the same on both, through a
  sync file in Google Drive. No server and no account: see [Desktop page](#desktop-page).

## Stack

Kotlin, Jetpack Compose (Material 3), Navigation Compose, Room (KSP),
Coroutines/Flow, OkHttp, WorkManager, Readability4J + jsoup, androidx.media
(media session).

## Current state

Everything below works and is in version 0.20.3.

- **Lists:** Latest (start screen: the newest 20 unread, unsaved articles; tap Home
  again to jump to the top), Saved for later, All articles, each group and each
  source; unread only by default, pull to refresh, mark all read. Swipe left to
  toggle read, right to save, with Undo.
- **Search:** sources and articles, ignoring case and accents ("camion" finds "camión").
- **Reader:** the article styled for the dark theme. Buttons to read aloud, clean up,
  save, share, mark unread and open in the browser; tap the headline (↗) to open the
  original page in the app. **Double tap** cleans up, and again switches between the
  cleaned and the feed version.
- **In-app pages:** links and original pages open inside the app (a small browser)
  with Read aloud, Clean up, Share and Open in browser. From Brave, Chrome or any
  app, **Share → yoreader → Clean up / Read aloud** opens a page there, in the
  yoreader that is already open.
- **Clean up:** keeps just the article (Readability4J + jsoup), dropping menus,
  cookie notices, consent dialogs, small ad boxes and ad networks' boxes in the text,
  related-links boxes, app promos,
  audio/video players, login windows, author bios, the site's teasers for its own
  other stories, and the next stories some sites load below the article. Sites that block apps are cleaned from an
  invisible browser view instead. The page's subtitle is kept above the text, and the
  whole headline is the title. A podcast or radio episode's page shows the episode's
  title, summary and a link to the audio.
  Subscriber-only articles show the part anyone can read, or all of it on sites that open
  it once the page loads (abc.es) or send the whole text with the page (elpais.com).
  Subscribers who log in on the original page and clean it up there get the whole article.
- **Read aloud:** 15 languages (those with a voice on the phone, chosen in Options),
  detected per article, with a speed per language. The
  paragraph being read is highlighted and followed, and the minutes left are shown. Keeps reading with the screen
  off, with controls on the lock screen and headset, car and watch buttons. The app
  plays the speech itself as one continuous stream, so first words aren't cut.
  Quoted words are read in a slightly higher voice, with a short pause around them.
  Blanks and lines drawn with underscores ("____") aren't read out.
  Units like "kWh" are said in words, well-known Italian names ("Giorgia") the Italian
  way in Spanish and German, Spanish acronyms that read like a word ("PAC", "UCO", "CSIC")
  as one, and titles like "Sra." in full, with no pause after them.
  A first letter in brackets ("[T]he") is read as part of its word, and the Roman
  numerals of centuries ("siglos IX y X", "IX century") as numbers in Spanish and English.
  "AI" and "IA" are always spelled.
  If the phone's voice stops answering, reading stops after 20 seconds and says so.
  Tap a paragraph to read aloud from it (or to jump there while listening).
- **Sharing:** Share sends the title and link to any app (WhatsApp, Signal, email…).
  With a Nostr key (Options → Nostr), **Share on Nostr** publishes the link with an
  optional comment; add someone's npub as a source to read what they share. Relays
  can be edited and tested.
- **Sources and groups:** add by site or feed address (the feed is found
  automatically), rename, regroup, delete; a source can be in many groups. OPML
  import and export. RSS 2.0, RSS 1.0 and Atom, refreshed about hourly in the
  background.
- **Options:** text size, read-aloud languages, the desktop sync file, when read
  articles are removed (90 days by default; saved and unread ones are kept), Nostr
  key and relays, and About.
- **Desktop page:** read and save on a computer, synced through a file in Google
  Drive, with no server: see [Desktop page](#desktop-page).
- **Tests:** 149 unit tests (`./gradlew :app:testDebugUnitTest`) and 19 for the
  desktop page (`node --test web/test/`).

## Desktop page

Read on a computer what the phone downloads, with the same articles read and saved
on both. The phone does the downloading (as always); the computer reads a file the
phone keeps up to date, so there's no server and nothing to sign in to.

1. **Phone:** Options → Desktop → **Create sync file**, and save it in Google Drive
   (any storage app in the file picker works, e.g. Dropbox).
2. **Computer:** install Google Drive for desktop, so the file is also in a folder on
   the computer.
3. Open [jorgonzalez.github.io/yoreader](https://jorgonzalez.github.io/yoreader/) in
   Chrome, Edge or Brave and choose that file. The page runs in the browser only: it
   reads and writes the file on your computer, and your articles never go to GitHub.
   It can also be opened from a copy of `web/` served locally.

If the phone and the page save the file at the same moment, Google Drive sometimes
splits it into a copy ("yoreader-sync 2.json"), and the phone keeps saving the copy.
The page then warns that the phone hasn't updated the file for 12 hours: on the phone,
choose the right file again in Options → Desktop.

![The desktop page: groups and sources, the article list and the article](docs/screenshots/desktop-page.png)

**Brave** turns off the feature the page needs (the File System Access API) by
default: open `brave://flags/#file-system-access-api`, set it to Enabled, and restart.

What you read on the computer reaches the phone when yoreader is opened there (or
at its next background refresh); what you read on the phone reaches the computer
when you leave the app, plus however long Google Drive takes to copy the file. Read
articles are in the file for 7 days without their text (use "Open original").

**Mark all read** (top of the list, in Unread, a group or a source) marks every
unread article in that list as read, here and on the phone at its next sync.

**+ Add source** (under Sources) takes a feed or website address and, optionally,
groups. The phone adds it, like a source added on the phone, the next time it reads
the file; until then it shows as "waiting". To remove a source, open it and press
**Remove source**: the phone removes it with its articles at its next sync (it's
crossed out until then). A source whose last refresh failed has a
⚠ next to it (hover for the reason).

## Open the project

1. Open this folder in Android Studio (Ladybug or newer).
2. Gradle 8.9 needs JDK 17 or 21 (not 25). In Android Studio set
   Settings > Build Tools > Gradle > Gradle JDK; on the command line set `JAVA_HOME`.
3. Sync and run the `app` configuration, or `./gradlew :app:assembleDebug`.
4. Tests: `./gradlew :app:testDebugUnitTest` (app) and `node --test web/test/*.test.js`
   (desktop page).

## Versions

`versionName` in `app/build.gradle.kts` (`defaultConfig`) is the version (raise it
and add a `CHANGELOG.md` entry when something notable is ready). The build number,
`versionCode`, is set next to it at each release: major * 10000 + minor * 100 +
patch (0.20.3 is 2003). Both are written as plain values so F-Droid can read them.
Each build embeds its commit id (`-dirty` if built with uncommitted changes); the
side menu shows all three, e.g. `yoreader 0.20.3 · build 2003 · b6a79a3`.

The store listing (title, descriptions, icon, screenshots and a changelog per build
number) is in `fastlane/metadata/android/en-US/`, the layout F-Droid reads.

## Publishing a release

Release APKs are signed with the yoreader key, kept outside the repository. Its
properties file (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) is named in
the git-ignored `local.properties`:

```
yoreader.signing.properties=/path/to/apk-keys/yoreader-release.properties
```

Keep the key and its password backed up: an app signed with a different key can't
update an installed yoreader. To publish:

1. Raise `versionName` and `versionCode` in `app/build.gradle.kts`, add a
   `CHANGELOG.md` entry, and a short one in
   `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` (500 characters at most).
2. Commit ("Version <version>"), so the build carries a clean commit id.
3. `./gradlew clean assembleRelease` → `app/build/outputs/apk/release/yoreader-<version>.apk`.
   Builds are reproducible: a clean build of the same commit gives the same APK,
   apart from the signature (F-Droid can check this and ship our signed APK).
4. Copy it to `releases/`; update the Download link and the SHA-256 above
   (`shasum -a 256 releases/yoreader-<version>.apk`); commit and push.
5. Tag the "Version" commit of step 2, the one the APK was built from, and push the tag:
   `git tag -a v<version> -m "yoreader <version>" <commit> && git push origin v<version>`.

## Roadmap

1. **Sources and groups** - done, except reordering groups.
2. **Feed fetching** - done.
3. **Article lists and reader** - done.
4. **Clean up** - done.
5. **Read aloud** - done, including headset buttons. Possible later: speed changes
   without repeating the sentence, and following by sentence or word instead of by
   paragraph.
6. **Desktop page** - done.
7. **Polish** - OPML, search and Options done; offline reading to do.
8. **Sharing** - done: to any app, and over Nostr (share with a comment, follow
   people's shares). Possible later: private shares, sharing from the desktop page.

## Layout

```
app/src/main/java/com/yoreader/app/
  YoReaderApp.kt        Application, holds the database
  MainActivity.kt       Edge-to-edge dark activity
  data/                 Room entities, DAOs, database
  fetch/                Feed download, parsing, background refresh
  ui/                   Compose screens
  clean/                Clean up (main-content extraction)
  sync/                 Desktop sync file (read/write, merge, background work)
  settings/             Options stored on the phone (SharedPreferences)
  nostr/                Nostr keys, relays, sharing and following people
  tts/                  Read aloud
  ui/shell/             Bottom bar, side drawer, now-playing bar
  ui/articles/          Article lists and swipeable rows
  ui/search/            Search
  ui/reader/            Article reader
  ui/options/           Options screen
  ui/theme/             Dark color scheme
sync/                   Sync file format (README) and the sample both test suites read
web/                    Desktop page (index.html, app.js, sync.js, style.css; tests in web/test)
```
