package app.nouri

import java.time.LocalDate
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class ParityTest {
    private val day = LocalDate.of(2026, 12, 21)

    @Test
    fun recipeServingsIncludeTraceNutrients() {
        val nutrients = nutrientVector {
            when (it) {
                Metric.Energy -> 400.0
                Metric.Iron -> 5.2
                Metric.Calcium -> 240.0
                else -> 0.0
            }
        }
        val meal =
            portionMeal(
                Entry(Kind.Meal),
                listOf(Portion("Rice", 300.0, nutrients), Portion("Sauce", 40.0, listOf(120.0))),
                4.0,
                2.0,
            )
        assertEquals(260.0, meal.nutrient(Metric.Energy), .001)
        assertEquals(2.6, meal.nutrient(Metric.Iron), .001)
        assertEquals(120.0, meal.nutrient(Metric.Calcium), .001)
        assertEquals(170.0, meal.grams, .001)
        assertEquals(0.0, meal.nutrient(Metric.Steps), .001)
        assertEquals(27, foodMetrics.size)
    }

    @Test
    fun printedLabelRecognizesUnits() {
        val facts =
            packageFacts(
                "Energy 418.4 kJ\nTotal Fat 9g\nSaturated Fat 2,1 g\nProtein 12 g\nSodium 0.25g\nCalcium 12%"
            )
        assertEquals(100.0, facts.first(), .01)
        assertEquals(2.1, facts[Metric.SaturatedFat.ordinal], .01)
        assertEquals(250.0, facts[Metric.Sodium.ordinal], .01)
        assertEquals(0.0, facts[Metric.Calcium.ordinal], .01)
        assertEquals(12.0, facts[Metric.Protein.ordinal], .01)
    }

    @Test
    fun switchingDisplayUnitsPreservesPreciseGoals() {
        val p = Profile(ounces = true, joules = true)
        val amount = (p.goal(Metric.Water) * p.factor(Metric.Water)).pretty()
        assertEquals(2000.0, p.updatedGoal(Metric.Water, amount), .00001)
        assertEquals(295.7353, p.updatedGoal(Metric.Water, "10"), .0001)
    }

    @Test
    fun scheduleRespectsDaysAndTime() {
        val now = ZonedDateTime.parse("2026-12-21T07:30:00+01:00[Europe/Paris]")
        val p = Profile(alertDays = listOf(1, 5), alerts = listOf(450, 790))
        assertEquals(now.withHour(13).withMinute(10), nextAlert(p, now))
        assertEquals(now.plusDays(4), nextAlert(p, now.withHour(19)))
        assertEquals(now.withHour(19).withMinute(0), nextAlert(Profile(reminder = 19), now))
        assertNull(nextAlert(Profile(), now))
    }

    @Test
    fun reviewUsesCompletedDays() {
        val p = Profile(challenge = "Water goal")
        assertEquals(day, p.weekOf(day).first())
        assertEquals(day.minusDays(1), p.copy(sunday = true).weekOf(day).first())
        val log =
            (0L..8L).flatMap { d ->
                listOf(
                    Entry(Kind.Water, day.minusDays(d), amount = 1200.0),
                    Entry(Kind.Water, day.minusDays(d), amount = 800.0),
                )
            }
        assertTrue(p.matches(log.take(2)))
        assertFalse(p.matches(log.take(1)))
        assertEquals(4, trackingSuggestion(log, p, day))
    }
}
