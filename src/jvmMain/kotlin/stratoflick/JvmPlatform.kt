package stratoflick

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Deterministic platform for the JVM: a virtual clock, in-memory storage, a recorded sound log
 * and an optional wire to a [BoardApp] (standing in for the second monitor).
 */
class JvmPlatform(var day: Int = 20270112) : Platform {
    var clock = 1_800_000_000_000.0
    val store = HashMap<String, String>()
    val sounds = ArrayList<SoundEvent>()
    var boardListener: ((String) -> Unit)? = null
    var silent = false

    class SoundEvent(val atMs: Double, val sfx: Sfx?, val music: Music?, val vol: Float, val rate: Float, val stop: Boolean)

    override fun now() = clock
    override fun today() = day
    override fun load(key: String) = store[key]
    override fun save(key: String, value: String) {
        store[key] = value
    }

    override fun broadcast(msg: String) {
        boardListener?.invoke(msg)
    }

    override fun play(s: Sfx, vol: Float, rate: Float) {
        if (!silent) sounds.add(SoundEvent(clock, s, null, vol, rate, false))
    }

    override fun music(m: Music?) {
        sounds.add(SoundEvent(clock, null, m, 1f, 1f, m == null))
    }
}

fun Bitmap.toImage(scale: Int = 1): BufferedImage {
    val img = BufferedImage(w * scale, h * scale, BufferedImage.TYPE_INT_RGB)
    for (y in 0 until h * scale) for (x in 0 until w * scale) {
        val c = px[(y / scale) * w + (x / scale)]
        img.setRGB(x, y, (red(c) shl 16) or (green(c) shl 8) or blue(c))
    }
    return img
}

fun Bitmap.savePng(path: String, scale: Int = 2) {
    File(path).parentFile?.mkdirs()
    ImageIO.write(toImage(scale), "png", File(path))
}
