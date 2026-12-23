package app.nouri

import org.junit.Assert.*
import org.junit.Test

class HydrationTest {
    @Test fun goalsAndServings() {
        val profile = Profile()
        assertEquals(8, profile.waterSegments())
        assertEquals(1, profile.copy(glassMl = 350).waterSegments())
        assertEquals("1.25 L", profile.waterTotal(1250.0))
        assertEquals("750 ml left", profile.waterRemaining(1250.0, 2000.0))
        assertEquals("Goal reached", profile.waterRemaining(2500.0, 2000.0))
        assertEquals("No goal set", profile.waterRemaining(250.0, 0.0))
        assertEquals("250 ml", profile.waterTotal(250.0))
        val updated = profile.withWaterGoal(2250.0)
        assertEquals(9, updated.waterSegments())
        assertEquals(profile, updated.withWaterGoal(2000.0))
    }

    @Test fun respectsFluidOunces() {
        val profile = Profile(ounces = true)
        val glass = profile.quickGlass()
        assertEquals("8 fl oz", profile.waterServing(glass))
        assertEquals("16 fl oz", profile.waterTotal(2 * glass))
        assertEquals("8 fl oz left", profile.waterRemaining(glass, 2 * glass))
        assertEquals("Goal reached", profile.waterRemaining(glass * 7.99999, glass * 8))
    }
}
