package app.nouri

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class WidgetStatsTest {
    private val day = LocalDate.of(2026, 12, 24)
    @Test fun dailyTotalsAndTargets() {
        val rows = listOf(Entry(Kind.Meal, day, nutrients = listOf(1360.0, 82.0)),
            Entry(Kind.Water, day, amount = 1500.0), Entry(Kind.Water, day.minusDays(1), amount = 700.0))
        val stats = BalanceStats(Profile(), rows, day)
        assertEquals(listOf("68%", "82%", "75%"), stats.rings.map { it.percent })
        assertEquals("640 kcal left", stats.caption)
        val other = BalanceStats(Profile(ounces = true, joules = true), rows, day)
        assertTrue(other.rings[2].value.endsWith("fl oz"))
        assertTrue(other.caption.contains("kJ"))
        val off = BalanceStats(Profile(goals = listOf(0.0, 30.0)), rows, day)
        assertEquals("—", off.rings.first().percent)
        assertEquals(1f, off.rings[1].fraction)
        assertEquals("1,360 kcal logged", off.caption)
    }

    @Test fun fastingStates() {
        val start = 5_000_000_000L
        val fast = Entry(Kind.Fast, day, group = "12", started = start)
        val row = listOf(fast)
        assertFalse(TimerState(Profile(), emptyList(), start).running)
        val half = TimerState(Profile(), row, start + 6 * 3600000L)
        assertEquals(0.5f, half.fraction)
        assertEquals("6:00:00", half.title)
        assertEquals("Complete", TimerState(Profile(), row, start + 13 * 3600000L).title)
        assertNull(TimerState(Profile(), listOf(fast.copy(amount = 30.0)), start).end)
    }

    @Test fun weightUsesRecordedDatesAndUnits() {
        val old = Entry(Kind.Weight, day.minusDays(7), amount = 80.0)
        val rows = listOf(old, old.copy(day = day, started = 2, amount = 79.0),
            old.copy(day = day, started = 1, amount = 78.0), old.copy(day = day.plusDays(1)))
        val stats = JourneyStats(Profile(targetWeight = 75.0), rows, day)
        assertEquals(listOf(80.0,79.0), stats.points.map { it.amount })
        assertEquals("4 kg from goal", stats.note)
        assertEquals("At goal", JourneyStats(Profile(targetWeight = 79.0), rows, day).note)
        assertEquals("174.2 lb", JourneyStats(Profile(pounds = true), rows, day).number)
        assertNull(JourneyStats(Profile(), emptyList(), day).last)
    }
}
