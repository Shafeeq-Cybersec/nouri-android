package app.nouri

import org.junit.Assert.*
import org.junit.Test

class CoachDataTest {
    private val p = Profile()
    private val meals = listOf(Entry(Kind.Meal, nutrients = listOf(510.0, 24.0)))

    @Test fun balanceUsesSelectedUnitsAndAvoidsIncompleteGoals() {
        val protein = Metric.Protein
        assertEquals(CoachBalance("76", "left"), meals.coachBalance(p, protein, false))
        assertEquals(CoachBalance("24", "logged"), meals.coachBalance(p, protein, true))
        val partial = meals + Entry(Kind.Meal, nutrients = listOf(120.0))
        assertEquals(CoachBalance("24+", "logged"), partial.coachBalance(p, protein, false))
        assertEquals("logged", meals.coachBalance(p.copy(goals = emptyList()), protein, false).suffix)
        val kj = p.copy(joules = true)
        assertEquals(kj.show(Metric.Energy, 1490.0), meals.coachBalance(kj, Metric.Energy, false).amount)
    }

    @Test fun glassCountsRespectServingAndFractions() {
        assertEquals(GlassProgress(8, 6, 2), p.glassProgress(1500.0))
        assertEquals(GlassProgress(8, null, null), p.glassProgress(1510.0))
        assertEquals(GlassProgress(4, 3, 1), p.copy(glassMl = 500).glassProgress(1500.0))
        assertNull(p.withWaterGoal(0.0).glassProgress(1250.0).remaining)
        assertEquals(1, p.copy(glassMl = 350).glassProgress(700.0).count)
        val oz = p.copy(ounces = true)
        assertEquals(GlassProgress(6, 4, 2), oz.withWaterGoal(oz.quickGlass()*6).glassProgress(oz.quickGlass()*4))
    }
}
