package stratoflick

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Particles, shock rings, floating numbers, screen flash and shake. */
class Fx(seed: Int = 99) {
    private class Particle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var life: Float,
        val decay: Float,
        val color: Int,
        val gravity: Float
    )

    private class Ring(val x: Float, val y: Float, var r: Float, var life: Float, val color: Int, val speed: Float)
    private class Floater(val text: String, var x: Float, var y: Float, var life: Float, val color: Int, val scale: Int)

    private val rng = Rng(seed)
    private val particles = ArrayList<Particle>()
    private val rings = ArrayList<Ring>()
    private val floaters = ArrayList<Floater>()
    var flash = 0f
        private set
    private var flashColor = Pal.WHITE
    private var shake = 0f

    fun clear() {
        particles.clear(); rings.clear(); floaters.clear(); flash = 0f; shake = 0f
    }

    fun burst(x: Float, y: Float, n: Int, color: Int, speed: Float = 90f, gravity: Float = 60f) {
        repeat(n) {
            val a = rng.next() * 6.2832
            val s = speed * (0.35f + rng.next().toFloat())
            particles.add(Particle(x, y, (cos(a) * s).toFloat(), (sin(a) * s).toFloat(), 1f, 1.4f + rng.next().toFloat(), color, gravity))
        }
    }

    fun ring(x: Float, y: Float, color: Int, speed: Float = 70f) = rings.add(Ring(x, y, 2f, 1f, color, speed))

    fun text(t: String, x: Float, y: Float, color: Int, scale: Int = 1) {
        var ny = y
        var guard = 0
        while (guard++ < 6 && floaters.any { it.life > 0.35f && kotlin.math.abs(it.x - x) < 34f && kotlin.math.abs(it.y - ny) < 9f * it.scale }) ny -= 9f * scale
        floaters.add(Floater(t, x, ny, 1f, color, scale))
    }

    fun flash(color: Int, a: Float) {
        flash = max(flash, a); flashColor = color
    }

    fun shake(a: Float) {
        shake = max(shake, a)
    }

    /** Trail puff (e.g. the Lark's contrail). */
    fun puff(x: Float, y: Float, color: Int) {
        particles.add(Particle(x, y, (rng.next().toFloat() - 0.5f) * 8f, 26f + rng.next().toFloat() * 10f, 0.8f, 1.1f, color, 0f))
    }

    fun update(dtMs: Double) {
        val dt = (dtMs / 1000.0).toFloat()
        particles.removeAll { p ->
            p.vy += p.gravity * dt
            p.x += p.vx * dt; p.y += p.vy * dt
            p.vx *= (1f - 1.8f * dt); p.vy *= (1f - 1.2f * dt)
            p.life -= p.decay * dt
            p.life <= 0f
        }
        rings.removeAll { r -> r.r += r.speed * dt; r.life -= 2.2f * dt; r.life <= 0f }
        floaters.removeAll { f -> f.y -= 16f * dt; f.life -= 0.9f * dt; f.life <= 0f }
        flash = max(0f, flash - 3.5f * dt)
        shake = max(0f, shake - 14f * dt)
    }

    fun applyShake(b: Bitmap) {
        if (shake > 0.2f) {
            b.ox = ((rng.next() - 0.5) * 2 * shake).toInt()
            b.oy = ((rng.next() - 0.5) * 2 * shake).toInt()
        } else {
            b.ox = 0; b.oy = 0
        }
    }

    fun draw(b: Bitmap) {
        for (r in rings) {
            if (r.life > 0.5f) b.circle(r.x.toInt(), r.y.toInt(), r.r.toInt(), r.color)
            else for (k in 0 until 24) {
                val a = k / 24.0 * 6.2832
                b.dither((r.x + cos(a) * r.r).toInt(), (r.y + sin(a) * r.r).toInt(), r.color, r.life * 2f)
            }
        }
        for (p in particles) {
            val x = p.x.toInt()
            val y = p.y.toInt()
            if (p.life > 0.6f) {
                b.set(x, y, p.color); b.set(x + 1, y, p.color)
            } else b.dither(x, y, p.color, p.life * 1.6f)
        }
        for (f in floaters) {
            val c = if (f.life < 0.3f && ((f.life * 30).toInt() % 2 == 0)) Pal.WHITE else f.color
            Font.center(b, f.text, f.x.toInt(), f.y.toInt(), c, f.scale, style = 2)
        }
    }

    fun drawFlash(b: Bitmap) {
        if (flash <= 0.01f) return
        for (i in b.px.indices) b.px[i] = mix(b.px[i], flashColor, flash * 0.6f)
    }
}
