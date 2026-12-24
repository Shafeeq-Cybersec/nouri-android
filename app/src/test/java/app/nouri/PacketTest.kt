package app.nouri

import org.junit.Assert.*
import org.junit.Test

class PacketTest {
    @Test fun lockNeedsTwoMatchingValidFramesAndOnlyFiresOnce() {
        val read = BarcodeLock()
        val a = "8901491100519"
        val b = "8901233029856"
        assertNull(retailCode("8901491100518"))
        assertNull(retailCode("0000000000000"))
        assertNull(retailCode("8901491100"))
        assertNull(read.observe(a))
        assertNull(read.observe(null))
        assertNull(read.observe(b))
        assertNull(read.observe(a))
        assertEquals(a, read.observe(a))
        assertNull(read.observe(a))
        assertNull(read.observe(b))
        assertNull(read.observe(b))
        assertEquals("036000291452", retailCode("036000291452"))
        assertEquals("042100005264", expandUpce("04252614"))
    }

    @Test fun sizeNeedsUnitsAndSingleWeight() {
        assertEquals(PackAmount(40.5, "g"), packAmount("40.5 g"))
        assertEquals(PackAmount(1000.0, "g"), packAmount("1 kg"))
        assertEquals(PackAmount(250.0, "ml"), packAmount("0,25 L"))
        assertEquals(PackAmount(20.0, "g"), packAmount("1 serving (20 g)"))
        assertNull(packAmount("4 x 20 g"))
        assertNull(packAmount("90 g + 5 g"))
        assertNull(packAmount("70"))
        assertNull(packAmount("0 g"))
    }

    @Test fun scalesOnceAndPreservesUnknownMacros() {
        val p = Packet("8901491100519","Test snack","",PackAmount(78.0,"g"),null,
            listOf(557.0,6.0,57.7,33.7),setOf(0,1,2,3))
        val row = p.entry(Entry(Kind.Meal), Profile(), PackAmount(39.0,"g"),"Snack")
        assertEquals(217.23, row.nutrients.first(), .001)
        assertEquals(39.0, row.grams, .001)
        assertEquals("Snack", row.group)
        assertEquals(p.code, row.code)
        assertFalse(row.has(Metric.Sugar))
        assertEquals(0.0, p.entry(row,Profile(),PackAmount(150.0, "ml"),"Snack").grams,.01)
        assertNotNull(p.copy(known = emptySet()).warning)
        assertNotNull(p.copy(facts = listOf(3.4,6.9,77.3,13.0)).warning)
    }

    @Test fun separateColumnsJoinOnlyWithinTheSameRow() {
        val rows = labelRows(listOf(
            LabelLine("Energy (kcal)", 45, 101, 24),
            LabelLine("Protein (g)", 45, 156, 20),
            LabelLine("Total Fat (g)", 45, 210, 21),
            LabelLine("380", 501, 99, 23),
            LabelLine("15", 501, 216, 22),
        ))
        val label = requireNotNull(readNutritionLabel(rows))
        assertEquals(380.0, label.values[0], .01)
        assertFalse(1 in label.known)
        assertEquals(15.0, label.values[3], .01)
    }

    @Test fun printedPanelNeedsAReviewableTable() {
        val label = readNutritionLabel("Per 100 g\nEnergy (kcal) 450\nProtein (g) 6.2\nTotal Fat 12 g\nCarbohydrate 63 g")!!
        assertEquals(PackAmount(100.0,"g"), label.basis)
        assertEquals(listOf(450.0,6.2,63.0,12.0),label.values.take(4))
        assertNull(readNutritionLabel("Energy 100 kcal"))
        assertNull(readNutritionLabel("Per 100g per serving\nEnergy 250 kcal\nProtein 2 g")!!.basis)
    }
}
