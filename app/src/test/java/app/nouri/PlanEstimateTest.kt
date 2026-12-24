package app.nouri

import org.junit.Assert.*
import org.junit.Test

class PlanEstimateTest {
    private val person = PlanInputs(PlanGoal.Lose, 30, PlanSex.Female, 170.0,
        PlanActivity.LowActive, PlanPace.Gentle)
    private val draft = SetupDraft(PlanGoal.Lose, "30", PlanSex.Female, 170.0, 70.0, 65.0,
        PlanActivity.LowActive, PlanPace.Gentle)

    @Test fun adultEnergyAndPace() {
        assertEquals(2337.27, person.maintenance(70.0), .001)
        assertEquals(2190, person.estimate(70.0, 65.0)!!.kcal)
        assertEquals(2040, person.copy(pace = PlanPace.Steady).estimate(70.0, null)!!.kcal)
        assertEquals(2490, person.copy(goal = PlanGoal.Gain).estimate(70.0, 73.0)!!.kcal)
        assertEquals(2340, person.copy(goal = PlanGoal.Maintain).estimate(70.0, null)!!.kcal)
        val male = person.copy(sex = PlanSex.Male, activity = PlanActivity.Inactive)
        assertEquals(2520.17, male.maintenance(70.0), .001)
        val muscle = person.copy(goal = PlanGoal.Muscle).estimate(70.0, null)!!
        assertTrue(muscle.protein > person.estimate(70.0, null)!!.protein)
        for (sex in PlanSex.entries) for (activity in PlanActivity.entries) {
            val plan = person.copy(sex = sex, activity = activity).estimate(70.0, null)!!
            assertEquals(plan.kcal.toDouble(), plan.protein * 4.0 + plan.carbs * 4 + plan.fat * 9, 2.0)
            assertTrue(plan.waterMl in 1500..2000)
        }
    }

    @Test fun nineteenUsesActualAgeAcrossAdultEquations() {
        // DRI reference inputs: 19 years, 170 cm, 70 kg, in order of increasing activity.
        val references = mapOf(
            PlanSex.Female to listOf(2243.81, 2414.38, 2552.66, 2799.74),
            PlanSex.Male to listOf(2639.30, 2832.50, 3021.15, 3267.75),
        )
        for ((sex, expected) in references) for (activity in PlanActivity.entries) {
            val inputs = person.copy(age = 19, sex = sex, activity = activity, goal = PlanGoal.Maintain)
            assertEquals(expected[activity.ordinal], inputs.maintenance(70.0), .001)
            assertNotNull(inputs.estimate(70.0, null))
        }
        val at19 = person.copy(age = 19)
        assertEquals(DailyEstimate(2260, 113, 283, 75, 1750, 2414), at19.estimate(70.0, 65.0))
        assertEquals(2560, at19.copy(goal = PlanGoal.Gain).estimate(70.0, 75.0)!!.kcal)
        assertNull(at19.estimate(70.0, 50.0))
        assertNull(at19.estimate(55.0, null))
        assertTrue(person.copy(age = 79).supported)
    }

    @Test fun noUnsafeOrIncompleteEstimate() {
        for (age in listOf(0, 16, 17, 18, 80, 120))
            assertNull(person.copy(age = age).estimate(70.0, 65.0))
        assertNull(person.copy(goal = PlanGoal.Journal).estimate(70.0, null))
        assertNull(person.copy(cm = Double.NaN).estimate(70.0, null))
        for (kg in listOf(0.0, 40.0, 55.0, 250.0, Double.NaN, Double.POSITIVE_INFINITY))
            assertNull(person.estimate(kg, null))
        for (target in listOf(49.0, 70.0, 90.0, Double.NaN))
            assertNull(person.estimate(70.0, target))
        assertNull(person.copy(goal = PlanGoal.Gain).estimate(70.0, 60.0))
        assertNull(person.copy(age = 79, cm = 150.0, activity = PlanActivity.Inactive).estimate(48.0, null))
        assertNull(draft.copy(sex = null).estimate())
        assertNull(draft.copy(age = "").estimate())
    }

    @Test fun branchesOnlyVisitRelevantSteps() {
        assertEquals(PlanStep.entries.toList(), draft.steps())
        assertEquals(listOf(PlanStep.Welcome, PlanStep.Goal, PlanStep.Food, PlanStep.Habit, PlanStep.Review),
            SetupDraft(goal = PlanGoal.Journal).steps())
        assertFalse(draft.copy(goal = PlanGoal.Maintain).steps().contains(PlanStep.Target))
        assertFalse(draft.copy(goal = PlanGoal.Muscle).steps().contains(PlanStep.Pace))
        val skipped = draft.copy(manualFrom = PlanStep.Sex)
        assertNull(skipped.estimate())
        assertEquals(PlanStep.Sex, skipped.steps().dropLast(3).last())
    }

    @Test fun onlyIntendedTargetsChange() {
        val old = Profile(name = "Jo", configured = true, targetWeight = 79.0,
            goals = Profile().goals.map { it + 1 }, challenge = "Step goal", targetDays = 6)
        val saved = draft.copy(habit = PlanHabit.Water, ounces = true).applyTo(old, mapOf(Metric.Protein to 120.0))
        assertEquals("Jo", saved.name)
        assertEquals(person, saved.plan)
        assertEquals(120.0, saved.goal(Metric.Protein), 0.0)
        assertEquals(old.goal(Metric.Fiber), saved.goal(Metric.Fiber), 0.0)
        assertEquals(65.0, saved.targetWeight, 0.0)
        assertEquals("Water goal", saved.challenge)
        assertEquals(4, saved.targetDays)
        assertEquals(1750.0, saved.goal(Metric.Water), 0.0)
        assertEquals(person, SetupDraft.start(saved, 70.0).inputs)
        assertEquals(saved, draft.copy(pounds = saved.pounds, ounces = true,
            manualFrom = PlanStep.Sex).applyTo(saved))
        assertEquals(old.copy(personalized = true), draft.copy(goal = PlanGoal.Journal).applyTo(old))
    }

    @Test fun unitConversionAndEditBounds() {
        assertEquals("5′ 10″", RulerScale(true, true).label(177.8))
        assertEquals(70.0, RulerScale(false, true).canonical(154.3235834), .0001)
        val p = Profile(ounces = true, joules = true)
        assertTrue(validPlanEdit(p, Metric.Water, "64"))
        assertFalse(validPlanEdit(p, Metric.Water, "1500"))
        assertFalse(validPlanEdit(p, Metric.Energy, "2300"))
        assertTrue(validPlanEdit(p, Metric.Energy, "9500"))
        assertFalse(validPlanEdit(p, Metric.Protein, "NaN"))
    }
}
