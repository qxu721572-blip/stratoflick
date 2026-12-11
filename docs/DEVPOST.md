# Devpost submission text (copy into the form)

**Project name:** STRATOFLICK

**Tagline (short description):** A 70-second pixel aim game for esports booths: every hit lifts you higher, and the whole line watches you race for the edge of space.

**Category:** Event Mini Game

---

## Inspiration

A booth game has three jobs: teach itself in five seconds, finish while the line is still waiting, and make everyone
want one more try. Aim trainers already build a skill every Cloud9 fan cares about, but their scores mean nothing to
someone walking past. We wanted one number anyone understands from across the hall: altitude, with the 100 km
Karman line, the edge of space, as the goal.

## What it does

One climb takes about 70 seconds, mouse only. Four drills train real skills:

- **Flick:** click beacons as they appear. Faster and closer to the centre gives more lift.
- **Track:** keep your crosshair on a drifting comet.
- **Reflex:** shoot gold bolts, leave red storms alone.
- **Overdrive:** three targets at once for 1.5x lift.

Hits chain into combos, and the sky changes with real altitude, from clouds to meteors, aurora and a satellite above
100 km. Every player gets a skill card (flick time, precision, tracking, reaction, discipline) that names their
strongest skill and one thing to drill next, then enters a three-letter tag.

Booth features: the same course for everyone each day; an offline leaderboard; a live second-monitor board that
follows the current climber in real time and celebrates new records; an attract mode; an operator menu with CSV export
and a guarded daily reset; a tag filter; and automatic reset when a player walks away. The whole game is one HTML file
that runs from a USB stick with no network.

## How we built it

The game is written in Kotlin Multiplatform. The simulation, renderer, font, sprites, sky, synthesizer, leaderboard
and UI are shared code; a thin browser layer handles canvas, input, WebAudio and local storage. There are no image
or audio files: every pixel is drawn by a small software renderer and every sound and music loop is synthesized
from original melodies at start-up.

The same code runs on the JVM for testing. A simulated player with human-like mouse motion tunes the difficulty
(rookie 32 km, average 61 km, good 96 km, pro 154 km median), soak tests run 120 players back to back, and a
browser smoke test plays the shipped file end to end. Before release the project was imported, formatted and
inspected in IntelliJ IDEA, and its findings (dead code, a deprecated build setting, style issues) were fixed. The
demo video is rendered frame by frame by the game itself.

## Challenges we ran into

- Making a fair score: target lifetimes, lift curves and combo caps were retuned by simulation until the Karman line
  felt reachable for good players but not automatic.
- A booth must never get stuck: every screen has a timeout back to the title, and tests check that 120 players in a
  row each start clean and every score is saved.
- Performance in the browser: profiling showed colour blending dominated each frame; integer math cut frame time
  from about 26 ms to about 4 ms.

## Accomplishments that we're proud of

A complete, original, tested booth game with a live second screen, made entirely in code, and a video the game
renders of itself.

## What we learned

Designing for a crowd is different from designing for a player: the score has to be readable by the people
waiting, not only by the person holding the mouse.

## What's next

A two-player head-to-head mode for the second monitor, and per-event themes picked from the operator menu.

---

**Built with:** Kotlin, Kotlin Multiplatform, IntelliJ IDEA, Gradle, WebAudio, HTML5 Canvas, ffmpeg, jsdom

**JetBrains tools used:** Kotlin and Kotlin Multiplatform for the whole game; IntelliJ IDEA 2025.3 for the Gradle project import, Kotlin official formatting of every source file, and a full-project inspection pass whose findings were fixed before release (details in AI_SHOWCASE.md).

**Methodology write-up / AI showcase URL:** the AI_SHOWCASE.md file in the public repository.
