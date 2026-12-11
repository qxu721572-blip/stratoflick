package stratoflick

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** What the game needs from the machine it runs on. Browser and JVM (video) each implement it. */
interface Platform {
    fun now(): Double
    fun today(): Int
    fun load(key: String): String?
    fun save(key: String, value: String)
    fun broadcast(msg: String)
    fun play(s: Sfx, vol: Float = 1f, rate: Float = 1f)
    fun music(m: Music?)
    fun openBoard() {}
    fun download(name: String, text: String) {}
    fun fullscreen() {}
    fun setMuted(muted: Boolean) {}
}

enum class State { TITLE, DEMO, RUN, RESULTS, NAME, SAVED }

object Keys {
    const val BOARD = "stratoflick.board.v1"
    const val SETTINGS = "stratoflick.settings.v1"
    const val LIVE = "stratoflick.live.v1"
}

/**
 * The booth game: a state machine around [Run] with attract mode, results, tag entry,
 * the local leaderboard and an operator menu. Everything here is platform-neutral.
 */
class App(private val p: Platform) {
    val screen = Bitmap(W, H)
    val sky = Sky()
    private val fx = Fx()
    val board = Leaderboard()

    var state = State.TITLE
        private set
    private var stateT = 0.0
    private var time = 0.0
    private var idleT = 0.0

    var mouseX = Field.CX
        private set
    var mouseY = Field.CY + 40
        private set

    var run: Run? = null
        private set
    private var bot: Bot? = null
    private var card: SkillCard? = null
    private var result: Entry? = null
    private var beatPct = 0
    private var bestBefore = 0
    private var newRecord = false
    private var reachedSpace = false
    private val tag = StringBuilder()
    private var demoCount = 0
    private var liveT = 0.0

    // operator settings (persisted)
    var muted = false
        private set
    var attract = true
        private set
    private var operator = false
    private var confirmReset = false
    private var cornerClicks = 0
    private var cornerT = 0.0

    /** Optional override so the video can climb a fixed course. */
    var courseOverride: Course? = null

    /** Optional simulated player for a real run (used by the video renderer and soak tests). */
    var autopilot: Bot? = null

    private val step = 1000.0 / 120.0
    private var acc = 0.0

    init {
        board.load(p.load(Keys.BOARD))
        p.load(Keys.SETTINGS)?.split(',')?.let { s ->
            muted = s.getOrNull(0) == "1"
            attract = s.getOrNull(1) != "0"
        }
        p.setMuted(muted)
        enter(State.TITLE)
    }

    private fun saveSettings() = p.save(Keys.SETTINGS, "${if (muted) 1 else 0},${if (attract) 1 else 0}")

    val today get() = p.today()

    // ---------------------------------------------------------------- input

    fun pointerMove(x: Float, y: Float) {
        mouseX = x.coerceIn(0f, W - 1f)
        mouseY = y.coerceIn(0f, H - 1f)
        if (state != State.DEMO) idleT = 0.0
        if (state == State.RUN) run?.move(mouseX, mouseY)
    }

    fun pointerDown(x: Float, y: Float) {
        pointerMove(x, y)
        idleT = 0.0
        if (operator) {
            operatorClick(); return
        }
        when (state) {
            State.TITLE -> {
                if (mouseX < 24 && mouseY < 24) {
                    // five quick clicks in the top-left corner open the operator menu (mouse-only booths)
                    cornerClicks = if (time - cornerT < 1500) cornerClicks + 1 else 1
                    cornerT = time
                    if (cornerClicks >= 5) {
                        operator = true; cornerClicks = 0
                    }
                    return
                }
                if (stateT > 350) startRun()
            }

            State.DEMO -> enter(State.TITLE)
            State.RUN -> run?.click(mouseX, mouseY)
            State.RESULTS -> if (stateT > 1400) enter(State.NAME)
            State.NAME -> nameClick()
            State.SAVED -> if (stateT > 1200) enter(State.TITLE)
        }
    }

    fun key(k: String) {
        idleT = 0.0
        if (k == "F2" || k == "O+") {
            operator = !operator; confirmReset = false; return
        }
        if (operator) {
            if (k == "Escape") operator = false; return
        }
        when (state) {
            State.TITLE -> if (k == "Enter" || k == " ") startRun()
            State.DEMO -> enter(State.TITLE)
            State.RUN -> if (k == "Escape") enter(State.TITLE)
            State.RESULTS -> if ((k == "Enter" || k == " ") && stateT > 1400) enter(State.NAME)
            State.NAME -> when {
                k == "Backspace" -> if (tag.isNotEmpty()) {
                    tag.deleteAt(tag.length - 1); p.play(Sfx.TYPE, 0.6f, 0.8f)
                }

                k == "Enter" -> saveTag()
                k.length == 1 && k.uppercase()[0] in Tags.ALPHABET -> typeChar(k.uppercase()[0])
            }

            State.SAVED -> if (k == "Enter" || k == " ") enter(State.TITLE)
        }
    }

    // ---------------------------------------------------------------- flow

    private fun enter(s: State) {
        state = s
        stateT = 0.0
        idleT = 0.0
        when (s) {
            State.TITLE -> {
                run = null; bot = null; fx.clear(); tag.clear(); card = null; result = null
                p.music(Music.TITLE)
                p.broadcast("idle")
            }

            State.DEMO -> {
                demoCount++
                run = Run(Course(9000 + demoCount * 31))
                bot = Bot(if (demoCount % 2 == 0) Skill.PRO else Skill.GOOD, demoCount)
                fx.clear()
                sky.snap(0.0)
                p.music(null)
            }

            State.RUN -> {}
            State.RESULTS -> p.music(Music.RESULTS)
            State.NAME -> tag.clear()
            State.SAVED -> {}
        }
    }

    fun startRun() {
        val course = courseOverride ?: Course.daily(today)
        run = Run(course)
        bot = null
        fx.clear()
        sky.snap(0.0)
        bestBefore = board.best(today)?.meters ?: 0
        reachedSpace = false
        newRecord = false
        state = State.RUN
        stateT = 0.0
        idleT = 0.0
        p.music(null)
        p.play(Sfx.CLICK)
    }

    private fun finishRun(r: Run) {
        val c = r.skillCard()
        card = c
        beatPct = board.beats(r.meters, today)
        newRecord = r.meters > bestBefore && r.meters > 0
        p.broadcast("end|${r.meters}")
        enter(State.RESULTS)
    }

    private fun typeChar(c: Char) {
        if (tag.length < 3) {
            tag.append(c); p.play(Sfx.TYPE, 0.7f, 1f + tag.length * 0.12f)
        }
    }

    private fun saveTag() {
        val r = run ?: return enter(State.TITLE)
        val c = card ?: return enter(State.TITLE)
        val e = Entry(Tags.sanitize(tag.toString()), r.meters, today, p.now().toLong(), c.encode())
        board.add(e)
        p.save(Keys.BOARD, board.save())
        result = e
        p.broadcast("saved|${e.line()}")
        if (newRecord) p.play(Sfx.RECORD) else p.play(Sfx.GO)
        enter(State.SAVED)
    }

    // ---------------------------------------------------------------- update

    fun frame(dtMs: Double) {
        val dt = min(dtMs, 100.0) // tab switches must not fast-forward the run
        acc += dt
        while (acc >= step) {
            tick(step)
            acc -= step
        }
        render()
    }

    private fun tick(dt: Double) {
        time += dt
        stateT += dt
        idleT += dt
        fx.update(dt)
        when (state) {
            State.TITLE -> {
                val cycle = (sin(time / 1000.0 * 0.11 - 1.57) + 1) / 2 // slow tour of every layer
                sky.update(dt, cycle * 125_000.0)
                if (attract && idleT > 22_000) enter(State.DEMO)
            }

            State.DEMO -> {
                val r = run!!
                bot!!.drive(r)
                mouseX = r.cursorX; mouseY = r.cursorY
                r.update(dt)
                handle(r, demo = true)
                sky.update(dt, r.altitude)
                if (r.done || stateT > 34_000) enter(State.TITLE)
            }

            State.RUN -> {
                val r = run!!
                autopilot?.let { it.drive(r); mouseX = r.cursorX; mouseY = r.cursorY }
                r.update(dt)
                handle(r, demo = false)
                sky.update(dt, r.altitude)
                liveT += dt
                if (liveT >= 100) {
                    liveT = 0.0
                    p.broadcast("live|${r.meters}|${r.phase.name}|${r.phaseLeft.toInt()}|${r.combo}|${bestBefore}")
                }
                if (r.done) finishRun(r)
            }

            State.RESULTS -> {
                sky.update(dt, run?.altitude ?: 0.0)
                if (idleT > 14_000) enter(State.NAME)
            }

            State.NAME -> {
                sky.update(dt, run?.altitude ?: 0.0)
                if (stateT > 25_000 || idleT > 15_000) saveTag()
            }

            State.SAVED -> {
                sky.update(dt, run?.altitude ?: 0.0)
                if (newRecord && stateT < 2500 && (stateT % 400) < dt) fireworks()
                if (stateT > 9_000) enter(State.TITLE)
            }
        }
    }

    private fun fireworks() {
        val x = 60f + (time * 37 % 260).toFloat()
        val y = 40f + (time * 13 % 60).toFloat()
        val colors = intArrayOf(Pal.GOLD, Pal.ROSE, Pal.MINT, Pal.CYAN)
        fx.burst(x, y, 34, colors[(time / 400).toInt() % 4], 110f, 40f)
    }

    private val larkX get() = Field.CX
    private val larkY get() = 178f

    /** Turns simulation events into sound, particles and screen feedback. */
    private fun handle(r: Run, demo: Boolean) {
        val vol = if (demo) 0.35f else 1f
        for (e in r.events) when (e) {
            is Ev.Hit -> {
                val col = if (e.kind == Kind.BOLT) Pal.GOLD else if (e.bull) Pal.GOLD else Pal.CYAN
                fx.burst(e.x, e.y, if (e.bull) 22 else 14, col)
                fx.ring(e.x, e.y, col)
                fx.text("+${e.lift}", e.x, e.y - 14, if (e.combo >= 10) Pal.GOLD else Pal.WHITE)
                if (e.bull) fx.text("BULLSEYE", e.x, e.y - 24, Pal.GOLD)
                p.play(if (e.bull) Sfx.BULL else Sfx.HIT, vol, Audio.comboRate(e.combo))
                for (k in 0 until 3) fx.puff(larkX + (k - 1) * 2, larkY + 12, Pal.CLOUD)
            }

            is Ev.Miss -> {
                fx.text("MISS", e.x, e.y - 8, Pal.SLATE); fx.burst(e.x, e.y, 4, Pal.SLATE, 30f); p.play(Sfx.MISS, vol * 0.8f)
            }

            is Ev.Expire -> {
                fx.ring(e.x, e.y, Pal.EMBER, 40f); fx.text("TOO SLOW", e.x, e.y - 8, Pal.AMBER); p.play(Sfx.EXPIRE, vol * 0.8f)
            }

            is Ev.Penalty -> {
                fx.flash(Pal.CRIMSON, 0.6f); fx.shake(5f)
                fx.text("STORM -${e.loss}", e.x, e.y - 10, Pal.EMBER, 1)
                fx.burst(e.x, e.y, 26, Pal.CRIMSON, 120f)
                p.play(Sfx.PENALTY, vol)
            }

            is Ev.Steady -> {
                fx.text("STEADY +${e.bonus}", e.x, e.y - 10, Pal.MINT); p.play(Sfx.STEADY, vol * 0.8f)
            }

            is Ev.Early -> {
                fx.text("TOO EARLY", e.x, e.y - 8, Pal.AMBER); p.play(Sfx.EARLY, vol * 0.8f)
            }

            is Ev.PhaseStart -> {
                p.play(Sfx.PHASE, vol); p.music(null)
            }

            is Ev.PlayStart -> {
                p.play(Sfx.GO, vol)
                if (!demo) p.music(Music.valueOf(e.phase.name))
            }

            is Ev.Tick -> p.play(Sfx.TICK, vol, if (r.phase == Phase.COUNTDOWN) 1f else 1.5f)
            is Ev.Layer -> {
                if (e.meters >= 100_000) {
                    reachedSpace = true
                    fx.flash(Pal.WHITE, 0.8f)
                    fx.text("KARMAN LINE! YOU'RE IN SPACE!", W / 2f, 62f, Pal.GOLD, 1)
                    p.play(Sfx.KARMAN, vol)
                } else {
                    fx.text("ENTERING ${e.name}", W / 2f, 62f, Pal.ICE)
                    fx.flash(Pal.ICE, 0.25f)
                    p.play(Sfx.LAYER, vol)
                }
            }

            Ev.Lock -> p.play(Sfx.LOCK, vol * 0.7f)
            Ev.Unlock -> {}
            Ev.End -> {
                p.play(Sfx.END, vol); p.music(null)
            }
        }
        r.events.clear()
        if (r.phase == Phase.TRACK && r.locked && (time % 60.0) < step) fx.puff(r.cometX, r.cometY, Pal.MINT)
        if ((time % 50.0) < step) fx.puff(larkX + ((time / 50).toInt() % 3 - 1).toFloat(), larkY + 14, Pal.MIST)
    }

    // ---------------------------------------------------------------- operator menu

    private val opItems: List<String>
        get() = listOf(
            "SOUND: " + if (muted) "OFF" else "ON",
            "OPEN BOOTH BOARD (2ND SCREEN)",
            "FULLSCREEN",
            "ATTRACT DEMO: " + if (attract) "ON" else "OFF",
            "EXPORT RESULTS (CSV)",
            if (confirmReset) "CLICK AGAIN TO WIPE TODAY" else "RESET TODAY'S BOARD",
            "CLOSE",
        )

    private fun opRect(i: Int) = intArrayOf(W / 2 - 90, 58 + i * 19, 180, 15)

    private fun operatorClick() {
        for (i in opItems.indices) {
            val (x, y, w, h) = opRect(i).let { listOf(it[0], it[1], it[2], it[3]) }
            if (mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h) {
                p.play(Sfx.CLICK)
                if (i != 5) confirmReset = false
                when (i) {
                    0 -> {
                        muted = !muted; p.setMuted(muted); saveSettings()
                    }

                    1 -> p.openBoard()
                    2 -> p.fullscreen()
                    3 -> {
                        attract = !attract; saveSettings()
                    }

                    4 -> p.download("stratoflick-results-${formatDay(today)}.csv", board.csv())
                    5 -> if (confirmReset) {
                        board.resetDay(today); p.save(Keys.BOARD, board.save()); p.broadcast("reset"); confirmReset = false
                    } else confirmReset = true

                    6 -> operator = false
                }
                return
            }
        }
    }

    // ---------------------------------------------------------------- name entry layout

    private fun keyRect(i: Int): IntArray {
        val col = i % 10
        val row = i / 10
        return intArrayOf(57 + col * 27, 104 + row * 21, 24, 17)
    }

    private val keyLabels: List<String> = Tags.ALPHABET.map { it.toString() } + listOf("DEL", "OK")

    private fun keyAt(x: Float, y: Float): Int {
        for (i in keyLabels.indices) {
            val r = if (i >= 36) wideKey(i) else keyRect(i)
            if (x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]) return i
        }
        return -1
    }

    private fun wideKey(i: Int): IntArray =
        if (i == 36) intArrayOf(57 + 6 * 27, 104 + 3 * 21, 51, 17) else intArrayOf(57 + 8 * 27, 104 + 3 * 21, 51, 17)

    private fun nameClick() {
        val k = keyAt(mouseX, mouseY)
        when {
            k in 0 until 36 -> typeChar(keyLabels[k][0])
            k == 36 -> if (tag.isNotEmpty()) {
                tag.deleteAt(tag.length - 1); p.play(Sfx.TYPE, 0.6f, 0.8f)
            }

            k == 37 -> saveTag()
        }
    }

    // ---------------------------------------------------------------- render

    fun render() {
        val b = screen
        b.ox = 0; b.oy = 0
        sky.draw(b)
        when (state) {
            State.TITLE -> drawTitle(b)
            State.DEMO, State.RUN -> drawRun(b, run!!)
            State.RESULTS -> drawResults(b)
            State.NAME -> drawName(b)
            State.SAVED -> drawSaved(b)
        }
        if (operator) drawOperator(b)
        if (state != State.DEMO) Draw.crosshair(b, mouseX.roundToInt(), mouseY.roundToInt())
        fx.drawFlash(b)
    }

    private fun blink(periodMs: Double = 900.0) = (time % periodMs) < periodMs * 0.62

    private fun drawTitle(b: Bitmap) {
        Draw.lark(b, W / 2 - 1, 150 + (sin(time / 400.0) * 2).roundToInt(), time / 1000.0, 0.4f)
        fx.draw(b)
        Draw.logo(b, W / 2, 16)
        Font.center(b, "THE SKY IS NOT THE LIMIT", W / 2, 46, Pal.ICE, style = 2)

        // how to play (left)
        Draw.panel(b, 12, 64, 178, 92)
        Font.draw(b, "ONE CLIMB, FOUR DRILLS", 20, 70, Pal.GOLD)
        val rows = listOf(
            "FLICK" to "CLICK THE BEACONS",
            "TRACK" to "HOLD YOUR AIM ON THE COMET",
            "REFLEX" to "GOLD = CLICK.  RED = DON'T!",
            "OVERDRIVE" to "ALL AT ONCE, 1.5X LIFT",
        )
        for ((i, row) in rows.withIndex()) {
            val y = 84 + i * 17
            val ix = 26
            when (i) {
                0 -> {
                    b.fillCircle(ix, y + 3, 5, Pal.AZURE); b.circle(ix, y + 3, 5, Pal.CYAN); b.fillCircle(ix, y + 3, 2, Pal.WHITE)
                }

                1 -> {
                    b.circle(ix, y + 3, 6, Pal.MINT); b.fillCircle(ix, y + 3, 2, Pal.WHITE); b.set(ix - 4, y + 5, Pal.ICE); b.set(
                        ix - 6,
                        y + 6,
                        Pal.ICE
                    )
                }

                2 -> {
                    b.sprite(Sprites.BOLT, ix - 8, y - 3); b.sprite(Sprites.STORM, ix + 2, y - 2)
                }

                3 -> for (k in 0 until 3) {
                    b.fillCircle(ix - 5 + k * 5, y + 3 - (k % 2) * 3, 2, Pal.CYAN)
                }
            }
            Font.draw(b, row.first, 42, y - 1, Pal.WHITE)
            Font.draw(b, row.second, 42, y + 7, Pal.MIST)
        }

        // today's top five (right)
        Draw.panel(b, 200, 64, 172, 92)
        Font.draw(b, "TODAY'S TOP CLIMBERS", 208, 70, Pal.GOLD)
        val top = board.top(today, 5)
        if (top.isEmpty()) {
            Font.center(b, "NO CLIMBS YET TODAY.", 286, 100, Pal.MIST)
            Font.center(b, "BE THE FIRST!", 286, 112, Pal.WHITE)
        }
        for ((i, e) in top.withIndex()) {
            val y = 84 + i * 14
            Font.draw(b, (i + 1).toString(), 210, y, if (i == 0) Pal.GOLD else Pal.SLATE)
            Font.draw(b, e.tag, 224, y, Pal.WHITE)
            Font.right(b, formatKm(e.meters), 362, y, Draw.layerColor(e.meters))
        }

        if (blink()) Font.center(b, "CLICK ANYWHERE TO CLIMB", W / 2, 170, Pal.WHITE, scale = 2, style = 2)
        Font.center(b, "70 SECONDS - MOUSE ONLY - SAME COURSE FOR EVERYONE TODAY (${formatDay(today)})", W / 2, 200, Pal.MIST, style = 2)
    }

    private fun drawRun(b: Bitmap, r: Run) {
        val tsec = time / 1000.0
        fx.applyShake(b)
        val thrust = if (r.phase == Phase.TRACK && r.locked) 1f else 0.3f
        Draw.lark(b, larkX.toInt() - 1, larkY.toInt() + (sin(tsec * 2.4) * 2).roundToInt(), tsec, thrust)
        if (r.phase == Phase.TRACK && r.inPlay) Draw.comet(b, r, tsec)
        for (t in r.targets) when (t.kind) {
            Kind.BEACON -> Draw.beacon(b, t, r.t, tsec)
            Kind.BOLT -> Draw.bolt(b, t, r.t)
            Kind.STORM -> Draw.storm(b, t, tsec)
        }
        fx.draw(b)
        b.ox = 0; b.oy = 0
        drawHud(b, r)
        when {
            r.phase == Phase.COUNTDOWN -> {
                val n = 3 - (r.phaseT / 1000.0).toInt()
                Draw.panel(b, W / 2 - 110, 70, 220, 74)
                Font.center(b, "GET READY", W / 2, 78, Pal.ICE, style = 2)
                Font.center(b, "$n", W / 2, 92, Pal.GOLD, scale = 4, style = 2)
                Font.center(b, "FIRST DRILL: FLICK. CLICK THE BEACONS!", W / 2, 128, Pal.WHITE, style = 2)
            }

            !r.inPlay && r.phase != Phase.DONE -> drawBanner(b, r)
        }
        if (state == State.DEMO) {
            b.blendRect(0, H - 16, W, 16, Pal.INK, 0.7f)
            if (blink()) Font.center(b, "DEMO CLIMB - CLICK TO PLAY", W / 2, H - 12, Pal.GOLD, style = 1)
        }
    }

    private fun drawBanner(b: Bitmap, r: Run) {
        val idx = r.phase.ordinal
        val slide = min(1.0, r.phaseT / 220.0)
        val y = (60 + (1 - slide) * -40).roundToInt()
        Draw.panel(b, 50, y, W - 100, 70, 0.82f, Pal.GOLD)
        Font.center(b, "DRILL $idx OF 4", W / 2, y + 7, Pal.GOLD, style = 1)
        Font.center(b, r.phase.title, W / 2, y + 18, Pal.WHITE, scale = 3, style = 2)
        Font.center(b, r.phase.hint, W / 2, y + 44, Pal.ICE, style = 1)
        Font.center(b, "TRAINS: ${r.phase.skill}", W / 2, y + 56, Pal.SLATE, style = 1)
    }

    private fun drawHud(b: Bitmap, r: Run) {
        b.blendRect(0, 0, W, 21, Pal.INK, 0.62f)
        b.hline(0, W - 1, 21, Pal.STEEL)
        // altitude
        val km = formatKm(r.meters)
        Font.draw(b, "ALTITUDE", 26, 2, Pal.SLATE)
        Font.shadow(b, km, 26, 10, Draw.layerColor(r.meters), 1)
        Font.draw(b, layerName(r.altitude), 26 + Font.width(km) + 6, 10, Pal.MIST)
        // phase + time bar
        if (r.phase != Phase.COUNTDOWN && r.phase != Phase.DONE) {
            val label = "${r.phase.ordinal}/4  ${r.phase.title}"
            Font.center(b, label, W / 2 + 20, 2, Pal.WHITE)
            val f = if (r.inPlay) (r.phaseLeft / r.phase.playMs).toFloat() else 1f
            Draw.bar(b, W / 2 - 40, 12, 120, 4, f, if (f < 0.2f) Pal.EMBER else Pal.CYAN)
        }
        // combo
        val mult = r.multiplier * (if (r.phase == Phase.OVERDRIVE) Tuning.OD_MULT else 1.0)
        val m100 = (mult * 100).roundToInt()
        Font.right(b, "COMBO ${r.combo}", W - 6, 2, if (r.combo >= 10) Pal.GOLD else Pal.WHITE)
        Font.right(b, "LIFT X${m100 / 100}.${(m100 % 100).toString().padStart(2, '0')}", W - 6, 11, Pal.MINT)
        if (r.phase == Phase.TRACK && r.inPlay) {
            val txt = if (r.locked) "LOCKED  +${r.trackRate.toInt()} M/S" else "FIND THE COMET!"
            Font.center(b, txt, W / 2, H - 12, if (r.locked) Pal.MINT else Pal.AMBER, style = 2)
        }
        Draw.altimeter(b, r.altitude, if (state == State.RUN) bestBefore else null, time / 1000.0)
        if (r.phase == Phase.OVERDRIVE && r.inPlay && r.phaseLeft < 3000) {
            Font.center(b, "${kotlin.math.ceil(r.phaseLeft / 1000.0).toInt()}", W / 2, 30, Pal.EMBER, scale = 3, style = 2)
        }
    }

    private fun drawResults(b: Bitmap) {
        val r = run ?: return
        val c = card ?: return
        b.blendRect(0, 0, W, H, Pal.INK, 0.45f)
        fx.draw(b)
        Font.center(b, "FINAL ALTITUDE", W / 2, 8, Pal.SLATE, style = 1)
        val km = formatKm(r.meters)
        Font.gradient(b, km, W / 2 - Font.width(km, 3) / 2, 18, Pal.WHITE, Draw.layerColor(r.meters), 3)
        val layer = layerName(r.altitude)
        Font.center(
            b,
            if (r.meters >= 100_000) "YOU REACHED SPACE!" else "YOU REACHED THE $layer",
            W / 2,
            44,
            if (r.meters >= 100_000) Pal.GOLD else Pal.ICE,
            style = 2
        )
        if (r.meters >= 100_000) {
            b.sprite(Sprites.TROPHY, W / 2 - 95, 40); b.sprite(Sprites.TROPHY, W / 2 + 86, 40)
        }

        // radar (left)
        Draw.panel(b, 12, 58, 160, 122)
        val reveal = min(1.0, stateT / 900.0).toFloat()
        Draw.radar(b, 92, 123, 40, c.ratings, reveal)

        // stats (right)
        Draw.panel(b, 180, 58, 192, 122)
        val vals = listOf(
            "${c.flickMs} MS", "${c.precision}%", "${c.tracking}%", "${c.reactionMs} MS", "${c.discipline}%",
        )
        for (i in 0 until 5) {
            val y = 66 + i * 15
            val rating = c.ratings[i]
            Font.draw(b, SkillCard.NAMES[i], 188, y, Pal.WHITE)
            Font.right(b, vals[i], 362, y, Pal.ICE)
            Draw.bar(
                b,
                188,
                y + 9,
                174,
                2,
                rating / 100f * reveal,
                if (i == c.best()) Pal.MINT else if (i == c.worst()) Pal.AMBER else Pal.AZURE
            )
        }
        Font.draw(b, "BEST COMBO ${c.bestCombo}   HITS ${c.hits}", 188, 143, Pal.MIST)
        Font.draw(b, "YOUR EDGE: ${SkillCard.NAMES[c.best()]}", 188, 155, Pal.MINT)
        Font.draw(b, "DRILL NEXT: ${SkillCard.NAMES[c.worst()]}", 188, 166, Pal.AMBER)

        val tip = SkillCard.TIPS[c.worst()]
        Font.center(b, "TIP: $tip", W / 2, 186, Pal.WHITE, style = 2)
        val beat = if (board.count(today) == 0) "FIRST CLIMB OF THE DAY!" else
            if (newRecord) "NEW DAILY RECORD!" else "HIGHER THAN $beatPct% OF TODAY'S CLIMBERS"
        Font.center(b, beat, W / 2, 196, if (newRecord) Pal.GOLD else Pal.ROSE, style = 2)
        if (stateT > 1400 && blink()) Font.center(b, "CLICK TO SAVE YOUR TAG", W / 2, 207, Pal.GOLD, style = 2)
    }

    private fun drawName(b: Bitmap) {
        val r = run ?: return
        b.blendRect(0, 0, W, H, Pal.INK, 0.5f)
        Font.center(b, "ENTER YOUR TAG", W / 2, 10, Pal.GOLD, scale = 2, style = 2)
        Font.center(b, formatKm(r.meters), W / 2, 28, Draw.layerColor(r.meters), style = 2)
        for (i in 0 until 3) {
            val x = W / 2 - 46 + i * 32
            Draw.panel(b, x, 42, 28, 34, 0.8f, if (i == tag.length) Pal.GOLD else Pal.STEEL)
            val ch = tag.getOrNull(i)
            if (ch != null) Font.center(b, ch.toString(), x + 14, 49, Pal.WHITE, scale = 3, style = 1)
            else if (i == tag.length && blink(600.0)) b.fillRect(x + 7, 68, 14, 3, Pal.GOLD)
        }
        Font.center(b, "CLICK LETTERS OR TYPE", W / 2, 86, Pal.MIST, style = 1)
        val hot = keyAt(mouseX, mouseY)
        for (i in keyLabels.indices) {
            val k = if (i >= 36) wideKey(i) else keyRect(i)
            Draw.button(b, k[0], k[1], k[2], k[3], keyLabels[i], hot == i, if (i == 37) Pal.TEAL else Pal.AZURE)
        }
        val left = max(0, ((25_000 - stateT) / 1000).toInt())
        Font.center(b, "AUTO-SAVES IN $left", W / 2, 202, Pal.SLATE, style = 1)
    }

    private fun drawSaved(b: Bitmap) {
        val e = result ?: return
        b.blendRect(0, 0, W, H, Pal.INK, 0.4f)
        fx.draw(b)
        val rankToday = board.rank(e, today)
        val rankAll = board.rank(e, null)
        Font.center(b, if (newRecord) "NEW DAILY RECORD!" else "SAVED", W / 2, 10, Pal.GOLD, scale = 2, style = 2)
        Font.center(b, "${e.tag}  ${formatKm(e.meters)}", W / 2, 30, Pal.WHITE, scale = 2, style = 2)
        Font.center(b, "RANK #$rankToday TODAY  -  #$rankAll ALL TIME", W / 2, 50, Pal.ICE, style = 2)
        Draw.panel(b, 96, 64, 192, 120)
        Font.draw(b, "TODAY'S TOP CLIMBERS", 106, 70, Pal.GOLD)
        val top = board.top(today, 8)
        for ((i, x) in top.withIndex()) {
            val y = 84 + i * 12
            val me = x === e
            if (me) b.blendRect(100, y - 2, 184, 11, Pal.GOLD, if (blink(400.0)) 0.35f else 0.2f)
            Font.draw(b, (i + 1).toString(), 106, y, if (i == 0) Pal.GOLD else Pal.SLATE)
            Font.draw(b, x.tag, 122, y, if (me) Pal.GOLD else Pal.WHITE)
            Font.right(b, formatKm(x.meters), 278, y, Draw.layerColor(x.meters))
        }
        if (rankToday > 8) Font.center(b, "...YOU: #$rankToday", W / 2, 84 + 8 * 12, Pal.GOLD)
        Font.center(b, "NEXT CLIMBER, YOU'RE UP!", W / 2, 196, Pal.WHITE, style = 2)
    }

    private fun drawOperator(b: Bitmap) {
        b.blendRect(0, 0, W, H, Pal.INK, 0.6f)
        Draw.panel(b, W / 2 - 104, 30, 208, 172, 0.92f, Pal.GOLD)
        Font.center(b, "OPERATOR MENU", W / 2, 38, Pal.GOLD, style = 1)
        Font.center(b, "${board.count(today)} CLIMBS TODAY - ${board.entries.size} TOTAL", W / 2, 47, Pal.MIST, style = 1)
        for ((i, label) in opItems.withIndex()) {
            val r = opRect(i)
            val hot = mouseX >= r[0] && mouseX < r[0] + r[2] && mouseY >= r[1] && mouseY < r[1] + r[3]
            Draw.button(b, r[0], r[1], r[2], r[3], label, hot, if (i == 5) Pal.CRIMSON else Pal.AZURE)
        }
        Font.center(b, "F2 / 5 CLICKS TOP-LEFT TO OPEN", W / 2, 192, Pal.SLATE, style = 1)
    }
}
