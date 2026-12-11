package stratoflick

import kotlin.test.*

/**
 * A day at the booth, compressed: hundreds of back-to-back players, each with a real run,
 * an idle results screen, the tag keyboard and the return to the title. The second-monitor board
 * listens the whole time. Nothing may crash, leak state between players, or lose a score.
 */
class SoakTest {
    @Test
    fun aDayOfBackToBackPlayers() {
        val p = JvmPlatform(); p.silent = true
        val boardP = JvmPlatform()
        val boardApp = BoardApp(boardP)
        p.boardListener = { boardApp.message(it) }
        val app = App(p)
        val skills = listOf(Skill.ROOKIE, Skill.AVERAGE, Skill.GOOD, Skill.PRO)
        val players = 120
        var frames = 0
        fun step(ms: Double = 50.0) {
            p.clock += ms; boardP.clock += ms
            app.frame(ms); frames++
            if (frames % 4 == 0) boardApp.frame(ms * 4)
        }

        val chaos = Rng(99)
        for (i in 0 until players) {
            assertEquals(State.TITLE, app.state, "player $i should start on the title screen")
            app.autopilot = Bot(skills[i % skills.size], i)
            app.startRun()
            var guard = 0
            while (app.state == State.RUN && guard++ < 4000) {
                step()
                if (chaos.chance(0.01)) app.key(listOf("x", "Enter", " ", "Backspace").random())
            }
            assertNotEquals(State.RUN, app.state, "run $i never ended")
            app.autopilot = null
            val climbed = app.run!!.meters
            guard = 0
            while (app.state != State.TITLE && guard++ < 6000) step() // nobody touches anything: auto-save, then home
            assertEquals(State.TITLE, app.state, "player $i got stuck in ${app.state}")
            assertEquals(i + 1, app.board.count(p.today()), "player $i's climb of $climbed m was lost")
        }
        val stored = Leaderboard(); stored.load(p.store[Keys.BOARD])
        assertEquals(players, stored.count(p.today()))
        assertTrue(stored.entries.all { it.tag.length == 3 })
    }

    @Test
    fun attractDemoLoopsForever() {
        val p = JvmPlatform(); p.silent = true
        val app = App(p)
        var sawDemo = 0
        var last = app.state
        repeat(20_000) { p.clock += 50.0; app.frame(50.0); if (app.state == State.DEMO && last != State.DEMO) sawDemo++; last = app.state }
        assertTrue(sawDemo >= 10, "attract mode should keep cycling, saw $sawDemo demos")
        assertEquals(0, app.board.count(p.today()), "demo runs must never land on the leaderboard")
    }

    @Test
    fun rendersEveryScreenWithoutThrowing() {
        val p = JvmPlatform(); p.silent = true
        val app = App(p)
        app.key("F2"); app.frame(16.0); app.key("Escape"); app.frame(16.0)
        app.autopilot = Bot(Skill.PRO, 1)
        app.startRun()
        repeat(3000) { app.frame(50.0) }
        assertTrue(app.screen.px.any { it != 0 })
    }
}
