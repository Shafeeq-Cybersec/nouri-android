package app.nouri

import kotlin.math.roundToInt

enum class PlanGoal(val label: String) {
    Lose("Lose weight"), Gain("Gain weight"), Maintain("Maintain weight"),
    Muscle("Build muscle"), Nutrition("Improve eating habits"), Journal("Just track my meals");

    val changesWeight get() = this == Lose || this == Gain
}

enum class PlanSex { Female, Male }
enum class PlanActivity { Inactive, LowActive, Active, VeryActive }
enum class PlanPace(val adjustment: Int) { Gentle(150), Steady(300) }

// The adult DRI equations begin at 19. Use the same range in setup, estimates and backups.
internal val planAgeRange = 19..79

// Age is the age confirmed at setup. Never update goals silently as a person ages or logs weight.
// Starting weight belongs to the diary, so deleting a weigh-in removes that measurement.
data class PlanInputs(
    val goal: PlanGoal,
    val age: Int,
    val sex: PlanSex,
    val cm: Double,
    val activity: PlanActivity,
    val pace: PlanPace,
) {
    internal val supported get() = goal != PlanGoal.Journal && age in planAgeRange && cm in 120.0..230.0

    // 2023 DRI Estimated Energy Requirement (adult, nonpregnant, nonlactating).
    // https://www.canada.ca/en/health-canada/services/food-nutrition/healthy-eating/dietary-reference-intakes/tables/equations-estimate-energy-requirement.html
    internal fun maintenance(kg: Double): Double =
        if (sex == PlanSex.Female) {
            when (activity) {
                PlanActivity.Inactive -> 584.90 + 5.72 * cm + 11.71 * kg
                PlanActivity.LowActive -> 575.77 + 6.60 * cm + 12.14 * kg
                PlanActivity.Active -> 710.25 + 6.54 * cm + 12.34 * kg
                PlanActivity.VeryActive -> 511.83 + 9.07 * cm + 12.56 * kg
            } - 7.01 * age
        } else {
            when (activity) {
                PlanActivity.Inactive -> 753.07 + 6.50 * cm + 14.10 * kg
                PlanActivity.LowActive -> 581.47 + 8.30 * cm + 14.94 * kg
                PlanActivity.Active -> 1004.82 + 6.52 * cm + 15.91 * kg
                PlanActivity.VeryActive -> -517.88 + 15.61 * cm + 19.11 * kg
            } - 10.83 * age
        }

    internal fun estimate(kg: Double, targetKg: Double?): DailyEstimate? {
        if (!supported || weightIssue(goal, cm, kg, targetKg) != null) return null
        val baseline = maintenance(kg)
        val delta = when (goal) {
            PlanGoal.Lose -> -pace.adjustment
            PlanGoal.Gain -> pace.adjustment
            else -> 0
        }
        // App limits, not part of the DRI equations. Don't silently turn a deficit into a surplus.
        val energy = ((baseline + delta) / 10).roundToInt() * 10
        if (energy !in 1600..4500 || baseline !in 1600.0..4500.0) return null
        val proteinShare = if (goal == PlanGoal.Muscle) .24 else .20
        val protein = minOf(energy * proteinShare / 4, 2 * kg).roundToInt()
        val fat = (energy * .30 / 9).roundToInt()
        val carbs = ((energy - protein * 4 - fat * 9) / 4.0).roundToInt()
        if (protein * 4 < energy * .10 || carbs * 4 > energy * .65) return null
        val glasses = when (activity) {
            PlanActivity.Inactive -> 6
            PlanActivity.LowActive -> 7
            else -> 8
        }
        return DailyEstimate(energy, protein, carbs, fat, glasses * 250, baseline.roundToInt())
    }
}

internal fun weightIssue(goal: PlanGoal, cm: Double, kg: Double, targetKg: Double?): String? {
    val squareMeters = cm * cm / 10000
    if (kg !in 30.0..250.0 || kg / squareMeters !in 18.5..40.0)
        return "For this height and weight, use targets from your healthcare professional."
    if (goal == PlanGoal.Lose && kg / squareMeters < 20.0)
        return "Nouri won’t suggest a calorie deficit at this weight. Try maintenance or your own goals."
    if (targetKg != null) {
        if (!goal.changesWeight || targetKg !in 30.0..250.0 || targetKg / squareMeters !in 18.5..40.0)
            return "Outside the supported range. Skip the target or ask a healthcare professional."
        if (goal == PlanGoal.Gain && targetKg <= kg) return "Choose a weight above your current weight."
        if (goal == PlanGoal.Lose && targetKg >= kg) return "Choose a weight below your current weight."
    }
    return null
}

internal data class DailyEstimate(
    val kcal: Int, val protein: Int, val carbs: Int, val fat: Int, val waterMl: Int, val maintenanceKcal: Int,
) {
    fun targets() = mapOf(
        Metric.Energy to kcal, Metric.Protein to protein, Metric.Carbs to carbs,
        Metric.Fat to fat, Metric.Water to waterMl,
    )
}

internal enum class PlanStep {
    Welcome, Goal, Age, Sex, Height, Weight, Target, Activity, Pace, Food, Habit, Review
}

internal enum class PlanHabit(val challenge: String, val days: Int) {
    Logging("Meal days", 3), Water("Water goal", 4), Movement("Workout days", 2), Time("Photo days", 2)
}

internal data class SetupDraft(
    val goal: PlanGoal? = null,
    val age: String = "",
    val sex: PlanSex? = null,
    val cm: Double? = null,
    val kg: Double? = null,
    val target: Double? = null,
    val activity: PlanActivity? = null,
    val pace: PlanPace = PlanPace.Gentle,
    val cuisine: String = "Worldwide",
    val flags: String = "",
    val pounds: Boolean = false,
    val inches: Boolean = false,
    val ounces: Boolean = false,
    val habit: PlanHabit? = null,
    val manualFrom: PlanStep? = null,
) : java.io.Serializable {
    val estimates get() = manualFrom == null && goal != null && goal != PlanGoal.Journal
    val inputs: PlanInputs?
        get() {
            if (!estimates) return null
            return PlanInputs(goal ?: return null, age.toIntOrNull() ?: return null,
                sex ?: return null, cm ?: return null, activity ?: return null, pace)
        }

    fun estimate() = kg?.let { inputs?.estimate(it, target) }

    fun steps(): List<PlanStep> = PlanStep.entries.filter { step ->
        when (step) {
            PlanStep.Target, PlanStep.Pace -> goal?.changesWeight == true
            in PlanStep.Age..PlanStep.Activity -> goal != PlanGoal.Journal
            else -> true
        } && (manualFrom == null || step <= manualFrom || step >= PlanStep.Food)
    }

    fun applyTo(old: Profile, edits: Map<Metric, Double> = emptyMap()): Profile {
        val base = old.copy(personalized = true, cuisine = cuisine, allergies = flags.trim(),
            pounds = pounds, ounces = ounces, challenge = habit?.challenge ?: old.challenge,
            targetDays = habit?.days ?: old.targetDays,
            hydration = old.hydration || habit == PlanHabit.Water)
        val estimate = estimate() ?: return base
        val suggested = estimate.targets()
        val aim = when (goal) {
            PlanGoal.Muscle -> "Strength"
            PlanGoal.Maintain -> "Consistency"
            else -> "Nutrition"
        }
        return base.copy(
            configured = true, aim = aim, plan = inputs, targetWeight = target ?: 0.0,
            goals = old.goals.mapIndexed { i, existing ->
                val m = Metric.entries[i]
                suggested[m]?.let { edits[m] ?: it.toDouble() } ?: existing
            },
            tiles = if (goal == PlanGoal.Muscle) (listOf(Metric.Protein) + old.tiles).distinct().take(3)
                else old.tiles,
        )
    }

    companion object {
        fun start(profile: Profile, latestKg: Double?): SetupDraft {
            val plan = profile.plan
            return SetupDraft(goal = plan?.goal, age = plan?.age?.toString().orEmpty(), sex = plan?.sex,
                cm = plan?.cm, kg = latestKg?.takeIf { it in 30.0..250.0 },
                target = profile.targetWeight.takeIf { it > 0 && plan?.goal?.changesWeight == true },
                activity = plan?.activity, pace = plan?.pace ?: PlanPace.Gentle,
                cuisine = profile.cuisine, flags = profile.allergies,
                pounds = profile.pounds, inches = profile.pounds, ounces = profile.ounces)
        }
    }
}
