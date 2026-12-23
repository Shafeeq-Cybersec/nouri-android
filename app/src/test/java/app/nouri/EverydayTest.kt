package app.nouri

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class EverydayTest {
    private val day = LocalDate.of(2026, 2, 15)
    private val rice =
        Entry(
            Kind.Meal,
            day,
            "Rice bowl",
            2.0,
            listOf(600.0, 20.0, 80.0, 20.0, 6.0, 8.0),
            group = "Lunch",
            grams = 400.0,
        )
    private val beans =
        Entry(
            Kind.Meal,
            day,
            "Beans",
            1.0,
            listOf(180.0, 10.0, 30.0, 1.0, 4.0, 3.0),
            group = "Dinner",
            grams = 150.0,
        )

    @Test
    fun limitsAndUndo() {
        var p = Profile()
        repeat(3) { p = p.toggleBreak(day.minusDays(it.toLong()), day) }
        assertTrue(runCatching { p.toggleBreak(day.minusDays(3), day) }.isFailure)
        assertTrue(runCatching { p.toggleBreak(day.plusDays(1), day) }.isFailure)
        assertEquals(1, p.toggleBreak(day.minusWeeks(1), day).flexCount(day.minusWeeks(1)))
        assertEquals(2, p.toggleBreak(day, day).flexCount(day))
    }

    @Test
    fun gapDoesNotCount() {
        val records = listOf(rice, beans.fresh(day.minusDays(2)))
        assertEquals(1, records.runDays(day))
        assertEquals(2, records.runDays(day, setOf(day.minusDays(1))))
        assertEquals(0, emptyList<Entry>().runDays(day, setOf(day)))
        assertEquals(2, records.runDays(day.plusDays(1), setOf(day.minusDays(1))))
    }

    @Test
    fun timescale() {
        val records =
            listOf(
                rice,
                beans,
                rice.fresh(day.minusDays(10)),
                rice.fresh(day.plusDays(1)),
                beans.fresh(day, Kind.Favorite),
            )
        val report = diaryReport(records, Profile(), day, 7)
        assertEquals(780.0, report.averages.getValue(Metric.Energy), .001)
        assertEquals(1, report.logged)
        assertEquals(2, diaryReport(records, Profile(), day, 0).logged)
        assertEquals("Rice bowl", report.notes.single { it.metric == Metric.Sugar }.value)
        assertEquals(0, diaryReport(emptyList(), Profile(), day, 30).logged)
    }

    @Test
    fun noInferenceFromMissingDays() {
        val records = (0L..3L).map { rice.fresh(day.minusDays(it)) }
        assertTrue(diaryReport(records, Profile(), day, 7).notes.any { it.metric == Metric.Energy })
        assertFalse(
            diaryReport(records.drop(1), Profile(), day, 7).notes.any { it.metric == Metric.Energy }
        )
    }

    @Test
    fun pantryPortions() {
        val base = Entry(Kind.Meal, day)
        val foods = listOf(rice, beans)
        val meal = savedPlate("Half a rice bowl and 75 g beans", base, foods)!!
        assertEquals(240.0, meal.nutrient(Metric.Energy), .01)
        assertEquals(175.0, meal.grams, .01)
        assertEquals(2, meal.parts.size)
        assertNull(savedPlate("half a rice bowl and unknown", base, foods))
        assertNull(savedPlate("50 g beans", base, listOf(beans.copy(grams = 0.0))))
        assertEquals(
            120.0,
            adjustedIngredients(meal.parts, listOf(.5, .5)).sumOf { it.facts.first() },
            .001,
        )
        assertTrue(runCatching { adjustedIngredients(meal.parts, listOf(.5, 0.0)) }.isFailure)
    }
}
