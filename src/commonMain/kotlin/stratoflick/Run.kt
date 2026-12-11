package stratoflick

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** The four drills of one climb. Each trains a real competitive-gaming skill. */
enum class Phase(val title: String, val hint: String, val skill: String, val playMs: Double) {
    COUNTDOWN("", "", "", 3000.0),
    FLICK("FLICK", "CLICK THE BEACONS, FAST", "FLICK SHOTS", 18000.0),
    TRACK("TRACK", "KEEP YOUR SIGHT ON THE COMET", "TRACKING", 14000.0),
    REFLEX("REFLEX", "CLICK GOLD BOLTS. NEVER RED STORMS.", "REACTION + DISCIPLINE", 18000.0),
    OVERDRIVE("OVERDRIVE", "EVERYTHING AT ONCE. 1.5X LIFT!", "TARGET SWITCHING", 14000.0),
    DONE("", "", "", 0.0);
}

/** Every number that shapes scoring lives here, so tuning is one place (and covered by tests). */
object Tuning {
    const val BANNER_MS = 1600.0
    const val FLICK_LIFE = 2200.0
    const val FLICK_GAP = 90.0
    const val FLICK_R0 = 11f
    const val FLICK_R1 = 8f
    const val FLICK_BASE = 320.0
    const val FLICK_SPEED = 680.0
    const val FAST_MS = 300.0
    const val SLOW_MS = 1100.0
    const val BULLSEYE = 0.42f
    const val BULLSEYE_BONUS = 1.2

    const val COMET_R0 = 14f
    const val COMET_R1 = 10f
    const val TRACK_RATE = 900.0
    const val LOCK_FULL_MS = 3000.0

    const val BOLT_LIFE = 1050.0
    const val STORM_LIFE = 1000.0
    const val BOLT_R = 10f
    const val BOLT_BASE = 300.0
    const val BOLT_SPEED = 1200.0
    const val BOLT_FAST = 260.0
    const val BOLT_SLOW = 750.0
    const val STORM_PENALTY = 1500.0
    const val STEADY_BONUS = 300.0

    const val OD_TARGETS = 3
    const val OD_LIFE = 2600.0
    const val OD_R0 = 9f
    const val OD_R1 = 7f
    const val OD_MULT = 1.5

    const val COMBO_STEP = 0.05
    const val COMBO_CAP = 20
    const val HIT_SLOP = 1.5f
}

/** Altitude milestones (meters). The real layers of Earth's atmosphere. */
val LAYERS = listOf(
    0 to "TROPOSPHERE",
    12_000 to "STRATOSPHERE",
    50_000 to "MESOSPHERE",
    85_000 to "THERMOSPHERE",
    100_000 to "SPACE",
)

fun layerName(alt: Double): String = LAYERS.last { alt >= it.first }.second

enum class Kind { BEACON, BOLT, STORM }

class Target(
    val id: Int,
    val x: Float,
    val y: Float,
    val r: Float,
    val kind: Kind,
    val spawnT: Double,
    val life: Double,
) {
    fun age(t: Double) = t - spawnT
    fun left(t: Double) = 1.0 - (t - spawnT) / life
}

/** Things that happened this step, for sound, particles and the live booth board. */
sealed class Ev {
    class Hit(val x: Float, val y: Float, val lift: Int, val combo: Int, val bull: Boolean, val kind: Kind, val ms: Int) : Ev()
    class Miss(val x: Float, val y: Float) : Ev()
    class Expire(val x: Float, val y: Float) : Ev()
    class Penalty(val x: Float, val y: Float, val loss: Int) : Ev()
    class Steady(val x: Float, val y: Float, val bonus: Int) : Ev()
    class Early(val x: Float, val y: Float) : Ev()
    class PhaseStart(val phase: Phase) : Ev()
    class PlayStart(val phase: Phase) : Ev()
    class Tick(val n: Int) : Ev()
    class Layer(val name: String, val meters: Int) : Ev()
    object Lock : Ev()
    object Unlock : Ev()
    object End : Ev()
}

/**
 * One player's climb. Pure simulation: no rendering, no platform calls.
 * The same class runs in the browser, in JVM tests, and in the video renderer.
 */
class Run(val course: Course) {
    var t = 0.0
        private set
    var phase = Phase.COUNTDOWN
        private set
    var phaseT = 0.0
        private set
    var altitude = 0.0
        private set
    var combo = 0
        private set
    var bestCombo = 0
        private set

    val targets = ArrayList<Target>()
    val events = ArrayList<Ev>()

    var cursorX = Field.CX
    var cursorY = Field.CY
    var cometX = Field.CX
        private set
    var cometY = Field.CY
        private set
    var cometR = Tuning.COMET_R0
        private set
    var locked = false
        private set
    var lockMs = 0.0
        private set
    var trackRate = 0.0
        private set

    // Statistics for the skill card.
    val flickTimes = ArrayList<Double>()
    val reactionTimes = ArrayList<Double>()
    var hits = 0; private set
    var misses = 0; private set
    var expired = 0; private set
    var bullseyes = 0; private set
    var trackInside = 0.0; private set
    var trackTotal = 0.0; private set
    var stormsSeen = 0; private set
    var stormsClicked = 0; private set
    var earlyClicks = 0; private set
    var clicks = 0; private set

    private var nextId = 1
    private var flickIdx = 0
    private var odIdx = 0
    private var cueIdx = 0
    private var nextSpawnT = 0.0
    private var lastHitT = 0.0
    private var milestone = 1
    private var tickShown = -1

    val done get() = phase == Phase.DONE
    val inPlay get() = phase != Phase.COUNTDOWN && phase != Phase.DONE && phaseT >= Tuning.BANNER_MS
    val playT get() = phaseT - Tuning.BANNER_MS
    val multiplier get() = 1.0 + min(combo, Tuning.COMBO_CAP) * Tuning.COMBO_STEP
    val meters get() = altitude.toInt()

    /** Seconds left in the current phase's play time (for the HUD). */
    val phaseLeft get() = if (phase == Phase.COUNTDOWN) (phase.playMs - phaseT) else max(0.0, phase.playMs - playT)

    val totalMs: Double = Phase.entries.filter { it != Phase.DONE }.sumOf { it.playMs } + 4 * Tuning.BANNER_MS

    fun move(x: Float, y: Float) {
        cursorX = x; cursorY = y
    }

    /** Advances the simulation. Events accumulate in [events] until the consumer clears them. */
    fun update(dt: Double) {
        if (done) return
        t += dt
        phaseT += dt
        when (phase) {
            Phase.COUNTDOWN -> {
                val n = 3 - (phaseT / 1000.0).toInt()
                if (n != tickShown && n in 1..3) {
                    tickShown = n; events.add(Ev.Tick(n))
                }
                if (phaseT >= phase.playMs) advance()
            }

            Phase.DONE -> {}
            else -> {
                if (phaseT - dt < Tuning.BANNER_MS && phaseT >= Tuning.BANNER_MS) startPlay()
                if (inPlay) {
                    when (phase) {
                        Phase.FLICK -> stepFlick()
                        Phase.TRACK -> stepTrack(dt)
                        Phase.REFLEX -> stepReflex()
                        Phase.OVERDRIVE -> stepOverdrive()
                        else -> {}
                    }
                    expire()
                    if (phase == Phase.OVERDRIVE) {
                        val n = kotlin.math.ceil(phaseLeft / 1000.0).toInt()
                        if (n in 1..3 && n != tickShown) {
                            tickShown = n; events.add(Ev.Tick(n))
                        }
                    }
                    if (playT >= phase.playMs) advance()
                }
            }
        }
    }

    private fun advance() {
        targets.clear()
        if (locked) {
            locked = false; events.add(Ev.Unlock)
        }
        phase = Phase.entries[phase.ordinal + 1]
        phaseT = 0.0
        tickShown = -1
        if (phase == Phase.DONE) events.add(Ev.End) else events.add(Ev.PhaseStart(phase))
    }

    private fun startPlay() {
        events.add(Ev.PlayStart(phase))
        nextSpawnT = t + 150
        lockMs = 0.0
        if (phase == Phase.REFLEX) nextSpawnT = t + course.cues[cueIdx].waitMs
    }

    private fun progress() = (playT / phase.playMs).coerceIn(0.0, 1.0).toFloat()

    private fun stepFlick() {
        if (targets.isEmpty() && t >= nextSpawnT) {
            val s = course.flick[flickIdx++ % course.flick.size]
            val r = Tuning.FLICK_R0 + (Tuning.FLICK_R1 - Tuning.FLICK_R0) * progress()
            targets.add(Target(nextId++, s.x, s.y, r, Kind.BEACON, t, Tuning.FLICK_LIFE))
        }
    }

    private fun stepTrack(dt: Double) {
        val tau = playT / 1000.0
        val warp = tau * (1.0 + 0.03 * tau) // the comet speeds up over the phase
        var sx = 0.0
        var sy = 0.0
        val wx = doubleArrayOf(0.62, 0.28, 0.10)
        for (i in 0 until 3) {
            sx += wx[i] * sin(course.cometFx[i] * warp * 2.1 + course.cometPx[i])
            sy += wx[i] * sin(course.cometFy[i] * warp * 2.1 + course.cometPy[i])
        }
        cometX = (Field.CX + sx * 140).toFloat()
        cometY = (Field.CY + sy * 66).toFloat()
        cometR = Tuning.COMET_R0 + (Tuning.COMET_R1 - Tuning.COMET_R0) * progress()
        val d = dist(cursorX, cursorY, cometX, cometY)
        val inside = d <= cometR
        trackTotal += dt
        if (inside) {
            trackInside += dt
            lockMs += dt
            if (!locked) {
                locked = true; events.add(Ev.Lock)
            }
            trackRate = Tuning.TRACK_RATE * (1.0 + min(lockMs / Tuning.LOCK_FULL_MS, 1.0))
            gain(trackRate * dt / 1000.0)
        } else {
            lockMs = max(0.0, lockMs - dt * 3)
            trackRate = 0.0
            if (locked) {
                locked = false; events.add(Ev.Unlock)
            }
        }
    }

    private fun stepReflex() {
        if (targets.isEmpty() && t >= nextSpawnT) {
            val c = course.cues[cueIdx % course.cues.size]
            val kind = if (c.gold) Kind.BOLT else Kind.STORM
            if (!c.gold) stormsSeen++
            targets.add(Target(nextId++, c.x, c.y, Tuning.BOLT_R, kind, t, if (c.gold) Tuning.BOLT_LIFE else Tuning.STORM_LIFE))
        }
    }

    private fun stepOverdrive() {
        if (targets.size < Tuning.OD_TARGETS && t >= nextSpawnT) {
            val s = course.overdrive[odIdx++ % course.overdrive.size]
            val r = Tuning.OD_R0 + (Tuning.OD_R1 - Tuning.OD_R0) * progress()
            val tg = Target(nextId++, s.x, s.y, r, Kind.BEACON, t, Tuning.OD_LIFE)
            targets.add(tg)
            nextSpawnT = t + if (playT < 400) 140.0 else 60.0
        }
    }

    private fun expire() {
        val it = targets.iterator()
        while (it.hasNext()) {
            val tg = it.next()
            if (tg.age(t) >= tg.life) {
                it.remove()
                when (tg.kind) {
                    Kind.STORM -> {
                        val b = Tuning.STEADY_BONUS
                        gain(b)
                        events.add(Ev.Steady(tg.x, tg.y, b.toInt()))
                    }

                    else -> {
                        expired++
                        breakCombo()
                        events.add(Ev.Expire(tg.x, tg.y))
                    }
                }
                afterTargetGone()
            }
        }
    }

    private fun afterTargetGone() {
        when (phase) {
            Phase.FLICK -> nextSpawnT = t + Tuning.FLICK_GAP
            Phase.REFLEX -> {
                cueIdx++
                nextSpawnT = t + course.cues[cueIdx % course.cues.size].waitMs
            }

            Phase.OVERDRIVE -> nextSpawnT = min(nextSpawnT, t + 60)
            else -> {}
        }
    }

    /**
     * A click at internal coordinates. [atT] lets the platform stamp the exact time the
     * button went down (between simulation steps), so reaction times are not quantized.
     */
    fun click(x: Float, y: Float, atT: Double = t) {
        cursorX = x; cursorY = y
        if (!inPlay || phase == Phase.TRACK) return
        clicks++
        val clickT = min(atT, t)
        var best: Target? = null
        var bestD = Float.MAX_VALUE
        for (tg in targets) {
            val d = dist(x, y, tg.x, tg.y)
            if (d <= tg.r + Tuning.HIT_SLOP && d < bestD) {
                best = tg; bestD = d
            }
        }
        if (best == null) {
            if (phase == Phase.REFLEX && targets.none { it.kind == Kind.BOLT }) {
                earlyClicks++
                breakCombo()
                events.add(Ev.Early(x, y))
            } else {
                misses++
                breakCombo()
                events.add(Ev.Miss(x, y))
            }
            return
        }
        targets.remove(best)
        when (best.kind) {
            Kind.STORM -> {
                stormsClicked++
                breakCombo()
                val loss = min(altitude, Tuning.STORM_PENALTY)
                altitude -= loss
                events.add(Ev.Penalty(best.x, best.y, loss.toInt()))
            }

            Kind.BEACON -> {
                val ms = max(0.0, clickT - max(best.spawnT, if (phase == Phase.OVERDRIVE) lastHitT else best.spawnT))
                flickTimes.add(ms)
                val speed = ((Tuning.SLOW_MS - ms) / (Tuning.SLOW_MS - Tuning.FAST_MS)).coerceIn(0.0, 1.0)
                val bull = bestD <= best.r * Tuning.BULLSEYE
                var lift = (Tuning.FLICK_BASE + Tuning.FLICK_SPEED * speed) * multiplier
                if (bull) {
                    lift *= Tuning.BULLSEYE_BONUS; bullseyes++
                }
                if (phase == Phase.OVERDRIVE) lift *= Tuning.OD_MULT
                scoreHit(best, lift, bull, ms)
            }

            Kind.BOLT -> {
                val ms = max(0.0, clickT - best.spawnT)
                reactionTimes.add(ms)
                val speed = ((Tuning.BOLT_SLOW - ms) / (Tuning.BOLT_SLOW - Tuning.BOLT_FAST)).coerceIn(0.0, 1.0)
                val lift = (Tuning.BOLT_BASE + Tuning.BOLT_SPEED * speed) * multiplier
                scoreHit(best, lift, false, ms)
            }
        }
        afterTargetGone()
    }

    private fun scoreHit(tg: Target, lift: Double, bull: Boolean, ms: Double) {
        hits++
        combo++
        bestCombo = max(bestCombo, combo)
        lastHitT = t
        gain(lift)
        events.add(Ev.Hit(tg.x, tg.y, lift.toInt(), combo, bull, tg.kind, ms.toInt()))
    }

    private fun breakCombo() {
        combo = 0
    }

    private fun gain(m: Double) {
        altitude += m
        while (milestone < LAYERS.size && altitude >= LAYERS[milestone].first) {
            events.add(Ev.Layer(LAYERS[milestone].second, LAYERS[milestone].first))
            milestone++
        }
    }

    fun skillCard(): SkillCard = SkillCard.of(this)

    companion object {
        fun dist(ax: Float, ay: Float, bx: Float, by: Float): Float {
            val dx = ax - bx
            val dy = ay - by
            return sqrt(dx * dx + dy * dy)
        }
    }
}

fun median(xs: List<Double>): Double {
    if (xs.isEmpty()) return 0.0
    val s = xs.sorted()
    val m = s.size / 2
    return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2.0
}

/** The end-of-run breakdown: five ratings (0..100) a competitive player can actually train. */
class SkillCard(
    val meters: Int,
    val flickMs: Int,
    val precision: Int,
    val tracking: Int,
    val reactionMs: Int,
    val discipline: Int,
    val bestCombo: Int,
    val hits: Int,
) {
    val ratings: IntArray
        get() = intArrayOf(
            rate(flickMs.toDouble(), 400.0, 1100.0),
            precision,
            tracking,
            rate(reactionMs.toDouble(), 380.0, 850.0),
            discipline,
        )

    fun best(): Int = ratings.indices.maxBy { ratings[it] }
    fun worst(): Int = ratings.indices.minBy { ratings[it] }

    fun encode(): String = listOf(flickMs, precision, tracking, reactionMs, discipline, bestCombo, hits).joinToString(".")

    companion object {
        val NAMES = arrayOf("FLICK", "PRECISION", "TRACKING", "REACTION", "DISCIPLINE")
        val SHORT = arrayOf("FLICK", "AIM", "TRACK", "REACT", "CALM")

        val TIPS = arrayOf(
            "SNAP TO THE TARGET IN ONE MOVE. DON'T CREEP.",
            "SLOW DOWN 10%. A HIT BEATS A FAST MISS.",
            "MOVE WITH THE COMET, NOT AFTER IT. LEAD IT.",
            "WATCH THE CENTER, NOT THE EDGES. RELAX YOUR HAND.",
            "NO GUESS CLICKS. SEE GOLD, THEN FIRE.",
        )

        /** 100 at [good] or better, 0 at [bad] or worse. */
        fun rate(v: Double, good: Double, bad: Double): Int =
            if (v <= 0.0) 0 else (100.0 * (bad - v) / (bad - good)).coerceIn(0.0, 100.0).toInt()

        fun of(r: Run): SkillCard {
            val shots = r.hits + r.misses
            val precision = if (shots == 0) 0 else (100.0 * r.hits / shots).toInt()
            val tracking = if (r.trackTotal <= 0) 0 else (100.0 * r.trackInside / r.trackTotal).toInt()
            val discipline = if (r.stormsSeen == 0) 100 else
                (100.0 * (r.stormsSeen - r.stormsClicked - 0.5 * r.earlyClicks) / r.stormsSeen).coerceIn(0.0, 100.0).toInt()
            return SkillCard(
                meters = r.meters,
                flickMs = median(r.flickTimes).toInt(),
                precision = precision,
                tracking = tracking,
                reactionMs = median(r.reactionTimes).toInt(),
                discipline = discipline,
                bestCombo = r.bestCombo,
                hits = r.hits,
            )
        }

        fun decode(meters: Int, s: String): SkillCard? {
            val p = s.split('.').mapNotNull { it.toIntOrNull() }
            if (p.size < 7) return null
            return SkillCard(meters, p[0], p[1], p[2], p[3], p[4], p[5], p[6])
        }
    }
}
