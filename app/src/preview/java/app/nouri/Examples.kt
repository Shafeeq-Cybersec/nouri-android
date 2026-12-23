package app.nouri

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import java.time.ZoneId
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PreviewExamples() {
    val b = journal
    // An in-progress session is independent of the sample meals and scheduled routines.
    fun canLoad() = b.date == b.today && b.entries.all { it.kind == Kind.Training }
    if (b.busy.isNotEmpty() || b.date != b.today || b.dayRows.any { it.kind == Kind.Meal }) return
    fun load(sharing: Boolean) {
        val today = b.today
        b.task("Preparing examples") {
            val ctx = b.getApplication<android.app.Application>()
            val photos = withContext(Dispatchers.IO) {
                val keys = if (sharing) listOf("oats", "poke", "salad") else listOf("oats", "poke", "avocado")
                keys.map { key ->
                    val image = File(b.archive.images, "${UUID.randomUUID()}.jpg")
                    if (sharing) {
                        val photo = ctx.assets.open("sample_$key.png").use { android.graphics.BitmapFactory.decodeStream(it) }
                        image.outputStream().use { check(photo.compress(android.graphics.Bitmap.CompressFormat.JPEG, 93, it)) }
                        photo.recycle()
                    } else ctx.assets.open("$key.jpg").use { input -> image.outputStream().use { input.copyTo(it) } }
                    image.name
                }
            }
            if (today != b.date || today != b.today || b.dayRows.any { it.kind == Kind.Meal } || (!sharing && !canLoad())) {
                withContext(Dispatchers.IO) { photos.forEach { File(b.archive.images, it).delete() } }
                return@task
            }
            fun time(h: Int, m: Int) = today.atTime(h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val oats = Entry(Kind.Meal, today, "Blueberry oats", 1.0, listOf(420.0, 24.0, 58.0, 10.0),
                "Breakfast", photo = photos[0], started = time(8, 15))
            val lunch = portionMeal(Entry(Kind.Meal, today, "Salmon poke bowl", group = "Lunch",
                photo = photos[1], started = time(12, 48)), listOf(
                    Portion("Atlantic salmon", 180.0, listOf(370.0, 42.0, 0.0, 22.0)),
                    Portion("Sushi rice", 220.0, listOf(286.0, 6.0, 62.0, 0.0)),
                    Portion("Edamame", 80.0, listOf(98.0, 9.0, 8.0, 4.0)),
                    Portion("Vegetables & sauce", 115.0, listOf(86.0, 1.0, 24.0, 0.0)),
                ), 1.0, 1.0)
            val dinner = Entry(Kind.Meal, today.minusDays(1), "Avocado poke", 1.0,
                listOf(625.0, 38.0, 72.0, 21.0), "Dinner", photo = photos[2])
            val earlier = listOf(
                listOf(1850.0, 95.0, 202.0, 63.0), listOf(2090.0, 126.0, 247.0, 66.0),
                listOf(2410.0, 130.0, 220.0, 93.0), listOf(2170.0, 113.0, 265.0, 58.0),
                listOf(2330.0, 146.0, 229.0, 91.0), listOf(1265.0, 82.0, 146.0, 35.0)
            ).mapIndexed { i, facts ->
                Entry(Kind.Meal, today.minusDays(6L - i), "Earlier meals", nutrients = facts, group = "Lunch")
            }
            fun plan(name: String, offset: Long, minutes: Int, vararg moves: String) = Entry(Kind.Routine, today,
                name, amount = minutes.toDouble(), group = dayCode(listOf(today.plusDays(offset).dayOfWeek.value)), lifts = moves.map { Lift(it) })
            val rows = if (sharing) buildList {
                add(oats)
                add(lunch)
                add(Entry(Kind.Meal, today, "Chickpea salad", 1.0, listOf(540.0, 28.0, 53.0, 24.0),
                    "Snack", photo = photos[2], started = time(16, 30)))
                if (b.dayRows.none { it.kind == Kind.Water }) add(Entry(Kind.Water, today, amount = 1500.0))
            } else earlier + listOf(oats, lunch, dinner, Entry(Kind.Water, today, amount = 1250.0),
                plan("Upper body", 0, 45, "Bench press", "Row", "Pull-up", "Hammer curl", "Shoulder press", "Triceps extension"),
                plan("Lower body", 1, 40, "Squat", "Lunge", "Leg press", "Calf raise", "Hip thrust"),
                plan("Full body", 3, 55, "Squat", "Pull-up", "Deadlift", "Push-up", "Row", "Lunge", "Plank", "Bridge"))
            val previous = b.profile
            val sample = if (previous.goals == Profile().goals) previous.copy(
                goals = listOf(2250.0, 140.0, 250.0, 77.0) + previous.goals.drop(4)
            ) else previous
            if (sample != previous) b.configure(sample)
            b.commit(rows)
            b.message(if (sharing) "Sharing examples loaded" else "Sample week loaded") {
                b.commit(emptyList(), rows)
                if (b.profile == sample && sample != previous) b.configure(previous)
            }
        }
    }
    if (canLoad()) {
        Action("Load sample day", Icons.Rounded.AutoAwesome, Modifier.fillMaxWidth(), false) { load(false) }
        androidx.compose.foundation.layout.Spacer(Modifier.height(7.dp))
    }
    Action("Load sharing examples", Icons.Rounded.PhotoLibrary, Modifier.fillMaxWidth(), false) { load(true) }
}
