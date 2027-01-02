# Changelog

Versions are `major.minor.patch`, set in `app/build.gradle.kts` (`versionName`).
The build number (Android `versionCode`) is set there too, from 0.15.0 on as
major * 10000 + minor * 100 + patch (before, it was the number of git commits), and
every build records its commit id; both show at the bottom of the side menu.

## 0.20.3 - 2027-01-02

- Clean up gets the whole article on elpais.com again when it is marked as for
  subscribers: since 0.20.1 only the first lines were shown, although the page brings
  all the text. The piece of HTML code, the loose chart labels and the subscription offer
  are still left out.

## 0.20.2 - 2027-01-02

- Read aloud in Spanish no longer skips a number before "año", "día", "kilómetro" or
  "hectárea" in the singular ("más de 10 año", a typo on forococheselectricos.com): the
  voice left both words out.

## 0.20.1 - 2027-01-02

- Clean up of subscriber-only articles on elpais.com shows the free part only: the
  hidden paid part came cut off in the middle of a link, so the reader showed a piece of
  HTML code (`lo.html" target="_self" …`) and the loose labels of a chart. The
  subscription offer that replaces it is left out too.

- Read aloud says a word whose first letter is in brackets, as quotes often have it
  ("[T]he sheer…"), as a normal word: "The sheer…".

- Read aloud says the Roman numerals of centuries as numbers in Spanish and English
  ("siglos IX y X", "the IX century"), also in small capitals; some were read as
  letters or as a word, depending on the numeral.

- Read aloud always spells "AI" and "IA" (artificial intelligence); before a word with
  a capital ("La IA Claude", "THE AI RACE") they were read as a word.

- Clean up gets the whole article on sites that mark it as for subscribers but open it
  to visitors once the page loads (abc.es): only the first lines were shown. If the page
  keeps it closed, the free part is shown, as before.

## 0.20.0 - 2026-12-26

- Clean up leaves out Invibes ads placed inside the article (arquitecturaydiseno.es):
  their "PUBLICIDAD … Sobre tu data" box and paragraphs about deleting your personal
  data were kept as text and read aloud.

- Clean up keeps the whole headline as the title when the page's title only has its
  end (arquitecturaydiseno.es: "El Frontón Recoletos de Madrid: la obra de…"), so the
  headline is no longer shown twice, once cut and once whole.

- Clean up on a podcast or radio episode's page (such as Cadena SER's "Acontece que no
  es poco") shows the episode's title and summary, with a link to the audio and its
  length, instead of the list of other episodes.

- Read aloud no longer makes a pause after titles like "Sra." ("la Sra. García"):
  they were taken for the end of a sentence. The Spanish voice says them in full
  ("señora", "señor", "doctora", "usted"...).

- The Spanish voice spells out "PIB" again ("pe-i-be"), as Spanish speakers say it,
  instead of saying it as a word.

- Read aloud: the pauses around a quote are always the same length (a little longer
  than before, more after a quote that ends a sentence); they changed with the
  punctuation, and "¿Y si llueve?»." ran into the next words. From yolibro.

- Read aloud keeps its lock-screen and notification controls after a long pause.
  Android takes the controls away from a player paused for a couple of minutes, and
  reading that went on after that had none, and was muted once you left the app.

- The Spanish voice no longer says "hachazos" or "hacha" with a "j" sound ("jachazos"):
  their h is silent. "Hachís" is still said with it, as it should be.

- The Spanish voice says more acronyms as a word instead of spelling them out:
  three-letter ones made of vowel, consonant, vowel ("UCO", "IVA", "UCI") and "CSIC"
  ("ce-sic"). "USA" is still spelled.

- Following the reading no longer jumps to the top of the article and back on some
  pages, such as La Voz de Galicia's cleaned articles: a line loose in the article's
  container (there, the date under the subtitle) now gets a paragraph of its own.

## 0.19.1 - 2026-12-19

- Clean up leaves out AS's empty "Noticias relacionadas" heading and its closing
  "¡Lleva el deporte contigo! Descarga la App de AS…" paragraph.

- Clean up leaves out the author bios that sites like La Vanguardia put under the
  article ("Redactor de la sección de Economía…").

- Clean up leaves out a site's pointers to its own other stories, such as Xataka's
  picture card and closing "En Xataka | …" line, and Microsiervos' "Relacionados:"
  list at the end.

- Clean up no longer swaps the article for the next story that sites like Univision
  load below it as you scroll ("Más para leer"): stories that name another address
  are left out, so the longer one can't win.

## 0.19.0 - 2026-12-17

- Read aloud stops, with "The voice stopped answering. Tap play to try again.", when
  the phone's voice makes nothing for 20 seconds. It used to wait forever (with the
  new silence filling, playing silence), keeping the audio output and the app awake
  and draining the battery until stopped by hand.

- Read aloud keeps its audio fed on a thread of its own, so a busy screen (a page
  loading, a long list scrolling) can't make it run dry and cut the next words. From
  yolibro.

- Read aloud no longer clips the first word after a run of short paragraphs: when
  the voice falls behind, a short silence fills the gap instead. From yolibro.

- The Spanish voice says three-letter acronyms that read like a word ("PAC", "PIB",
  "NIF", "VOX") instead of spelling them out; "USA", "VIH", "SOS", "DGT" and Roman
  numerals ("XIV") are still read as before. From yolibro.

- The Spanish and German voices say well-known Italian names the Italian way:
  "Giorgia" no longer sounds like "Jiorjia" (also Giuseppe, Luigi, Francesca, Draghi,
  Puccini, Michelangelo and others). From yolibro.

- Read aloud says energy units in words instead of spelling them: "kWh" is
  "kilovatio hora" in Spanish, "kilowatt hour" in English, "Kilowattstunde" in German
  (also MWh, GWh, TWh, and kW, MW, GW after a number; Spanish, English, German,
  Italian, French, Portuguese and Dutch). From yolibro.

- Clean up keeps the article's subtitle (the line under the headline), which was
  left out on sites such as El Confidencial and Cadena SER. It's shown in bold above
  the text and read aloud.

- Subscriber-only articles no longer end with "The rest of this article is for
  subscribers only": just the part anyone can read is shown and read aloud.

## 0.18.1 - 2026-12-16

- Clean up on subscriber-only articles (e.g. El Confidencial's) shows the part anyone
  can read and ends with "The rest of this article is for subscribers only", instead of
  failing with "Couldn't find the article text". Subscribers who log in on the original
  page and clean it up there still get the whole article.

- Clean up drops "related articles" boxes ("Más información", "Te puede interesar"…),
  sidebars of other headlines (Cadena SER's "Noticias Radio Galicia") and short promo
  boxes with campaign links, such as "Descubre la nueva app de Cadena SER … Descargar".

- Desktop page: warns when the phone hasn't updated the sync file for 12 hours. Google
  Drive sometimes splits the file into a "… 2.json" copy when the phone and the page
  save at the same moment; the phone then kept saving the copy and the page silently
  stopped getting new articles. The fix is to choose the file again in the app
  (Options → Desktop).

## 0.18.0 - 2026-12-13

- Read aloud no longer reads out blanks and lines drawn with underscores
  ("____"). They still show on the page.

- Clean up drops audio and video players. On Cadena SER each one left a timer
  ("00:00:0000:15") and "El código iframe se ha copiado en el portapapeles" in the
  article, again and again.

- Clean up drops login and sign-up windows. On Xataka their forms and error
  messages ("Error: tu correo electrónico o tu contraseña no son correctos"…) ended
  up at the end of the article.

- Clean up drops Complianz cookie banners (a common WordPress plugin) and other
  "cookie banner" / "cookie notice" boxes. On short pages, such as menoslectivas.org's
  "Caja de resistencia", the banner was kept instead of the page's text.

- Laptop page: an article no longer shows its headline twice (the title above it and
  the same headline as the article's first heading), as on the phone, also when the
  title adds the site or section ("… | Noticias de Madrid").

- The language button (ES, EN…) is gone from the read-aloud bar: the language is
  detected for each article. Languages picked with it for a source are no longer used.

- Links to plain "http://" addresses open again in the in-app browser: they're
  opened as "https://" (Android blocks plain http). Menéame's "noticia original"
  links (http://www.meneame.net/go?id=…) showed an empty page.

- Reader: the headline is a link (blue, with ↗) to the original page, opened in the
  app. It replaces the "Open original page" button, so the top bar has one button less.

## 0.17.0 - 2026-12-11

- Read aloud no longer says the period (or comma) right after a quote out loud
  ("punto"): it is now read together with the quote.

- Tap a paragraph of an article or a cleaned-up page to read aloud from it; while
  listening, a tap jumps there.

- Cleaned-up pages no longer show the headline twice when the page's title adds
  the site or section after it ("… | Noticias de Madrid" on El País); the title
  is shown without it.

## 0.16.0 - 2026-12-10

- Read aloud says quoted words (between “ ”, « » or " ") in a slightly higher voice,
  with a short pause before and after them, so quotes stand out as when a person
  reads aloud.

## 0.15.1 - 2026-12-10

- Sharing pages to yoreader (Clean up / Read aloud) no longer starts another copy
  of the app each time: the page opens in the yoreader that is already open, so
  several shares no longer stack up copies that each use memory.

- Read aloud no longer pauses inside abbreviations such as "EE.UU.", "EE. UU." or
  "FF.AA.": their dots were taken for sentence ends, and the voice got the text cut
  there.

- Cleaned-up articles no longer show their title twice when the site's headline
  has quotes the page title leaves out (e.g. “No es el camino” on animalshealth.es).

- Clean up drops ad boxes that sites name in Spanish or English ("publi",
  "publicidad", "anuncio", "ad", "advert", "sponsor"), such as the banner above
  animalshealth.es articles.

## 0.15.0 - 2026-12-09

- People followed over Nostr have the Nostr icon in the side menu and in search,
  instead of the RSS sign.

- Read aloud skips the "[...]" that marks cut text (common at the end of feed
  excerpts), and "(...)" in quotes.

- Read aloud no longer pauses after an initial in a name, as in "George W. Bush".

- Read aloud says capital-letter words such as YAML, NATO or UNESCO as words
  instead of spelling them out letter by letter. Ones that can't be said as a word,
  like HTML or PSOE, are still spelled.

- The laptop page is now called the desktop page (Options → Desktop), since it
  works on any computer.

- Less battery use in the background: a web page or article left open in the app
  no longer keeps running its scripts (ads, trackers, timers) after you leave the
  app, which could go on all night. It's paused and continues when you come back.

- Read aloud shows about how many minutes are left, next to the part being read
  ("12/48 · 6 min left") and under the title in the notification and lock screen.
  The time comes from each voice's measured speed and follows speed changes. The
  bar no longer says "Reading" or "Paused": the play/pause button shows that.

- Clean up no longer shows a site's own "pay or accept cookies" wall instead of
  the article (e.g. adslzone.net): elements named for GDPR or consent are dropped
  first, unless they hold the article.

## 0.14.0 - 2026-11-30

- The first word of a paragraph is no longer cut off or half heard when reading
  aloud: the app now plays the speech itself as one continuous stream, so the sound
  never stops between paragraphs (same fix as yolibro).
- Headset, earbud, car and watch play/pause buttons now pause and resume reading
  aloud.

## 0.13.2 - 2026-11-30

- Reading aloud no longer jumps up and down on pages where several paragraphs share
  one block (lines split by line breaks, e.g. halondisparado.com): reaching the next
  paragraph used to scroll back to the start of the block.

## 0.13.1 - 2026-11-30

- Reading aloud follows the text again in Slashdot articles (and other feeds whose
  text isn't in paragraphs): the paragraph being read is highlighted and kept in
  view, and the summary shows as separate paragraphs instead of one block.
- Each read-aloud language keeps its own speed: speeding up the Spanish voice doesn't
  change the English one. Switching language switches to that language's speed (a
  language never adjusted starts at the speed used so far).
- Clean up no longer shows a site's cookie consent text instead of the article
  (sites using Cookiebot, OneTrust, Didomi and other common consent managers, such
  as elperiodicodelaenergia.com).

## 0.13.0 - 2026-11-29

- The first word after starting, resuming or jumping is no longer clipped: a quarter
  second of silence lets the audio output (Bluetooth especially) wake up first.
- Tap the home icon again while you're on Latest to jump back to the top of
  the list.
- Uses less battery after reading aloud: the speech engine is now shut down a minute
  after reading stops or is paused (it used to stay running at high priority until
  the app was closed), and starts again in under a second on the next Listen.
- New app icon: a newspaper with the RSS sign, in the same flat style and colors
  as yolibro's icon (it replaces the matchstick-cube photo).
- Share on Nostr also works on pages opened in the app: links you follow from an
  article and pages sent from your browser (it used to be offered only for feed
  articles).

## 0.12.0 - 2026-11-28

- Send pages to yoreader from your browser: in Brave, Chrome or any app, Share →
  yoreader → **Clean up** or **Read aloud** opens the page in yoreader and cleans it
  up, or cleans it and starts reading it aloud.
- Clean up finds the article on sites that wrap the whole page in a form (ASP.NET sites
  such as diariodeburgos.es), instead of showing their cookie notice.
- Clean up works on sites whose article is marked "no-share" (WordPress sites such as
  metropolitano.gal), which used to fail with "Couldn't find the article text".
- Clean up no longer shows Cloudflare's "Performing security verification" page as
  the article (seen on Slashdot): the app now treats it as a site that only lets
  browsers in, and tries again with its built-in browser.
- Read articles are removed after the chosen number of days counted from when you
  read them (or un-saved them), not from the article's date. Opening an old article
  no longer makes it vanish at the next refresh, even while you're reading it.

## 0.11.2 - 2026-11-22

- The read/unread button shows the article's state, like the bookmark does: a full
  envelope while it's unread, a hollow one once it's read. Swiping a row shows the
  envelope it will get.
- Refreshing shows the newest articles: if you're at the top of a list when new
  articles come in (pull down, the refresh button, or a refresh on its own), the
  list stays at the top instead of keeping the old first article in view with the
  new ones hidden above it. Pulling down shows the spinner straight away.

## 0.11.1 - 2026-11-21

- Sources can be renamed (Manage sources → a source's ⋮ → Rename…), for example to
  put a name on a Nostr npub. The name you give stays; leave it empty to go back to
  the source's own name.

## 0.11.0 - 2026-11-21

- A row on its way out of a list (just swiped, or an article you just read) can
  still be swiped: right to save it, left to mark it unread and keep it in the list.
- Laptop page: the side pane lists only sources with unread articles (plus the one
  open, failing ones and ones being removed). "Show all sources" at the end of the
  list shows the others.
- **Share articles with others over Nostr**, an open network with no accounts:
  - Options → Nostr: create a key (or use one you have), copy or share your public
    key (npub), back up or remove the private one. It stays encrypted on the phone.
  - Reader → Share → **Share on Nostr…**: publish the article with an optional
    comment; optionally also as a note, for people on other Nostr apps. Shares are
    public.
  - **Follow people**: Add source (on the phone or the laptop page) takes a Nostr
    public key (npub1…). What that person shares becomes a source like any other,
    named after their profile, with their comment above the link.
  - Options → Nostr → Relays: choose your relays (add, remove, test, reset). Your
    shares go there, and the list is published so people who follow you find them.

## 0.10.0 - 2026-11-20

- An article you open from Latest or an unread-only list no longer vanishes from
  the list at once: when you come back it's still there, shown as read, and it
  leaves after 2 seconds, like a swiped one.
- Reader: Mark as unread, Open original page and Open in browser are now buttons in
  the top bar instead of in the ⋮ menu. Mark as unread switches back to read on a
  second tap. The ⋮ menu only shows up for cleaned-up articles (switch versions,
  clean up again).

## 0.9.0 - 2026-11-20

- Laptop page: **Mark all read** for Unread, a group or a source (button at the top
  of the list, or Shift+A), as on the phone.
- Clean up in the reader now also works on sites that refuse the app's download
  ("HTTP 403" or Cloudflare's browser check): the page is loaded in an invisible
  browser view and cleaned from there. This takes a few seconds longer.
- Clean up on a page opened from a link now uses the page as shown, instead of
  downloading it again. Sites that refuse app downloads ("HTTP 403", e.g.
  elEconomista) can now be cleaned up and read aloud from there.
- Double tap also works on pages opened from a link (the original page or a link in
  an article): it cleans the page up, and again switches between the cleaned and the
  original page.

## 0.8.0 - 2026-11-19

- Fixed: cleaning up an article could close the app when the site refused the
  download (e.g. sites behind Cloudflare's browser check). Such sites now get a
  message saying to open the original page instead.
- Double tap an article in the reader to clean it up; double tap again to switch
  between the cleaned version and the feed's. Double-tapping on a link cleans
  too, instead of opening the link.
- The article text size from Options now also applies to article lists (titles,
  sources and previews), not only to the reader.
- Add and remove sources from the laptop page: type a feed or website address and
  choose groups, or open a source and press Remove source; the phone does it the
  next time it syncs. Sources that fail to refresh show a ⚠ on the laptop page.
- Text size changes in 5% steps instead of 10%.

## 0.7.0 - 2026-11-18

- New app icon: a cube of colored matchsticks with an orange RSS badge. The
  launcher still gives it its own shape (circle, squircle, rounded square).
- New Options screen in the side menu (below Manage sources):
  - Article text size, from 80% to 150%, with a live preview. Text grows
    together with the headline (which grows a bit less, so it doesn't take over
    the screen), in the reader and in cleaned pages.
  - Remove read articles after 30, 60, 90 (default), 180 days, 1 year, or never.
    Saved and unread articles are always kept, and removed ones don't come back
    on the next refresh.
  - About: version and build, link to the source code on GitHub, license.
  - Read-aloud languages: Czech, Dutch, English, Finnish, French, German,
    Italian, Polish, Portuguese (Brazil and Portugal), Romanian, Slovak, Spanish,
    Swedish and Turkish. Only languages with a voice installed on the phone are
    listed, alphabetically; turn on the ones you read (Spanish and English are on
    to start). Only the ones turned on are shown; the rest are under "More
    languages", which opens like a drop-down. A button opens Android's settings
    to add voices.
- Read aloud detects the article's language among the ones turned on. The
  language button in the "now playing" bar swaps between two languages, or opens
  a list when there are more; the choice is still remembered per source.
- Laptop page: read your articles in a browser on your computer (Chrome, Edge or
  Brave) at jorgonzalez.github.io/yoreader, with read and saved articles kept the
  same as on the phone. Set it up in Options → Laptop: the phone keeps a sync file
  in Google Drive, and the page uses that same file through Google Drive for
  desktop. No server or account involved; the newest change wins on both sides.

## 0.6.0 - 2026-11-17

- Read aloud follows the text: the paragraph being read is highlighted and the
  page scrolls smoothly to keep it in view (long paragraphs scroll along as
  they're read). Scrolling by hand stops following; the Follow button brings it
  back. Works in the reader and in cleaned pages opened from links.

## 0.5.0 - 2026-11-17

- Read aloud keeps going with the screen off or while using other apps. A media
  card in the notification panel and on the lock screen shows the article with
  Pause/Resume and Stop. Reading pauses for calls and other audio (and continues
  after short interruptions) and when headphones are unplugged. Android 13+ asks
  for permission to show notifications the first time you listen.

## 0.4.0 - 2026-11-17

- Read aloud no longer reads text that isn't on screen: some pages (e.g. CNN en
  Español) hide HTML inside their video players, and hidden elements are now
  skipped too. Articles cleaned before this are fixed without cleaning them again.

## 0.3.0 - 2026-11-16

- Swiping an article out of a list no longer removes it instantly: the card springs
  back showing its new state (read, or saved) and fades out after 2 seconds. Undo
  in that time just cancels it.
- Reader: a Share button in the top bar sends the article's title and link to any
  app. "Open original page" (in the app) moved into the ⋮ menu, next to "Open in
  browser".

## 0.2.0 - 2026-11-16

First version used on a phone.

- Sources and groups: add by feed or website address (feed autodiscovery), groups
  with many-to-many sources, import/export as OPML.
- Feeds: RSS 2.0, RSS 1.0 and Atom; background refresh about hourly; http allowed.
- Reading: Latest (newest 20 unread) as home; swipe left read / right save for
  later (20% minimum, undo); Saved; per-group, per-source and all lists (unread by
  default, with a count); accent-insensitive search.
- Layout: bottom bar (menu, saved, latest, search) and a side menu with expandable
  groups and their sources.
- Reader: dark-styled article view; links open inside the app; "Clean up" extracts
  just the article from its web page.
- Read aloud: Spanish/English per article (with an ES/EN switch remembered per
  source), speed 0.5x-3x, continues from the current sentence after speed changes
  and pauses, now-playing bar.
- App icon: Brandenburg Gate with an RSS badge.

## 0.1.0 - 2026-11-15

- Project set up: sources and groups screens and the Room data model; no feed
  fetching yet.
