package stratoflick

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * All sound in STRATOFLICK is synthesized from code at startup: an original chiptune score
 * (one loop per drill, rising in key and tempo as you climb) and every sound effect.
 * No audio files, so there is nothing to license and nothing to load at the booth.
 */
const val SAMPLE_RATE = 22050

enum class Sfx { HIT, BULL, MISS, EXPIRE, PENALTY, STEADY, EARLY, PHASE, GO, TICK, LAYER, KARMAN, LOCK, END, CLICK, TYPE, RECORD }

enum class Music(val bpm: Int, val root: Int, val style: Int) {
    TITLE(108, 57, 0),
    FLICK(138, 57, 1),
    TRACK(138, 59, 2),
    REFLEX(146, 61, 3),
    OVERDRIVE(164, 62, 4),
    RESULTS(112, 60, 5),
}

private enum class Wave { SQUARE, PULSE, TRIANGLE, SAW, NOISE, SINE }

private class Mixer(seconds: Double) {
    val buf = FloatArray((seconds * SAMPLE_RATE).toInt())
    private var noise = 0x7ACE

    private fun noiseBit(): Float {
        val bit = ((noise shr 0) xor (noise shr 1)) and 1
        noise = (noise shr 1) or (bit shl 14)
        return if (noise and 1 == 1) 1f else -1f
    }

    /**
     * Adds a note. [glide] bends the pitch (semitones over the note), [loop] wraps writes
     * past the end to the start so music loops are seamless.
     */
    fun note(
        start: Double, dur: Double, freq: Double, wave: Wave, vol: Float,
        attack: Double = 0.004, release: Double = 0.06, glide: Double = 0.0, duty: Double = 0.5,
        loop: Boolean = false, vibrato: Double = 0.0,
    ) {
        val s0 = (start * SAMPLE_RATE).toInt()
        val n = ((dur + release) * SAMPLE_RATE).toInt()
        var phase = 0.0
        var nz = 0f
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = when {
                t < attack -> t / attack
                t < dur -> 1.0
                else -> max(0.0, 1.0 - (t - dur) / release)
            }
            val bend = 2.0.pow(glide * min(1.0, t / max(dur, 0.001)) / 12.0)
            val vib = if (vibrato > 0 && t > 0.12) 2.0.pow(vibrato * sin(t * 2 * PI * 5.5) / 12.0) else 1.0
            val f = freq * bend * vib
            phase += f / SAMPLE_RATE
            phase -= phase.toInt()
            val v: Float = when (wave) {
                Wave.SQUARE -> if (phase < 0.5) 1f else -1f
                Wave.PULSE -> if (phase < duty) 1f else -1f
                Wave.TRIANGLE -> (if (phase < 0.5) phase * 4 - 1 else 3 - phase * 4).toFloat()
                Wave.SAW -> (phase * 2 - 1).toFloat()
                Wave.SINE -> sin(phase * 2 * PI).toFloat()
                Wave.NOISE -> {
                    // sample-and-hold noise at a rate set by freq, for pitched hats/snares
                    if (i % max(1, (SAMPLE_RATE / max(freq, 1.0)).toInt()) == 0) nz = noiseBit()
                    nz
                }
            }
            var idx = s0 + i
            if (loop) idx %= buf.size else if (idx >= buf.size) break
            buf[idx] += v * vol * env.toFloat()
        }
    }

    fun kick(start: Double, vol: Float, loop: Boolean) {
        val s0 = (start * SAMPLE_RATE).toInt()
        val n = (0.16 * SAMPLE_RATE).toInt()
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            val f = 48 + 120 * exp(-t * 38)
            phase += f / SAMPLE_RATE
            val v = sin(phase * 2 * PI) * exp(-t * 18)
            var idx = s0 + i
            if (loop) idx %= buf.size else if (idx >= buf.size) break
            buf[idx] += (v * vol).toFloat()
        }
    }

    fun finish(gain: Float): FloatArray {
        for (i in buf.indices) buf[i] = tanh(buf[i] * gain)
        return buf
    }
}

private fun midi(n: Double) = 440.0 * 2.0.pow((n - 69) / 12.0)

object Audio {
    /** Natural minor scale steps (degree 1 = root). */
    private val MINOR = intArrayOf(0, 2, 3, 5, 7, 8, 10)

    private fun degree(d: Int): Int {
        val i = d - 1
        val oct = if (i >= 0) i / 7 else (i - 6) / 7
        return MINOR[((i % 7) + 7) % 7] + 12 * oct
    }

    /** The lead melody (original), one token per eighth note: degree, '.' hold, '-' rest. */
    private const val MELODY =
        "5 . 8 . 7 5 4 3 | 5 . . . - - 3 4 | 6 . 8 . 6 5 4 3 | 4 . . . - - 3 2 | " +
            "3 . 5 . 7 . 8 . | 9 . 8 . 7 . 5 . | 7 . 9 . 10 . 9 7 | 8 . . . . . - -"

    /** Chords as (semitones above root, minor?) for 2 bars each: i - VI - III - VII. */
    private val CHORDS = listOf(0 to true, 8 to false, 3 to false, 10 to false)

    fun renderMusic(m: Music): FloatArray {
        if (m == Music.RESULTS) return renderJingle()
        val beat = 60.0 / m.bpm
        val bars = 8
        val len = bars * 4 * beat
        val mx = Mixer(len)
        val root = m.root.toDouble()
        val s = m.style
        // chord pad / arpeggio / bass
        for (bar in 0 until bars) {
            val (off, minor) = CHORDS[bar / 2]
            val third = if (minor) 3 else 4
            val chord = intArrayOf(0, third, 7)
            val t0 = bar * 4 * beat
            // bass: triangle eighths with an octave hop
            val pattern = intArrayOf(0, 0, 12, 0, 0, 12, 0, 7)
            for (k in 0 until 8) {
                if (s == 0 && k % 2 == 1) continue
                if (s == 2 && k % 4 != 0) continue
                mx.note(
                    t0 + k * beat / 2,
                    beat / 2 * 0.85 * (if (s == 2) 3.6 else 1.0),
                    midi(root - 24 + off + pattern[k]),
                    Wave.TRIANGLE,
                    0.42f,
                    release = 0.02,
                    loop = true
                )
            }
            // arpeggio: quiet 25% pulse sixteenths
            if (s != 0) {
                for (k in 0 until 16) {
                    val n = chord[k % 3] + 12 * ((k / 3) % 2)
                    mx.note(
                        t0 + k * beat / 4,
                        beat / 4 * 0.7,
                        midi(root + off + n),
                        Wave.PULSE,
                        if (s == 4) 0.085f else 0.065f,
                        duty = 0.25,
                        release = 0.02,
                        loop = true
                    )
                }
            } else {
                // title: soft sustained pad
                for (n in chord) mx.note(
                    t0,
                    4 * beat * 0.95,
                    midi(root - 12 + off + n),
                    Wave.TRIANGLE,
                    0.11f,
                    attack = 0.25,
                    release = 0.4,
                    loop = true
                )
            }
        }
        // lead melody
        val tokens = MELODY.split(' ').filter { it.isNotBlank() && it != "|" }
        val leadOct = if (s == 4) 12 else 0
        var i = 0
        while (i < tokens.size) {
            val tk = tokens[i]
            if (tk == "." || tk == "-") {
                i++; continue
            }
            var holds = 1
            while (i + holds < tokens.size && tokens[i + holds] == ".") holds++
            val start = i * beat / 2
            val dur = holds * beat / 2 * 0.92
            val pitch = root + degree(tk.toInt()) + leadOct
            when (s) {
                0 -> mx.note(start, dur, midi(pitch), Wave.SINE, 0.17f, attack = 0.02, release = 0.25, loop = true, vibrato = 0.15)
                2 -> if (i % 4 == 0) mx.note(
                    start,
                    dur * 1.6,
                    midi(pitch),
                    Wave.PULSE,
                    0.13f,
                    duty = 0.5,
                    release = 0.18,
                    loop = true,
                    vibrato = 0.2
                )

                3 -> mx.note(start, dur, midi(pitch), Wave.PULSE, 0.12f, duty = 0.125, release = 0.08, loop = true, vibrato = 0.12)
                else -> mx.note(start, dur, midi(pitch), Wave.SQUARE, 0.12f, release = 0.08, loop = true, vibrato = 0.12)
            }
            // echo voice for depth
            if (s != 0) mx.note(start + beat * 0.75, dur, midi(pitch), Wave.PULSE, 0.035f, duty = 0.25, release = 0.08, loop = true)
            i += holds
        }
        // drums
        val steps = bars * 16
        for (k in 0 until steps) {
            val t = k * beat / 4
            val inBar = k % 16
            when (s) {
                0 -> if (inBar % 4 == 2) mx.note(t, 0.02, 7000.0, Wave.NOISE, 0.05f, release = 0.03, loop = true)
                2 -> { // half-time: kick on 1, snare on 3
                    if (inBar == 0 || inBar == 10) mx.kick(t, 0.7f, true)
                    if (inBar == 8) mx.note(t, 0.08, 2600.0, Wave.NOISE, 0.22f, release = 0.12, loop = true)
                    if (inBar % 2 == 0) mx.note(t, 0.015, 9000.0, Wave.NOISE, 0.05f, release = 0.02, loop = true)
                }

                else -> {
                    val kickPat =
                        if (s >= 3) inBar == 0 || inBar == 6 || inBar == 8 || inBar == 14 else inBar == 0 || inBar == 8 || inBar == 10
                    if (kickPat) mx.kick(t, 0.75f, true)
                    if (inBar == 4 || inBar == 12) mx.note(t, 0.07, 2600.0, Wave.NOISE, 0.24f, release = 0.1, loop = true)
                    val hat = if (s == 4) true else inBar % 2 == 0
                    if (hat) mx.note(t, 0.012, 9500.0, Wave.NOISE, if (inBar % 4 == 2) 0.07f else 0.045f, release = 0.02, loop = true)
                }
            }
        }
        return mx.finish(1.1f)
    }

    private fun renderJingle(): FloatArray {
        val mx = Mixer(3.2)
        val notes = intArrayOf(60, 64, 67, 72, 76, 79, 84)
        for ((i, n) in notes.withIndex()) mx.note(i * 0.09, 0.1, midi(n.toDouble()), Wave.SQUARE, 0.12f, release = 0.05)
        for (n in intArrayOf(60, 64, 67, 72)) mx.note(
            0.66,
            1.6,
            midi(n.toDouble()),
            Wave.PULSE,
            0.1f,
            duty = 0.25,
            attack = 0.01,
            release = 0.8,
            vibrato = 0.1
        )
        mx.note(0.66, 1.6, midi(48.0), Wave.TRIANGLE, 0.4f, release = 0.6)
        return mx.finish(1.0f)
    }

    fun renderSfx(s: Sfx): FloatArray {
        return when (s) {
            Sfx.HIT -> Mixer(0.16).apply {
                note(0.0, 0.05, midi(84.0), Wave.SQUARE, 0.22f, glide = 5.0, release = 0.06)
                note(0.0, 0.03, 4000.0, Wave.NOISE, 0.08f, release = 0.03)
            }.finish(1f)

            Sfx.BULL -> Mixer(0.34).apply {
                note(0.0, 0.05, midi(88.0), Wave.SQUARE, 0.18f, release = 0.04)
                note(0.06, 0.06, midi(95.0), Wave.SQUARE, 0.15f, release = 0.12)
                note(0.06, 0.06, midi(100.0), Wave.PULSE, 0.08f, duty = 0.25, release = 0.15)
            }.finish(1f)

            Sfx.MISS -> Mixer(0.18).apply {
                note(0.0, 0.08, midi(45.0), Wave.SQUARE, 0.18f, glide = -7.0, release = 0.05)
            }.finish(1f)

            Sfx.EXPIRE -> Mixer(0.25).apply {
                note(0.0, 0.14, midi(64.0), Wave.TRIANGLE, 0.3f, glide = -12.0, release = 0.06)
            }.finish(1f)

            Sfx.PENALTY -> Mixer(0.8).apply {
                note(0.0, 0.5, 900.0, Wave.NOISE, 0.4f, release = 0.3)
                note(0.0, 0.4, midi(40.0), Wave.SAW, 0.25f, glide = -10.0, release = 0.2)
            }.finish(1.2f)

            Sfx.STEADY -> Mixer(0.4).apply {
                note(0.0, 0.08, midi(76.0), Wave.SINE, 0.25f, release = 0.2)
                note(0.08, 0.08, midi(83.0), Wave.SINE, 0.2f, release = 0.25)
            }.finish(1f)

            Sfx.EARLY -> Mixer(0.2).apply {
                note(0.0, 0.12, midi(50.0), Wave.PULSE, 0.16f, duty = 0.125, release = 0.04)
                note(0.0, 0.12, midi(51.0), Wave.PULSE, 0.16f, duty = 0.125, release = 0.04)
            }.finish(1f)

            Sfx.PHASE -> Mixer(1.0).apply {
                note(0.0, 0.5, 1800.0, Wave.NOISE, 0.12f, attack = 0.3, release = 0.3)
                note(0.0, 0.5, midi(48.0), Wave.SAW, 0.1f, glide = 24.0, attack = 0.2, release = 0.2)
            }.finish(1f)

            Sfx.GO -> Mixer(0.5).apply {
                for ((i, n) in intArrayOf(72, 76, 79, 84).withIndex()) note(
                    i * 0.05,
                    0.08,
                    midi(n.toDouble()),
                    Wave.SQUARE,
                    0.14f,
                    release = 0.12
                )
            }.finish(1f)

            Sfx.TICK -> Mixer(0.15).apply { note(0.0, 0.06, midi(81.0), Wave.SQUARE, 0.18f, release = 0.05) }.finish(1f)
            Sfx.LAYER -> Mixer(0.9).apply {
                for ((i, n) in intArrayOf(69, 73, 76, 81, 85).withIndex()) note(
                    i * 0.07,
                    0.12,
                    midi(n.toDouble()),
                    Wave.PULSE,
                    0.12f,
                    duty = 0.25,
                    release = 0.3
                )
            }.finish(1f)

            Sfx.KARMAN -> Mixer(2.4).apply {
                for ((i, n) in intArrayOf(60, 67, 72, 76, 79, 84, 88, 91).withIndex()) note(
                    i * 0.08,
                    0.1,
                    midi(n.toDouble()),
                    Wave.SQUARE,
                    0.12f,
                    release = 0.15
                )
                for (n in intArrayOf(72, 76, 79, 84)) note(
                    0.7,
                    1.0,
                    midi(n.toDouble()),
                    Wave.PULSE,
                    0.1f,
                    duty = 0.25,
                    release = 0.6,
                    vibrato = 0.2
                )
                note(0.0, 1.2, 3000.0, Wave.NOISE, 0.05f, attack = 0.5, release = 0.5)
            }.finish(1f)

            Sfx.LOCK -> Mixer(0.2).apply { note(0.0, 0.06, midi(79.0), Wave.SINE, 0.25f, glide = 7.0, release = 0.08) }.finish(1f)
            Sfx.END -> Mixer(1.6).apply {
                for (n in intArrayOf(57, 64, 69, 72, 76)) note(0.0, 0.9, midi(n.toDouble()), Wave.PULSE, 0.09f, duty = 0.25, release = 0.6)
                note(0.0, 0.25, 1200.0, Wave.NOISE, 0.15f, release = 0.4)
            }.finish(1f)

            Sfx.CLICK -> Mixer(0.08).apply { note(0.0, 0.02, midi(91.0), Wave.SQUARE, 0.12f, release = 0.02) }.finish(1f)
            Sfx.TYPE -> Mixer(0.08).apply { note(0.0, 0.025, midi(86.0), Wave.PULSE, 0.12f, duty = 0.25, release = 0.02) }.finish(1f)
            Sfx.RECORD -> Mixer(2.0).apply {
                for (r in 0 until 3) for ((i, n) in intArrayOf(72, 76, 79, 84).withIndex()) note(
                    r * 0.4 + i * 0.06,
                    0.08,
                    midi(n.toDouble() + r * 2),
                    Wave.SQUARE,
                    0.12f,
                    release = 0.12
                )
            }.finish(1f)
        }
    }

    /** Hit pitch climbs a pentatonic ladder with the combo, so streaks sound like ascending. */
    fun comboRate(combo: Int): Float {
        val penta = intArrayOf(0, 2, 4, 7, 9)
        val c = min(combo - 1, 14).coerceAtLeast(0)
        val semis = penta[c % 5] + 12 * (c / 5)
        return 2.0.pow((semis - 12) / 12.0).toFloat()
    }
}
