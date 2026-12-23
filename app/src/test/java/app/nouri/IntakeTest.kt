package app.nouri

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class IntakeTest {
    val day = LocalDate.of(2026, 1, 1)

    @Test
    fun recipeCount() {
        val item = Portion("Brown rice", 150.0, listOf(210.0, 4.5, 0.0, 0.0, 2.5))
        val second = item.copy(name = "  brown   RICE ")
        val lunch = Entry(Kind.Meal, day, parts = listOf(item, second), amount = 2.0)
        val result =
            ingredientIntake(
                    listOf(
                        lunch,
                        lunch.fresh(day.minusDays(6)),
                        lunch.fresh(day.minusDays(7)),
                        lunch.fresh(day.plusDays(1)),
                        lunch.fresh(day, Kind.Favorite),
                    ),
                    day,
                    7,
                )
                .single()
        assertEquals("Brown rice", result.name)
        assertEquals(2, result.meals.size)
        assertEquals(600.0, result.grams, .001)
        assertEquals(listOf(840.0, 18.0, 0.0, 0.0), result.facts.take(4))
        assertEquals(10.0, result.facts[Metric.Fiber.ordinal], .001)
    }

    @Test
    fun commandUnits() {
        fun amount(s: String) = requireNotNull(logRequest(s, day, emptyList())).amount
        assertEquals(500.0, amount("Log 0.5 L of water."), .001)
        assertEquals(250.0, amount("I drank 250 ml water"), .001)
        assertEquals(236.588, amount("water 8 fl oz"), .001)
        assertEquals(1890.0, amount("I walked 1,890 steps"), .001)
        assertEquals(75.0, amount("weight 75 kg"), .001)
        assertEquals(68.0389, amount("I weigh 150 pounds"), .001)
    }

    @Test
    fun noGuessing() {
        listOf(
                "weight 65",
                "yesterday 300 ml water",
                "2000 steps?",
                "how many steps",
                "log 1.5 steps",
                "-60 lb",
                "0 oz water",
                "16 oz juice",
                "500 ml water and 2 eggs",
            )
            .forEach { assertNull(it, logRequest(it, day, emptyList())) }
    }

    @Test
    fun repeatIsNew() {
        val item = Entry(Kind.Favorite, day.minusDays(3), "Spiced tofu")
        val draft = logRequest("repeat spiced tofu", day, listOf(item))!!
        assertEquals(Kind.Meal, draft.kind)
        assertNotEquals(item.id, draft.id)
        assertEquals(day, draft.day)
    }
}
