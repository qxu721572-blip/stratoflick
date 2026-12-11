package stratoflick

import kotlin.math.PI
import kotlin.math.sqrt

/** Small, fast, deterministic RNG (mulberry32). Int-only so it is cheap in JavaScript too. */
class Rng(seed: Int) {
    private var s = seed

    fun nextInt(): Int {
        s += 0x6D2B79F5
        var t = s
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        return t xor (t ushr 14)
    }

    /** Uniform in [0, 1). */
    fun next(): Double = (nextInt().toLong() and 0xFFFFFFFFL).toDouble() / 4294967296.0

    fun range(a: Double, b: Double) = a + (b - a) * next()
    fun int(n: Int) = (next() * n).toInt().coerceIn(0, n - 1)
    fun chance(p: Double) = next() < p

    /** Approximately normal(0,1) (sum of uniforms; good enough and fully deterministic). */
    fun gauss(): Double {
        var sum = 0.0
        repeat(6) { sum += next() }
        return (sum - 3.0) * 1.4142
    }
}

/** Playfield bounds (internal pixels); the top bar and the altimeter sit outside it. */
object Field {
    const val LEFT = 34f
    const val RIGHT = 372f
    const val TOP = 34f
    const val BOTTOM = 202f
    const val CX = (LEFT + RIGHT) / 2f
    const val CY = (TOP + BOTTOM) / 2f
}

class Spot(val x: Float, val y: Float)

class Cue(val waitMs: Double, val x: Float, val y: Float, val gold: Boolean)

/**
 * A course is everything random about a run, generated from one seed.
 * By default the seed is the calendar date, so everyone at the booth climbs the identical course that day:
 * scores on the daily board are directly comparable.
 */
class Course(val seed: Int) {
    val flick: List<Spot>
    val overdrive: List<Spot>
    val cues: List<Cue>
    /** Comet path: sum of sines. */
    val cometFx = DoubleArray(3)
    val cometFy = DoubleArray(3)
    val cometPx = DoubleArray(3)
    val cometPy = DoubleArray(3)

    init {
        val r = Rng(seed xor 0x5EED5)
        flick = chain(r, 220, 70f, 230f)
        overdrive = chain(r, 260, 40f, 260f)
        cues = List(80) {
            // Gold cues ("bolts") are the go-signal; red cues ("storms") are the no-go signal.
            val gold = if (it < 2) true else r.chance(0.68)
            val ang = r.range(0.0, 2 * PI)
            val rad = sqrt(r.next()) * 64.0
            Cue(
                waitMs = r.range(550.0, 1500.0),
                x = (Field.CX + kotlin.math.cos(ang) * rad * 1.6).toFloat(),
                y = (Field.CY + kotlin.math.sin(ang) * rad * 0.9).toFloat(),
                gold = gold,
            )
        }
        for (i in 0 until 3) {
            cometFx[i] = r.range(0.12, 0.42) * (i + 1)
            cometFy[i] = r.range(0.15, 0.50) * (i + 1)
            cometPx[i] = r.range(0.0, 2 * PI)
            cometPy[i] = r.range(0.0, 2 * PI)
        }
    }

    /** A sequence of points where each is a real flick (min..max pixels) away from the previous one. */
    private fun chain(r: Rng, n: Int, minD: Float, maxD: Float): List<Spot> {
        val out = ArrayList<Spot>(n)
        var px = Field.CX
        var py = Field.CY
        val margin = 14f
        while (out.size < n) {
            val x = r.range((Field.LEFT + margin).toDouble(), (Field.RIGHT - margin).toDouble()).toFloat()
            val y = r.range((Field.TOP + margin).toDouble(), (Field.BOTTOM - margin).toDouble()).toFloat()
            val d = sqrt((x - px) * (x - px) + (y - py) * (y - py))
            if (d in minD..maxD) {
                out.add(Spot(x, y)); px = x; py = y
            }
        }
        return out
    }

    companion object {
        /** Seed for a calendar day, e.g. 20270112. */
        fun daily(yyyymmdd: Int) = Course(yyyymmdd * 2654435761L.toInt())
    }
}
