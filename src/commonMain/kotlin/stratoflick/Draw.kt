package stratoflick

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Shared drawing for the game, the booth board and the video. */
object Draw {
    fun panel(b: Bitmap, x: Int, y: Int, w: Int, h: Int, alpha: Float = 0.72f, border: Int = Pal.STEEL) {
        b.blendRect(x, y, w, h, Pal.INK, alpha)
        b.rect(x, y, w, h, border)
        b.set(x, y, Pal.SHADOW); b.set(x + w - 1, y, Pal.SHADOW); b.set(x, y + h - 1, Pal.SHADOW); b.set(x + w - 1, y + h - 1, Pal.SHADOW)
    }

    fun button(b: Bitmap, x: Int, y: Int, w: Int, h: Int, label: String, hot: Boolean, accent: Int = Pal.AZURE) {
        b.fillRect(x, y + 1, w, h, Pal.SHADOW)
        b.fillRect(x, y, w, h, if (hot) accent else Pal.DEEP)
        b.rect(x, y, w, h, if (hot) Pal.WHITE else Pal.STEEL)
        Font.center(b, label, x + w / 2, y + (h - Font.HEIGHT) / 2, if (hot) Pal.WHITE else Pal.MIST, style = 1)
    }

    /** Arc of dots showing how much life a target has left. */
    fun lifeRing(b: Bitmap, cx: Int, cy: Int, r: Int, left: Double, color: Int) {
        val n = max(16, (r * 6.28).toInt())
        val lit = (n * left.coerceIn(0.0, 1.0)).toInt()
        for (k in 0 until lit) {
            val a = -PI / 2 + k.toDouble() / n * 2 * PI
            b.set(cx + (cos(a) * r).roundToInt(), cy + (sin(a) * r).roundToInt(), color)
        }
    }

    fun beacon(b: Bitmap, t: Target, now: Double, time: Double) {
        val x = t.x.roundToInt()
        val y = t.y.roundToInt()
        val r = t.r.roundToInt()
        val left = t.left(now)
        val pop = min(1.0, t.age(now) / 90.0) // spawn pop-in
        val rr = max(2, (r * (0.6 + 0.4 * pop)).roundToInt())
        val warn = left < 0.3
        val rim = if (warn) (if (((time * 12).toInt() % 2) == 0) Pal.EMBER else Pal.AMBER) else Pal.CYAN
        b.glow(x, y, rr + 7, rim, 0.45f)
        b.fillCircle(x, y, rr, Pal.ROYAL)
        b.fillCircle(x, y, rr - 2, Pal.AZURE)
        b.circle(x, y, rr, rim)
        b.fillCircle(x, y, max(1, (rr * 0.42).roundToInt()), Pal.WHITE)
        b.set(x - rr / 2, y - rr / 2, Pal.ICE)
        lifeRing(b, x, y, rr + 3, left, if (warn) Pal.EMBER else Pal.ICE)
    }

    fun bolt(b: Bitmap, t: Target, now: Double) {
        val x = t.x.roundToInt()
        val y = t.y.roundToInt()
        b.glow(x, y, 18, Pal.GOLD, 0.55f)
        b.sprite(Sprites.BOLT, x - 4, y - 6)
        lifeRing(b, x, y, 12, t.left(now), Pal.GOLD)
    }

    fun storm(b: Bitmap, t: Target, time: Double) {
        val x = t.x.roundToInt()
        val y = t.y.roundToInt()
        b.glow(x, y, 18, Pal.CRIMSON, 0.5f)
        b.sprite(Sprites.STORM, x - 6, y - 5 + (sin(time * 20) * 0.6).roundToInt())
    }

    fun comet(b: Bitmap, run: Run, time: Double) {
        val x = run.cometX.roundToInt()
        val y = run.cometY.roundToInt()
        val r = run.cometR.roundToInt()
        val ring = if (run.locked) Pal.MINT else Pal.WHITE
        b.glow(x, y, r + 10, if (run.locked) Pal.MINT else Pal.ICE, 0.35f)
        // rotating dashed capture ring
        val n = 28
        for (k in 0 until n) {
            if ((k + (time * 14).toInt()) % 4 == 3) continue
            val a = k.toDouble() / n * 2 * PI
            b.set(x + (cos(a) * r).roundToInt(), y + (sin(a) * r).roundToInt(), ring)
        }
        b.fillCircle(x, y, 3, Pal.ICE)
        b.fillCircle(x, y, 2, Pal.WHITE)
        // lock meter arc
        if (run.locked) lifeRing(b, x, y, r + 3, min(1.0, run.lockMs / Tuning.LOCK_FULL_MS), Pal.MINT)
    }

    fun crosshair(b: Bitmap, x: Int, y: Int, c: Int = Pal.WHITE) {
        val o = Pal.SHADOW
        for ((dx, dy) in listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
            for (k in 3..6) {
                b.set(x + dx * k + dy, y + dy * k + dx, o)
                b.set(x + dx * k - dy, y + dy * k - dx, o)
            }
        }
        for (k in 3..6) {
            b.set(x + k, y, c); b.set(x - k, y, c); b.set(x, y + k, c); b.set(x, y - k, c)
        }
        b.set(x, y, c)
    }

    fun lark(b: Bitmap, x: Int, y: Int, time: Double, thrust: Float) {
        // flame
        val fl = 3 + (thrust * 5).toInt() + ((time * 30).toInt() % 2)
        for (k in 0 until fl) {
            val c = if (k < 2) Pal.WHITE else if (k < 4) Pal.GOLD else Pal.AMBER
            b.set(x - 1, y + 11 + k, c); b.set(x + 1, y + 11 + k, c)
            if (k < fl - 2) b.set(x, y + 11 + k, c)
        }
        b.sprite(Sprites.LARK, x - 5, y)
    }

    /** Vertical altimeter on the left edge with the atmosphere's layers and today's best. */
    fun altimeter(b: Bitmap, meters: Double, best: Int?, time: Double) {
        val x = 8
        val top = 26
        val bottom = 206
        val maxM = 130_000.0
        fun yOf(m: Double) = (bottom - (min(m, maxM) / maxM) * (bottom - top)).roundToInt()
        b.blendRect(x - 4, top - 4, 16, bottom - top + 8, Pal.INK, 0.5f)
        for (y in top..bottom) {
            val m = (bottom - y).toDouble() / (bottom - top) * maxM
            b.set(x + 3, y, mix(hex(0x3C86E6), hex(0x15142E), (m / maxM).toFloat()))
            b.set(x + 4, y, mix(hex(0x3C86E6), hex(0x15142E), (m / maxM).toFloat()))
        }
        for ((m, _) in LAYERS) if (m > 0) {
            val y = yOf(m.toDouble())
            b.hline(x + 1, x + 6, y, if (m == 100_000) Pal.GOLD else Pal.SLATE)
        }
        Font.draw(b, "100", x - 3, yOf(100_000.0) - 9, Pal.GOLD)
        if (best != null && best > 0) {
            val y = yOf(best.toDouble())
            b.hline(x - 2, x + 8, y, Pal.ROSE)
            b.set(x + 9, y - 1, Pal.ROSE); b.set(x + 9, y, Pal.ROSE); b.set(x + 10, y, Pal.ROSE)
        }
        val y = yOf(meters)
        val c = if (((time * 6).toInt() % 2) == 0) Pal.WHITE else Pal.ICE
        b.fillRect(x + 1, y - 1, 6, 3, c)
        b.set(x + 7, y, c); b.set(x + 8, y, c)
    }

    /** Pentagon radar of the five skill ratings. */
    fun radar(b: Bitmap, cx: Int, cy: Int, r: Int, ratings: IntArray, reveal: Float) {
        val n = ratings.size
        fun pt(i: Int, f: Double): Pair<Int, Int> {
            val a = -PI / 2 + i * 2 * PI / n
            return (cx + cos(a) * r * f).roundToInt() to (cy + sin(a) * r * f).roundToInt()
        }
        for (ring in 1..4) {
            val f = ring / 4.0
            for (i in 0 until n) {
                val (x0, y0) = pt(i, f)
                val (x1, y1) = pt((i + 1) % n, f)
                b.line(x0, y0, x1, y1, if (ring == 4) Pal.SLATE else Pal.STEEL)
            }
        }
        for (i in 0 until n) {
            val (x1, y1) = pt(i, 1.0); b.line(cx, cy, x1, y1, Pal.STEEL)
        }
        val poly = (0 until n).map { pt(it, (ratings[it] / 100.0 * reveal).coerceIn(0.04, 1.0)) }
        fillPolygon(b, poly, Pal.MINT, 0.55f)
        for (i in 0 until n) {
            val (x0, y0) = poly[i]
            val (x1, y1) = poly[(i + 1) % n]
            b.line(x0, y0, x1, y1, Pal.MINT)
        }
        for ((x, y) in poly) b.fillRect(x - 1, y - 1, 3, 3, Pal.WHITE)
        for (i in 0 until n) {
            val (lx, ly) = pt(i, 1.16)
            val name = SkillCard.SHORT[i]
            when {
                lx < cx - 6 -> Font.right(b, name, lx - 2, ly - 3, Pal.ICE, style = 1)
                lx > cx + 6 -> Font.draw(b, name, lx + 3, ly - 3, Pal.ICE)
                else -> Font.center(b, name, lx, ly - 8, Pal.ICE, style = 1)
            }
        }
    }

    /** Even-odd scanline fill with dithered coverage. */
    fun fillPolygon(b: Bitmap, pts: List<Pair<Int, Int>>, c: Int, coverage: Float) {
        val minY = pts.minOf { it.second }
        val maxY = pts.maxOf { it.second }
        for (y in minY..maxY) {
            val xs = ArrayList<Double>()
            for (i in pts.indices) {
                val (x0, y0) = pts[i]
                val (x1, y1) = pts[(i + 1) % pts.size]
                if ((y0 <= y && y1 > y) || (y1 <= y && y0 > y)) xs.add(x0 + (y - y0).toDouble() / (y1 - y0) * (x1 - x0))
            }
            xs.sort()
            var i = 0
            while (i + 1 < xs.size) {
                for (x in xs[i].roundToInt()..xs[i + 1].roundToInt()) b.dither(x, y, c, coverage)
                i += 2
            }
        }
    }

    fun bar(b: Bitmap, x: Int, y: Int, w: Int, h: Int, f: Float, c: Int) {
        b.fillRect(x, y, w, h, Pal.NIGHT)
        b.fillRect(x, y, (w * f.coerceIn(0f, 1f)).roundToInt(), h, c)
        b.rect(x - 1, y - 1, w + 2, h + 2, Pal.STEEL)
    }

    fun layerColor(meters: Int): Int = when {
        meters >= 100_000 -> Pal.GOLD
        meters >= 85_000 -> Pal.ORCHID
        meters >= 50_000 -> Pal.ROSE
        meters >= 12_000 -> Pal.SKY
        else -> Pal.MINT
    }

    fun logo(b: Bitmap, cx: Int, y: Int, scale: Int = 3) {
        val text = "STRATOFLICK"
        val w = Font.width(text, scale)
        Font.gradient(b, text, cx - w / 2, y, Pal.GOLD, Pal.EMBER, scale)
        // little wing flourish under the logo
        val y2 = y + Font.HEIGHT * scale + 4
        b.hline(cx - w / 2 + 4, cx + w / 2 - 4, y2, Pal.SHADOW)
        b.hline(cx - w / 2 + 2, cx + w / 2 - 6, y2 - 1, Pal.ICE)
    }
}
