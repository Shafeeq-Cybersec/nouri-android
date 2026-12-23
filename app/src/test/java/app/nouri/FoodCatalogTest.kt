package app.nouri

import java.io.File
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class FoodCatalogTest {
    private val day = LocalDate.of(2026, 12, 23)
    private val entries =
        listOf(
            Entry(
                Kind.Meal,
                day.minusDays(1),
                "Oats",
                group = "Breakfast",
                nutrients = listOf(420.0, 24.0),
                grams = 250.0,
            ),
            Entry(
                Kind.Meal,
                day.minusDays(1),
                "Chai",
                group = "Breakfast",
                nutrients = listOf(90.0, 3.0),
            ),
            Entry(Kind.Meal, day.minusDays(1), "Lunch", group = "Lunch", nutrients = listOf(540.0)),
        )

    @Test
    fun quantitiesRespectServingWeights() {
        val index = FoodIndex(File("src/main/assets/foods.tsv").bufferedReader())
        fun lookup(query: String): Entry {
            val q = FoodQuery.parse(query)
            val result = index.find(q.text, "Worldwide", false, 1).single()
            return q.size(MealPick(listOf(result.entry(day, "Lunch")), result.serving))!!
                .rows
                .single()
        }
        val banana = lookup("2 bananas")
        assertEquals("Banana", banana.label)
        assertEquals(236.0, banana.grams, 0.001)
        assertEquals(210.04, banana.nutrient(Metric.Energy), 0.001)
        for (q in listOf("0,15 kg rice", "rice 150 g", "150g rice")) {
            val rice = lookup(q)
            assertEquals("Steamed rice", rice.label)
            assertEquals(150.0, rice.grams, 0.001)
            assertEquals(193.5, rice.nutrient(Metric.Energy), 0.001)
            assertEquals("194", Profile().show(Metric.Energy, rice.nutrient(Metric.Energy)))
        }
        val serving = lookup("1.5x banana")
        assertEquals(177.0, serving.grams, 0.001)
        val old = MealPick(listOf(banana))
        assertEquals(118.0, FoodQuery.parse("1 banana").size(old)!!.cover.grams, .001)
        assertNull(FoodQuery.parse("0 g banana").size(old))
        assertNull(FoodQuery.parse("20g chai").size(MealPick(listOf(entries[1]))))
        assertEquals("2% milk", FoodQuery.parse("2% milk").text)
        assertEquals("0123456789012", FoodQuery.parse("0123456789012").text)
    }

    @Test
    fun sameDosaPortionsUseCatalogNutritionRegardlessOfModelCalories() {
        val index=FoodIndex(File("src/main/assets/foods.tsv").bufferedReader())
        fun meal(model:Double):DetectedMeal {
            val foods=listOf("Cone Dosa" to 120.0, "Sambar" to 80.0, "Coconut Chutney" to 40.0, "Tomato chutney" to 30.0)
            return index.resolveMeal(DetectedMeal("Dosa",foods.map { (name,g) ->
                DetectedFood(Portion(name,g,listOf(model,1.0,2.0,3.0)))
            }),Entry(Kind.Meal,day))
        }
        val a=meal(42.0)
        assertEquals(a,meal(73.0))
        assertEquals(listOf("Plain dosa","Sambar, vegetable stew","Coconut chutney","Tomato chutney"),a.foods.map {it.reference})
        assertEquals(listOf(ScanSource.Library, ScanSource.Library, ScanSource.Recipe, ScanSource.Recipe),a.foods.map{it.source})
        assertEquals(252.0,a.foods.first().original.facts[0],.0001)
        assertEquals(68.8,a.foods[1].original.facts[0],.0001)
        val filled=index.resolveMeal(DetectedMeal("Masala dosa",listOf(DetectedFood(Portion("Masala dosa",120.0,listOf(4.0,1.0,1.0,1.0))))),Entry(Kind.Meal,day))
        assertEquals(220.8,filled.foods.single().original.facts[0],.0001)
        for(label in listOf("Chutney","Red chutney","Unknown dosa","Dosa with mysterious sauce")) {
            val unmatched=DetectedMeal("Test",listOf(DetectedFood(Portion(label,30.0,listOf(42.0,1.0,2.0,3.0)))))
            assertEquals(unmatched,index.resolveMeal(unmatched,Entry(Kind.Meal,day)))
        }
    }

    @Test
    fun scanAdjustmentsUseOneBaselineAndRespectLimits() {
        val base=listOf(DetectedFood(Portion("Dosa",120.0,listOf(252.0,6.0,40.0,6.0))))
        fun energy(size:ScanSize,style:ScanCooking) = requireNotNull(base.atSize(size)).prepared(style).single().facts[0]
        assertEquals(189.0,energy(ScanSize.Small,ScanCooking.Regular),.001)
        assertEquals(315.0,energy(ScanSize.Large,ScanCooking.Regular),.001)
        assertEquals(297.0,energy(ScanSize.Medium,ScanCooking.Ghee),.001)
        assertEquals(207.0,energy(ScanSize.Medium,ScanCooking.Light),.001)
        assertEquals(252.0,energy(ScanSize.Medium,ScanCooking.Regular),.001)
        assertTrue(base.atSize(ScanSize.Small)!!.prepared(ScanCooking.Light).single().facts.all{it>=0})
        assertNull(listOf(base.first().copy(grams=9800.0)).atSize(ScanSize.Large))
    }

    @Test
    fun databaseAndPortions() {
        val file = File("src/main/assets/foods.tsv")
        val index = FoodIndex(file.bufferedReader())
        val banana = index.find("banana", "Worldwide", false, 3).first()
        assertEquals("Banana", banana.title)
        val entry = banana.entry(day, "Breakfast")
        assertEquals(118.0, entry.grams, .001)
        assertEquals(105.02, entry.nutrient(Metric.Energy), .001)
        assertTrue(entry.has(Metric.Protein))
        assertFalse(entry.has(Metric.AddedSugar))
        assertEquals(
            "Chicken biryani",
            index.find("biriyani chicken", "South Indian", true, 3).first().title,
        )
        assertEquals("Masala dosa", index.find("ദോശ", "Worldwide", false, 1).first().title)
        assertTrue(index.find("zzqqqxxy", "Worldwide", false, 5).isEmpty())
        for (r in cuisines.drop(1)) {
            assertEquals(r, index.find("", r, true, 3).first().region)
        }
        var records = 0
        file.forEachLine { line ->
            val item = FoodRecord(line).entry(day, "Lunch")
            assertTrue(item.grams > 0 && item.label.isNotBlank() && item.has(Metric.Energy))
            assertTrue(item.nutrients.all { it.isFinite() && it >= 0.0 })
            records++
        }
        assertTrue(records > 13000)
    }

    @Test
    fun repeatUsesOneDateAndCategory() {
        val recent =
            entries +
                entries.first().fresh(day.minusDays(2)) +
                entries.last().fresh(day, Kind.Favorite)
        val pick = recent.previousMeal(day, "Breakfast")!!
        assertEquals(2, pick.rows.size)
        assertEquals(510.0, pick.reading(Metric.Energy).value!!, .001)
        assertEquals(27.0, pick.reading(Metric.Protein).value!!, .001)
        assertEquals(null, recent.previousMeal(day.minusDays(2), "Breakfast"))
    }

    @Test
    fun scalePreservesUnknownNutrientsAndRecipeContents() {
        val a = entries.first()
        val b = a.copy(parts = listOf(Portion("Oats", a.grams, a.nutrients))).multiplyPortion(.5)
        assertEquals(125.0, b.grams, 0.0)
        assertEquals(125.0, b.parts.first().grams, 0.0)
        assertEquals(12.0, b.parts.first().facts[1], .001)
        assertFalse(b.has(Metric.Sugar))
        assertEquals(210.0, b.nutrient(Metric.Energy), 0.0)
    }

    @Test
    fun missingAndPartialMeasurementsAreNotZeros() {
        val points = entries.trend(day, 7, Metric.Protein)
        assertEquals(0, points.completeValues().size)
        assertTrue(summarize(points, Profile(), Metric.Protein, Locale.US).points.isEmpty())
        val energy = entries.trend(day, 7, Metric.Energy)
        assertEquals(1050.0, energy.completeValues().single(), .001)
        assertEquals(
            day.minusDays(1),
            summarize(energy, Profile(), Metric.Energy, Locale.US).points.single().date,
        )
    }
}
