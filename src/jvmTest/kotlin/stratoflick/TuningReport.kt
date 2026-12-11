package stratoflick

import kotlin.test.Test

class TuningReport {
    @Test
    fun report() {
        for ((name, skill) in listOf("ROOKIE" to Skill.ROOKIE, "AVERAGE" to Skill.AVERAGE, "GOOD" to Skill.GOOD, "PRO" to Skill.PRO)) {
            val runs = (1..12).map { simulate(Course.daily(20270100 + it), skill, it * 7) }
            val m = runs.map { it.meters }.sorted()
            val c = runs[0].skillCard()
            println("$name km: min ${m.first() / 1000} med ${m[m.size / 2] / 1000} max ${m.last() / 1000} | flick ${c.flickMs}ms prec ${c.precision}% track ${c.tracking}% react ${c.reactionMs}ms disc ${c.discipline} combo ${c.bestCombo} hits ${c.hits}")
            val r = runs[0]
            println("   misses ${r.misses} expired ${r.expired} storms ${r.stormsSeen}/${r.stormsClicked} early ${r.earlyClicks}")
        }
    }
}
