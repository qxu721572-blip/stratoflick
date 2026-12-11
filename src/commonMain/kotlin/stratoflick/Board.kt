package stratoflick

import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The second-monitor booth board: today's top climbers plus a live "NOW CLIMBING" panel fed by the
 * game window over BroadcastChannel/localStorage. Works with no network at all.
 */
class BoardApp(private val p: Platform) {
    val screen = Bitmap(W, H)
    private val sky = Sky()
    private val fx = Fx(7)
    private val board = Leaderboard()
    private var time = 0.0

    private var liveMeters = -1
    private var livePhase = ""
    private var liveLeft = 0
    private var liveCombo = 0
    private var liveBest = 0
    private var liveSeen = -1e9
    private var highlight: Entry? = null
    private var highlightT = -1e9
    private var recordT = -1e9
    private var lastSkyTarget = 0.0

    init {
        reload()
    }

    fun reload() = board.load(p.load(Keys.BOARD))

    /** Messages from the game window. */
    fun message(msg: String) {
        val parts = msg.split('|')
        when (parts[0]) {
            "live" -> {
                liveMeters = parts.getOrNull(1)?.toIntOrNull() ?: 0
                livePhase = parts.getOrNull(2) ?: ""
                liveLeft = parts.getOrNull(3)?.toIntOrNull() ?: 0
                liveCombo = parts.getOrNull(4)?.toIntOrNull() ?: 0
                liveBest = parts.getOrNull(5)?.toIntOrNull() ?: 0
                liveSeen = time
            }

            "end" -> {
                liveSeen = time; livePhase = "DONE"; liveMeters = parts.getOrNull(1)?.toIntOrNull() ?: liveMeters
            }

            "saved" -> {
                val before = board.best(p.today())?.meters ?: 0
                reload()
                val e = Entry.parse(msg.removePrefix("saved|"))
                highlight = board.entries.firstOrNull { it.ts == e?.ts } ?: e
                highlightT = time
                if (e != null && e.meters > before) recordT = time
                liveMeters = -1
            }

            "idle" -> {
                liveMeters = -1; reload()
            }

            "reset" -> reload()
        }
    }

    private val live get() = liveMeters >= 0 && time - liveSeen < 4000

    fun frame(dtMs: Double) {
        val dt = min(dtMs, 100.0)
        time += dt
        fx.update(dt)
        lastSkyTarget = if (live) liveMeters.toDouble() else (sin(time / 1000.0 * 0.09) + 1) / 2 * 120_000.0
        sky.update(dt, lastSkyTarget)
        if (time - recordT < 3000 && (time % 350) < dt) {
            val colors = intArrayOf(Pal.GOLD, Pal.ROSE, Pal.MINT, Pal.CYAN)
            fx.burst(40f + (time * 53 % 300).toFloat(), 30f + (time * 17 % 80).toFloat(), 30, colors[(time / 350).toInt() % 4], 110f, 40f)
        }
        render()
    }

    private fun render() {
        val b = screen
        val today = p.today()
        sky.draw(b)
        b.blendRect(0, 0, W, 24, Pal.INK, 0.7f)
        Draw.logo(b, 74, 4, 1)
        Font.draw(b, "TODAY'S HIGHEST CLIMBERS", 136, 4, Pal.WHITE)
        Font.draw(b, "${formatDay(today)}  -  ${board.count(today)} CLIMBS", 136, 13, Pal.MIST)
        Font.right(b, "SPACE CLUB: ${board.today(today).count { it.meters >= 100_000 }}", W - 8, 8, Pal.GOLD)

        // top 10
        Draw.panel(b, 8, 30, 196, 178)
        val top = board.top(today, 10)
        if (top.isEmpty()) Font.center(b, "NO CLIMBS YET TODAY", 106, 110, Pal.MIST)
        for ((i, e) in top.withIndex()) {
            val y = 38 + i * 17
            val fresh = e === highlight && time - highlightT < 12_000
            if (fresh) b.blendRect(10, y - 3, 192, 15, Pal.GOLD, if (((time / 300).toInt() % 2) == 0) 0.4f else 0.2f)
            if (i == 0) b.sprite(Sprites.TROPHY, 14, y - 2) else Font.draw(b, (i + 1).toString(), 18, y + 1, Pal.SLATE, 1)
            Font.draw(b, e.tag, 34, y - 1, if (fresh) Pal.GOLD else Pal.WHITE, 2)
            Font.right(b, formatKm(e.meters), 196, y + 3, Draw.layerColor(e.meters))
        }

        // live panel
        Draw.panel(b, 212, 30, 164, 120, 0.75f, if (live) Pal.MINT else Pal.STEEL)
        if (live) {
            Font.center(b, if (livePhase == "DONE") "FINAL ALTITUDE" else "NOW CLIMBING", 294, 38, Pal.MINT, style = 1)
            val km = formatKm(liveMeters)
            Font.gradient(b, km, 294 - Font.width(km, 2) / 2, 52, Pal.WHITE, Draw.layerColor(liveMeters), 2)
            Font.center(b, layerName(liveMeters.toDouble()), 294, 74, Pal.ICE, style = 1)
            if (livePhase != "DONE" && livePhase != "COUNTDOWN") {
                Font.center(b, "DRILL: $livePhase   COMBO $liveCombo", 294, 88, Pal.WHITE, style = 1)
            }
            val target = if (liveBest > 0) liveBest else 100_000
            val f = (liveMeters.toFloat() / target).coerceIn(0f, 1f)
            Draw.bar(b, 228, 104, 132, 6, f, if (f >= 1f) Pal.GOLD else Pal.MINT)
            val gap = target - liveMeters
            Font.center(
                b,
                if (gap <= 0) (if (liveBest > 0) "PAST TODAY'S BEST!" else "IN SPACE!") else "${formatKm(gap)} TO ${if (liveBest > 0) "#1" else "SPACE"}",
                294,
                116,
                if (gap <= 0) Pal.GOLD else Pal.MIST,
                style = 1
            )
        } else {
            Font.center(b, "NEXT CLIMBER:", 294, 44, Pal.MIST, style = 1)
            if (((time / 700).toInt() % 2) == 0) Font.center(b, "STEP UP!", 294, 58, Pal.GOLD, scale = 2, style = 2)
            val best = board.best(today)
            Font.center(
                b,
                if (best != null) "BEAT ${best.tag}: ${formatKm(best.meters)}" else "SET TODAY'S FIRST RECORD",
                294,
                84,
                Pal.WHITE,
                style = 1
            )
            val all = board.top(null, 1).firstOrNull()
            if (all != null) Font.center(b, "ALL-TIME: ${all.tag} ${formatKm(all.meters)}", 294, 98, Pal.ICE, style = 1)
            Font.center(b, "70 SECONDS - MOUSE ONLY", 294, 118, Pal.SLATE, style = 1)
        }

        // how it works
        Draw.panel(b, 212, 156, 164, 52)
        Font.draw(b, "4 DRILLS, 1 SCORE:", 220, 162, Pal.GOLD)
        Font.draw(b, "FLICK + TRACK", 220, 173, Pal.WHITE)
        Font.draw(b, "REFLEX + OVERDRIVE", 220, 182, Pal.WHITE)
        Font.draw(b, "100 KM = THE EDGE OF SPACE", 220, 195, Pal.ICE)

        fx.draw(b)
        if (time - recordT < 4000) {
            val y = (90 + sin(time / 120.0) * 2).roundToInt()
            Draw.panel(b, 60, y - 6, W - 120, 30, 0.85f, Pal.GOLD)
            Font.center(b, "NEW DAILY RECORD!", W / 2, y, Pal.GOLD, scale = 2, style = 2)
        }
    }
}
