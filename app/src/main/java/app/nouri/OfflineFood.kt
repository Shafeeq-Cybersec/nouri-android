package app.nouri

import android.content.res.AssetManager
import android.graphics.Bitmap
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.time.LocalDate
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter

internal data class DishPrediction(val label: String, val score: Float)

internal data class DishOption(val label: String, val choices: List<Entry>)

internal data class LocalScanResult(val options: List<DishOption>, val uncertain: Boolean)

internal object OfflineFood {
    private const val SIDE = 192
    private const val CLASSES = 2024

    // AIY Food V1 is quantized RGB: 128 maps to 0 and 255 to 127/128.
    // Each output byte represents 1/256 of a probability. Class zero is background.
    internal fun rank(labels: List<String>, scores: FloatArray): List<DishPrediction> {
        require(labels.size == scores.size)
        return scores.indices
            .asSequence()
            .filter {
                it != 0 &&
                    scores[it] >= .025f &&
                    labels[it].isNotBlank() &&
                    !labels[it].startsWith("/")
            }
            .sortedByDescending { scores[it] }
            .take(3)
            .map { DishPrediction(labels[it], scores[it]) }
            .toList()
    }

    private fun prepare(image: Bitmap, fraction: Float, input: ByteBuffer) {
        val edge = (min(image.width, image.height) * fraction).roundToInt().coerceAtLeast(1)
        val crop =
            if (fraction == 0f) image
            else
                Bitmap.createBitmap(
                    image,
                    (image.width - edge) / 2,
                    (image.height - edge) / 2,
                    edge,
                    edge,
                )
        val resized = Bitmap.createScaledBitmap(crop, SIDE, SIDE, true)
        val pixels = IntArray(SIDE * SIDE)
        resized.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
        if (resized !== crop && resized !== image) resized.recycle()
        if (crop !== image) crop.recycle()
        input.clear()
        for (pixel in pixels) {
            input.put((pixel ushr 16).toByte())
            input.put((pixel ushr 8).toByte())
            input.put(pixel.toByte())
        }
        input.rewind()
    }

    suspend fun predict(assets: AssetManager, file: File): List<DishPrediction> =
        withContext(Dispatchers.Default) {
            val labels = assets.open("aiy-food-v1-en.txt").bufferedReader().use { it.readLines() }
            require(labels.size == CLASSES && labels.first() == "__background__")
            val model =
                assets.openFd("aiy-food-v1.tflite").use { descriptor ->
                    descriptor.createInputStream().use { stream ->
                        stream.channel.map(
                            FileChannel.MapMode.READ_ONLY,
                            descriptor.startOffset,
                            descriptor.declaredLength,
                        )
                    }
                }
            val image = readPhoto(file, 960) ?: throw UserIssue("Couldn’t read this photo.")
            val scores = FloatArray(CLASSES)
            try {
                Interpreter(model, Interpreter.Options().setNumThreads(2)).use { interpreter ->
                    val inTensor = interpreter.getInputTensor(0)
                    val outTensor = interpreter.getOutputTensor(0)
                    check(
                        inTensor.dataType() == DataType.UINT8 &&
                            inTensor.shape().contentEquals(intArrayOf(1, SIDE, SIDE, 3))
                    )
                    check(
                        outTensor.dataType() == DataType.UINT8 &&
                            outTensor.shape().contentEquals(intArrayOf(1, CLASSES))
                    )
                    val input =
                        ByteBuffer.allocateDirect(SIDE * SIDE * 3).order(ByteOrder.nativeOrder())
                    val output = Array(1) { ByteArray(CLASSES) }
                    // Combine the full plate with two center views. No image leaves this process.
                    for ((fraction, weight) in listOf(0f to .2f, 1f to .35f, .78f to .45f)) {
                        currentCoroutineContext().ensureActive()
                        prepare(image, fraction, input)
                        interpreter.run(input, output)
                        for (i in scores.indices) scores[i] +=
                            weight * (output[0][i].toInt() and 255) / 256f
                    }
                }
            } finally {
                image.recycle()
            }
            rank(labels, scores)
        }

    suspend fun recognize(book: Journal, photo: Entry): LocalScanResult {
        val assets = book.getApplication<android.app.Application>().assets
        val region = book.profile.cuisine
        val predictions = predict(assets, book.image(photo))
        val index = FoodLibrary.get(book)
        return withContext(Dispatchers.Default) {
            val best = predictions.firstOrNull()?.score ?: 0f
            val second = predictions.getOrNull(1)?.score ?: 0f
            val options =
                predictions.map {
                    DishOption(
                        it.label,
                        index.dishMatches(it.label, region, photo.day, photo.group),
                    )
                }
            LocalScanResult(options, best < .32f || best - second < .15f)
        }
    }
}

// Always present database matches for confirmation. A dish label is never a weight estimate.
internal fun FoodIndex.dishMatches(
    label: String,
    region: String,
    day: LocalDate,
    group: String,
): List<Entry> {
    val query =
        when (val key = searchKey(label)) {
            "hyderabadi biryani" -> "biryani"
            "pilaf" -> "rice pilaf"
            "dal makhani",
            "dal bhat" -> "dal"
            "aloo paratha",
            "mughlai paratha" -> "paratha"
            "pancake" -> "pancakes"
            "crêpe" -> "crepe"
            "french fries" -> "french fried potatoes"
            "omelette" -> "omelet"
            else -> key
        }
    if (query.isBlank()) return emptyList()
    val words = query.split(" ")
    val rows =
        find(query, region, false, 35)
            .filter { row ->
                words.all { word -> row.name.split(' ').any { it == word || it == word + "s" } }
            }
            .sortedBy { row ->
                when {
                    row.name == query -> 0
                    row.name.startsWith("$query ") -> 1
                    else -> 2
                }
            }
            .map { it.entry(day, group) }
            .filter { it.grams in .01..10000.0 && it.has(Metric.Energy) && macros.all(it::has) }
            .distinctBy { it.label }
    return if (rows.firstOrNull()?.let { searchKey(it.label) == query } == true) rows.take(1)
    else rows.take(3)
}
