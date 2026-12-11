package stratoflick

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The world behind the targets: a sky that changes with altitude, from a city at dawn,
 * through the cloud deck, the deep-blue stratosphere, meteors and night-shining clouds,
 * the aurora, and finally the curve of the Earth and open space past 100 km.
 */
class Sky {
    private class Star(val x: Int, val y: Int, val phase: Float, val bright: Boolean)
    private class Building(val x: Int, val w: Int, val h: Int, val seed: Int)
    private class Puff(val x: Float, val alt: Float, val w: Int, val h: Int, val speed: Float)
    private class Meteor(var x: Float, var y: Float, var life: Float)

    private val stars: List<Star>
    private val buildings: List<Building>
    private val puffs: List<Puff>
    private val meteors = ArrayList<Meteor>()
    private val rng = Rng(77)

    /** Smoothed camera altitude in meters. */
    var cam = 0.0
        private set
    private var time = 0.0

    init {
        val r = Rng(1234)
        stars = List(170) { Star(r.int(W), r.int(H), r.next().toFloat() * 6.28f, r.chance(0.12)) }
        val b = ArrayList<Building>()
        var x = -6
        while (x < W + 10) {
            val w = 10 + r.int(22)
            b.add(Building(x, w, 18 + r.int(44) + (if (r.chance(0.15)) 24 else 0), r.nextInt()))
            x += w + r.int(3)
        }
        buildings = b
        puffs = List(70) {
            val alt = when {
                it < 40 -> r.range(700.0, 9000.0)
                it < 58 -> r.range(9000.0, 12500.0)
                else -> r.range(80000.0, 86000.0) // noctilucent clouds
            }
            Puff(r.range(-40.0, W + 40.0).toFloat(), alt.toFloat(), 26 + r.int(60), 6 + r.int(10), r.range(2.0, 7.0).toFloat())
        }
    }

    fun snap(alt: Double) {
        cam = alt
    }

    fun update(dtMs: Double, targetAlt: Double) {
        time += dtMs / 1000.0
        val k = 1.0 - exp(-dtMs / 1000.0 * 3.2)
        cam += (targetAlt - cam) * k
        // meteors burn up in the mesosphere (≈ 70–100 km)
        val meteorRate = bell(cam, 85000.0, 16000.0) * 1.6
        if (rng.next() < meteorRate * dtMs / 1000.0) meteors.add(
            Meteor(
                rng.range(40.0, W + 80.0).toFloat(),
                rng.range(-10.0, 90.0).toFloat(),
                1f
            )
        )
        val it = meteors.iterator()
        while (it.hasNext()) {
            val m = it.next()
            m.x -= (dtMs * 0.32).toFloat(); m.y += (dtMs * 0.16).toFloat(); m.life -= (dtMs / 700.0).toFloat()
            if (m.life <= 0f) it.remove()
        }
    }

    /** Pixels per meter of altitude on screen. */
    private val ppm = 0.058

    fun draw(b: Bitmap) {
        val a = cam
        drawGradient(b, a)
        drawStars(b, a)
        drawSun(b, a)
        drawEarth(b, a)
        drawAurora(b, a)
        drawPuffs(b, a, behind = true)
        drawCity(b, a)
        drawMeteors(b)
        drawPuffs(b, a, behind = false)
        drawLandmarks(b, a)
    }

    private val stops = listOf(
        0.0 to (hex(0x4E7FD9) to hex(0xFFC49B)),
        2500.0 to (hex(0x3C86E6) to hex(0xBFE6FF)),
        9000.0 to (hex(0x2F6FD8) to hex(0x8FD3FF)),
        20000.0 to (hex(0x1F3A9A) to hex(0x5DB8F5)),
        45000.0 to (hex(0x16155A) to hex(0x3C5EC8)),
        75000.0 to (hex(0x0E0C2C) to hex(0x2E2A7A)),
        100000.0 to (hex(0x07061A) to hex(0x1A1850)),
        140000.0 to (hex(0x04030C) to hex(0x0E0C2C)),
    )

    fun skyColors(a: Double): Pair<Int, Int> {
        if (a <= stops.first().first) return stops.first().second
        for (i in 1 until stops.size) {
            val (a1, c1) = stops[i]
            if (a <= a1) {
                val (a0, c0) = stops[i - 1]
                val t = ((a - a0) / (a1 - a0)).toFloat()
                return mix(c0.first, c1.first, t) to mix(c0.second, c1.second, t)
            }
        }
        return stops.last().second
    }

    private fun drawGradient(b: Bitmap, a: Double) {
        val (top, bottom) = skyColors(a)
        val bands = 14
        for (y in 0 until H) {
            val f = y.toFloat() / (H - 1) * bands
            val lo = f.toInt()
            val frac = f - lo
            val c0 = mix(top, bottom, lo.toFloat() / bands)
            val c1 = mix(top, bottom, (lo + 1).toFloat() / bands)
            val row = y * W
            for (x in 0 until W) b.px[row + x] = if (ditherOn(x, y, frac)) c1 else c0
        }
    }

    private fun drawStars(b: Bitmap, a: Double) {
        val vis = smooth(a, 22000.0, 70000.0)
        if (vis <= 0.01) return
        val drift = (a * 0.0009).toInt()
        for (s in stars) {
            val tw = 0.65f + 0.35f * sin(time.toFloat() * 2.2f + s.phase)
            val c = mix(Pal.SLATE, Pal.WHITE, tw)
            val y = (s.y + drift) % H
            if (vis > 0.5 || ditherOn(s.x, y, vis.toFloat() * 2)) {
                b.set(s.x, y, if (s.bright) c else mix(c, Pal.INDIGO, 0.4f))
                if (s.bright && vis > 0.6 && tw > 0.8f) {
                    b.blend(s.x + 1, y, c, 0.5f); b.blend(s.x - 1, y, c, 0.5f)
                    b.blend(s.x, y + 1, c, 0.5f); b.blend(s.x, y - 1, c, 0.5f)
                }
            }
        }
    }

    private fun drawSun(b: Bitmap, a: Double) {
        val t = smooth(a, 0.0, 30000.0).toFloat()
        val cx = 318
        val cy = (150 - 100 * t).toInt()
        val core = mix(Pal.PEACH, Pal.WHITE, t)
        b.glow(cx, cy, 46, mix(Pal.AMBER, Pal.ICE, t), 0.35f)
        b.glow(cx, cy, 22, core, 0.55f)
        b.fillCircle(cx, cy, 8, core)
        b.fillCircle(cx, cy, 6, Pal.WHITE)
    }

    private fun drawEarth(b: Bitmap, a: Double) {
        // The planet's limb appears below once we are high enough, curving more as we climb.
        val vis = smooth(a, 18000.0, 45000.0)
        if (vis <= 0.0) return
        val hFrac = min(1.0, (a - 18000.0) / 120000.0)
        val horizon = (H + 30 - 62 * vis - 20 * hFrac).toInt()
        val radius = 2400.0 - 1700.0 * hFrac
        val cx = W / 2.0
        val cy = horizon + radius
        val land = mix(Pal.EARTH, hex(0x10356A), (hFrac * 0.6).toFloat())
        for (x in 0 until W) {
            val dx = x - cx
            val top = (cy - sqrt(max(0.0, radius * radius - dx * dx))).toInt()
            if (top >= H) continue
            // atmosphere glow line
            for (g in 1..6) {
                val yy = top - g
                if (yy in 0 until H) b.blend(x, yy, Pal.CYAN, (0.42 * (1 - g / 7.0) * vis).toFloat())
            }
            for (y in max(0, top) until H) {
                val depth = y - top
                var c = if (depth < 2) Pal.ICE else land
                // dithered cloud cover on the planet
                val n = sin(x * 0.07 + y * 0.31 + time * 0.05) + sin(x * 0.023 - y * 0.6)
                if (depth >= 2 && n > 1.1) c = mix(land, Pal.MIST, 0.55f)
                if (depth >= 2 && depth < 6) c = mix(c, Pal.SKY, 0.5f)
                b.px[y * W + x] = if (vis >= 1.0 || ditherOn(x, y, vis.toFloat())) c else b.px[y * W + x]
            }
        }
    }

    private fun drawAurora(b: Bitmap, a: Double) {
        val vis = bell(a, 108000.0, 22000.0)
        if (vis < 0.05) return
        for (band in 0 until 3) {
            val baseY = 70 + band * 20
            val col = if (band == 1) Pal.MINT else if (band == 0) Pal.TEAL else Pal.ORCHID
            for (x in 0 until W step 1) {
                val y0 = baseY + (sin(x * 0.03 + time * 0.7 + band) * 9 + sin(x * 0.011 - time * 0.4) * 12).toInt()
                val len = 16 + (sin(x * 0.05 + time + band * 2) * 8).toInt()
                for (k in 0 until len) {
                    val f = 1.0 - k.toDouble() / len
                    b.blend(x, y0 + k, col, (f * f * 0.42 * vis).toFloat())
                }
            }
        }
    }

    private fun drawPuffs(b: Bitmap, a: Double, behind: Boolean) {
        for ((i, p) in puffs.withIndex()) {
            if ((i % 3 == 0) == behind) continue
            val y = (H * 0.62 + (a - p.alt) * ppm * (if (behind) 0.7 else 1.0)).toInt()
            if (y < -30 || y > H + 30) continue
            val x = ((p.x + time * p.speed * (if (behind) 0.5 else 1.0)) % (W + 120.0) - 60).toInt()
            when {
                p.alt > 70000 -> { // noctilucent: thin electric-blue streaks
                    for (k in 0 until p.w * 2) b.blend(x + k, y + (sin(k * 0.2) * 2).toInt(), Pal.CYAN, 0.35f)
                }

                p.alt > 9000 -> { // cirrus: long wisps
                    for (k in 0 until p.w * 2) {
                        val yy = y + (sin((k + p.x) * 0.15) * 1.5).toInt()
                        b.blend(x + k, yy, Pal.CLOUD, 0.45f)
                        if (k % 3 == 0) b.blend(x + k + 2, yy + 1, Pal.CLOUD, 0.25f)
                    }
                }

                else -> cumulus(b, x, y, p.w, p.h, behind)
            }
        }
    }

    private fun cumulus(b: Bitmap, x: Int, y: Int, w: Int, h: Int, behind: Boolean) {
        val shade = if (behind) Pal.MIST else Pal.CLOUD
        val under = if (behind) Pal.SLATE else Pal.MIST
        val n = max(3, w / 10)
        for (i in 0 until n) {
            val cx = x + i * w / n + 5
            val r = (h * (0.7 + 0.5 * sin(i * 1.7 + w))).toInt().coerceAtLeast(4)
            b.fillCircle(cx, y - r / 2, r, shade)
        }
        b.fillRect(x, y - 2, w + 4, h / 2 + 2, shade)
        for (xx in x until x + w + 4) if (ditherOn(xx, y + h / 2, 0.5f)) b.set(xx, y + h / 2, under)
        b.fillRect(x + 2, y + h / 2 + 1, w, 1, under)
    }

    private fun drawCity(b: Bitmap, a: Double) {
        val base = (H + a * ppm * 1.15).toInt()
        if (base - 80 > H) return
        val night = Pal.CITY
        for (bd in buildings) {
            val top = base - bd.h
            b.fillRect(bd.x, top, bd.w, bd.h, if (bd.seed and 1 == 0) Pal.CITY else Pal.CITY2)
            b.hline(bd.x, bd.x + bd.w - 1, top, Pal.STEEL)
            val r = Rng(bd.seed)
            var wy = top + 3
            while (wy < base - 3) {
                var wx = bd.x + 2
                while (wx < bd.x + bd.w - 2) {
                    if (r.chance(0.45)) b.fillRect(wx, wy, 2, 2, Pal.WINDOW)
                    wx += 4
                }
                wy += 5
            }
            if (bd.h > 50) {
                b.vline(bd.x + bd.w / 2, top - 6, top, Pal.STEEL)
                if (((time * 2).toInt() + bd.seed) % 2 == 0) b.set(bd.x + bd.w / 2, top - 7, Pal.EMBER)
            }
        }
        b.fillRect(0, base, W, 40, night)
    }

    private fun drawMeteors(b: Bitmap) {
        for (m in meteors) {
            for (k in 0 until 14) {
                val f = (1f - k / 14f) * m.life
                b.blend((m.x + k * 2).toInt(), (m.y - k).toInt(), if (k < 2) Pal.WHITE else Pal.GOLD, f)
            }
        }
    }

    private fun drawLandmarks(b: Bitmap, a: Double) {
        // A weather balloon near its burst altitude, and satellites past the Karman line.
        val by = (H * 0.5 + (a - 33000.0) * ppm).toInt()
        if (by in -20..H + 20) b.sprite(Sprites.BALLOON, 64 + (sin(time) * 3).toInt(), by)
        val sy = (H * 0.3 + (a - 118000.0) * ppm * 0.6).toInt()
        if (sy in -20..H + 20) b.sprite(Sprites.SATELLITE, ((time * 9) % (W + 30) - 15).toInt(), sy)
    }

    companion object {
        fun smooth(v: Double, e0: Double, e1: Double): Double {
            val t = ((v - e0) / (e1 - e0)).coerceIn(0.0, 1.0)
            return t * t * (3 - 2 * t)
        }

        fun bell(v: Double, c: Double, w: Double): Double = exp(-((v - c) / w).let { it * it })
    }
}
