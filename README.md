# Gazette

Your RSS feeds, delivered as a daily newspaper.

Gazette turns the feeds you follow into a finite, paginated paper that's ready when you
wake up. You turn the pages by folding them over, like paper, and when you reach the back page you've read
today's news. No infinite scroll, no algorithm, no account.

<p align="center">
  <img src="app/src/test/screenshots/01_front.png" width="260" alt="Front page of a sample edition">
  <img src="app/src/test/screenshots/05_turning.png" width="260" alt="A page mid-turn">
  <img src="app/src/test/screenshots/04_end.png" width="260" alt="The back page">
</p>

> **Status:** early development. Feeds, pages and ranking, the layout engine, the paper,
> overnight generation, the offline archive and the reader work; final polish is in
> progress. See
> [the milestone plan](docs/ARCHITECTURE.md#milestones). (The screenshots use a fictional
> sample edition.)

## How it works

- **Pages are sections.** Group feeds into pages such as *Tech* or *Finance*, then name
  and order them however you like.
- **Rank sets the space.** Drag feeds to rank them within a page. Rank 1 gets the lead
  story, ranks 2–3 get medium slots, and the rest get briefs. Quiet feeds give their space
  to the feeds below them, and busy pages continue onto an extra page instead of getting
  squeezed.
- **One edition a day.** The paper is put together in the background overnight and stored
  on the device, along with the last seven editions, so the archive works offline.
  Like a printed paper, an edition never changes once it's out: news that breaks during
  the day is in tomorrow's.
- **Large print.** At large system font sizes the paper sets fewer, bigger stories to a
  page instead of cutting headlines short, and from 150% it switches to a single-column
  large-print layout. Stories, menus and settings work with TalkBack.
- **Read in place.** Tapping a story opens a clean reader view, with a link to the original.

## Privacy

Gazette is entirely local. It talks only to the feeds and article pages you subscribe to.
It has no accounts, analytics, ads or backend.

## Building

Requirements: JDK 21 and the Android SDK (platform 35).

```sh
./gradlew test            # unit tests (engine + app, via Robolectric)
./gradlew assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
./gradlew recordRoborazziDebug   # re-render the reference screenshots in app/src/test/screenshots
./gradlew verifyRoborazziDebug   # fail if the UI no longer matches them
```

If your default JDK is newer than 21, point Gradle at 21:
`JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew test`.

## Project layout

| Module | What it is |
|---|---|
| `engine/` | Pure Kotlin layout engine: ranked feeds and articles in, pages and slots out. No Android dependencies. |
| `app/` | The Android app: Room storage, feed fetching, OPML, background generation, and the Compose UI. |

The design is described in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## Licence

Gazette is free software under the [GNU General Public License v3.0](LICENSE).

The bundled typefaces, [Playfair Display](licenses/OFL-PlayfairDisplay.txt) and
[Source Serif 4](licenses/OFL-SourceSerif4.txt), are used under the SIL Open Font License 1.1.

Article extraction uses [Readability4J](https://github.com/dankito/Readability4J) (Apache
License 2.0), a Kotlin port of Mozilla's Readability.
