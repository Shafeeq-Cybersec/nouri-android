package app.nouri

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class DiaryMathTest {
    private val monday = LocalDate.of(2026, 12, 21)
    private val food =
        Entry(Kind.Meal, monday, "Egg wrap", nutrients = listOf(340.0, 21.5, 30.8, 16.0))

    @Test
    fun onlyMealsCountTowardFood() {
        val rows =
            listOf(
                food,
                food.fresh(monday),
                food.fresh(monday, Kind.Favorite),
                food.fresh(monday, Kind.Photo),
                Entry(Kind.Water, monday, amount = 250.0),
            )
        assertEquals(680.0, rows.value(Metric.Energy), 0.001)
        assertEquals(43.0, rows.value(Metric.Protein), 0.001)
        assertEquals(250.0, rows.value(Metric.Water), 0.001)
        assertEquals(0.0, rows.value(Metric.Fiber), 0.001)
    }

    @Test
    fun streakUsesDatesNotRows() {
        val days =
            listOf(
                food,
                food.fresh(monday),
                food.fresh(monday.minusDays(1), Kind.Workout),
                food.fresh(monday.minusDays(3)),
            )
        assertEquals(2, days.runDays(monday))
        assertEquals(2, days.runDays(monday.plusDays(1)))
        assertEquals(0, days.runDays(monday.plusDays(2)))
    }

    @Test
    fun displayUnitsNeverChangeOriginalData() {
        val p = Profile(pounds = true, ounces = true, joules = true)
        assertEquals("418", p.show(Metric.Energy, 100.0))
        assertEquals("2.2", p.show(Metric.Weight, 1.0))
        assertEquals("8.5", p.show(Metric.Water, 250.0))
        assertEquals("1:02:03", clockText(3723))
    }

    @Test
    fun validRanges() {
        assertEquals(0f, goalFraction(200.0, 0.0), .01f)
        assertEquals(1f, goalFraction(2200.0, 2000.0), .01f)
        assertEquals(0.0, "NaN".amount(), .01)
        assertEquals(2.5, "2,5".amount(), .01)
        assertNotEquals(food.id, food.fresh(monday).id)
    }

    @Test
    fun backdatedTrainingIsNotTheLatestSession() {
        val todays = Entry(Kind.Workout, monday, "Upper body", started = 10L)
        val backfill = Entry(Kind.Workout, monday.minusDays(1), "Cycling", started = 30L)
        val earlier = Entry(Kind.Workout, monday, "Walk", started = 5L)
        val history = listOf(backfill, earlier, todays).sortedWith(diaryOrder)
        assertEquals(listOf(todays, earlier, backfill), history)
    }
}
