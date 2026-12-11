package stratoflick

/** One finished climb as stored on the booth machine. */
class Entry(val tag: String, val meters: Int, val day: Int, val ts: Long, val card: String) {
    fun line() = "$tag|$meters|$day|$ts|$card"

    companion object {
        fun parse(line: String): Entry? {
            val p = line.split('|')
            if (p.size < 5) return null
            val meters = p[1].toIntOrNull() ?: return null
            val day = p[2].toIntOrNull() ?: return null
            val ts = p[3].toLongOrNull() ?: return null
            return Entry(Tags.sanitize(p[0]), meters, day, ts, p[4])
        }
    }
}

/** Player tags: three characters, arcade style, with a small filter for booth-inappropriate words. */
object Tags {
    const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

    private val BLOCKED = setOf(
        "ASS", "FUK", "FUC", "FCK", "FKU", "SEX", "CUM", "DIK", "DIC", "COK", "KKK", "NAZ", "FAG", "TIT",
        "JEW", "GAY", "PIS", "POO", "WTF", "STD", "NIG", "NGR", "CNT", "KYS", "SUK", "SUC", "VAG", "PNS",
    )

    fun sanitize(raw: String): String {
        val t = raw.uppercase().filter { it in ALPHABET }.take(3)
        if (t.isEmpty()) return "???"
        if (t in BLOCKED || t.replace('0', 'O').replace('1', 'I').replace('3', 'E').replace('5', 'S') in BLOCKED) return "???"
        return t.padEnd(3, '_')
    }
}

/**
 * The booth's local leaderboard. Storage is a newline-separated text blob in localStorage
 * (no Wi-Fi needed); the second-monitor board reads the same blob.
 */
class Leaderboard {
    val entries = ArrayList<Entry>()

    fun load(blob: String?) {
        entries.clear()
        blob?.lineSequence()?.mapNotNull { Entry.parse(it) }?.forEach { entries.add(it) }
    }

    fun save(): String {
        trim()
        return entries.joinToString("\n") { it.line() }
    }

    fun add(e: Entry) {
        entries.add(e)
    }

    /** Keeps storage bounded: every daily top 50 and all-time top 200 survive, plus the newest 3000. */
    private fun trim() {
        if (entries.size <= 4000) return
        val keep = HashSet<Entry>()
        entries.groupBy { it.day }.values.forEach { d -> keep.addAll(d.sortedByDescending { it.meters }.take(50)) }
        keep.addAll(entries.sortedByDescending { it.meters }.take(200))
        keep.addAll(entries.sortedByDescending { it.ts }.take(3000))
        entries.retainAll(keep)
    }

    fun today(day: Int) = entries.filter { it.day == day }

    fun top(day: Int?, n: Int): List<Entry> =
        (if (day == null) entries else today(day)).sortedWith(compareByDescending<Entry> { it.meters }.thenBy { it.ts }).take(n)

    fun rank(e: Entry, day: Int?): Int {
        val pool = if (day == null) entries else today(day)
        return pool.count { it.meters > e.meters || (it.meters == e.meters && it.ts < e.ts) } + 1
    }

    /** Percent of today's other climbs this altitude beats. */
    fun beats(meters: Int, day: Int, exclude: Entry? = null): Int {
        val pool = today(day).filter { it !== exclude }
        if (pool.isEmpty()) return 100
        return (100.0 * pool.count { it.meters < meters } / pool.size).toInt()
    }

    fun best(day: Int): Entry? = top(day, 1).firstOrNull()

    fun count(day: Int) = today(day).size

    fun csv(): String = buildString {
        append("tag,altitude_m,day,timestamp_ms,flick_ms,precision,tracking,reaction_ms,discipline,best_combo,hits\n")
        for (e in entries.sortedBy { it.ts }) {
            append("${e.tag},${e.meters},${e.day},${e.ts},")
            append(e.card.replace('.', ','))
            append('\n')
        }
    }

    fun resetDay(day: Int) {
        entries.removeAll { it.day == day }
    }
}

fun formatKm(m: Int): String {
    val tenths = m / 100
    return "${tenths / 10}.${tenths % 10} KM"
}

fun formatDay(d: Int): String = "${d / 10000}-${(d / 100 % 100).toString().padStart(2, '0')}-${(d % 100).toString().padStart(2, '0')}"
