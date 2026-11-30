# yoreader

An Android RSS reader with a dark UI, user-managed source groups, text-to-speech
reading (15 languages, as the phone's voices allow), and a one-tap "clean up" that
turns a cluttered web page into readable article text.

<p>
  <img src="docs/screenshots/phone-list.png" width="200" alt="Article list of a group">
  <img src="docs/screenshots/phone-reader.png" width="200" alt="A cleaned-up article in the reader">
  <img src="docs/screenshots/phone-aloud.png" width="200" alt="Reading aloud: the current paragraph is highlighted, controls at the bottom">
  <img src="docs/screenshots/phone-options.png" width="200" alt="Options: text size and read-aloud languages">
</p>

## Download

**[yoreader-0.13.2.apk](https://github.com/jorgonzalez/yoreader/raw/main/releases/yoreader-0.13.2.apk)**
(Android 8.0 or newer). Open it on the phone and allow installing from that source
when asked. What's in each version: [CHANGELOG.md](CHANGELOG.md). All versions are
in [releases/](releases/).

SHA-256 of `yoreader-0.13.2.apk`:

```
ce8f6dcfcd81477792c3b739bca1d67588d0779e0e329831fd1e6e78346ddf21
```

To check a download, compare it with the output of `shasum -a 256 yoreader-0.13.2.apk`
(macOS), `sha256sum yoreader-0.13.2.apk` (Linux) or
`Get-FileHash yoreader-0.13.2.apk` (Windows PowerShell).

## Features

- **Dark only.** One dark Material 3 scheme, no light theme.
- **Groups.** Sources can be in any number of groups; groups can be created,
  renamed and deleted.
- **Read aloud.** Android `TextToSpeech` in Czech, Dutch, English, Finnish, French,
  German, Italian, Polish, Portuguese (Brazil and Portugal), Romanian, Slovak,
  Spanish, Swedish and Turkish (those with a voice on the phone, chosen in
  Options), language detected per article, with a language switch and speed control; the paragraph being read is
  highlighted and kept in view; keeps reading with the screen off, with controls
  in the notification panel and on the lock screen.
- **Clean up.** Main-content extraction for any article or page you open, in the
  spirit of trafilatura, using Readability4J.
- **Laptop page.** Read the same articles in a browser on your computer
  (Chrome, Edge or Brave), with read and saved kept the same on both, through a
  sync file in Google Drive. No server and no account: see [Laptop page](#laptop-page).

## Stack

Kotlin, Jetpack Compose (Material 3), Navigation Compose, Room (KSP),
Coroutines/Flow, OkHttp, WorkManager, Readability4J + jsoup, androidx.media
(media session).

## Current state

Everything below works and is in version 0.14.0 unless marked otherwise.

- Gradle project (Kotlin DSL, version catalog), minSdk 26, targetSdk 35
- Room data model: `Feed`, `FeedGroup`, `FeedGroupCrossRef` (many-to-many),
  `Article`, plus DAOs and `AppDatabase` (schema v6, with migrations from v1)
- **Layout:** an always-visible bottom bar (menu, saved, latest, search; each closes
  the side menu) and a side menu opened from the menu icon: All articles; groups
  with unread counts, each expandable to "All in <group>" and its sources with
  their unread counts; new group; manage sources; an "Add source" button at the
  bottom, with the version and build below it.
- **Latest** (start screen): the newest 20 unread articles that aren't saved, from
  all sources. Pull to refresh. Tapping the home icon while Latest is open scrolls
  back to the top of the list.
- **Swipes** on any article list: left toggles read, right toggles "saved for
  later" (a second right swipe un-saves). The card must move at least 20% of its
  width. It springs back showing its new state, and if it no longer belongs in the
  list it stays for 2 seconds, then fades out. Undo in the
  snackbar puts it back. An article you open from such a list (it becomes read)
  is still there, shown as read, when you come back, and leaves 2 seconds later.
  A fading row can still be swiped: save it, or mark it unread to keep it.
- **Saved for later**: saved articles (stored in `Article.isStarred`).
- **Articles** (all, one group, or one source): newest first, unread only by
  default (an "All" chip shows read ones too), the number of listed articles in a
  circle next to the chips, pull to refresh, mark all as read. A group also has
  "Add source" (a URL that is already a source elsewhere is just linked to the
  group) and "Edit group" (rename, delete, add or remove sources).
- **Search**: sources (title, URL) and articles (title, summary, text), with saved
  matches listed separately. Ignores case and accents ("camion" finds "camión"),
  using `Article.searchText`, a folded plain-text copy.
- **Reader**: the article in a WebView styled for the dark theme (JavaScript off);
  opening marks it read, and a headline repeated at the top of the content is
  dropped. Top bar: read aloud, clean up, save for later, share (title and link, to any
  app: WhatsApp, Signal, email...), mark unread (and read again; full envelope =
  unread, hollow = read), open original
  page (in the app), open in browser; once cleaned, a menu adds switch between
  cleaned and feed version, and clean up again. **Double tap** the article to clean it up, and again to switch between
  the cleaned and the feed's version (a link tap waits a moment to tell the two apart).
- **Links open in the app** (`ui/reader/WebPageScreen`): "Open original page" and links in
  articles open an in-app page (a small browser: JavaScript on, links followed,
  Back goes back, plain http allowed). Its top bar has Read aloud (cleans the page
  first if needed), Clean up (toggles cleaned/original), Share and Open in browser.
  Double tap the page does the same as Clean up.
  Clean up uses the page as already loaded (no second download), so it also works on
  sites that block apps but let browsers in (e.g. Akamai's "Access Denied").
  Cleaned pages opened this way are kept in memory only, not stored.
- **Send pages from other apps** (`ui/reader/SharedLink`): in a browser such as Brave or
  Chrome, Share → yoreader offers **Clean up** and **Read aloud**. The link opens in the
  in-app page, which cleans it up (or cleans it and starts reading) once it has loaded.
  Works with any app that shares a link as text; the page isn't added to the library.
- **Clean up** (`clean/ArticleCleaner`): downloads the article's page and keeps only
  the article with Readability4J + jsoup. Stored as `cleanedHtml` (shown in the
  reader) and `cleanedText` (paragraphs, used for listening and search). Some sites
  refuse non-browser requests (HTTP 403, e.g. Slashdot or elEconomista, or
  Cloudflare's browser check): then the page is loaded in an invisible browser view
  (`clean/BrowserCleaner`) and cleaned from there, a few seconds slower. If that
  fails too, or the page is a paywall, the reader says why it couldn't clean.
- **Read aloud** (`tts/`): Android TextToSpeech, one app-wide `ArticleSpeaker`.
  Reads the version on screen (cleaned if shown), title first, in chunks the engine
  accepts. **Languages**: Options lists the 15 supported languages that have a
  voice installed on the phone (`tts/TtsLanguages`, checked against the engine's
  installed voices), alphabetically, each with a switch; Spanish and English are on
  by default. Language per article from its text, among the ones turned on
  (`tts/LanguageGuess`: common function words of each language, plus letters only
  one of the languages turned on uses, e.g. ñ when it's just Spanish and English;
  Portuguese picks Brazil or Portugal from spellings like você/fato vs
  facto/equipa), falling back to the feed's declared language (often wrong: many
  Spanish blogs declare en-US). A "now playing" bar above the bottom bar shows
  progress, a language button (a tap swaps two languages, a list with more;
  remembered per source: feed, or website for in-app pages), speed − / + (0.5× to 3×,
  remembered per language, as some voices need to go faster than others), pause/resume and stop on every screen. Speed changes and
  pause/resume continue from the start of the sentence being read (or the current
  word in a very long sentence), using the engine's word-position callbacks.
  **Playback** (`tts/SpeechAudio`): the engine writes the speech to files a couple of
  pieces ahead (a few sentences each, the first one short so the voice starts soon),
  and the app plays them itself as one continuous audio stream, with a quarter second
  of silence before the first and a short one between pieces. The sound never stops
  between paragraphs, so the output (Bluetooth especially) never has to wake up again
  and first words aren't clipped. The word being heard comes from the engine's word
  marks matched to the stream's play position (`tts/SpeechMarks`, `tts/Wav`).
  The speech engine is shut down a minute after reading stops or pauses (it runs
  at high priority and costs battery) and starts again in under a second.
  **Following the text**: in the reader (and in cleaned pages opened from links)
  the paragraph being read is highlighted and kept in view, scrolling smoothly;
  long paragraphs scroll along as they're read. Scrolling by hand stops
  following; a Follow button brings it back. The page and the text read aloud
  come from one pass over the article HTML (`Html.readable`), which numbers the
  paragraphs on screen and strips the article's own scripts, so the reader can
  run its small follow script safely.
  **With the screen off** (`tts/ReadAloudService`): while reading, a foreground
  media service keeps the app running and shows a media card in the notification
  panel and on the lock screen (title, Pause/Resume, Stop). Reading pauses for
  calls and other audio (continuing after short interruptions) and when headphones
  are unplugged; swiping yoreader away from recent apps stops it. Android 13+ asks
  for notification permission the first time you listen. Headset, earbud, car and
  watch play/pause buttons control reading (Android sends them to the app that plays
  the sound, which is now yoreader itself).
- **Sources** (Manage sources): add by URL (optionally into groups); tap a source
  for its articles; its menu renames it (e.g. a Nostr npub to the person's name),
  changes groups, refreshes, or deletes. Each source
  shows when it was last updated, unread/total articles, or the last error. The
  top bar's menu exports all sources and groups to an OPML file, or imports one
  (from any reader): groups become OPML folders; import only adds (new feeds are
  fetched, missing groups created, existing feeds just joined to the file's
  groups).
- **Feed fetching** (`fetch/`):
  - `FeedParser`: RSS 2.0, RSS 1.0 (RDF) and Atom, on Android's XmlPullParser.
    Handles `content:encoded`, Atom xhtml content, relative links, undeclared
    HTML entities, and untitled items.
  - `FeedDates`: lenient RFC 822 / ISO 8601 parsing, including Spanish month names.
  - `FeedFetcher`: OkHttp with conditional GET (ETag / Last-Modified), a 10 MB cap,
    and feed autodiscovery, so a site URL like `xkcd.com` finds `xkcd.com/atom.xml`.
  - `FeedRefresher`: stores new articles (deduped by `(feedId, guid)` so read state
    survives), replaces the placeholder title with the feed's own, records errors.
    Fetches up to 4 feeds at once.
  - `RefreshWorker` / `RefreshScheduler`: WorkManager. Every feed is refreshed
    about hourly when online and the battery isn't low; a newly added source is
    fetched immediately; manual refresh from the top bar.
- **Options** (side menu, below Manage sources): article text size (80% to
  150% in 5% steps, for article lists and the reader, with a live preview; body text grows fully, the headline half as much,
  and changing it doesn't reload the page), read-aloud languages (those turned on
  are listed; the others with a voice on the phone are under "More languages", a
  drop-down), the laptop sync file, when read articles are removed
  (30/60/90/180 days, 1 year or never; 90 by default; counted from the latest of the
  article's date, when it was read and when it was un-saved; saved and unread
  articles are always kept), and About (version, GitHub link, license). Removed articles
  are remembered per feed (`removed_articles`), so a refresh doesn't bring them
  back while the feed still lists them. Clean-up runs at start-up, when the
  setting changes, and after each background refresh of all feeds.
- **Laptop sync** (`sync/`, Options → Laptop): the phone keeps a sync file chosen
  with Android's file picker (e.g. in Google Drive) with its feeds, groups, unread
  and saved articles (with their text) and the ones read in the last 7 days, and
  takes the read/saved changes made on the laptop page. Each change carries its
  time (`readChangedAt`/`starredChangedAt`), and the newest wins. Syncs when the app
  is opened, when it's left (as background work, so it can finish), after each
  background refresh, and with "Sync now". A sync with nothing new costs a few
  milliseconds: the phone only reads the first bytes of the file and a short summary
  of the database.
- **Laptop page** (`web/`, plain HTML/CSS/JS, no build step): unread, saved,
  recently read, groups and sources with unread counts (sources without unread
  articles are hidden, "Show all sources" lists them); the article in a sandboxed
  frame styled like the reader; mark read/unread and save; mark all read (Unread, a
  group or a source); keys j/k, m, s, o, Shift+A; add a
  source (feed or website address, or a Nostr npub to follow someone; optional
  groups) or remove one, which the phone
  then does. Format
  of the file shared with the phone: [`sync/README.md`](sync/README.md).
- **Nostr key** (Options → Nostr, `nostr/`): the start of sharing articles with
  others over Nostr. Create a key or use an existing one (nsec), copy or share the
  public key (npub), back up the private one, remove it. The private key is kept
  encrypted with an Android Keystore key and left out of Android backups. Keys use
  secp256k1 through ACINQ's secp256k1-kmp (libsecp256k1); npub/nsec are NIP-19.
  The Nostr client (`NostrEvent`, `NostrRelay`, `NostrClient`) signs and checks
  events (NIP-01), publishes to and reads from relay.damus.io, nos.lol and
  relay.primal.net over WebSockets (one short connection per job), and drops
  duplicates and events whose id or signature don't check out. Options → Nostr →
  Relays → Test shows which relays answer. **Share on Nostr** (Share in the reader
  and in the in-app page, once there's a key; the in-app page shares the page on screen,
  including links followed from an article and pages sent from another app): an optional comment, published as a NIP-B0 web bookmark
  (kind 39701, "d" = the link without https:// or tracking parameters, so sharing
  again replaces it), and optionally as a plain note (kind 1) for other Nostr apps;
  a message says how many relays took it. **Follow someone**: add their npub as a
  source (Add source accepts "npub1…"; stored as `nostr:npub1…`). Refreshing it
  (`NostrSource`) reads their profile and relay list (NIP-65) from the default
  relays, then their web bookmarks from the defaults plus up to 4 of the relays
  they write to; each share becomes an article (title, link, their comment), and a
  share made again updates it instead of adding a duplicate. Their name comes from
  their profile. Shared articles work like any other: groups, read/saved, search,
  clean up, laptop sync. **Relays** (Options → Nostr): your relay list (default
  relay.damus.io, nos.lol, relay.primal.net; stored in AppSettings): remove, add
  (`relay.example.com` becomes `wss://relay.example.com`), Test, Reset. Shares go to
  it and followed people are read from it (plus their own relays). After a change,
  the next share also publishes it as your relay list (NIP-65, kind 10002), so
  people who follow you look there.
- **Unit tests** (100): feed parsing, dates, HTML helpers and feed discovery, search
  folding, OPML, clean up, speech text and speed, language detection in all 14
  languages, the reader's HTML
  (paragraph numbering, script stripping, text size), the Options values
  (text sizes, clean-up period) and the sync file. Run with
  `./gradlew :app:testDebugUnitTest`. The laptop page's sync logic has its own
  tests (16), on the same sample file: `node --test web/test/*.test.js`.

## Laptop page

Read on a computer what the phone downloads, with the same articles read and saved
on both. The phone does the downloading (as always); the computer reads a file the
phone keeps up to date, so there's no server and nothing to sign in to.

1. **Phone:** Options → Laptop → **Create sync file**, and save it in Google Drive
   (any storage app in the file picker works, e.g. Dropbox).
2. **Computer:** install Google Drive for desktop, so the file is also in a folder on
   the computer.
3. Open [jorgonzalez.github.io/yoreader](https://jorgonzalez.github.io/yoreader/) in
   Chrome, Edge or Brave and choose that file. The page runs in the browser only: it
   reads and writes the file on your computer, and your articles never go to GitHub.
   It can also be opened from a copy of `web/` served locally.

![The laptop page: groups and sources, the article list and the article](docs/screenshots/laptop-page.png)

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

## Versions

`appVersionName` in `app/build.gradle.kts` is the version (raise it and add a
`CHANGELOG.md` entry when something notable is ready). The build number is the git
commit count and each build embeds its commit id (`-dirty` if built with uncommitted
changes); the side menu shows all three, e.g. `yoreader 0.2.0 · build 12 · b6a79a3`.

## Publishing a release

Release APKs are signed with the yoreader key, kept outside the repository. Its
properties file (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) is named in
the git-ignored `local.properties`:

```
yoreader.signing.properties=/path/to/apk-keys/yoreader-release.properties
```

Keep the key and its password backed up: an app signed with a different key can't
update an installed yoreader. To publish:

1. Raise `appVersionName` in `app/build.gradle.kts` and add a `CHANGELOG.md` entry.
2. Commit, so the build carries a clean commit id.
3. `./gradlew assembleRelease` → `app/build/outputs/apk/release/yoreader-<version>.apk`.
4. Copy it to `releases/`; update the Download link and the SHA-256 above
   (`shasum -a 256 releases/yoreader-<version>.apk`); commit and push.
5. Tag that commit and push the tag:
   `git tag -a v<version> -m "yoreader <version>" && git push origin v<version>`.

## Roadmap

1. **Sources and groups UI** - done, except reordering groups.
2. **Feed fetching** - done.
3. **Article list and reader** - done. Lists show the newest 1000 articles; read
   articles are removed after 90 days (configurable in Options).
4. **Clean up** - done (per article, from the reader: button or double tap).
5. **TTS** - read-aloud with speed control, screen-off playback and
   notification/lock-screen controls done. Still to do: speed changes with no
   repeat at all and headset buttons (both by playing pre-rendered audio in the
   app). Following the text on screen is done, by paragraph; by sentence or word
   is possible later.
   Laptop page (read and save on a computer, synced through a file in Google Drive)
   done.
6. **Polish** - OPML import/export, article search and Options (text size,
   clean-up of old read articles, read-aloud languages) done; offline reading to do.
7. **Sharing** (idea, not decided) - share articles with contacts inside the app,
   with a comment, over Nostr, with no server of our own.

## Layout

```
app/src/main/java/com/yoreader/app/
  YoReaderApp.kt        Application, holds the database
  MainActivity.kt       Edge-to-edge dark activity
  data/                 Room entities, DAOs, database
  fetch/                Feed download, parsing, background refresh
  ui/                   Compose screens
  clean/                Clean up (main-content extraction)
  sync/                 Laptop sync file (read/write, merge, background work)
  settings/             Options stored on the phone (SharedPreferences)
  tts/                  Read aloud
  ui/shell/             Bottom bar, side drawer, now-playing bar
  ui/articles/          Article lists and swipeable rows
  ui/search/            Search
  ui/reader/            Article reader
  ui/options/           Options screen
  ui/theme/             Dark color scheme
sync/                   Sync file format (README) and the sample both test suites read
web/                    Laptop page (index.html, app.js, sync.js, style.css; tests in web/test)
```
