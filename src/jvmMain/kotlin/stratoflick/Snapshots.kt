package stratoflick

/**
 * Renders key screens of the real game to PNG (used for visual review and the README).
 * Run: gradle snapshots
 */
fun main(args: Array<String>) {
    val out = args.getOrNull(0) ?: "build/snapshots"
    val p = JvmPlatform()
    seedBoard(p, 24)
    val app = App(p)
    fun advance(ms: Double) {
        var t = 0.0
        while (t < ms) {
            p.clock += 1000.0 / 60; app.frame(1000.0 / 60); t += 1000.0 / 60
        }
    }
    advance(1500.0)
    app.screen.savePng("$out/01-title.png")

    app.autopilot = Bot(Skill.GOOD, 3)
    app.startRun()
    val shots = mutableMapOf(
        2_000.0 to "02-countdown", 4_000.0 to "03-banner", 9_000.0 to "04-flick", 26_000.0 to "05-track",
        40_000.0 to "06-reflex", 47_000.0 to "07-reflex2", 64_000.0 to "08-overdrive", 72_000.0 to "09-overdrive-end",
    )
    var t = 0.0
    while (app.state == State.RUN) {
        p.clock += 1000.0 / 60
        app.frame(1000.0 / 60)
        t += 1000.0 / 60
        shots.entries.firstOrNull { t >= it.key }?.let { app.screen.savePng("$out/${it.value}.png"); shots.remove(it.key) }
    }
    app.autopilot = null
    advance(2500.0)
    app.screen.savePng("$out/10-results.png")
    app.pointerDown(200f, 100f)
    advance(300.0)
    for (ch in "SKY") app.key(ch.toString())
    app.pointerMove(150f, 125f)
    advance(300.0)
    app.screen.savePng("$out/11-name.png")
    app.key("Enter")
    advance(1500.0)
    app.screen.savePng("$out/12-saved.png")
    app.key("F2")
    advance(200.0)
    app.screen.savePng("$out/13-operator.png")

    val bp = JvmPlatform().also { it.store.putAll(p.store) }
    val board = BoardApp(bp)
    repeat(60) { bp.clock += 16.7; board.frame(16.7) }
    board.screen.savePng("$out/14-board-idle.png")
    board.message("live|61200|OVERDRIVE|8000|14|${p.store[Keys.BOARD]?.let { 99000 } ?: 0}")
    repeat(60) { bp.clock += 16.7; board.frame(16.7) }
    board.screen.savePng("$out/15-board-live.png")
    println("Snapshots written to $out")
}

/** Fills the board with simulated booth climbs (bots of mixed skill), for screenshots and the video. */
fun seedBoard(p: JvmPlatform, n: Int) {
    val lb = Leaderboard()
    lb.load(p.store[Keys.BOARD])
    val skills = listOf(Skill.ROOKIE, Skill.AVERAGE, Skill.AVERAGE, Skill.GOOD, Skill.AVERAGE, Skill.ROOKIE)
    val tags = listOf("ACE", "JIN", "MOX", "ZED", "LUX", "KAI", "REN", "VEX", "NOA", "IZY", "TAO", "BEE", "RAY", "SUN", "OKO", "PIP")
    val course = Course.daily(p.day)
    for (i in 0 until n) {
        val r = simulate(course, skills[i % skills.size], 100 + i)
        lb.add(Entry(tags[i % tags.size], r.meters, p.day, p.clock.toLong() - (n - i) * 140_000L, r.skillCard().encode()))
    }
    p.store[Keys.BOARD] = lb.save()
}
