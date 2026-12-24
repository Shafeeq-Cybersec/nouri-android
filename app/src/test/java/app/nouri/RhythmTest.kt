package app.nouri

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class RhythmTest {
    private val now = ZonedDateTime.parse("2026-12-21T12:30:00+01:00[Europe/Paris]")
    private val today = now.toLocalDate()
    private val at = 750
    private fun profile(type: ReminderType) = Profile(alerts = listOf(at), reminderTypes = mapOf(at to type))
    private fun entry(kind: Kind, minutes: Long = 0) =
        Entry(kind, today, started = now.minusMinutes(minutes).toInstant().toEpochMilli())

    @Test fun crossesMidnightAndRetainsLegacySchedules() {
        val p = Profile(alerts = listOf(60, 420, 1320), quietStart = 1320, quietEnd = 420)
        assertTrue(p.quiet(1320))
        assertTrue(p.quiet(0))
        assertFalse(p.quiet(420))
        assertEquals(now.plusDays(1).withHour(7).withMinute(0), nextAlert(p, now))
        assertEquals(ReminderType.Diary, Profile(reminder = 19).typeAt(1140))
        assertNull(nextAlert(Profile(alerts = listOf(60), quietStart = 30, quietEnd = 90), now))
        assertNull(nextAlert(Profile(), now))
        val dst = ZonedDateTime.parse("2026-03-29T00:00:00+01:00[Europe/Paris]")
        assertEquals(dst.plusDays(1).withHour(2).withMinute(30), nextAlert(Profile(alerts = listOf(150)), dst))
    }

    @Test fun skipsWhenSnoozeEntersQuietHoursOrDayDisabled() {
        val p = profile(ReminderType.Meal).copy(quietStart = 760, quietEnd = 800)
        assertNotNull(nudgeFor(p, emptyList(), at, now))
        assertNull(nudgeFor(p, emptyList(), at, now.plusMinutes(15)))
        assertNull(nudgeFor(p.copy(alertDays = listOf(2)), emptyList(), at, now))
        assertNull(nudgeFor(p.copy(alerts = emptyList()), emptyList(), at, now))
    }

    @Test fun completedOrActiveHabitsSuppressAlerts() {
        val meal = profile(ReminderType.Meal)
        assertEquals("Lunch check-in", nudgeFor(meal, emptyList(), at, now)?.title)
        assertNull(nudgeFor(meal, listOf(entry(Kind.Meal, 150).copy(group = "Lunch")), at, now))
        assertNull(nudgeFor(meal, listOf(entry(Kind.Meal, 20)), at, now))
        assertNull(nudgeFor(meal, listOf(entry(Kind.Fast).copy(day = today.minusDays(1))), at, now))
        val water = profile(ReminderType.Water)
        assertNull(nudgeFor(water, listOf(entry(Kind.Water)), at, now))
        assertNull(nudgeFor(water, listOf(entry(Kind.Water, 150).copy(amount = 2000.0)), at, now))
        assertTrue(nudgeFor(water.copy(ounces = true), emptyList(), at, now)!!.message.contains("8 fl oz"))
        val workout = profile(ReminderType.Workout)
        assertEquals("app.nouri.TRAIN", nudgeFor(workout, emptyList(), at, now)?.action)
        for (kind in listOf(Kind.Training, Kind.Workout)) assertNull(nudgeFor(workout, listOf(entry(kind)), at, now))
    }

    @Test fun versionOrderingIsNumericAndStrict() {
        assertTrue(versionRank("0.22.10")!! > versionRank("0.22.9")!!)
        assertTrue(versionRank("1.0.0")!! > versionRank("0.99.99")!!)
        for (version in listOf("0.022.1", "1.0.0-rc1", "1.0.0/path", "v2", "0.22.1?url=x", "2.3.4.5"))
            assertNull(versionRank(version))
    }
}
