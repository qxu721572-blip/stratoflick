package stratoflick

import kotlin.test.*

class GameplayTest {
    @Test
    fun dailyCourseIsIdenticalForEveryoneThatDay() {
        val a = Course.daily(20270112);
        val b = Course.daily(20270112);
        val c = Course.daily(20270113)
        assertEquals(a.flick.map { it.x to it.y }, b.flick.map { it.x to it.y })
        assertNotEquals(a.flick.map { it.x to it.y }, c.flick.map { it.x to it.y })
    }

    @Test
    fun everyTargetSpawnsInsideThePlayField() {
        for (d in 20270101..20270131) {
            val c = Course.daily(d)
            for (s in c.flick) {
                assertTrue(
                    s.x >= Field.LEFT && s.x <= Field.RIGHT && s.y >= Field.TOP && s.y <= Field.BOTTOM,
                    "flick spot out of field on $d"
                )
            }
        }
    }

    @Test
    fun simulatedRunIsDeterministic() {
        val c = Course.daily(20270112)
        assertEquals(simulate(c, Skill.GOOD, 7).meters, simulate(c, Skill.GOOD, 7).meters)
    }

    @Test
    fun betterAimClimbsHigher() {
        val days = 20270101..20270108
        fun median(s: Skill) = days.map { simulate(Course.daily(it), s, it).meters }.sorted()[days.count() / 2]
        val r = median(Skill.ROOKIE);
        val a = median(Skill.AVERAGE);
        val g = median(Skill.GOOD);
        val p = median(Skill.PRO)
        assertTrue(r < a && a < g && g < p, "skill ordering broken: $r $a $g $p")
        assertTrue(g in 70_000..120_000, "good players should be near the 100 km line, got $g")
    }

    @Test
    fun runFitsTheBoothTimeLimit() {
        val total = Phase.values().sumOf { it.playMs }
        assertTrue(total < 180_000, "a run must stay under 3 minutes, is $total ms")
    }

    @Test
    fun idlePlayerDoesNotCrashAndClimbsLittle() {
        val run = Run(Course.daily(20270112))
        var guard = 0
        while (!run.done && guard++ < 100_000) {
            run.update(1000.0 / 120.0); run.events.clear()
        }
        assertTrue(run.done)
        assertTrue(run.meters < 5_000, "doing nothing should not climb, got ${run.meters}")
    }

    @Test
    fun skillCardSurvivesEncoding() {
        val run = simulate(Course.daily(20270112), Skill.AVERAGE, 3)
        val card = run.skillCard()
        val back = SkillCard.decode(run.meters, card.encode())
        assertNotNull(back)
        assertEquals(card.encode(), back.encode())
        assertTrue(card.ratings.all { it in 0..100 })
    }
}
