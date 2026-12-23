package app.nouri

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class IndependentFeaturesTest {
    private val day = LocalDate.of(2026, 1, 12)

    @Test
    fun routineDaysRoundTrip() {
        val row = Entry(Kind.Routine, day, group = dayCode(listOf(1, 5, 1, 8, 0, 3)))
        assertEquals(listOf(1, 3, 5), row.trainingDays())
        assertEquals("week:1,3,5", row.group)
        assertTrue(row.copy(kind = Kind.Workout).trainingDays().isEmpty())
        assertTrue(row.copy(group = "Legs").trainingDays().isEmpty())
    }

    @Test
    fun splitRotation() {
        val sessions = weeklySplit(SplitType.UpperLower, listOf(3, 7, 5, 1), false, 3, day, true)
        assertEquals(listOf(3, 7), sessions.first().trainingDays())
        assertEquals(listOf(1, 5), sessions.last().trainingDays())
        assertTrue(sessions.all { it.lifts.size == 12 })
        assertTrue(weeklySplit(SplitType.Three, listOf(3, 7, 7), true, 2, day, true).isEmpty())
        assertTrue(weeklySplit(SplitType.Full, listOf(1), true, 0, day, false).isEmpty())
        val cycle = weeklySplit(SplitType.Three, listOf(1, 2, 3, 4, 5, 6), true, 2, day, false)
        assertEquals(listOf(1, 4), cycle.first().trainingDays())
        assertEquals(6, cycle.first().lifts.size)
    }

    @Test
    fun distanceSegments() {
        assertEquals(FixDecision.Hold, judgeStep(1f, 10.0, 4f))
        assertEquals(FixDecision.Hold, judgeStep(10f, 0.0, 4f))
        assertEquals(FixDecision.Hold, judgeStep(20f, 10.0, 56f))
        assertEquals(FixDecision.Hold, judgeStep(300f, 2.0, 5f))
        assertEquals(FixDecision.Restart, judgeStep(300f, 70.0, 4f))
        assertEquals(FixDecision.Advance, judgeStep(9f, 5.0, 5f))
        assertEquals("1.509", addMeters("1,5", 9.1f))
    }

    @Test
    fun fastAlertOnlyForRunningIntervals() {
        val row = Entry(Kind.Fast, day, group = "14", started = 5000L)
        assertEquals(50_405_000L, row.deadline())
        assertNull(row.copy(group = "49").deadline())
        assertNull(row.copy(group = "0").deadline())
        assertNull(row.copy(amount = 1.0).deadline())
        assertNull(row.copy(kind = Kind.Workout).deadline())
        assertNull(row.copy(started = Long.MAX_VALUE).deadline())
    }

    @Test
    fun portionGrammar() {
        for (text in
            listOf("1½", "3/2", "1 1/2", "2 x 3/4", "1,5", "1 + ¼ × 2", ".5 + 1")) assertEquals(
            text,
            1.5,
            servings(text)!!,
            .000001,
        )
        for (text in
            listOf(
                "",
                "1/0",
                "1+",
                "2 × -3",
                "1×",
                "NaN",
                "Infinity",
                "0",
                "3×400000",
                "1e8",
                "2 3",
            )) assertNull(text, servings(text))
        assertEquals("0.125", .125.inputText())
    }

    @Test
    fun parseWeightedPlan() {
        val parsed =
            readSets("Squat 3 x 8\n\nReverse lunge 2×10 at 22.046 lb\nCurl 1 x 12 @ 7,5 kg")
        assertEquals(emptyList<Int>(), parsed.invalid)
        assertEquals(6, parsed.sets.size)
        assertEquals(10.0, parsed.sets[4].kg, .001)
        assertEquals(7.5, parsed.sets.last().kg, 0.0)
        assertEquals(
            listOf(1, 3, 4),
            readSets("Squat 0x0\nPlank 1x1\nCurl 2x3 @ 12\nCurl 99x5").invalid,
        )
    }

    @Test
    fun latestReadingPerMeasurement() {
        val waist = Entry(Kind.Measurement, day, "Waist", 83.0, started = 10)
        val rows = listOf(waist.copy(amount = 79.5, started = 20), waist, waist.copy(label = "Arm"))
        assertEquals(79.5, rows.measurement("Waist"), .00001)
        assertEquals(0.0, rows.measurement("Calf"), .00001)
    }
}
