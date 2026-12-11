package stratoflick

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Internal resolution. 384x216 scales by exactly 5x to 1920x1080 booth monitors. */
const val W = 384
const val H = 216

/**
 * Colors are packed as 0xAABBGGRR so the pixel array can be handed to a browser ImageData
 * (little-endian RGBA bytes) without any per-pixel conversion.
 */
fun rgb(r: Int, g: Int, b: Int): Int =
    (0xFF shl 24) or ((b and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (r and 0xFF)

fun hex(v: Int): Int = rgb((v shr 16) and 0xFF, (v shr 8) and 0xFF, v and 0xFF)

fun red(c: Int) = c and 0xFF
fun green(c: Int) = (c shr 8) and 0xFF
fun blue(c: Int) = (c shr 16) and 0xFF

/** Linear blend of two colors. Integer math only: this runs per pixel for every translucent panel. */
fun mix(a: Int, b: Int, t: Float): Int {
    val u = if (t <= 0f) 0 else if (t >= 1f) 256 else (t * 256f + 0.5f).toInt()
    val ra = a and 0xFF; val ga = (a shr 8) and 0xFF; val ba = (a shr 16) and 0xFF
    val r = ra + ((((b and 0xFF) - ra) * u + 128) shr 8)
    val g = ga + (((((b shr 8) and 0xFF) - ga) * u + 128) shr 8)
    val bl = ba + (((((b shr 16) and 0xFF) - ba) * u + 128) shr 8)
    return (0xFF shl 24) or (bl shl 16) or (g shl 8) or r
}

/** The STRATOFLICK palette (original). */
object Pal {
    val INK = hex(0x0B0A1A)
    val NIGHT = hex(0x15142E)
    val DEEP = hex(0x1F1B4D)
    val INDIGO = hex(0x2E2A7A)
    val VIOLET = hex(0x5B3FA8)
    val ORCHID = hex(0x9B5FD0)
    val ROYAL = hex(0x2F4FB8)
    val AZURE = hex(0x3C86E6)
    val SKY = hex(0x5DB8F5)
    val ICE = hex(0xA8E4FF)
    val CLOUD = hex(0xF4F7FF)
    val MIST = hex(0xC6D2EA)
    val SLATE = hex(0x7D8AAE)
    val STEEL = hex(0x4A5578)
    val WHITE = hex(0xFFFFFF)
    val GOLD = hex(0xFFD23F)
    val AMBER = hex(0xFF9F1C)
    val EMBER = hex(0xF2542D)
    val CRIMSON = hex(0xC9184A)
    val ROSE = hex(0xFF7AA8)
    val PEACH = hex(0xFFC49B)
    val MINT = hex(0x5CF2B1)
    val TEAL = hex(0x16B3A3)
    val LIME = hex(0xB8F24B)
    val CYAN = hex(0x4FF0FF)
    val DUSK = hex(0xFF8F6B)
    val PLUM = hex(0x3B1F4F)
    val CITY = hex(0x1A1F3C)
    val CITY2 = hex(0x252B52)
    val WINDOW = hex(0xFFE7A0)
    val SHADOW = hex(0x060512)
    val EARTH = hex(0x1C5BA8)
}

/** 4x4 ordered (Bayer) dither threshold, 0..15. */
private val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)

fun bayer(x: Int, y: Int): Int = BAYER[(y and 3) * 4 + (x and 3)]

/** True if pixel (x,y) should be "on" for a coverage of [t] (0..1) using ordered dithering. */
fun ditherOn(x: Int, y: Int, t: Float): Boolean = BAYER[(y and 3) * 4 + (x and 3)] < (t * 16f + 0.5f).toInt()

class Bitmap(val w: Int, val h: Int) {
    val px = IntArray(w * h)

    /** Integer camera shake offset applied to all world drawing. */
    var ox = 0
    var oy = 0

    fun clear(c: Int) = px.fill(c)

    fun get(x: Int, y: Int): Int = if (x in 0 until w && y in 0 until h) px[y * w + x] else 0

    fun set(x: Int, y: Int, c: Int) {
        val xx = x + ox
        val yy = y + oy
        if (xx in 0 until w && yy in 0 until h) px[yy * w + xx] = c
    }

    /** Alpha-blend [c] over the pixel with opacity [a] (0..1). */
    fun blend(x: Int, y: Int, c: Int, a: Float) {
        val xx = x + ox
        val yy = y + oy
        if (xx !in 0 until w || yy !in 0 until h) return
        val i = yy * w + xx
        px[i] = mix(px[i], c, a)
    }

    /** Dithered "transparency" (pixel-art friendly alternative to blending). */
    fun dither(x: Int, y: Int, c: Int, coverage: Float) {
        if (ditherOn(x + ox, y + oy, coverage)) set(x, y, c)
    }

    fun fillRect(x: Int, y: Int, rw: Int, rh: Int, c: Int) {
        val x0 = max(0, x + ox)
        val y0 = max(0, y + oy)
        val x1 = min(w, x + ox + rw)
        val y1 = min(h, y + oy + rh)
        for (yy in y0 until y1) {
            val row = yy * w
            for (xx in x0 until x1) px[row + xx] = c
        }
    }

    fun blendRect(x: Int, y: Int, rw: Int, rh: Int, c: Int, a: Float) {
        for (yy in y until y + rh) for (xx in x until x + rw) blend(xx, yy, c, a)
    }

    fun ditherRect(x: Int, y: Int, rw: Int, rh: Int, c: Int, coverage: Float) {
        for (yy in y until y + rh) for (xx in x until x + rw) dither(xx, yy, c, coverage)
    }

    fun rect(x: Int, y: Int, rw: Int, rh: Int, c: Int) {
        hline(x, x + rw - 1, y, c)
        hline(x, x + rw - 1, y + rh - 1, c)
        vline(x, y, y + rh - 1, c)
        vline(x + rw - 1, y, y + rh - 1, c)
    }

    fun hline(x0: Int, x1: Int, y: Int, c: Int) {
        for (x in min(x0, x1)..max(x0, x1)) set(x, y, c)
    }

    fun vline(x: Int, y0: Int, y1: Int, c: Int) {
        for (y in min(y0, y1)..max(y0, y1)) set(x, y, c)
    }

    fun line(x0: Int, y0: Int, x1: Int, y1: Int, c: Int) {
        var x = x0
        var y = y0
        val dx = abs(x1 - x0)
        val dy = -abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1
        val sy = if (y0 < y1) 1 else -1
        var err = dx + dy
        while (true) {
            set(x, y, c)
            if (x == x1 && y == y1) break
            val e2 = 2 * err
            if (e2 >= dy) { err += dy; x += sx }
            if (e2 <= dx) { err += dx; y += sy }
        }
    }

    fun fillCircle(cx: Int, cy: Int, r: Int, c: Int) {
        if (r <= 0) { set(cx, cy, c); return }
        val rr = r * r + r
        for (dy in -r..r) for (dx in -r..r) if (dx * dx + dy * dy <= rr) set(cx + dx, cy + dy, c)
    }

    fun ditherCircle(cx: Int, cy: Int, r: Int, c: Int, coverage: Float) {
        val rr = r * r + r
        for (dy in -r..r) for (dx in -r..r) if (dx * dx + dy * dy <= rr) dither(cx + dx, cy + dy, c, coverage)
    }

    /** Midpoint circle outline. */
    fun circle(cx: Int, cy: Int, r: Int, c: Int) {
        if (r <= 0) { set(cx, cy, c); return }
        var x = r
        var y = 0
        var err = 1 - r
        while (x >= y) {
            set(cx + x, cy + y, c); set(cx + y, cy + x, c)
            set(cx - y, cy + x, c); set(cx - x, cy + y, c)
            set(cx - x, cy - y, c); set(cx - y, cy - x, c)
            set(cx + y, cy - x, c); set(cx + x, cy - y, c)
            y++
            if (err < 0) err += 2 * y + 1 else { x--; err += 2 * (y - x) + 1 }
        }
    }

    /** Ring with soft radial glow, used for targets. */
    fun glow(cx: Int, cy: Int, r: Int, c: Int, strength: Float) {
        val rr = r.toFloat()
        for (dy in -r..r) for (dx in -r..r) {
            val d = sqrt((dx * dx + dy * dy).toFloat()) / rr
            if (d <= 1f) {
                val a = (1f - d) * (1f - d) * strength
                if (a > 0.02f) blend(cx + dx, cy + dy, c, a)
            }
        }
    }

    /** Draws a string-art sprite. Spaces/dots are transparent. */
    fun sprite(s: Sprite, x: Int, y: Int, flipX: Boolean = false, tint: Int? = null) {
        for (sy in 0 until s.h) for (sx in 0 until s.w) {
            val c = s.px[sy * s.w + sx]
            if (c != 0) set(x + (if (flipX) s.w - 1 - sx else sx), y + sy, tint ?: c)
        }
    }

    /** Sprite scaled by an integer factor. */
    fun spriteScaled(s: Sprite, x: Int, y: Int, scale: Int, tint: Int? = null) {
        for (sy in 0 until s.h) for (sx in 0 until s.w) {
            val c = s.px[sy * s.w + sx]
            if (c != 0) fillRect(x + sx * scale, y + sy * scale, scale, scale, tint ?: c)
        }
    }

    fun copyFrom(o: Bitmap) = o.px.copyInto(px)
}

/** A small indexed sprite defined as text rows with a char->color legend. */
class Sprite(val w: Int, val h: Int, val px: IntArray) {
    companion object {
        fun of(legend: Map<Char, Int>, vararg rows: String): Sprite {
            val w = rows.maxOf { it.length }
            val h = rows.size
            val px = IntArray(w * h)
            for (y in 0 until h) for (x in rows[y].indices) {
                val ch = rows[y][x]
                if (ch != '.' && ch != ' ') px[y * w + x] = legend[ch] ?: error("No color for '$ch'")
            }
            return Sprite(w, h, px)
        }
    }
}
