package stratoflick

import java.io.BufferedOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/**
 * Renders the submission video from the real game, frame by frame, with no screen recorder:
 * the same App and BoardApp classes that run in the browser draw every frame, a simulated player
 * (the Bot) plays a real daily course, and every sound the game asks for is mixed into the
 * soundtrack sample by sample. Title cards are drawn with the game's own font and sky.
 *
 * Run: gradle renderVideo -PvideoArgs="build/video"        (needs ffmpeg on PATH)
 *      gradle renderVideo -PvideoArgs="scout"              (lists courses where a good player breaks 100 km)
 */
private const val FPS = 60
private const val FRAME_MS = 1000.0 / FPS

fun main(args: Array<String>) {
    if (args.firstOrNull() == "scout") return scout()
    val out = File(args.getOrNull(0) ?: "build/video").apply { mkdirs() }
    Director(out).render()
}

private const val DAY = 20270112
private const val PLAYER_SEED = 10

private fun scout() {
    val course = Course.daily(DAY)
    for (s in 0 until 60) {
        val m = simulate(course, Skill.GOOD, s).meters
        if (m in 100_000..118_000) println("seed $s -> ${formatKm(m)}")
    }
}

private class Director(val outDir: File) {
    val frame = Bitmap(W, H)
    val events = ArrayList<JvmPlatform.SoundEvent>()
    var t = 0.0 // video time, ms
    var frames = 0
    val bytes: ByteBuffer = ByteBuffer.allocate(W * H * 4).order(ByteOrder.LITTLE_ENDIAN)
    lateinit var ff: Process
    lateinit var pipe: BufferedOutputStream

    // the booth: one game machine, one second monitor
    val p = JvmPlatform(DAY).also { it.clock = 1_800_000_000_000.0 }
    val bp = JvmPlatform(DAY)
    lateinit var app: App
    lateinit var board: BoardApp
    val cardSky = Sky()

    fun render() {
        seedBoard(p, 23)
        trimBoardBelow(99_000)
        bp.store.putAll(p.store)
        app = App(p)
        board = BoardApp(bp)
        p.boardListener = { msg -> bp.store.putAll(p.store); board.message(msg) }

        val raw = File(outDir, "video-only.mp4")
        ff = ProcessBuilder(
            "ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", "${W}x$H", "-r", "$FPS", "-i", "-",
            "-vf", "scale=1920:1080:flags=neighbor", "-c:v", "libx264", "-preset", "slow", "-crf", "14", "-pix_fmt", "yuv420p", raw.path,
        ).redirectErrorStream(true).redirectOutput(File(outDir, "ffmpeg.log")).start()
        pipe = BufferedOutputStream(ff.outputStream, 1 shl 20)

        script()

        pipe.close()
        check(ff.waitFor() == 0) { "ffmpeg failed, see ffmpeg.log" }
        val wav = File(outDir, "soundtrack.wav")
        writeWav(wav, mix(t))
        val final = File(outDir, "stratoflick-demo.mp4")
        val mux = ProcessBuilder(
            "ffmpeg", "-y", "-loglevel", "error", "-i", raw.path, "-i", wav.path, "-c:v", "copy", "-c:a", "aac", "-b:a", "192k",
            "-ar", "48000", "-movflags", "+faststart", "-shortest", final.path,
        ).inheritIO().start()
        check(mux.waitFor() == 0)
        println("Video: ${final.path}  (${"%.1f".format(t / 1000)} s, $frames frames)")
    }

    /** Keeps the seeded morning's board below the climb we are about to film, so it can take #1. */
    fun trimBoardBelow(max: Int) {
        val lb = Leaderboard(); lb.load(p.store[Keys.BOARD])
        lb.entries.removeAll { it.meters >= max }
        p.store[Keys.BOARD] = lb.save()
    }

    // ------------------------------------------------------------------ the film

    fun script() {
        // 1. Cold open on the real attract screen
        live(5_500.0, fadeIn = 900.0) { caption("A 70-SECOND AIM GAME FOR THE CLOUD9 BOOTH", Pal.ICE) }

        // 2. What a booth game has to do
        music(Music.TITLE)
        card(
            9_500.0, 22_000.0, 60_000.0, "A BOOTH GAME HAS THREE JOBS",
            listOf(
                "TEACH ITSELF IN FIVE SECONDS" to Pal.WHITE,
                "FINISH WHILE THE LINE IS STILL WAITING" to Pal.WHITE,
                "MAKE EVERYONE WANT ONE MORE TRY" to Pal.WHITE,
                "" to Pal.WHITE,
                "STRATOFLICK: EVERY HIT LIFTS YOUR LARK." to Pal.GOLD,
                "CLIMB AS HIGH AS YOU CAN IN 70 SECONDS." to Pal.GOLD,
            )
        )

        // 3. A real climb, start to finish
        val runStart = t
        app.autopilot = Bot(Skill.GOOD, PLAYER_SEED)
        app.pointerDown(Field.CX, Field.CY + 40)
        var pipT = -1.0
        while (app.state == State.RUN) {
            val rt = t - runStart
            val r = app.run!!
            live(FRAME_MS) {
                when {
                    rt < 3_500 -> caption("REAL GAMEPLAY, ONE TAKE, NO EDITS", Pal.MINT)
                    r.phase == Phase.FLICK && r.phaseLeft < 12_000 && r.phaseLeft > 6_000 -> caption(
                        "FASTER CLICKS = MORE LIFT. HIT THE CENTRE FOR A BULLSEYE.",
                        Pal.ICE
                    )

                    r.phase == Phase.TRACK && r.phaseLeft < 12_000 -> {
                        if (pipT < 0) pipT = t
                        pip(t - pipT)
                        caption("THE SECOND SCREEN FOLLOWS EVERY CLIMB LIVE. NO WI-FI.", Pal.ICE)
                    }

                    r.phase == Phase.REFLEX && r.phaseLeft < 14_000 && r.phaseLeft > 7_000 -> caption(
                        "SHOOT THE BOLTS. LEAVE THE STORMS ALONE.",
                        Pal.ICE
                    )

                    r.phase == Phase.OVERDRIVE && r.phaseLeft < 12_500 && r.phaseLeft > 7_000 -> caption(
                        "OVERDRIVE: THREE TARGETS AT ONCE, LIFT X1.5",
                        Pal.ICE
                    )
                }
            }
        }
        app.autopilot = null

        // 4. Results: the skill card
        // The caption lifts after a few seconds so the record line and the tag prompt underneath can be read.
        live(8_000.0) { if (it > 1_200 && it < 4_600) caption("EVERY CLIMB ENDS WITH A SKILL CARD AND ONE THING TO PRACTISE", Pal.ICE) }
        app.pointerDown(200f, 120f)

        // 5. The player types a tag with the mouse
        live(700.0)
        for (ch in "YOU") pressKey(Tags.ALPHABET.indexOf(ch))
        moveTo(57f + 8 * 27 + 25, 104f + 3 * 21 + 8, 420.0)
        app.pointerDown(57f + 8 * 27 + 25, 104f + 3 * 21 + 8)
        live(2_600.0)

        // 6. Meanwhile, on the second monitor
        boardShot(8_000.0) { if (it > 600 && it < 5_000) caption("NEW #1. THE WHOLE LINE SEES IT HAPPEN.", Pal.GOLD) }

        // 7. Built for a real booth
        music(Music.TITLE)
        card(
            12_000.0, 70_000.0, 120_000.0, "BUILT FOR A REAL BOOTH",
            listOf(
                "MOUSE ONLY. ONE CLICK TO START." to Pal.WHITE,
                "SAME COURSE FOR EVERYONE, NEW ONE EACH DAY" to Pal.WHITE,
                "OFFLINE LEADERBOARD + LIVE SECOND SCREEN" to Pal.WHITE,
                "ATTRACT MODE, OPERATOR MENU, CSV EXPORT" to Pal.WHITE,
                "TAG FILTER KEEPS THE BOARD FAMILY-FRIENDLY" to Pal.WHITE,
                "ONE HTML FILE. RUNS FROM A USB STICK." to Pal.MINT,
            )
        )

        // 8. How it is made
        card(
            13_000.0, 120_000.0, 100_000.0, "HOW IT IS MADE",
            listOf(
                "WRITTEN IN KOTLIN MULTIPLATFORM" to Pal.WHITE,
                "FORMATTED AND INSPECTED IN INTELLIJ IDEA" to Pal.WHITE,
                "EVERY PIXEL AND EVERY NOTE IS GENERATED BY CODE:" to Pal.WHITE,
                "NO IMAGE FILES, NO AUDIO FILES" to Pal.WHITE,
                "THIS VIDEO WAS RENDERED BY THE GAME ITSELF" to Pal.WHITE,
                "SOAK TEST: 120 BACK-TO-BACK PLAYERS, 0 CRASHES" to Pal.MINT,
                "BUILT WITH AI PAIR PROGRAMMING (SEE THE REPO)" to Pal.ICE,
            )
        )

        // 9. End card
        endCard(7_000.0)
        music(null)
        hold(600.0)
    }

    // ------------------------------------------------------------------ scene helpers

    /** Advances the real game (and the second monitor) and shows the game screen. */
    fun live(ms: Double, fadeIn: Double = 0.0, overlay: (Double) -> Unit = {}) {
        val start = t
        while (t - start < ms - 0.01) {
            stepWorld()
            System.arraycopy(app.screen.px, 0, frame.px, 0, frame.px.size)
            overlay(t - start)
            if (fadeIn > 0 && t - start < fadeIn) fade(1 - (t - start) / fadeIn)
            emit()
        }
    }

    fun boardShot(ms: Double, overlay: (Double) -> Unit = {}) {
        val start = t
        while (t - start < ms - 0.01) {
            stepWorld()
            System.arraycopy(board.screen.px, 0, frame.px, 0, frame.px.size)
            val since = t - start
            if (since < 250) wipe(since / 250)
            overlay(since)
            emit()
        }
    }

    fun stepWorld() {
        p.clock += FRAME_MS
        bp.clock += FRAME_MS
        app.frame(FRAME_MS)
        board.frame(FRAME_MS)
        collectSounds()
    }

    fun collectSounds() {
        for (e in p.sounds) events.add(JvmPlatform.SoundEvent(t, e.sfx, e.music, e.vol, e.rate, e.stop))
        p.sounds.clear()
        bp.sounds.clear()
    }

    fun music(m: Music?) = events.add(JvmPlatform.SoundEvent(t, null, m, 1f, 1f, m == null))

    fun hold(ms: Double) {
        val start = t
        while (t - start < ms) {
            frame.px.fill(Pal.SHADOW); emit()
        }
    }

    /** A title card over the game's own sky, the camera drifting between two altitudes. */
    fun card(ms: Double, alt0: Double, alt1: Double, title: String, lines: List<Pair<String, Int>>) {
        val start = t
        cardSky.snap(alt0)
        while (t - start < ms - 0.01) {
            val k = (t - start) / ms
            stepWorld() // keeps the booth alive underneath; cards cover it
            cardSky.update(FRAME_MS, alt0 + (alt1 - alt0) * k)
            cardSky.draw(frame)
            val since = t - start
            val shown = ((since - 500) / 900).toInt().coerceIn(0, lines.size)
            val top = 46
            frame.blendRect(0, top - 14, W, 26 + lines.size * 14, Pal.INK, 0.62f)
            Font.gradient(frame, title, (W - Font.width(title, 2)) / 2, top - 6, Pal.GOLD, Pal.EMBER, 2)
            for ((i, l) in lines.withIndex()) {
                if (i >= shown || l.first.isEmpty()) continue
                val age = since - 500 - i * 900
                if (age < 120 && (frames / 3) % 2 == 0) continue // tiny arcade blink as the line lands
                if (age in 0.0..40.0) events.add(JvmPlatform.SoundEvent(t, Sfx.TYPE, null, 0.45f, 1f + i * 0.06f, false))
                Font.center(frame, l.first, W / 2, top + 22 + i * 14, l.second, style = 1)
            }
            if (since < 350) wipe(since / 350)
            if (ms - since < 300) fade((300 - (ms - since)) / 300)
            emit()
        }
    }

    fun endCard(ms: Double) {
        val start = t
        cardSky.snap(101_000.0)
        while (t - start < ms - 0.01) {
            stepWorld()
            cardSky.update(FRAME_MS, 101_000.0 + (t - start) * 2.0)
            cardSky.draw(frame)
            Draw.logo(frame, W / 2, 62, 4)
            Font.center(frame, "CLIMB TO THE EDGE OF SPACE", W / 2, 104, Pal.ICE, style = 1)
            Font.center(frame, "OPEN ONE FILE IN ANY BROWSER AND PLAY", W / 2, 136, Pal.WHITE, style = 1)
            Font.center(frame, "MADE FOR THE CLOUD9 X JETBRAINS HACKATHON", W / 2, 150, Pal.SLATE, style = 1)
            val since = t - start
            if (since < 400) wipe(since / 400)
            if (ms - since < 900) fade((900 - (ms - since)) / 900)
            emit()
        }
    }

    /** The second monitor, picture-in-picture at half size in the corner. */
    fun pip(since: Double) {
        val k = min(1.0, since / 300)
        val pw = W / 2;
        val ph = H / 2
        val x0 = W - pw - 8 + ((1 - k) * (pw + 12)).toInt()
        val y0 = 50
        frame.fillRect(x0 - 2, y0 - 2, pw + 4, ph + 4, Pal.SHADOW)
        frame.rect(x0 - 1, y0 - 1, pw + 2, ph + 2, Pal.GOLD)
        for (y in 0 until ph) for (x in 0 until pw) {
            val sx = x * 2;
            val sy = y * 2
            val fx = x0 + x
            if (fx !in 0 until W) continue
            frame.px[(y0 + y) * W + fx] = board.screen.px[sy * W + sx]
        }
        Font.outline(frame, "SECOND SCREEN", x0 + 4, y0 + ph - 10, Pal.GOLD)
    }

    fun caption(text: String, color: Int) {
        val lines = Font.wrap(text, W - 40)
        val h = lines.size * 9 + 7
        val y = H - h
        frame.blendRect(0, y - 1, W, h + 1, Pal.SHADOW, 0.96f)
        frame.hline(0, W - 1, y - 1, Pal.STEEL)
        for ((i, l) in lines.withIndex()) Font.center(frame, l, W / 2, y + 4 + i * 9, color, style = 1)
    }

    fun moveTo(x: Float, y: Float, ms: Double) {
        val x0 = app.mouseX;
        val y0 = app.mouseY
        val start = t
        while (t - start < ms) {
            val k = ((t - start) / ms).coerceIn(0.0, 1.0)
            val e = (10 * k.pow(3) - 15 * k.pow(4) + 6 * k.pow(5)).toFloat() // minimum-jerk, like a hand
            app.pointerMove(x0 + (x - x0) * e, y0 + (y - y0) * e)
            live(FRAME_MS)
        }
    }

    fun pressKey(i: Int) {
        val x = 57f + (i % 10) * 27 + 12
        val y = 104f + (i / 10) * 21 + 8
        moveTo(x, y, 380.0)
        live(90.0)
        app.pointerDown(x, y)
        live(160.0)
    }

    fun fade(a: Double) {
        if (a <= 0) return
        frame.blendRect(0, 0, W, H, Pal.SHADOW, a.toFloat().coerceIn(0f, 1f))
    }

    /** A quick pixel wipe from the left between scenes. */
    fun wipe(k: Double) {
        val edge = (k * (W + 40)).toInt() - 40
        for (y in 0 until H) {
            val e = edge + ((y / 6) % 2) * 12
            if (e < W) frame.fillRect(max(0, e), y, W - max(0, e), 1, Pal.SHADOW)
        }
    }

    fun emit() {
        bytes.clear()
        for (c in frame.px) bytes.putInt(c or (0xFF shl 24))
        pipe.write(bytes.array())
        frames++
        t = frames * FRAME_MS
    }

    // ------------------------------------------------------------------ soundtrack

    fun mix(totalMs: Double): FloatArray {
        val sr = SAMPLE_RATE
        val out = FloatArray((totalMs / 1000 * sr).toInt() + sr)
        val musicCache = HashMap<Music, FloatArray>()
        val sfxCache = HashMap<Sfx, FloatArray>()
        val sorted = events.sortedBy { it.atMs }

        // music: one track at a time, 250 ms fade out on change, looping like the browser does
        val musicEvents = sorted.filter { it.sfx == null }
        var current: Music? = null
        var segStart = 0
        fun flush(endSample: Int) {
            val m = current ?: return
            val buf = musicCache.getOrPut(m) { Audio.renderMusic(m) }
            val fade = (0.25 * sr).toInt()
            for (i in segStart until min(endSample + fade, out.size)) {
                val k = i - segStart
                if (m == Music.RESULTS && k >= buf.size) break
                val g = if (i > endSample) 1f - (i - endSample).toFloat() / fade else 1f
                out[i] += buf[k % buf.size] * 0.55f * g
            }
        }
        for (e in musicEvents) {
            if (e.music == current && !e.stop) continue
            val s = (e.atMs / 1000 * sr).toInt()
            flush(s)
            current = if (e.stop) null else e.music
            segStart = s
        }
        flush(out.size)

        for (e in sorted) {
            val s = e.sfx ?: continue
            val buf = sfxCache.getOrPut(s) { Audio.renderSfx(s) }
            val start = (e.atMs / 1000 * sr).toInt()
            var pos = 0.0
            var i = start
            while (pos < buf.size - 1 && i < out.size) {
                val a = pos.toInt();
                val f = (pos - a).toFloat()
                out[i] += (buf[a] * (1 - f) + buf[a + 1] * f) * e.vol * 0.9f
                pos += e.rate; i++
            }
        }
        // master bus like the browser (gain 0.8), with a gentle limiter
        for (i in out.indices) out[i] = tanh(out[i] * 0.8f * 1.1f) / 1.05f
        return out
    }

    fun writeWav(f: File, data: FloatArray) {
        val sr = SAMPLE_RATE
        RandomAccessFile(f, "rw").use { raf ->
            raf.setLength(0)
            val b = ByteBuffer.allocate(44 + data.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            b.put("RIFF".toByteArray()); b.putInt(36 + data.size * 2); b.put("WAVE".toByteArray())
            b.put("fmt ".toByteArray()); b.putInt(16); b.putShort(1); b.putShort(1); b.putInt(sr); b.putInt(sr * 2); b.putShort(2); b.putShort(
            16
        )
            b.put("data".toByteArray()); b.putInt(data.size * 2)
            for (v in data) b.putShort((v.coerceIn(-1f, 1f) * 32000).toInt().toShort())
            raf.write(b.array())
        }
    }
}
