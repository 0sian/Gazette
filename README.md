<div align="center">

<img src="docs/icon.png" width="132" alt="Gazette icon" />

# Gazette

**Your RSS feeds, delivered as a daily newspaper.**

Gazette sets the feeds you follow as a finite paper that's ready when you wake up. You turn the pages by folding them over, and when you reach the back page you've read today's news. No infinite scroll, no algorithm, no account.

[![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)](#build-it)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-UI-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![RSS](https://img.shields.io/badge/RSS-first-F26522?logo=rss&logoColor=white)](#features)
[![GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-9B2C1F)](LICENSE)

<br />

<img src="docs/hero.png" alt="Gazette: a section page, a page mid-fold, the reader at night and the back page" />

</div>

<br />

## Features

- **A paper, not a feed.** Every page is exactly one screen: a lead story with its picture, smaller stories beside it, briefs underneath. Nothing scrolls.
- **Pages are sections.** Group feeds into pages such as *Tech* or *Sport*, and put them in whatever order you like.
- **Rank sets the space.** Drag feeds to rank them within a page. Rank 1 gets the lead story, ranks 2–3 the medium slots and the rest the briefs. Quiet feeds give their space to the feeds below them, and a busy section continues onto another page instead of getting squeezed.
- **One edition a day.** The paper is set in the background around 05:30 and kept on the phone. Like a printed paper, it never changes once it's out: news that breaks during the day is in tomorrow's. A story is never printed twice, and the same story from two feeds appears once.
- **Breaking news, if you want it.** Turn it on for a page and a story under four hours old that two or more of its feeds are carrying takes the lead.
- **Pages that fold.** Drag from anywhere and the page folds over from that point, showing its back and the page beneath. Pull a corner and it peels; pull the middle and the whole sheet turns.
- **Read in place.** Tap a story for a clean reader view. Stories are fetched ahead of time on Wi-Fi, so the morning paper reads offline. When the page itself can't be read, the reader falls back to the full text the feed sent, or to the summary and a link to the original.
- **An archive.** The last seven editions, readable offline.
- **Large print and TalkBack.** At large font sizes the paper sets fewer, bigger stories to a page instead of cutting headlines short, and from 150% it switches to a single column. Stories, menus and settings all work with TalkBack.
- **Day and night.** Cream newsprint or a dark paper, following the system or your choice.
- **OPML in and out.** Bring your subscriptions from another reader, and take them with you.
- **Local and private.** Gazette talks only to the feeds and article pages you follow. No account, no analytics, no ads and no backend.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/01_front.png" width="200" /><br /><sub>The front page</sub></td>
    <td align="center"><img src="docs/screenshots/09_fold_middle.png" width="200" /><br /><sub>Turning a page</sub></td>
    <td align="center"><img src="docs/screenshots/04_end.png" width="200" /><br /><sub>The back page</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/14_reader.png" width="200" /><br /><sub>The reader</sub></td>
    <td align="center"><img src="docs/screenshots/07_night.png" width="200" /><br /><sub>The night paper</sub></td>
    <td align="center"><img src="docs/screenshots/12_page_feeds.png" width="200" /><br /><sub>Ranking a page's feeds</sub></td>
  </tr>
</table>

<sub>The edition shown is fictional: the stories, feeds and pictures come from the app's test data.</sub>

## How it works

| Layer | What it does |
| --- | --- |
| **Layout engine** | Pure Kotlin with no Android in it: ranked feeds and stories go in, pages of slots come out. It merges copies of the same story across feeds, shares each page's space between feeds by rank, sends unused space down the ranking, and overflows onto "continued" pages. |
| **Edition builder** | A WorkManager job fetches the feeds, runs the engine, downloads pictures (using a story's share image when the feed only has a thumbnail), then stores the layout and a frozen copy of every story. The paper and the archive never touch the network. |
| **The paper** | A Compose pager where each page is one screen. The fold is drawn by clipping the page along the crease, reflecting the lifted part and shading it like paper. |
| **Reader** | Fetches each story's page and keeps the better of Readability's text and the page's own article element, then strips bylines, promos and other furniture. |

```
engine/                      layout engine (pure Kotlin, JUnit)
app/src/main/java/dev/osianj/gazette/
├── data/                    Room database, feeds and pages
├── fetch/                   feed fetching and parsing, pictures
├── edition/                 overnight builder, scheduling, page capacity
├── reader/                  article extraction
├── opml/                    import and export
└── ui/                      paper, page fold, reader, settings, archive, theme
```

The design is described in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Build it

You need the Android SDK (platform 37) and JDK 21.

```sh
git clone git@github.com:0sian/Gazette.git
cd Gazette
echo "sdk.dir=$HOME/Android/Sdk" > local.properties   # your SDK path
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Open Gazette, add a few feeds (or import an OPML file) in **Settings → Pages and feeds**, and your first edition is set straight away.

```sh
./gradlew test                   # engine and app tests (Robolectric)
./gradlew verifyRoborazziDebug   # fail if the UI no longer matches the reference screenshots
./gradlew recordRoborazziDebug   # re-render them after a deliberate change
python3 tools/readme_images.py   # rebuild the pictures in this README from them
```

If your default JDK is newer than 21, point Gradle at 21: `JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew test`.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Gazette is free software under the [GNU General Public License v3.0](LICENSE).

## Credits

- Set in [Playfair Display](licenses/OFL-PlayfairDisplay.txt) and [Source Serif 4](licenses/OFL-SourceSerif4.txt), under the SIL Open Font License 1.1.
- Article extraction uses [Readability4J](https://github.com/dankito/Readability4J) (Apache License 2.0), a Kotlin port of Mozilla's Readability.
- Feeds are parsed with [RSS-Parser](https://github.com/prof18/RSS-Parser) and pages are reordered with [Reorderable](https://github.com/Calvin-LL/Reorderable).
