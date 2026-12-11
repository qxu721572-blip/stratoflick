# STRATOFLICK

**A 70-second pixel aim game for esports event booths. Every hit lifts your lark. How close can you get to space?**

![Title screen](docs/01-title.png)

STRATOFLICK is a mouse-only mini game for the Event Mini Game category of the Cloud9 x JetBrains hackathon.
One climb takes about 70 seconds. Four short drills train real aiming skills, and your score is the altitude you reach:
the 100 km Karman line, the edge of space, is the goal everyone in the line can see on the second screen.

- **Play it:** open `dist/stratoflick.html` in any modern browser. One file, no server, no network.
- **Second monitor:** operator menu (F2) → *Open booth board*, or open `dist/stratoflick.html#board` in a second window.
- **Demo video:** on YouTube (link on the Devpost page). It is rendered by the game itself, see below.

## How a climb works

| Drill | Time | What you do | What it trains |
|---|---|---|---|
| **Flick** | 18 s | Click each beacon as it appears. Faster and closer to the centre = more lift. | Flick shots, precision |
| **Track** | 14 s | Keep the crosshair on the drifting comet. Staying locked builds lift. | Tracking |
| **Reflex** | 18 s | Gold bolts: click fast. Red storms: don't click. | Reaction time, discipline |
| **Overdrive** | 14 s | Three targets at once, 1.5x lift. | Target switching under pressure |

Hits chain into a combo that raises your lift multiplier. The sky changes with real altitude: clouds, the stratosphere,
meteors in the mesosphere, aurora in the thermosphere, and a satellite above the Karman line.
At the end you get a **skill card** (flick time, precision, tracking, reaction time, discipline) with your strongest skill
and one thing to drill next, then you enter a three-letter tag.

![Gameplay](docs/08-overdrive.png)
![Skill card](docs/10-results.png)

## Built for a real booth

- **Mouse only, no tutorial.** The title screen explains everything in four lines; each drill opens with a one-line hint.
- **Under 3 minutes per player.** About 70 seconds of play, then results and tag entry. Results auto-advance and the tag
  auto-saves, so an abandoned machine resets itself.
- **Fair for everyone each day.** The course (target positions and timing) comes from the date, so every player that day
  climbs exactly the same course. Tomorrow is a new course.
- **Offline local leaderboard.** Daily and all-time top lists live in the browser's local storage. No Wi-Fi needed.
- **Live second screen.** The board view shows today's top 10, the current climber's altitude in real time,
  the gap to #1, a new-record celebration, and a "Space Club" count of everyone who crossed 100 km.
  The two windows talk through `BroadcastChannel` (with a local-storage fallback), still fully offline.
- **Attract mode.** When nobody is playing, a simulated player climbs to show passers-by how it works.
- **Operator menu** (F2, Ctrl+Shift+O, or five quick clicks in the top-left corner of the title screen):
  sound on/off, open the board, fullscreen, attract mode, export all results as CSV, reset today's board (asks twice).
- **Family-friendly tags.** A small filter stops rude three-letter tags, including number look-alikes.
- **Responsive under sustained use.** A fixed 120 Hz simulation, a median frame time of about 4 ms in our browser test,
  and a soak test that runs 120 players back to back.

![Booth board](docs/15-board-live.png)

## Everything is made by code

There are **no image files and no audio files** in this project.

- **Graphics:** a small software renderer draws into a 384x216 pixel buffer that the browser scales up with crisp pixels.
  The font, sprites, sky, clouds, aurora, Earth's limb and UI are all drawn by code with an original palette.
- **Sound:** every effect and all six music loops are synthesized at start-up from an original melody and chord progression
  (`Audio.kt`), then played through WebAudio.
- **Video:** the demo video is rendered frame by frame by the JVM build of the same game. A simulated player with
  human-like mouse motion (minimum-jerk movement, reaction delays, tracking lag) plays a real daily course,
  and every sound the game asks for is mixed into the soundtrack sample by sample. No screen recorder, no editing app.

## Project layout

```
src/commonMain/   the whole game: simulation, renderer, font, sprites, sky, synth, leaderboard, UI, bot
src/jsMain/       browser glue: canvas, mouse/keyboard, WebAudio, localStorage, BroadcastChannel
src/jvmMain/      snapshot renderer and the video director (frames piped to ffmpeg)
src/jvmTest/      unit tests, tuning report and soak tests
tools/browser-smoke/  boots the shipped HTML file in jsdom and plays a full climb
web/template.html the page the compiled game is inlined into
dist/             the single-file booth build
```

Written in **Kotlin Multiplatform** (Kotlin 2.5, JS and JVM targets). One codebase runs in the browser for players and on
the JVM for tests, screenshots and the video, so the video shows exactly the code that ships.

## Build and test

Requirements: JDK 21 and Node.js 20 or newer. ffmpeg only for the video.

```
./gradlew assembleWeb        # builds dist/stratoflick.html (single offline file)
./gradlew jvmTest            # unit tests, tuning report, soak tests (about 5 minutes)
./gradlew snapshots          # renders 15 screens to build/snapshots
./gradlew renderVideo -PvideoArgs="video"    # renders video/stratoflick-demo.mp4
cd tools/browser-smoke && npm install && npm run smoke     # plays the real build in jsdom
```

### What the tests check

- **Leaderboard:** tag filter, storage round trip, corrupt lines skipped, tie-breaking, daily vs all-time,
  storage trimming that keeps every daily leader, CSV export.
- **Gameplay:** the daily course is the same for everyone and different each day, every target spawns inside the field,
  runs are deterministic, better aim always climbs higher, a run fits the booth time limit, an idle player climbs nothing.
- **Soak:** 120 simulated players back to back through run, results, tag entry and reset, with random key presses,
  while the second screen listens. Every score must land and every player must start from a clean title screen.
  The attract demo must loop indefinitely without ever writing to the board.
- **Browser smoke test:** the shipped HTML file boots, a full climb is played by aiming at the targets the game reports,
  a tag is saved to local storage, and the board view starts.

### Difficulty tuning

`TuningReport` simulates four skill levels on 12 daily courses. Current medians:
rookie 32 km, average 61 km, good 96 km, pro 154 km. So the Karman line is a real but reachable goal,
and the line of people watching can tell a good run from a great one.

## Opening in IntelliJ IDEA

Open the folder in IntelliJ IDEA (2025.3 or newer) and it loads as a Gradle project, with JDK 21 and the
code style already set (`.idea/` and `.editorconfig` are committed). The Gradle tool window has the tasks above;
`Code | Inspect Code` uses the committed inspection profile.

## How it was made

See [AI_SHOWCASE.md](AI_SHOWCASE.md) for the development process and the tools used.

## License

MIT, see [LICENSE](LICENSE). All code, art, music and sound in this repository are original.
