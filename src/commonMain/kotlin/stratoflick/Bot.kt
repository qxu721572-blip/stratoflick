package stratoflick

import kotlin.math.ln
import kotlin.math.max

/** Human-like skill model for the demo player, the attract mode, tuning and soak tests. */
class Skill(
    val reactMs: Double,     // perception + decision delay
    val reactSd: Double,
    val fittsA: Double,      // Fitts' law: MT = a + b * log2(D / W + 1)
    val fittsB: Double,
    val aimErr: Double,      // endpoint error as a fraction of distance
    val trackLagMs: Double,  // how far behind the comet the hand is
    val trackNoise: Double,  // pixels of hand jitter while tracking
    val stormClick: Double,  // probability of wrongly clicking a red storm
    val earlyClick: Double,  // probability of a guess click during a reflex wait
) {
    companion object {
        val ROOKIE = Skill(330.0, 70.0, 120.0, 190.0, 0.085, 130.0, 5.0, 0.30, 0.08)
        val AVERAGE = Skill(270.0, 55.0, 90.0, 150.0, 0.060, 90.0, 3.5, 0.18, 0.04)
        val GOOD = Skill(230.0, 40.0, 70.0, 120.0, 0.045, 60.0, 2.5, 0.10, 0.02)
        val PRO = Skill(195.0, 30.0, 55.0, 95.0, 0.032, 35.0, 1.8, 0.04, 0.0)
    }
}

/**
 * Drives a [Run] through its public API exactly like a mouse would: it only moves the cursor and clicks.
 * Movement uses minimum-jerk trajectories, so the recorded cursor looks like a human hand in the demo video.
 */
class Bot(val skill: Skill, seed: Int) {
    private val rng = Rng(seed)
    private var goal: Target? = null
    private var moveStart = 0.0
    private var moveEnd = 0.0
    private var fromX = Field.CX
    private var fromY = Field.CY
    private var toX = Field.CX
    private var toY = Field.CY
    private var clickAt = -1.0
    private var reacting = false
    private var decided = HashSet<Int>()
    private var nextEarly = -1.0
    private val cometHist = ArrayDeque<Triple<Double, Float, Float>>()
    var x = Field.CX
        private set
    var y = Field.CY
        private set

    fun reset() {
        goal = null; clickAt = -1.0; decided.clear(); cometHist.clear(); x = Field.CX; y = Field.CY
    }

    fun drive(run: Run) {
        val t = run.t
        if (!run.inPlay) {
            goal = null
            // drift back toward the middle between phases
            x += (Field.CX - x) * 0.02f
            y += (Field.CY - y) * 0.02f
            run.move(x, y)
            return
        }
        if (run.phase == Phase.TRACK) {
            track(run)
            return
        }
        val g = goal
        if (g == null || g !in run.targets) {
            goal = null
            pick(run)
        }
        // early "guess" clicks during reflex waits
        if (run.phase == Phase.REFLEX && run.targets.isEmpty()) {
            if (nextEarly < 0) nextEarly = t + 300 + rng.next() * 900
            if (t >= nextEarly) {
                nextEarly = t + 1500
                if (rng.chance(skill.earlyClick)) run.click(x, y)
            }
        } else nextEarly = -1.0

        if (goal != null && t >= moveStart) {
            val u = ((t - moveStart) / max(1.0, moveEnd - moveStart)).coerceIn(0.0, 1.0)
            val s = minJerk(u)
            x = (fromX + (toX - fromX) * s).toFloat()
            y = (fromY + (toY - fromY) * s).toFloat()
            if (clickAt in 0.0..t) {
                clickAt = -1.0
                run.click(x, y)
                val gg = goal
                if (gg != null && gg in run.targets) {
                    // missed: quick corrective sub-movement
                    plan(t + 90 + rng.next() * 60, gg, 0.35)
                } else goal = null
            }
        }
        run.move(x, y)
    }

    private fun pick(run: Run) {
        val t = run.t
        val candidates = run.targets.filter { it.id !in decided || it.kind == Kind.BEACON }
        if (candidates.isEmpty()) return
        // nearest first, like a player switching targets in overdrive
        val tg = candidates.minBy { Run.dist(x, y, it.x, it.y) }
        if (tg.kind == Kind.STORM) {
            if (tg.id in decided) return
            decided.add(tg.id)
            if (!rng.chance(skill.stormClick)) return
        }
        if (tg.kind == Kind.BOLT) decided.add(tg.id)
        val react = if (run.phase == Phase.OVERDRIVE && run.hits > 0 && t - tg.spawnT > 200) 60.0 + rng.next() * 50 else
            max(140.0, skill.reactMs + rng.gauss() * skill.reactSd)
        plan(max(t, tg.spawnT + react), tg, 1.0)
    }

    private fun plan(start: Double, tg: Target, scale: Double) {
        goal = tg
        fromX = x; fromY = y
        val d = Run.dist(x, y, tg.x, tg.y).toDouble()
        val w = tg.r * 2.0
        val mt = (skill.fittsA + skill.fittsB * ln(d / w + 1.0) / ln(2.0)) * (0.85 + rng.next() * 0.3) * scale
        val err = skill.aimErr * d * 0.55 + 1.2
        toX = (tg.x + rng.gauss() * err).toFloat()
        toY = (tg.y + rng.gauss() * err).toFloat()
        moveStart = start
        moveEnd = start + max(40.0, mt)
        clickAt = moveEnd + 15 + rng.next() * 25
    }

    private fun track(run: Run) {
        cometHist.addLast(Triple(run.t, run.cometX, run.cometY))
        while (cometHist.size > 2 && cometHist.first().first < run.t - skill.trackLagMs) cometHist.removeFirst()
        val (_, cx, cy) = cometHist.first()
        val nx = cx + (rng.gauss() * skill.trackNoise).toFloat()
        val ny = cy + (rng.gauss() * skill.trackNoise).toFloat()
        x += (nx - x) * 0.25f
        y += (ny - y) * 0.25f
        run.move(x, y)
    }

    private fun minJerk(u: Double): Double = u * u * u * (10 - 15 * u + 6 * u * u)
}

/** Plays a full run headlessly. Used by tests, tuning and the soak test. */
fun simulate(course: Course, skill: Skill, seed: Int, stepMs: Double = 1000.0 / 120.0): Run {
    val run = Run(course)
    val bot = Bot(skill, seed)
    var guard = 0
    while (!run.done && guard++ < 200_000) {
        bot.drive(run)
        run.update(stepMs)
        run.events.clear()
    }
    return run
}
