package app.nouri

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.*
import org.junit.Test

class CoachReplyTest {
    @Test
    fun displaysProviderFiguresAndPreservesMissingData() {
        val raw =
            """
            Hi, you shared **a snack**.

            ### **Totals vs. Goals**
            * **Calories:** 1,304 / 2,250 kcal *(946 kcal remaining)*
            * **Protein:** 82.5 / 140 g *(57.5 g remaining)*
            * **Carbs:** 156.8 / 250 g *(93.2 g remaining)*
            * **Fat:** 38.5 / 77 g *(38.5 g remaining)*
            * **Water:** 0.9 / 3 L *(2.1 L remaining)*
            * **Fiber:** Goal is 25 g *(not listed in your logged meal entries)*
        """
                .trimIndent()
        val result = formatCoachReply(raw)
        assertEquals(3, result.blocks.size)
        assertEquals(ReplyStyle.Heading, (result.blocks[1] as ReplyLine).style)
        val group = result.blocks[2] as ReplyGoals
        assertEquals(
            listOf(Metric.Energy, Metric.Protein, Metric.Carbs, Metric.Fat, Metric.Water),
            group.rows.map { it.metric },
        )
        assertEquals(1304f / 2250f, group.rows.first().fraction, .00001f)
        assertEquals("2,250 kcal", group.rows.first().goal)
        assertEquals("93.2 g remaining", group.rows[2].detail)
        assertEquals(.3f, group.rows.last().fraction, .0001f)
        assertTrue(group.note!!.body.text.contains("not listed"))
        assertFalse(result.plain.contains('*') || result.plain.contains('#'))
        assertTrue(result.plain.contains("82.5 / 140 g (57.5 g remaining)"))
    }

    @Test
    fun ratiosOnSeparateLinesAlsoUseTheCard() {
        val reply = formatCoachReply("**Energy:** 900 / 1,200 kJ\n**Protein:** 3.25 g / 90 g")
        assertEquals(2, (reply.blocks.single() as ReplyGoals).rows.size)
        assertEquals("Energy: 900 / 1,200 kJ\nProtein: 3.25 g / 90 g", reply.plain)
        assertTrue(
            formatCoachReply("Total intake\nProtein: 20 / 100 g").blocks.single() is ReplyLine
        )
    }

    @Test
    fun ambiguousQuantitiesRemainText() {
        listOf(
                "Water: 900 ml / 3 L",
                "Calories: 2 / 0 kcal",
                "Fat: 1,2 / 4 g",
                "Fat: 1 / 2 cup",
                "Snack: 1 / 2 g",
                "Protein: 0 / ? g",
                "Energy: -1 / 500 kcal",
                "Carbs: 1/2 cup oats",
            )
            .forEach {
                val reply = formatCoachReply("* $it")
                assertTrue(it, reply.blocks.single() is ReplyLine)
                assertTrue(reply.plain.contains(it))
            }
    }

    @Test
    fun zeroAndOverGoalKeepTheirValues() {
        val rows =
            (formatCoachReply("- Protein: 150 g of 140 g (10 g over)\n- Water: 0 / 3 L")
                    .blocks
                    .single() as ReplyGoals)
                .rows
        assertEquals(listOf(1f, 0f), rows.map { it.fraction })
        assertEquals("150", rows.first().value)
        assertEquals("10 g over", rows.first().detail)
        assertTrue(rows.last().detail.isEmpty())
    }

    @Test
    fun proseListsAndTablesDoNotLoseContent() {
        val reply =
            formatCoachReply(
                "### Tips\n\n3. **Add** *oats*\n4. 2 * 3 = 6\n\n| Food | kcal |\n|---|---|\n| Pear | 91 |"
            )
        val line = reply.blocks[1] as ReplyLine
        assertTrue(line.body.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(line.body.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        assertTrue(reply.plain.contains("3. Add oats\n4. 2 * 3 = 6"))
        assertEquals("91", (reply.blocks.last() as ReplyTable).rows.last().last().text)
    }

    @Test
    fun avoidsRemoteImagesAndHandlesPartialResponses() {
        val input =
            "Try [oats](https://example.org/oats) ![meal](https://example.org/track)\n\n* **Protein:** 82.5 / 140 g"
        for (i in 1..input.length) assertTrue(formatCoachReply(input.take(i)).plain.isNotBlank())
        val result = formatCoachReply(input)
        assertTrue(result.plain.contains("https://example.org/oats"))
        assertFalse(result.plain.contains("/track"))
        assertEquals("", formatCoachReply("").plain)
    }
}
