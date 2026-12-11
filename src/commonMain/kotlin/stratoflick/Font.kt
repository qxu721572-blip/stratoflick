package stratoflick

/**
 * STRATOFLICK pixel font: an original 5x7 bitmap font, uppercase only, variable width.
 * Each glyph is 7 rows; '#' is ink.
 */
object Font {
    const val HEIGHT = 7
    const val LINE = 9

    private class Glyph(val w: Int, val bits: Array<BooleanArray>)

    private val glyphs = HashMap<Char, Glyph>()

    private fun g(ch: Char, vararg rows: String) {
        val w = rows.maxOf { it.length }
        glyphs[ch] = Glyph(w, Array(HEIGHT) { y -> BooleanArray(w) { x -> rows.getOrNull(y)?.getOrNull(x) == '#' } })
    }

    init {
        g('A', ".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#")
        g('B', "####.", "#...#", "#...#", "####.", "#...#", "#...#", "####.")
        g('C', ".###.", "#...#", "#....", "#....", "#....", "#...#", ".###.")
        g('D', "####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####.")
        g('E', "#####", "#....", "#....", "####.", "#....", "#....", "#####")
        g('F', "#####", "#....", "#....", "####.", "#....", "#....", "#....")
        g('G', ".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".####")
        g('H', "#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#")
        g('I', "###", ".#.", ".#.", ".#.", ".#.", ".#.", "###")
        g('J', "..###", "...#.", "...#.", "...#.", "#..#.", "#..#.", ".##..")
        g('K', "#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#")
        g('L', "#....", "#....", "#....", "#....", "#....", "#....", "#####")
        g('M', "#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#")
        g('N', "#...#", "#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#")
        g('O', ".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###.")
        g('P', "####.", "#...#", "#...#", "####.", "#....", "#....", "#....")
        g('Q', ".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#")
        g('R', "####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#")
        g('S', ".####", "#....", "#....", ".###.", "....#", "....#", "####.")
        g('T', "#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#..")
        g('U', "#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###.")
        g('V', "#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#..")
        g('W', "#...#", "#...#", "#...#", "#.#.#", "#.#.#", "#.#.#", ".#.#.")
        g('X', "#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#")
        g('Y', "#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#..")
        g('Z', "#####", "....#", "...#.", "..#..", ".#...", "#....", "#####")
        g('0', ".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###.")
        g('1', ".#.", "##.", ".#.", ".#.", ".#.", ".#.", "###")
        g('2', ".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####")
        g('3', "####.", "....#", "....#", ".###.", "....#", "....#", "####.")
        g('4', "...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#.")
        g('5', "#####", "#....", "####.", "....#", "....#", "#...#", ".###.")
        g('6', ".###.", "#....", "#....", "####.", "#...#", "#...#", ".###.")
        g('7', "#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#...")
        g('8', ".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###.")
        g('9', ".###.", "#...#", "#...#", ".####", "....#", "....#", ".###.")
        g('.', ".", ".", ".", ".", ".", ".", "#")
        g(',', "..", "..", "..", "..", "..", ".#", "#.")
        g(':', ".", ".", "#", ".", ".", "#", ".")
        g(';', "..", "..", ".#", "..", "..", ".#", "#.")
        g('!', "#", "#", "#", "#", "#", ".", "#")
        g('?', ".###.", "#...#", "....#", "...#.", "..#..", ".....", "..#..")
        g('-', "...", "...", "...", "###", "...", "...", "...")
        g('+', ".....", "..#..", "..#..", "#####", "..#..", "..#..", ".....")
        g('=', "....", "....", "####", "....", "####", "....", "....")
        g('%', "##..#", "##..#", "...#.", "..#..", ".#...", "#..##", "#..##")
        g('/', "....#", "....#", "...#.", "..#..", ".#...", "#....", "#....")
        g('(', ".#", "#.", "#.", "#.", "#.", "#.", ".#")
        g(')', "#.", ".#", ".#", ".#", ".#", ".#", "#.")
        g('\'', "#", "#", ".", ".", ".", ".", ".")
        g('"', "#.#", "#.#", "...", "...", "...", "...", "...")
        g('<', "...#", "..#.", ".#..", "#...", ".#..", "..#.", "...#")
        g('>', "#...", ".#..", "..#.", "...#", "..#.", ".#..", "#...")
        g('^', "..#..", ".#.#.", "#...#", ".....", ".....", ".....", ".....")
        g('_', ".....", ".....", ".....", ".....", ".....", ".....", "#####")
        g('*', ".....", "#.#.#", ".###.", "#####", ".###.", "#.#.#", ".....")
        g('#', ".#.#.", "#####", ".#.#.", ".#.#.", ".#.#.", "#####", ".#.#.")
        g('|', "#", "#", "#", "#", "#", "#", "#")
        g('~', ".....", ".....", ".#..#", "#.##.", ".....", ".....", ".....")
        g(' ', "...", "...", "...", "...", "...", "...", "...")
        // Arrows used by the UI (mapped to unused ASCII control-ish chars).
        g('{', "..#..", ".###.", "#####", "..#..", "..#..", "..#..", "..#..") // up arrow
        g('}', "..#..", "..#..", "..#..", "..#..", "#####", ".###.", "..#..") // down arrow
        g('@', "..#..", ".##..", "#####", ".##..", "..#..", ".....", ".....") // left arrow / delete
    }

    private fun glyph(ch: Char): Glyph = glyphs[ch.uppercaseChar()] ?: glyphs['?']!!

    fun width(text: String, scale: Int = 1): Int {
        if (text.isEmpty()) return 0
        var w = 0
        for (ch in text) w += (glyph(ch).w + 1)
        return (w - 1) * scale
    }

    fun draw(b: Bitmap, text: String, x: Int, y: Int, c: Int, scale: Int = 1) {
        var cx = x
        for (ch in text) {
            val gl = glyph(ch)
            for (gy in 0 until HEIGHT) for (gx in 0 until gl.w) if (gl.bits[gy][gx]) {
                if (scale == 1) b.set(cx + gx, y + gy, c) else b.fillRect(cx + gx * scale, y + gy * scale, scale, scale, c)
            }
            cx += (gl.w + 1) * scale
        }
    }

    /** Text with a 1-pixel (scaled) drop shadow. */
    fun shadow(b: Bitmap, text: String, x: Int, y: Int, c: Int, scale: Int = 1, sc: Int = Pal.SHADOW) {
        draw(b, text, x + scale, y + scale, sc, scale)
        draw(b, text, x, y, c, scale)
    }

    /** Text with a full outline, readable over any sky. */
    fun outline(b: Bitmap, text: String, x: Int, y: Int, c: Int, scale: Int = 1, oc: Int = Pal.SHADOW) {
        for (dy in -1..1) for (dx in -1..1) if (dx != 0 || dy != 0) draw(b, text, x + dx * scale, y + dy * scale, oc, scale)
        draw(b, text, x, y, c, scale)
    }

    /** Text whose fill color is a vertical gradient (used for the logo and big numbers). */
    fun gradient(b: Bitmap, text: String, x: Int, y: Int, top: Int, bottom: Int, scale: Int, oc: Int = Pal.SHADOW) {
        for (dy in -1..2) for (dx in -1..1) if (dx != 0 || dy != 0) draw(b, text, x + dx * scale, y + dy * scale, oc, scale)
        var cx = x
        for (ch in text) {
            val gl = glyph(ch)
            for (gy in 0 until HEIGHT) for (gx in 0 until gl.w) if (gl.bits[gy][gx]) {
                for (sy in 0 until scale) {
                    val t = (gy * scale + sy).toFloat() / (HEIGHT * scale - 1)
                    val col = mix(top, bottom, t)
                    for (sx in 0 until scale) b.set(cx + gx * scale + sx, y + gy * scale + sy, col)
                }
            }
            cx += (gl.w + 1) * scale
        }
    }

    fun center(b: Bitmap, text: String, cx: Int, y: Int, c: Int, scale: Int = 1, style: Int = 1) {
        val x = cx - width(text, scale) / 2
        when (style) {
            0 -> draw(b, text, x, y, c, scale)
            1 -> shadow(b, text, x, y, c, scale)
            else -> outline(b, text, x, y, c, scale)
        }
    }

    fun right(b: Bitmap, text: String, rx: Int, y: Int, c: Int, scale: Int = 1, style: Int = 1) {
        val x = rx - width(text, scale)
        when (style) {
            0 -> draw(b, text, x, y, c, scale)
            1 -> shadow(b, text, x, y, c, scale)
            else -> outline(b, text, x, y, c, scale)
        }
    }

    /** Word-wraps [text] to [maxW] pixels. */
    fun wrap(text: String, maxW: Int, scale: Int = 1): List<String> {
        val out = ArrayList<String>()
        for (para in text.split('\n')) {
            var line = ""
            for (word in para.split(' ')) {
                val cand = if (line.isEmpty()) word else "$line $word"
                if (width(cand, scale) <= maxW || line.isEmpty()) line = cand else {
                    out.add(line); line = word
                }
            }
            out.add(line)
        }
        return out
    }
}
