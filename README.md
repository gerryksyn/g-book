# G-Book

An Android ebook reader that reads to you. Auto-playing text to speech, a highlight that
follows the voice, and an interface that does not look a decade old.

**Landing page:** https://gerryksyn.github.io/g-book/
**Download:** [G-Book-v1.4.8.apk](docs/assets/apk/G-Book-v1.4.8.apk) · 13.2 MB · Android 8.0+

<img src="docs/assets/shots/library-tabs.jpg" width="200" alt="G-Book AMOLED dark library with Reading, To Read and Finished tabs"> <img src="docs/assets/shots/reading-page.jpg" width="200" alt="G-Book calm AMOLED reader with a muted purple sentence highlight"> <img src="docs/assets/shots/text-highlight.jpg" width="200" alt="G-Book calm AMOLED reader with a passage selected in a muted purple wash and a Copy and Share toolbar for turning it into a quote"> <img src="docs/assets/shots/stats.jpg" width="200" alt="G-Book AMOLED dark stats screen"> <img src="docs/assets/shots/share-review-menu.jpg" width="200" alt="G-Book rate and review sheet with half stars and a written review"> <img src="docs/assets/shots/share-progress.jpg" width="200" alt="G-Book share creation menu with a reading progress card and caption field"> <img src="docs/assets/shots/share-quote.jpg" width="200" alt="G-Book redesigned share quote card"> <img src="docs/assets/shots/share-finished.jpg" width="200" alt="G-Book redesigned finished book share card"> <img src="docs/assets/shots/backup-restore.jpg" width="200" alt="G-Book backup and restore menu">

---

## What it is

G-Book is a native Android EPUB reader with auto-playing text to speech built in. The
highlight follows the sentence being spoken, the type scales to 44sp, inline images open
full screen, and the interface is meant to look like something built this decade.

It is for anyone who would rather listen than squint, and for the readers who need large
type to read at all. Those are the same app, not two of them.

## Why it exists

I have low vision, so physical books stopped being an option for me a long time ago. I went
looking for an ebook reader that could read out loud.

Every one I tried made me choose. The ones with the features I needed looked like they had
not been redesigned since 2012. The ones that looked beautiful were missing half of what I
wanted, or buried it three menus deep.

So I built the one I was looking for. It keeps reading with the screen off, the highlight
follows the voice, and the type goes to 44sp without the layout falling apart. None of that
is an accessibility mode bolted on at the end. It is just how the reader works, which is
why it suits people who never touch an accessibility setting.

## Features

- **Reads aloud, properly.** TTS runs in a foreground service with a media session, so
  playback survives screen-off and shows a notification with cover art, book title,
  chapter, and previous / play / next-sentence controls. Voice support currently covers
  English (US and UK) and Bahasa Indonesia.
- **Sentence-level highlight, one sentence per line.** Every sentence starts a line of its
  own, so the spoken one is always lit from the left margin rather than partway along a
  line. The page follows the voice: it steps only when the highlight reaches the bottom
  area, and lands it back near the top of the page.
- **Quotes by tapping sentences.** Long-press a sentence to select it, then tap other
  sentences to grow or trim the quote. There are no cursors or drag handles, and the page
  keeps scrolling normally while a quote is highlighted. Copy and Share use exactly the
  words shown, with a blank line between paragraphs.
- **Type you actually control.** 16 to 44sp, bold and line spacing in quarter increments, and
  side margins from 12 to 36 dp. The reading page is set in Source Serif 4 with true italics and
  real weights, and chapter headings get an eyebrow, a bold headline and a hairline. Paragraph
  gaps scale with the type size so the page stays readable at 44sp.
- **True black, calm ink.** AMOLED black (#000000) with soft off-white body text (#E4E4E4),
  so the contrast stays high without the halo that pure white throws on black. An
  ink-on-paper high-contrast mode is one tap away when you want the opposite.
- **EPUB only.** EPUB 3 navigation documents and EPUB 2 NCX both parse, the OPF spine
  decides reading order, legacy chapter anchors and `#fragment` links resolve reliably, and
  malformed files still open. Chapter
  content is read with [Jsoup](https://jsoup.org/), so a converter's placeholder images and
  doubled titles never reach the page.
- **Images worth opening.** Illustrations are read from `img`, SVG `image` and `object` tags,
  then placed directly above their captions. Caption text stays in the reading and TTS flow. Tap
  an illustration for a full screen viewer that fits the whole viewport, with pinch zoom from 1x
  to 5x, panning within the fitted bounds, animated double tap zoom around the spot you touched,
  and swipe down, tap or the close button to return. A pinch works on the first attempt, even when
  the second finger arrives slightly after the first.
- **One source of progress.** Reader, library, stats, the notification, shared cards and
  ZIP backups all read from the same progress model.
- **Stats that count listening.** Today's actual spoken time, the current book with
  chapter and percentage, and reading days this month. Full backup and restore in one ZIP.
- **Ratings that survive a move.** Rate a finished book in half stars from the share dialog.
  The score shows in Book Details and on the finished story card, and travels in the backup.
- **Books that look like books.** Block quotes get an indent and a thin accent bar, and
  italics and bold are kept as real type. Both travel in the backup with the text.
- **A calm listening highlight.** TTS lets the highlight walk down the page and only glides
  when the sentence passes the comfort zone, always landing near the top.

## Accessibility

This is where G-Book started, so it gets its own section:

- Volume keys step sentence-by-sentence in full-screen reading instead of changing volume.
- A tap hides all chrome so the page is only text; nothing overlaps the words.
- The reader keeps its own locked type scale, so large sizes don't collapse the layout
  into clipped lines.
- Resumes on the exact sentence it left, scrolled into view.
- Everything is real scalable type. Nothing is a picture of text.

## Download

| | |
|---|---|
| Version | 1.4.8 (versionCode 80) |
| Requires | Android 8.0 (API 26) or newer |
| Targets | Android 14 (API 34) |
| Package | `id.gerry.gbook` |
| Size | 13.2 MB |
| SHA-256 | `8493a85834dc881b1eeea326ce3f8c726bcff7c3c8f514647621c74d1f388f24` |

The APK is signed with a **private release key**, not a debug key, but it is still
distributed outside any app store, so Android will ask you to allow installs from this
source. Verify the SHA-256 if you want to be sure the file arrived intact. G-Book needs
no account and no network to read.

> **Upgrading from the earlier debug build?** The signing key changed, so Android will
> refuse to install over it. Back up your progress from Stats, uninstall the old copy,
> install this one, then restore.

## Build from source

Requires **JDK 17** (JDK 21 works too) and the Android SDK with platform 35.

```bash
git clone https://github.com/gerryksyn/g-book.git
cd g-book

# point Gradle at your SDK
echo "sdk.dir=$ANDROID_HOME" > local.properties

./gradlew clean :app:testDebugUnitTest :app:assembleDebug
```

The debug APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

For a release build:

```bash
./gradlew :app:assembleRelease
# → app/build/outputs/apk/release/app-release.apk
```

Release signing reads `keystore.properties` from the repo root, which is **git-ignored**:

```properties
storeFile=/absolute/path/to/gbook-release.jks
storePassword=…
keyAlias=gbook
keyPassword=…
```

Without that file the release build still compiles, just unsigned, so a fresh clone
never breaks. The keystore itself is never in this repository, and it should never be:
anyone holding it can publish an update that Android will install over the real app.
Losing it means every existing install has to be uninstalled and replaced by hand.

`local.properties` is git-ignored too. It holds a machine-specific SDK path.

Shipping a version is documented step by step in [RELEASING.md](RELEASING.md): the version
bump, signing, checksums, the site update and the GitHub release.

## Project structure

```
.
├── app/                        the Android application module
│   └── src/
│       ├── main/java/id/gerry/gbook/
│       │   ├── MainActivity.kt          library host, navigation, volume keys
│       │   ├── SplashActivity.kt        splash → main
│       │   ├── GBookStore.kt            import, EPUB parsing, covers, persistence
│       │   ├── EpubText.kt             Jsoup XHTML to readable text
│       │   ├── TextCleanup.kt          one-time repair of imported text
│       │   ├── Parsed.kt  Book.kt       models and text helpers
│       │   ├── ChapterProgress.kt       progress model
│       │   ├── EpubNavigationParser.kt  EPUB 3 nav + EPUB 2 NCX
│       │   ├── BackupArchive.kt         ZIP backup and restore
│       │   └── ui/
│       │       ├── library/             grid/list, cover art, sort, menus
│       │       ├── reader/              reader surface, TTS engine, playback service
│       │       ├── share/               1080×1920 story card
│       │       ├── stats/               today / current book / monthly
│       │       └── theme/               AMOLED theme, motion
│       └── test/java/id/gerry/gbook/    unit tests
├── docs/                       the landing page, served by GitHub Pages
│   ├── index.html
│   └── assets/                 screenshots, icons, and the published APK
├── design/                     working screenshots and design references
│   └── screenshots/
├── releases/                   staging for each version's phone-test APK (git-ignored)
│   └── vX.Y.Z/
├── RELEASING.md                how to cut and publish a version
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

Each update gets its own version number and its own staging folder under `releases/`. The
versioned APK stays there until it has been tried on a real phone; only then is it copied into
`docs/assets/apk/` and published. Source files stay grouped by feature under `ui/` rather than
being reshuffled per release, so package names and imports never break between versions.

Unit tests cover the parts that are easy to get wrong: EPUB text extraction, navigation
parsing, chapter progress maths, ratings, pager haptics, and the ZIP backup format.

## Tech

Kotlin · Jetpack Compose · Material 3 · MediaSessionCompat (foreground TTS service) ·
Jsoup (EPUB XHTML) · Gson · JUnit.

`minSdk 26` · `targetSdk 34` · `compileSdk 35` · JVM 17 · Kotlin 2.1.21 · Compose BOM 2025.06.01.

The fullscreen image viewer uses one stable gesture loop for pinch, pan, swipe, tap and double tap.
Scale and pan are live state, so a zoom frame cannot cancel the gesture producing it. Artwork is
fitted to the viewport before pan limits and zoom focal points are computed, and the pure clamping,
centroid and swipe maths is unit tested on the JVM. A leading figure or section label stays with
its description because the reading page and the voice share one sentence tokenizer.

## Changelog

**1.4.8**: The reading face is now Source Serif 4, bundled as official variable TrueType fonts with true italics and the OFL licence shipped in the app. Literata is completely gone, including its font files, licence, classes and tests. The reader registers wght 200 to 900 at opsz 16 with font synthesis off, and the Bold slider is calibrated lighter for cleaner hairlines: body 320 to 560 across the five stops, so Bold 0.75 sits at 500, headlines 200 heavier capped at 880, eyebrows 140 heavier, subheadings 100 heavier and inline bold 200 heavier. Dark-mode body ink is a calm off-white at `#E4E4E4`, while high contrast paper, UI chrome and share cards are unchanged. Legacy EPUB tables of contents and `#fragment` links now resolve from extraction-owned anchors covering `id`, `xml:id`, legacy `<a name>`, empty markers and wrapper elements such as `<div id>`, `<section id>`, `<hgroup id>` and empty `<span id>`, with URL-decoded, case-insensitive keys and a monotonic heading fallback that never collapses onto paragraph 0 or hijacks active-chapter detection. Dedup no longer drops Chapter I behind a front-matter entry, and a missing Chapter I is reconciled from the body when the TOC omits it. Existing books upgrade automatically under navigation version 2 with no re-import and no change to progress, TTS cursor, finished status, stats or reviews. Inline chapter-header images now render with `ContentScale.Fit` at their natural aspect ratio, capped at intrinsic width for small ornaments and at 70 percent of viewport height for extreme portrait plates, with zero vertical clipping. The oversized bright rounded card is gone from dark mode: harsh white plates are gently softened, transparent black-ink ornaments get a low-glare wash only where needed, and high contrast paper stays faithful. `docs/assets/apk` now holds only v1.4.7 and v1.4.8. 604 JVM tests pass in debug and release with 0 failures, lint reports 0 errors, and the signed APK carries CN=Gerry, versionCode 80, 13,158,869 bytes and is not debuggable. On an Android 14 emulator, synthetic EPUBs confirmed Source Serif 4 typography, an unchanged Reading settings Page tab, Contents I through X with exact jumps including X, unclipped banners, ornaments and white plates, high contrast fidelity, TTS `onStart` 5 to 30 ms after the tap across image-only headers, tap-to-select, the Share card preview and short-window stress runs at 1080 by 900 and 1080 by 600 with zero crashes, ANRs or unhandled exceptions. No real book text, personal review text or real book identifier was added to the repo or the fixtures. Published directly with emulator verification, so a manual phone check is still pending.

**1.4.7**: The reading page is now set in Literata, bundled as official variable fonts with true italics and the OFL licence shipped in the app. The five Bold stops map onto Literata's weight axis in 20 unit steps (body 380 to 620, headlines 580 to 820) with font synthesis off, so bold and italic are real cuts and every stop visibly changes weight. Reading settings now holds Text size, Bold, Line spacing, Side margins and High contrast paper; Serif font and Center paragraphs are gone, Side margins steps from 12 to 36 dp in 4 dp increments and travels in Backup and Restore, and retired keys are ignored on read and on restore. Every book gets one Editorial Minimal chapter heading system derived at open from the stored text, styles and table of contents, so existing library books upgrade without a re-import and keep their progress, TTS positions, stats and reviews. It covers paired labels and titles including `<hgroup>` and `<header>` shapes, standalone numerals and labels, combined headings, three level stacks and `h3` to `h6` subheadings, with an eyebrow, a bold headline, a single hairline and no false positives on ordinary prose or short dialogue. Contents jumps, saved position restore, TTS, comfort zone scrolling, tap to select and progress all treat a heading the same way. 570 JVM tests pass in debug and release with 0 failures and lint reports 0 errors. The signed APK carries CN=Gerry, versionCode 79, and is not debuggable. On an Android 14 emulator a synthetic EPUB confirmed Literata roman, italic, bold and punctuation, all five Bold stops, Side margins at 12, 20 and 36 dp, every heading pattern at 43 sp and Bold 0.75 in dark mode and high contrast, purple TTS and selection highlights over headings and prose, the Share card preview, fast flings, Contents jumps and short window resizes with zero crashes, ANRs or unhandled exceptions; TTS `onStart` landed 1 to 22 ms after the tap. No real book text, personal review text or book identifier was added to the repo or the fixture. Published directly with emulator verification, so a manual phone check is still pending.

**1.4.6**: Fixed a real-device TTS crash in the comfort-zone follower. Large reader text made the top and bottom chrome taller than a short landscape or split-screen window, so the usable viewport became 390 down to -312 and `coerceIn` was called with a minimum greater than its maximum. Insets are now scaled to fit the measured window, and the pure scroll policy collapses non-positive, inverted, NaN or infinite geometry into a safe no-op. A sentence taller than the viewport still aligns its first line to the fixed top anchor, and every dynamic coercion in that path is total. The app-wide audit found the same empty-range pattern in the share-card preview, which is now guarded, and confirmed that other range, indexing, canvas, lifecycle and resource paths were already protected. 525 JVM tests pass with 0 failures and lint reports 0 errors. The signed APK carries CN=Gerry, versionCode 78, and is not debuggable. On an emulator at maximum text size, a synthetic multi-screen sentence played with TTS while its first line stayed under the top bar, rapid Next and Prev taps and short-window resizes produced no crashes or ANRs, and TTS `onStart` landed 2 to 185 ms after the tap. The app is portrait-locked, so a true landscape rotation was not possible; short-window resizes were used instead. Published directly with emulator verification, so a manual phone check is still pending.

**1.4.5**: Quote selection now works by tapping sentences instead of dragging character handles. A long-press selects a whole sentence, later taps extend, trim or close the range, and the reader scrolls natively throughout. The purple wash covers whole lines, and the live word count and card fit come from the same text that Copy and Share export. The old handle geometry, drag controller, gesture-exclusion rects and their tests are removed. The TTS delay was traced to the v1.3.4 Play path: speech waited for engine readiness and then re-ran persistence, state, MediaSession, cover and notification work before synthesis, while initialization repeated voice, rate and pitch binder calls. TTS is now pre-warmed on reader open, the first utterance is enqueued immediately, configuration is cached, offline voices are preferred, and there is no `stop()` before `QUEUE_FLUSH`. Notification work happens off Main. 519 JVM tests pass and lint reports 0 errors. On an emulator, tap to `onStart` was 13 ms on the first Play, 2 to 3 ms on later sentences and at most 177 ms during rapid transport taps, with no crashes or ANRs. The signed APK carries CN=Gerry, versionCode 77, and is not debuggable. Published directly with emulator verification, so a manual phone check is still pending.

**1.4.3**: One-character headings such as I, V, X, 1 and A are no longer dropped from the page: the paragraph splitter now keeps any block with at least one real glyph after trimming, while empty, whitespace-only and decorative blocks are still removed. Anchors are mapped to the enclosing visible block, so a chapter link resolves to its heading whether the anchor sits before the numeral, after it, or as a named anchor, and nested Contents entries get a subtle capped indent from one shared rule. Long selection drags were reworked: the drag keeps the finger at a stable root position plus the scrolled distance, runs one frame-synced loop with elapsed-time scaled edge scrolling that matches 60 Hz and 120 Hz and caps long frames, ends the bottom edge zone at the measured reading viewport above the floating toolbar, and re-tests the finger after every scrolled frame so the highlight advances with the page while the finger is still. Gap-tolerant hit-testing snaps fingers in row gutters, beside short lines and over illustrations to the nearest paragraph and never returns null. Each handle is positioned from live list layout every frame and decided on its own, so the dragged handle stays clamped under the finger after its paragraph recycles offscreen. Duplicated selection, anchor and edge-scroll helpers were consolidated and dead image-band and drag state removed. Thirty-one new synthetic JVM tests bring the total to 545 and pass, and Android lint reports 0 errors. A temporary local-only check confirmed I, V and X appear as visible heading blocks and Contents targets those blocks; no book text or identifier was added to the repo. No library was added. The signed APK carries CN=Gerry, versionCode 75, and is not debuggable. Published without booting an emulator as requested, so real-device verification is still pending.

**1.4.2**: Fixed the v1.4.1 Contents regression that printed bare numbers instead of chapter names. The malformed-nav fallback now scans only the TOC nav section, so page-list numbers can never become chapters, and one display-title rule keeps authored and roman labels intact while giving unlabeled entries a full Chapter N instead of a naked index. Reopening a book after the navigation reindex no longer drops to 0 percent: the saved paragraph is authoritative and a sentence number is used only when it still addresses that paragraph, with rating, review, quote, category and scroll offset preserved by a pure migration core. Cross-paragraph quote highlighting now clamps every visible paragraph the selection touches, recomputes its display snapshot each frame instead of caching it across recycled rows, keeps italic and bold spans layered under the selection style, and gives collapsed whitespace a visible slice. The stability audit added share-preview bitmap recycling, moved the display-cutout attribute to a v27 resource qualifier, corrected the haptic API guard, derived the active row size so a 120 Hz scroll does not recompose the reader, and left Android lint at zero errors; ZIP streams, cursors, network connections, TTS teardown, audio focus and MediaSession release were all verified. Ten new synthetic JVM tests bring the total to 514 and cover page-list exclusion, preserved nesting, migration position, and two-to-four-paragraph drags with inline spans, offscreen start rows, reverse drags and handle cross-over. A temporary local-only EPUB check confirmed a clean Contents list, twelve distinct nested jump targets, progress advancing through a long introduction, and a simulated legacy save keeping its mid-introduction position; no book text or identifier was added to the repo. No library was added. The signed APK carries CN=Gerry, versionCode 74, and is not debuggable. Published without booting an emulator as requested, so real-device verification is still pending.

**1.4.1**: Reading progress now counts the characters actually extracted from each spine document instead of counting table-of-contents entries. A long introduction no longer holds at one percentage, tiny front matter no longer jumps a book forward, and the end of a short final chapter reads 100 percent. The table-of-contents parser is now universal across EPUB 2 and EPUB 3: it walks nested navPoint and ordered-list trees to any depth, keeps linkless parent headers, preserves every fragment anchor, ignores landmarks and page lists even when they carry role doc-toc, and selects the richer tree when a book carries both a nav document and an NCX. Roman chapter labels such as I through XII stay as authored. Navigation hrefs now resolve encoded relative paths against the right document without losing their fragment, so a one-file book with twelve nested sections shows all twelve in Contents. Books already imported are reindexed once on launch with no reimport, and saved positions, highlighted quotes, ratings, reviews and finished status are left alone. Character weights are cached in the library record and travel with backups, so scrolling stays smooth. Seventeen new JVM tests cover the navigation shapes, weighted progress and existing-book compatibility, and all 504 JVM tests pass. A local-only check of a long one-file book confirmed twelve distinct anchors and continuously rising progress, with no book text added to the repo. No library was added. The signed APK carries CN=Gerry, versionCode 73, and is not debuggable. The v1.3.4 TTS and cold-start work, the v1.3.7 rate and review polish, the v1.4.0 editorial share cards and the cross-paragraph highlight fixes are unchanged. This release was published without booting an emulator as requested, so real-device verification is still pending.

**1.4.0**: Review, rating-only and quote share cards now share one editorial horizontal header. The card spans x = 60 to 1020 with 52px of padding on every side, a fixed 210×315 cover sits on the left, and a left-aligned metadata column 610px wide sits beside it with a wrap-content FINISHED or QUOTE pill, an adaptive bold title, a 33px author line and a 52px star row. Titles are never truncated: the title walks a 56, 48, 42, 36 and 32px ladder and takes the largest step whose full wrapped stack fits beside the cover, and if even 32px overflows the header grows past 315px and the body and pagination adjust. Every wrapped line is measured with the same TextPaint the renderer draws with, with a right-side overhang margin of 12px for italic and 8px for upright text, and a long unbroken token breaks at character boundaries. A 1.5px divider separates the header from the body, MY REVIEW sits 14px above the first line, and the 4px accent rail runs from the label top to the last line; a rating-only card omits the divider, label and rail. Body type steps through 38, 34 and 31px with 22px between real paragraphs, and longer text splits onto numbered 1 / 2 slides with no ellipsis. Card height is computed from the measured content with equal 52px padding and the assembly is centred in the Story safe zone. The in-app preview renders the same bitmap pipeline as the exported PNG and the live word and card count uses the same Paint-backed planner. All 487 JVM tests pass, the signed APK carries CN=Gerry, versionCode 72, and is not debuggable. No library was added. The v1.3.4 TTS and cold start work, the v1.3.5 and v1.3.6 quote selection fixes and the v1.3.7 to v1.3.9 card work are unchanged. This release was tested on a real phone before publishing.

**1.3.9**: Share cards now size themselves to their content. The card border is computed from the measured height of the cover, the header and the review or quote, with equal 54px padding on every side, and the G-Book wordmark plus card assembly is centred inside the Story safe zone, so there is no hollow band at the bottom of the card and the wordmark no longer sits under Instagram's top chrome. The cover stays prominent on every tier: 420px tall for short entries, 340 for medium and 232 for the longest, where v1.3.8 had shrunk it to 190. MY REVIEW and the body text are now one block with a fixed 14px gap, and the purple accent rail runs from the label to the last line without a hole in it. Body type is larger, 38, 33 and 30px with line heights around 1.4x and 20 to 22px between paragraphs, and the size step is chosen by measuring the real wrapped height rather than counting characters. Wrapping uses a per-character advance table for the serif face instead of assuming every character is 52% of the type size. One consequence worth knowing: 140 words in four paragraphs fits one card with or without stars, while a 200 word review now splits cleanly onto 1 / 2 and 2 / 2 instead of squeezing into smaller type. Seven new JVM tests cover the cover floor, the tight label gap, the dynamic card height, safe zone centring and the measurement driven type step, and all 479 JVM tests pass. The signed APK carries CN=Gerry, versionCode 71, and is not debuggable. No library was added. The v1.3.4 TTS and cold start work and the v1.3.5 to v1.3.8 quote and card work are unchanged. This release was published without booting an emulator or pausing for a manual phone check, so real device verification is still pending.

**1.3.8**: Share cards keep one centred header at every length. The cover, the FINISHED pill, the stars, the title and the author now stack straight down the middle of the card for short, medium and long entries, so no tier falls back to a lopsided two column header. The pill wraps only its own text instead of stretching across the card, and the stars, title and author sit centred underneath it. Type size and header spacing shrink together as text grows, and the review body is centred in its box, so a full length review fills the card with even margins above and below instead of leaving a gap at the bottom. The left accent bar now runs the whole height of the MY REVIEW label and body text rather than stopping after two lines. Paragraph splitting is exact: only a blank line in the original text starts a new paragraph, so sentences inside one paragraph never break into separate blocks, and the preview and the exported PNG stay identical. Eight new JVM tests cover the centred header, the compact pill, the full height accent bar, paragraph preservation and one card fit, and all 472 JVM tests pass. The signed APK carries CN=Gerry, versionCode 70, and is not debuggable. No library was added. The v1.3.4 TTS and cold start work and the v1.3.5 to v1.3.7 quote and card work are unchanged. This release was published without booting an emulator or pausing for a manual phone check, so real device verification is still pending.

**1.3.7**: Reviews and highlighted quotes now share one card layout engine. Single line breaks join into a sentence while blank lines keep a real paragraph break, and stray semicolons or commas are trimmed from author names. Type size, line height and header spacing step down smoothly as text grows, so a 200 word review in four paragraphs fits on one story card and stays readable. Longer text splits at paragraph or sentence boundaries into numbered cards instead of being cut off, and all cards are sent together. The review sheet now has a top right close icon, a full width Share button and one centred Save and close or Skip for now action, with a live word and card count under the input. The quote toolbar shows the same count, and the preview draws the same wrapped lines as the exported PNG. Sixteen new JVM tests cover the layout maths and all 464 JVM tests pass. The signed APK carries CN=Gerry, versionCode 69, and is not debuggable. No library was added. The v1.3.4 TTS and cold start work and the v1.3.5 and v1.3.6 quote selection work are unchanged. This release was published without booting an emulator or pausing for a manual phone check, so real device verification is still pending.

**1.3.6**: Fixed the drag bug where the purple highlight stopped 5 lines above the end handle while the word count kept growing. The highlight and both handles now use one resolved display snapshot per paragraph, published to the geometry index in the same composition pass, so the SpanStyle range and the handle anchors cannot disagree by a frame. Default selection from a TTS sentence now snaps from the exact first character of its first word to the exact last character of its last word, keeping closing punctuation and dropping only surrounding whitespace. `SentenceLineLayout` now maps inserted sentence breaks back to a raw offset that round trips exactly, and handle placement keeps the whole teardrop inside the padded viewport at every width. Added 13 end-to-end JVM tests that run realistic multi-sentence and multi-paragraph chapters through TextSentences, SentenceLineLayout and SelectionMath. All 453 JVM tests pass, the signed APK carries CN=Gerry, and no library was added. The v1.3.4 TTS and cold-start work and the v1.3.5 quote-assembly work are unchanged. This release was published without booting an emulator or pausing for a manual phone check, so real-device verification is still pending.

**1.3.5**: Quote selection now has one source of truth. The highlighted span, live word count, Copy and Share all come from the same normalized selection range, so the sentence highlighted on entering quote mode is the exact text exported when you tap Copy or Share right away. The seeded selection uses the TTS index's exact offsets instead of searching for sentence text again. Highlighting uses one uniform colour across lines, sentences and paragraphs, and the TTS sentence wash no longer paints underneath while quote mode is active. Copied quotes join sentences with spaces, keep real paragraph breaks as blank lines, trim stray whitespace and skip scene breaks and illustration rows. Both teardrop handles now have 56dp touch targets, stay inside the viewport, keep clear of Android's edge-back gesture and cannot be hidden behind the bottom pill. The list reserves room for the action bar, nudges both handles into view when quote mode starts, and auto-scrolls smoothly while a handle is held near an edge. Dragging can cross handles, lines, paragraphs and illustrations without collapsing or corrupting offsets, and list scrolling is locked only while a handle is held. The selection maths and quote assembly are pure JVM code with 30 new tests. All 440 JVM tests pass, the signed APK carries CN=Gerry, and no library was added. The v1.3.4 TTS threading and cold-start work is unchanged. This release was published without booting an emulator or pausing for a manual phone check, so real-device verification is still pending.

**1.3.4**: Fixed the real-device TTS hang and crash by moving every TextToSpeech constructor, voice query and speak or shutdown call onto one private background thread with a Looper. Init is lazy, bounded by a five second watchdog, recovers from dead engines and engine errors, and falls back to a clean error state instead of freezing. Utterances longer than the engine limit are chunked, rapid transport taps are coalesced, and stale or out of range utterance callbacks are ignored. Voice loading now has its own Looper thread and timeout, audio focus pauses playback on loss or headset unplug, and the ten times per second readiness poll is gone. Cold start no longer reads the library, preferences or migration flags on Main, and the opening icon animates in the draw phase with no per-frame recomposition. Book parsing, cursor commits and cover decoding moved off Main, deleted books stop playback, and teardown releases the engine, media session and receiver cleanly. All 410 JVM tests pass, the signed APK carries CN=Gerry, and the release was published without booting an emulator or pausing for a manual phone check. Real-device verification is still pending.

**1.3.3**: Fixed the fullscreen viewer opening small EPUB bitmaps at native size instead of fitting the screen, and restored vertical swipe-to-dismiss inside the existing single gesture loop. A second finger cancels a pending swipe on the same frame, so the first pinch still zooms on the first attempt. Caption numbers no longer appear on a line above their description: the shared tokenizer now joins a leading figure or section label to the sentence that follows it, so the page and TTS agree. Pan limits use the viewport-fitted display size. All 386 JVM tests pass, the signed APK carries CN=Gerry, and the release was published without booting an emulator or pausing for a manual phone check. Real-device verification is still pending.

**1.3.2**: Caption coalescing moved out of the HTML DOM into one deterministic pass on the flat extracted stream, so deep `div` trees, `dl`/`dt`/`dd`, layout tables, hidden page anchors and invisible Unicode can no longer split a figure number from its caption. Invisible-only blocks are dropped, labels are normalised, emphasis spans on both halves land on the exact characters, and a later illustration's anchor never moves. The fullscreen viewer now uses a single stable gesture loop keyed only on image identity: a staggered second finger arms zoom on the first pinch from fit scale, unmeasured zero-size bounds cannot clamp the first frame away, and all zoom and pan maths is pure JVM code. Headings, lists, blockquotes and scene breaks stay protected, captions never cross an image, and long narrative is never absorbed. No migration was added, so books with old split captions need a fresh EPUB import. All 375 JVM tests pass, the signed APK carries CN=Gerry, and the release was published without booting an emulator or pausing for a manual phone check. Real-device verification is still pending.

**1.3.1**: Figure numbers now merge into their captions across every EPUB markup shape. Two adjacent caption blocks, nested `div` wrappers, table layout cells and an explicit figure number followed by a short plain paragraph all collapse into one CAPTION before offsets are calculated, so italic and bold spans on both halves, TTS offsets, the illustration above and every later plate anchor stay exact. A caption that starts with a number and a line break, such as `<i>9.</i><br/>Poster dramatizing...`, has only that leading break collapsed into a space, while a later break before a credit line is preserved. Captions stay speakable in TTS with sentence highlighting, comfort-zone scrolling and selection, and the strict guards still protect headings, list items, blockquotes and scene breaks. No new migration was added, so books with the old split caption shape need a fresh EPUB import. All 347 JVM tests pass, the signed APK carries CN=Gerry, and the release was published without booting an emulator or pausing for a manual phone check. Real-device verification is still pending.

**1.3.0**: Numbered captions now merge across the messy markup real EPUBs use. Extraction recognises `figcaption`, `epub:type="caption"`, `role="doc-caption"` and the common publisher caption classes, then scopes short text inside `figure`, `.figure`, `.image` and `.plate` wrappers. For plain unclassed HTML it merges an illustration followed by a standalone figure number and a short description, and it styles single short paragraphs that begin with a recognised label. Empty `&nbsp;` spacers no longer break the pair. Labels include plain numbers plus `Fig.`, `Figure`, `Plate`, `Map`, `Photo`, `Illustration`, `Illus.`, `Diagram`, `Chart`, `Image` and `Table`, with Arabic, chapter-dotted and Roman numbering. The merge happens in the DOM before offsets exist, so emphasis on both halves, TTS offsets, the illustration above the caption and every later image anchor stay exact. Headings, list items, blockquotes, scene breaks, long prose and unprefixed prose are never reclassified. Captions render at 85% of body size in muted ink that clears WCAG AA on both palettes, with a tight top gap and a clean bottom gap, and they stay in the normal TTS flow. No new migration was added, so books with the old split caption shape need a fresh EPUB import. Full ZIP backup and restore were audited end to end. New backups use portable paths and include every cover, EPUB and plate regardless of filename; older backups with absolute paths and missing semantic fields still restore. Restore streams into a staging directory, validates entries, sizes and book references, then swaps files into place and commits the library, so a corrupt or truncated archive leaves the existing library untouched. Zip-slip paths, unexpected entries and missing directories are handled defensively. All 342 JVM tests pass, the signed APK carries CN=Gerry, and the release was published without booting an emulator or pausing for a manual phone check. Real-device verification is still pending.

**1.2.9**: Numbered figure captions in books such as the Oxford Very Short Introductions now have their illustrations above them. The audit found four ways a valid plate could disappear, and all four are fixed. Hrefs are resolved against the chapter's own directory with URI dot-segment rules, with queries and fragments stripped, percent escapes decoded, case-insensitive ZIP lookup and an OPF manifest fallback. The marker pass now reads Jsoup attributes by local name, so it catches `img src`, SVG `image href` and `image xlink:href`, and `object type="image/..." data`, including image-only figure blocks. An inline use of the cover file is no longer thrown away just because the same image is the book cover. Captions use `figcaption` and the common publisher caption classes, and a figure number in its own child block is merged into the caption text so it cannot strand `9.` on a paragraph above the words. CAPTION paragraphs render in smaller, muted ink with a tight gap under the image, and they stay in the normal TTS flow with emphasis, sentence highlight, comfort-zone scrolling and selection intact. Opaque photographs sit directly on true black with rounded corners; only images with an alpha channel get a warm muted backdrop. Sizing is bounded from one shared helper, decoding stays off the main thread with a bounded cache, and the audit found no debug logs, dead helpers or per-frame allocations on the reading path. Existing libraries get a one time pass under `illustration_caption_version`, which re-reads the stored EPUB, saves recovered plates under separate filenames, and moves reading position, chapter bounds and image anchors through the shared remapper. CAPTION roles and illustration assets round-trip through SharedPreferences and full ZIP backups. All 331 JVM tests pass, the signed APK carries CN=Gerry, and the release was published without booting an emulator or pausing for a manual phone check. Real-device verification is still pending.

**1.2.8**: EPUB structure now reads the way books are laid out. Scene breaks from `<hr>` and the common asterisk or ornament wrappers become their own paragraphs and draw as a muted centred divider, and the voice steps straight over them. Bulleted and numbered lists carry their markers as display metadata, with a hanging indent so wrapped lines line up under the words while TTS offsets, italics and bold stay on the original characters. Footnote reference links, standalone numeric superscripts and footnote or endnote asides are removed before text is extracted, so the voice no longer says things like country1 or reads a note in the middle of a paragraph. Ordinals such as 19th and date suffixes such as 1st stay intact. Intentional `<br>` line breaks survive as newlines for poems, lyrics, epigraphs and letters, with redundant runs and leading or trailing breaks normalised so ordinary prose is unchanged. Books already in the library get a one time pass with its own version flag, using the shared index remapper to carry reading position, chapter bounds and illustration anchors across added dividers and removed notes. All new roles and list markers travel through ZIP backup and restore. All 309 JVM tests pass, the signed APK carries CN=Gerry, and an audit found no debug logging or new per frame allocations in the reading path. This release skipped the manual phone check as requested, so real-device verification is still pending.

**1.2.7**: The block quote accent bar is visible now. v1.2.6 drew it as a second box stretched with `fillMaxHeight()`, which works in a fixed-height layout and does nothing in a lazy list: a `LazyColumn` measures items against an unbounded maximum height, `fillMaxHeight()` against an unbounded maximum is a no-op, and an empty box with only a width and a background therefore measured to zero. The indent still applied because padding is layout, which is exactly the reported symptom, quotes that were indented but unmarked. The bar is now painted with `Modifier.drawBehind` on the quoted paragraph's own container, so it has no layout at all and takes its height from the draw scope, which is the height Compose just laid the paragraph out at. It is 3dp wide with 1.5dp rounded ends, sits in the first 3dp of the 16dp start indent, and leaves 13dp of clear space before the text, so the text does not move on upgrade. The colour was the other half of the problem: the old tone was too close to black to read at that width. On the AMOLED page the bar is now `#7A6AA6`, about 4.4:1 against true black and brighter than the selection wash while dimmer than the reading ink, and the high-contrast mode uses `#5B4A8C`, about 7.4:1 against white. BODY and HEADING paragraphs, inline emphasis, the spoken highlight and selection are all untouched. All 297 JVM tests pass and the signed APK carries CN=Gerry. This release skipped the manual phone check as requested, so real-device verification is still pending.

**1.2.6**: The page now keeps the book's structure. The extractor flags `<blockquote>` elements and the paragraphs publishers tag with `blockquote`, `extract`, `quote` or `epigraph`, and the reader draws them with a 16dp indent and a thin 2dp accent bar in the margin, muted violet `#574A78` on the dark page and warm grey `#4A4742` in high contrast. Italics and bold are stored as character ranges rather than markup, so `<em>`, `<i>`, `<strong>` and `<b>` render as real type while the stored text stays byte for byte what TTS, sentence boundaries, selection and share quotes already address. Emphasis paints first and the spoken highlight layers on top, so an italic word that is being read still lights up. Books already in the library get this on first launch through a pass with its own version flag, which re-reads each stored EPUB, matches the fresh structure onto the paragraphs on disk and leaves reading position, chapter bounds and illustration anchors untouched. TTS auto-scroll is rebuilt around a comfort zone. The spoken sentence is measured from its real line bounds, so the page follows the sentence and not a paragraph guess. Inside the zone between the top anchor and 70 percent of the reading area the page does not move at all, and the highlight simply walks down. Past that line, or above the anchor after skipping back, it makes one smooth glide that lands the first line about 7 percent below the top bar. A sentence taller than the zone anchors by its first line and never oscillates, and any drag or fling from your finger suppresses the follower for a short window, even a forced focus. The policy is pure Kotlin with no Android dependency, so every branch is tested on the JVM. All 288 JVM tests pass and the signed APK carries CN=Gerry. This release skipped the manual phone check as requested, so real-device verification is still pending.

**1.2.5**: EPUB import runs on Jsoup now. Each chapter is parsed into a real document, the illustrations are anchored first, and then every element that is not reading text is removed at the source: `head`, `script`, `style`, `svg`, `img`, `nav`, `title` and `desc`. Two defects go with them. The object replacement character that converters leave where an image used to be can no longer reach the page at all, so no invisible box sits inside a sentence and TTS never stumbles on one, and a section title that front matter prints twice now survives once. The default reading page is warmer as well: body text is soft off-white `#CFCBC4` on true black `#000000` instead of pure white, which keeps the contrast high while removing the halation that made long sessions tiring, and the spoken sentence is marked with a low-glare violet wash instead of a lit lavender block. Books already in the library are repaired once on launch, with the reading position, chapter boundaries and illustration anchors moved onto the paragraphs that remain. All 272 JVM tests pass and the signed APK carries CN=Gerry. This release skipped the manual phone check as requested, so real-device verification is still pending.

**1.2.4**: The reader top bar is one line per row now, and it stays that height. A long book title used to wrap to two lines and get cut off by the bar, so the end of the title was simply unreadable. Title and chapter name are both single line marquees with a 1.2 second pause before they start and a gentle glide, which means a short title sits completely still and only a title wider than the bar moves. The reading percentage stays pinned to the left of the chapter link and never scrolls or shrinks. The bar also stopped naming chapters its own way: the top bar and the Contents sheet read one shared list, so a book whose contents say "4: The Old House" no longer reads "Chapter 4: The Old House" in the bar and something else one tap away. Separately, the literal "Unknown" lines that appeared beside chapter headings are gone. They came from the converters that produce EPUBs, which write a fallback description onto decorative dividers, either as `alt="Unknown"` on the image or as `<title>Unknown</title>` on the SVG wrapper around it, and the wrapper title sat in the body where the metadata pass never looked. Both are now dropped at the source, a fallback description is never stored as an image description, and a one time migration rewrites books already in the library while moving the reading position, chapter boundaries and illustration anchors onto the paragraphs that remain. All 257 JVM tests pass and the signed APK carries CN=Gerry. This release skipped the manual phone check as requested, so real-device verification is still pending.

**1.2.3**: The quote card no longer says "YOUR HIGHLIGHT". It now shows the authored chapter title the quote came from, and the progress card shows the same title in the band between its progress bar and the book title. Both cards read the title from one helper and one shared layout, so the Canvas export and the Compose preview cannot drift. Only real chapter metadata is used: a book with no table of contents is not given "Beginning", a blank label is not replaced with "Chapter N", and "Chapter 4 of 12" is reduced to "Chapter 4", so no placeholder or total reaches a card. When there is no usable title the band is absent and nothing is drawn in its place. Long titles wrap at word boundaries and step down in size rather than being ellipsized. The finished card is unchanged. All 239 JVM tests pass and the signed APK carries CN=Gerry. This release skipped the manual phone check as requested, so real-device verification is still pending.

**1.2.2**: Library category swiping now gives one crisp vibration, not several. The pulse was still watching targetPage, which is chosen from the drag velocity and can flip back and forth while the finger is deciding, so one gesture could buzz repeatedly. The observer now watches currentPage, which only changes when the visible page really crosses the halfway point. PagerHapticTracker remains the only place a category haptic can fire, and it now holds a 100ms cooldown with an injected clock, so a jitter around the midpoint is swallowed and the rules are unit tested without waiting. The tracker is remembered on the pager state, so a recomposition can never reset it and re-fire. All 232 JVM tests pass and the signed APK carries CN=Gerry. This release skipped the manual phone check as requested, so real-device verification is still pending.

**1.2.1**: Library category swiping now buzzes exactly once. A swipe and a tab tap used to keep two separate lastPage guards, so a tap could pulse on click and again when the pager animation moved targetPage. Both paths now go through one PagerHapticTracker with a single lastPage value, and the pulse still fires as soon as the swipe commits. The finished share card prints the score as 4/5 or 4.5/5 instead of a bare number, with one formatter for the exported PNG and the preview. The Rate & review sheet no longer clips: the readout row has a 48dp minimum instead of a rigid height, Clear has room around its label, and the actions are now a full-width Share button above a two-column Skip and Cancel row. All 227 JVM tests pass and the signed APK carries CN=Gerry. This release skipped the manual phone check as requested, so real-device verification is still pending.

**1.2.0**: The finished share card now draws the selected rating. The Canvas exporter was asking the layout planner for a card without stars, so the exported PNG showed a gap even though the preview showed the score. Both renderers now read the same snapshotted rating and the same layout decision, with warm gold stars, a charcoal empty track and the numeric score inline. The Rate & review popup is now a full-width AMOLED bottom sheet with a compact header, a fixed-height star row and readout row, a spacious elevated review field, and Share, Skip and Cancel in one balanced action row. One stable pointer block handles tap and drag, ticks only when the snapped half-star value changes, and never resizes the sheet mid gesture. Library category swiping now pre-composes the neighbouring pages, interpolates the tab indicator from the pager offset fraction, and ticks the moment the target page changes rather than after the animation settles. All 221 JVM tests pass and the signed APK carries CN=Gerry. This release skipped the manual phone check as requested, so real-device verification is still pending.

**1.1.9**: Restoring a ZIP now brings the library back on screen immediately. File entries are read whatever order `manifest.json` arrives in, every book file path is rebuilt against the current app's books directory, and the library is committed durably before settings are applied. The restore no longer clears the library it just wrote, and it reports the exact book and file counts or a specific reason for failure. Finished books can now be rated from half a star to five stars in the share dialog, by tapping either half of a star or dragging across the row. The score is saved on the book, travels in the backup, appears in Book Details and is drawn as crisp half-filled stars on the finished story card. The card no longer repeats "Finished reading" under the FINISHED pill. All 218 JVM tests pass, including a cross-directory restore with a visible library state and rating layout checks with and without a score. The signed APK carries CN=Gerry. This release skipped the manual phone check as requested, so real-device verification is still pending.

**1.1.8**: All social cards are now free of chapter and page counts. The Finished card says "Finished reading" where it used to print "All 16 chapters read", the Progress card keeps its percentage and bar but no longer names a chapter, and the Quote card uses a fixed caption. One copy table in StoryLayout drives both the exported PNG and the preview, and the Instagram safe zones are unchanged. Backup and Restore is now a single portable .zip. It carries the EPUBs, extracted text, covers, inline images, every book record with its exact paragraph, sentence, scroll offset, chapter, category and stats, saved reviews and quotes, and every persisted setting from reader type and TTS voice to sort order and listening days. Both directions stream through Android's document streams in 64 KB chunks, show a thin progress bar, and restore by book id so a second copy of the same book never appears. The old CSV progress format is gone. Progress and counts now have one source of truth: reaching the last paragraph reports 100 percent and moves the book to Finished in the reader and in playback, and the Library tabs, Book Details, Stats, share cards and backup round-trip all read the same completion test and the same count helper. All 205 JVM tests pass and the signed APK carries CN=Gerry. This release skipped the manual phone check as requested, so real-device verification is still pending.

**1.1.7**: Real-device testing found two problems the JVM tests could not see. A faint line ran through the "Share reading progress" row in the long-press sheet. It came from the hairline border on the shared sheet wrapper: the border traced the scrollable content column, not the visible panel, so its bottom edge landed inside the menu. The sheet now draws no border at all, and the drag handle, surface tone and scrim mark its edge. Book Details was rebuilt again, this time as a stacked list. The previous version still had a fixed-width label column, so "Category" and "Progress" had nowhere to break except the middle of the word when text grew. Each label now sits above its value with the full width of the sheet, the Close button is a fixed footer outside the scrollable area, and the space under the last item grows with the system font scale up to two times. The same audit covered the rest of the app: unnecessary single-line caps and ellipsis were removed from navigation labels, the library title and search field, dialog titles, import categories, the reader top bar and opening screen, the selection capsule, TTS voice names and reader settings rows. Cover art placeholders and the share card canvas keep their own bounds by design. All 206 JVM tests pass and the signed APK carries CN=Gerry. This release skipped the manual phone check as requested, so real-device confirmation of the two fixes is still pending.

**1.1.6**: G-Book locks to portrait, so the reader, the fullscreen image viewer and every dialog stay in the layout they were designed for. Long pressing a book no longer opens a grey menu: every menu, dropdown, bottom sheet and dialog now sits on the same AMOLED surface, true black or one step of charcoal above it, with a single hairline border and no Material tonal tint washing the colour out. Book Details was rebuilt around the text it has to show. The old sheet capped its height, gave each field a line budget and shrank the type until it fit, which is how a title became "Keybo..." and a label broke mid word. It now wraps at word boundaries, never ellipsizes a field, and scrolls when a long title and four metadata rows need the room. All three share cards were redesigned for the 9:16 story canvas: the background still bleeds edge to edge, but the content now fills the safe middle zone, with roughly 13 percent reserved at the top for the profile row and 16 percent at the bottom for the reply bar, so nothing hides behind Instagram's own UI. Each card leads with a large hero cover, the brand lockup moved down inside the safe zone, and the Quote card gives its text the full column between the header and the attribution. One layout planner drives both the exported PNG and the in-app preview, and the JVM tests assert that every rectangle stays inside both safe margins. This release skipped the manual phone check as requested. All 208 JVM tests pass and the signed APK carries CN=Gerry, but real-device verification is still pending.

**1.1.5**: the fullscreen image viewer now runs on Telephoto, the open-source pan and zoom library, instead of G-Book's own gesture code. Every custom pinch, pan, fling and focal-point calculation is gone, together with the unit tests that guarded it. What is left is a thin frame around the library: Telephoto owns pinch zoom up to 5x, one-finger panning with real momentum, double tap zoom anchored on the pixel you touched, and double tap and hold to zoom with one finger. Because the viewer now tells the library where the artwork actually sits inside the letterboxed layout, edge clamping follows the image rather than the empty margin around it. A vertical flick closes the viewer, and it is armed only while the image sits at fit zoom so it can never fight a pan. A tap still inspects a zoomed image and closes it from the fit view, and the close button and the system back gesture both return to the exact reading position. Supporting the library meant moving the project to Kotlin 2.1.21, Compose 1.8 and compileSdk 35, while targetSdk stays at 34 so Android 15 runtime behaviour does not change in this release. This release skipped the manual phone check as requested. All 186 JVM tests pass and the signed APK carries CN=Gerry, but real-device verification is still pending.

**1.1.4**: the fullscreen image viewer pans the way a photo viewer does. Throw the zoomed image and it keeps gliding, slowing down frame by frame until it settles against the edge instead of stopping dead under your finger, and the next touch catches it mid flight. Zoom is anchored on the exact pixel you pinched or double tapped, including near a corner, and every frame of the zoom animation holds that pixel in place rather than drifting towards the middle. The image never leaves a gap at the edge: when a corner anchor would pull the artwork inside the viewport, the edge clamp wins. Closing from a zoomed state retracts along the same anchored path. Internally the viewer had one zoom animation for double tap, pinch and close, and the maths was covered by JVM tests. This release skipped the manual phone check as requested. All 208 JVM tests passed and the signed APK carries CN=Gerry, but real-device verification is still pending.

**1.1.3**: Pinching the fullscreen image viewer now holds its zoom when you lift your fingers. The cause was a second tap detector that could still fire after a pinch and animate the image back to 1x. All viewer gestures now live in one pointerInput block keyed on Unit, so no scale or offset change can tear it down. Active pinch and pan write directly to the rendered state in the pointer callback, with an absolute pinch baseline and edge clamping, which removes the animation lag and stutter. Double tap still toggles smoothly between 1x and 2.5x around the tap point, and swipe to dismiss still works only at 1x. This release skipped the manual phone check as requested. All 200 JVM tests pass and the signed APK carries CN=Gerry, but real-device verification is still pending.

**1.1.2**: The TTS follower no longer pulls the page back to an inline image. Illustrations now occupy their own reader rows, so the follower maps the spoken paragraph to the exact text row before it measures the highlighted sentence. The scroll target comes from that text row and lands on the sentence, and an image crossing no longer leaves a forced focus that fights a manual scroll. The fullscreen viewer now uses one gesture detector: above 1x a single finger pans at 1:1 speed in every direction with edge clamping, swipe to dismiss is off above 1.01 times zoom, and pinch zoom, double tap and 1x swipe to dismiss still work. This release skipped the manual phone check as requested. Every JVM test passes and the signed APK carries CN=Gerry, but real-device verification is still pending.

**1.1.1**: The G-Book icon on the Quote, Reading Progress and Finished share cards now sits on the same optical centre as the dash and the capital B in -Book, while the lockup stays flush with no gap. All three story cards are larger and bolder, with wider panels, bigger covers and cleaner margins. The Finished card now sizes its review block from word count, so a short note stays punchy and a long one grows into the available space without clipping. The Library and Stats screenshots in the README and on the landing page are updated to the current AMOLED dark UI.

**1.1.0**: G-Book is now an EPUB-only reader. PDFBox and every PDF importer, reflow path and metadata
scan are gone, and the picker accepts EPUB files only. If an older library still has a PDF entry,
it is simply hidden on upgrade. EPUB books, chapters and saved progress are untouched. Crossing an
inline illustration during TTS no longer makes the page shake: the follower and the late-layout
check now share one absolute scroll target, and the same layout correction is never applied twice.
The fullscreen image viewer behaves like a photo viewer, with pinch zoom from 1x to 5x anchored
under the fingers, smooth double tap zoom between 1x and 2.5x, bounded panning, and swipe to
dismiss at 1x. Close button and back gesture both return to the exact reading position.

**1.0.2**: the first sentence after an inline image now stays on screen during TTS in both EPUB and PDF. Each image records its own proportions at import time, so the reader reserves the exact space it needs before the picture finishes decoding and scrolling no longer shifts under the highlight. When the voice crosses an illustration, the page is checked again after the scroll settles and held at the focus line until the sentence is fully inside the reading area. PDF reflow no longer joins a contents entry or a short heading to the first sentence of the next page, so a line such as EPILOGUE Dear Sixth Hokage stays separate from the story that follows it. A page with only a handful of lines is treated as a title or contents page, while ordinary paragraphs that run over a page break still join as before. The G-Book icon on the quote, progress and finished share cards is now the same height as the capital B in -Book, with the two still sitting flush.

**1.0.1**: the share cards are fixed, and so is the reading page behind them. Every card now opens with the same G-Book lockup the app uses at the top of the Library and Stats screens: the logo tile and the wordmark sit flush, so the header reads as one word instead of two separate parts. That covers the progress card, the quote card and the finished book card, which means a run of shares all line up. The quote and finished cards also carry the same centring and baseline as the progress card, so the icon does not sit higher on one card than on another. On the reading page, the highlight now holds the sentence at the focus line after it crosses an illustration. Previously a half finished scroll could leave that sentence low on the page with the artwork still filling the screen, and the correction pass then accepted the position because the sentence was technically visible. The scroll target is now calculated from a single layout measurement, so the row top and the sentence top can no longer come from different frames.

**1.0.0**: the first sentence after an inline illustration now gets focused immediately, in both EPUB and PDF, so TTS highlighting can no longer stay stranded on the image. PDF author discovery checks the document information field, then XMP creators, then a careful scan of the title and copyright pages, then the original filename. Books imported earlier get their authors filled in on next launch without touching saved progress. Share cards now use the same icon plus -Book lockup as the app's top bars, with a clearer cover wash behind the text. Library and Stats use a three-tier AMOLED hierarchy: true black top bar and floating navigation, one elevated charcoal step for the content, and shaded stat sections with purple rails and dividers.

**0.9.5**: PDFs now read like EPUBs. Text is extracted with PDFBox using each line's font size and position, then rebuilt into continuous paragraphs. Words split at a line break are joined again, running headers, footers and lone page numbers are dropped, and bookmarks or detected headings become chapters. PDFs go through the same reader, TTS, stats, share cards and backup path as EPUBs, so sentence highlighting, auto-scroll and saved progress behave the same way in both formats. Embedded images are now shown in the reading flow for both EPUB and PDF, in place and at the right aspect ratio. Tap one to open the fullscreen viewer and pinch to zoom. Images are decoded off the main thread, downsampled and cached with a byte limit, and cleared when memory runs low, so image-heavy books stay smooth. TTS and auto-scroll step past image blocks without losing the sentence position.

**0.9.2**: startup is fixed. The one-time paragraph remap introduced in 0.9.1 now runs on a
background thread with its own error handling, so a large library can no longer hold the app on the
logo or leave it on a black screen. The remap also stopped scanning the whole book with a regular
expression, which took minutes on a long novel on Android. The library and the parser version are
now committed in a single preferences write, so an interrupted remap can never run twice. The
abbreviation fix is unchanged, and it now also holds when the source file contains a hard line
break inside a sentence: `Mrs.` followed by a newline and `Macauley` stays on one line.

**0.9.1**: abbreviation splits are fixed at the source. Paragraph splitting now uses the same
sentence boundaries as the reader, so a line break, non-breaking space, HTML entity or inline tag
after `Mrs.` no longer separates it from the name that follows. Sentence boundaries are detected
on a normalized view and mapped back to the original text, so selection, quotes and TTS still
address the untouched paragraph. Existing books have their saved paragraph and chapter indexes
remapped once on first launch, without losing progress.

**0.9.0**: the TTS follower uses the native scroll-to-item API with a measured content offset, so
it targets an absolute position instead of accumulating scroll corrections. Sentence boundaries
come from the platform's Unicode sentence segmenter. An abbreviation guard keeps Mrs. Macauley,
J. K. Rowling, U.S. and decimals together on one line instead of splitting them into tiny utterances.

**0.8.9**: the reading page now derives its top and bottom padding from the same safe area the TTS
follower uses. The first sentence of a book can reach the focus line instead of hiding under the
header. The follower re-measures the rendered sentence after each scroll and corrects any remaining
position, while the top-to-bottom flow and near-bottom reset stay the same.

**0.8.8**: the reading page now measures the highlighted sentence from its live layout coordinates
and checks again after each scroll, so it cannot drift above the header. The highlight still walks
down sentence by sentence and returns near the top when it nears the bottom. A sentence that fills
most of the screen is reset immediately.

**0.8.7**: the active TTS sentence now starts and resets near the top of the readable area, safely
below the header. It then moves down sentence by sentence. When it nears the bottom, the page steps
smoothly so the next sentence returns to the top focus instead of starting mid-screen. Long
sentences still start at the safe top, and the top-to-bottom reading flow is unchanged.

**0.8.6**: the contents now includes readable sections such as Introduction, Preface, Foreword,
Prologue, Interlude, Epilogue, Afterword and Appendix. Only technical pages such as Cover,
Copyright, the contents page itself and the index stay out. The reader, Stats, notification, share
cards and backup restore all read the same chapter list, so the count and labels agree everywhere.

**0.8.5**: consecutive duplicate part headings are folded into one, so a book no longer shows
"Part One" twice in a row, while the chapters under each part stay in the contents, stats,
notification, share cards and backups. The TTS player on the reading page is now a floating
capsule with the same inset, surface and shadow as the bottom navigation on the other pages. Long
book titles, chapter names and author names wrap cleanly in Stats and the library list instead of
being cut off or shrunk.

**0.8.4**: sentences are split properly. Abbreviations, titles and initials keep their periods,
so a line no longer reads just "Dr." or "Mrs." with the rest of the sentence on the next line.
Decimals, dotted acronyms such as U.S. and e.g., and names like J. K. Rowling stay in one piece. An
ellipsis is spoken as a pause instead of the word "ellipsis", while the page keeps the original
punctuation. Multi-part books keep every part in the contents: when a part restarts at Chapter One,
those chapters appear under their own part instead of being dropped as duplicates, and the reader,
stats, notification, share cards and backups all read the same list.

**0.8.3**: the highlight now starts and resets near the top of the page instead of the middle, so
reading runs from the top down. The rest of the listening behaviour is unchanged: the highlight
walks down the page, the page steps only when it reaches the bottom area, and scrolling away while
it plays brings the page back on the next sentence.

**0.8.2**: the reading page now puts every sentence on its own line, so the TTS highlight always
starts at the left margin instead of partway along a line. Listening scrolls the way reading
does: the highlight walks down the page and the page only steps when it reaches the bottom area,
then it lands near the top of the page so the next lines are already in view. You can scroll anywhere
while the voice plays and the page returns to the highlight on the next sentence; pause and you
can scroll freely, press play and it comes back. Paragraph gaps now scale with the type size.

**0.8.1**: chapter names are now cleaned up from EPUB and PDF tables of contents, with duplicate
and near-duplicate entries merged and front matter left out of the chapter count. The chapter
picker shows titles only, and reading progress stays in step across the reader, library, stats,
notification, share cards and CSV backups. Opening a book goes straight to a stable loading
screen with no black flash and no jumping text. The notification keeps the TTS controls but drops
the seek bar, and lock-screen controls still work. Share cards now show the current chapter below
the progress bar, fit long titles, and leave out the old footer and divider. Scrolling, transitions
and menus were checked again for smooth 120Hz behaviour, with cover decoding and TTS cleanup
tightened up across the app.

**0.8.0**: long-press menu header no longer clips long titles or author names. Text shrinks to fit
and wraps instead of stopping mid-word. The whole app now asks for the display's fastest refresh
rate, including the launch fade, and scrolling at 120Hz no longer re-scans every sentence in the
book on each recomposition. Cover art is downsampled and cached with a bounded,
memory-pressure-aware cache. The TTS watchdog can no longer outlive its service, and the wake lock
is held only while playback is active.

**0.7.5**: large update with haptic feedback, a book-opening animation, floating bottom navigation,
modern dark mode with an AMOLED reading page, free-form quote selection, a redesigned share card,
dynamic font scaling for long quotes and reviews, backup/restore fixes, synced chapter progress,
and a chapter-aware media notification. Later passes refined TTS scrolling so the highlight walks
down the page and the page steps only when it reaches the bottom, fixed long-press menu placement
and truncation, and repaired EPUB chapter parsing for files with unbound namespace prefixes or an
external DOCTYPE.

**0.6.3**: reader top bar no longer clips when fullscreen is toggled. Stable safe-area padding
keeps the title, chapter, Share and Settings clear of the status bar and display cutout, and the
chrome now fades in place instead of sliding off the top edge. Opening a book is a soft
cross-dissolve rather than a full-height slide: the book title appears on the same paper while the
text parses, so there is no blank screen and no sudden jump. Android's Reduce Motion setting is
respected. Repo root tidied and a per-version phone-test staging folder added.

**0.6.2**: reader top bar reworked so Share and Settings stay fully visible; strict
one-line ellipsis on book and chapter titles; bottom-origin slide-up when a book opens;
motion timed to the highest supported refresh rate; Library is the destination for every
fresh launch.

**0.6.1**: durable exact TTS resume, restored sentence scrolled into view, unified
motion and ripple polish.

**0.6.0**: reader settings split into Page / TTS tabs; library detail typography
auto-sizes before it ellipsizes.

**0.5.7**: Page and TTS settings separated, quarter-step font weight and pitch, details
sheet that adapts to locked font scale.

**0.5.6**: hierarchical EPUB navigation, exact chapter anchors, paused TTS seeking,
synchronised chapter identity.

## Known limitations

- Signed with a self-generated release key, not a Play Store key, so no store distribution.
- Installing this build over an earlier debug-signed one requires an uninstall first.
- EPUB only. No PDF, MOBI, AZW3 or CBZ.
- TTS currently supports English (US and UK) and Bahasa Indonesia. Voice quality depends on the
  voices installed on the device.
- No sync between devices; progress lives on the phone and in CSV backups.

## License

No license file yet, so all rights reserved for now. Open an issue if you'd like to use
part of it and we'll sort something out.

---

Made by [Gerry](https://github.com/gerryksyn). Free to use, works offline, collects nothing.
