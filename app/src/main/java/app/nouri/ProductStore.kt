package app.nouri

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import org.json.JSONObject

internal data class ProductMatch(val packet: Packet, val cached: Boolean)

private fun JSONObject.clean(key: String) =
    optString(key).trim().takeUnless { it == "null" }.orEmpty().take(5000)

internal fun decodePacket(code: String, json: JSONObject): Packet {
    val p = json.optJSONObject("product") ?: throw UserIssue("No product found for this barcode.")
    val returned = json.clean("code").ifBlank { p.clean("code") }
    if (retailCode(code) == null || retailCode(returned)?.padStart(14,'0') != code.padStart(14,'0'))
        throw UserIssue("The returned barcode did not match. Scan again.")
    val name = p.clean("product_name").ifBlank { p.clean("product_name_en") }.take(180)
    if (name.isBlank()) throw UserIssue("This listing has no product name. Check the packet.")
    val facts = p.optJSONObject("nutriments") ?: JSONObject()
    val known = mutableSetOf<Int>()
    val values = productNutrition(facts, known, allowMissingEnergy = true)
    val quantity = p.clean("quantity")
    val pack = packAmount(quantity) ?: if (quantity.isBlank() || quantity.toDoubleOrNull() != null)
        packAmount(p.clean("product_quantity") + " " + p.clean("product_quantity_unit")) else null
    val serving = packAmount(p.clean("serving_size"))?.takeIf {
        pack == null || (pack.unit == it.unit && it.value <= pack.value)
    }
    val fields = productOptions.mapNotNull { key ->
        p.clean(key).takeIf { it.isNotBlank() }?.let { key to it }
    }.toMap()
    return Packet(code, name, p.clean("brands").take(100), pack, serving, values,
        known, p.clean("image_front_small_url"), fields)
}

// Only successful public catalogue responses and bounded thumbnails go into
// the evictable app cache. No camera frames, diary content or private keys.
internal class ProductStore(context: Context) {
    private val dir = File(context.cacheDir, "barcode-products")
    private fun jsonFile(code: String): File {
        require(retailCode(code) != null)
        return File(dir, "$code.json")
    }
    private fun thumb(code: String) = File(dir, "$code.jpg")
    private fun purge() {
        val now = System.currentTimeMillis()
        val files = dir.listFiles().orEmpty().filter { it.extension == "json" }.sortedByDescending { it.lastModified() }
        files.forEachIndexed { i, f ->
            if (i >= 80 || now - f.lastModified() !in 0L..30 * DAY_MS) {
                f.delete()
                thumb(f.nameWithoutExtension).delete()
            }
        }
    }
    fun clear() {
        dir.listFiles().orEmpty().filter { it.isFile }.forEach { it.delete() }
    }

    suspend fun find(code: String, profile: Profile, refresh: Boolean = false,
        fetch: suspend (String) -> JSONObject = { request(it) }): ProductMatch = withContext(Dispatchers.IO) {
        val file = jsonFile(code)
        purge()
        if (!refresh && file.isFile && file.length() in 1L..512_000L) {
            val hit = runCatching { decodePacket(code, JSONObject(file.readText())) }.getOrNull()
            if (hit != null) return@withContext ProductMatch(hit, true)
        }
        val fields = (listOf("code", "product_name", "product_name_en", "brands", "quantity",
            "product_quantity", "product_quantity_unit", "serving_size", "image_front_small_url", "nutriments") +
            profile.productFields).distinct().joinToString(",")
        val json = fetch("https://world.openfoodfacts.org/api/v2/product/$code.json?fields=$fields")
        ensureActive()
        val product = decodePacket(code, json)
        runCatching {
            dir.mkdirs()
            val value = json.toString().toByteArray()
            if (value.size <= 512_000) {
                val atomic = android.util.AtomicFile(file)
                val stream = atomic.startWrite()
                try { stream.write(value); atomic.finishWrite(stream) }
                catch (e: Exception) { atomic.failWrite(stream); throw e }
                thumb(code).delete()
                purge()
            }
        }
        ProductMatch(product, false)
    }

    suspend fun image(packet: Packet): Bitmap? = withContext(Dispatchers.IO) {
        if (packet.image.isBlank() || retailCode(packet.code) == null) return@withContext null
        val file = thumb(packet.code)
        try {
            if (file.isFile && file.length() in 1L..500_000L)
                BitmapFactory.decodeFile(file.path)?.let { return@withContext it }
            val url = URL(packet.image)
            if (url.protocol != "https" || url.host != "images.openfoodfacts.org" ||
                url.userInfo != null || url.port !in listOf(-1,443) || !url.path.startsWith("/images/products/"))
                return@withContext null
            val c = url.openConnection() as HttpsURLConnection
            val bytes = try {
                c.instanceFollowRedirects = false
                c.useCaches = false
                c.setRequestProperty("User-Agent", "NouriAndroid/${BuildConfig.VERSION_NAME} (app.nouri.journal)")
                c.connectTimeout = 5000
                c.readTimeout = 6000
                if (c.responseCode != 200) return@withContext null
                c.inputStream.use { stream ->
                    val result = java.io.ByteArrayOutputStream()
                    val block = ByteArray(8192)
                    while (true) {
                        val count = stream.read(block)
                        if (count <= 0) break
                        if (result.size() + count > 500_000) return@withContext null
                        result.write(block, 0, count)
                    }
                    result.toByteArray()
                }
            } finally { c.disconnect() }
            ensureActive()
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (opts.outWidth !in 1..1200 || opts.outHeight !in 1..1200) return@withContext null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also {
                if (jsonFile(packet.code).isFile) runCatching { file.writeBytes(bytes) }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
    }
}
