package stratoflick

import kotlin.test.*

class LeaderboardTest {
    private fun e(tag: String, m: Int, day: Int = 20270112, ts: Long = m.toLong()) = Entry(tag, m, day, ts, "500.90.80.400.95.10.40")

    @Test
    fun sanitizeKeepsArcadeTags() {
        assertEquals("ACE", Tags.sanitize("ace"))
        assertEquals("J9_", Tags.sanitize("j9"))
        assertEquals("???", Tags.sanitize(""))
        assertEquals("AB1", Tags.sanitize("a-b!1zz"))
    }

    @Test
    fun sanitizeBlocksRudeWordsAndLeetspeak() {
        assertEquals("???", Tags.sanitize("ass"))
        assertEquals("???", Tags.sanitize("A55"))
        assertEquals("???", Tags.sanitize("F4G".replace('4', 'A')))
    }

    @Test
    fun entriesRoundTripThroughStorage() {
        val lb = Leaderboard()
        lb.add(e("SKY", 98300)); lb.add(e("KAI", 108900, ts = 5))
        val copy = Leaderboard(); copy.load(lb.save())
        assertEquals(2, copy.entries.size)
        assertEquals("KAI", copy.top(20270112, 1).single().tag)
    }

    @Test
    fun corruptLinesAreSkipped() {
        val lb = Leaderboard()
        lb.load("SKY|100|20270112|1|x\ngarbage\n|||\nZED|abc|1|1|x\nPIP|50|20270112|2|x")
        assertEquals(listOf("SKY", "PIP"), lb.entries.map { it.tag })
    }

    @Test
    fun rankBreaksTiesByWhoClimbedFirst() {
        val lb = Leaderboard()
        val a = e("AAA", 5000, ts = 1);
        val b = e("BBB", 5000, ts = 2);
        val c = e("CCC", 9000, ts = 3)
        listOf(a, b, c).forEach(lb::add)
        assertEquals(1, lb.rank(c, null)); assertEquals(2, lb.rank(a, null)); assertEquals(3, lb.rank(b, null))
        assertEquals(listOf("CCC", "AAA", "BBB"), lb.top(null, 10).map { it.tag })
    }

    @Test
    fun dailyBoardIgnoresOtherDays() {
        val lb = Leaderboard()
        lb.add(e("OLD", 200000, day = 20270111)); lb.add(e("NEW", 1000))
        assertEquals("NEW", lb.best(20270112)!!.tag)
        assertEquals(1, lb.count(20270112))
        lb.resetDay(20270112)
        assertEquals(0, lb.count(20270112)); assertEquals(1, lb.entries.size)
    }

    @Test
    fun beatsIsAPercentOfOtherClimbs() {
        val lb = Leaderboard()
        assertEquals(100, lb.beats(10, 20270112))
        (1..4).forEach { lb.add(e("P$it", it * 1000)) }
        assertEquals(50, lb.beats(2500, 20270112))
    }

    @Test
    fun trimKeepsEveryDailyLeaderAndAllTimeTop() {
        val lb = Leaderboard()
        lb.add(e("GOD", 999_999, day = 20260101, ts = 0))
        for (i in 1..5000) lb.add(e("Z${i % 10}", i, ts = 1000L + i))
        val copy = Leaderboard(); copy.load(lb.save())
        assertTrue(copy.entries.size <= 4000)
        assertEquals("GOD", copy.top(null, 1).single().tag)
        assertEquals(5000, copy.best(20270112)!!.meters)
    }

    @Test
    fun csvHasHeaderAndOneRowPerClimb() {
        val lb = Leaderboard(); lb.add(e("SKY", 98300))
        val rows = lb.csv().trim().lines()
        assertEquals(2, rows.size)
        assertEquals(rows[0].split(',').size, rows[1].split(',').size)
    }

    @Test
    fun formatting() {
        assertEquals("61.4 KM", formatKm(61_480))
        assertEquals("0.0 KM", formatKm(0))
        assertEquals("2027-01-12", formatDay(20270112))
    }
}
