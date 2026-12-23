package app.nouri

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream
import java.util.UUID

private const val instagram = "com.instagram.android"

// Only a newly rendered image crosses the app boundary, never a diary photo or its metadata.
internal fun storyShareIntent(uri: Uri, instagramOnly: Boolean = false, metaId: String = ""): Intent {
    val direct = instagramOnly && metaId.matches(Regex("[1-9][0-9]{4,24}"))
    return Intent(if (direct) "com.instagram.share.ADD_TO_STORY" else Intent.ACTION_SEND).apply {
        if (instagramOnly) setPackage(instagram)
        if (direct) {
            setDataAndType(uri, "image/png")
            putExtra("source_application", metaId)
        } else {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
        }
        clipData = ClipData.newRawUri("Nouri", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

internal fun Context.sendStory(uri: Uri, toInstagram: Boolean, story: Boolean): Boolean {
    if (toInstagram && story) {
        val id = getString(R.string.nouri_meta_id)
        val direct = storyShareIntent(uri, true, id)
        if (direct.action != Intent.ACTION_SEND && direct.resolveActivity(packageManager) != null &&
            runCatching { startActivity(direct) }.isSuccess) return true
    }
    val send = storyShareIntent(uri, toInstagram)
    if (toInstagram && send.resolveActivity(packageManager) == null) return false
    return runCatching {
        startActivity(Intent.createChooser(send, if (toInstagram) "Share on Instagram" else "Share image"))
    }.isSuccess
}

internal fun Bitmap.writeStory(output: OutputStream?) {
    requireNotNull(output).use { check(compress(Bitmap.CompressFormat.PNG, 100, it)) }
}

internal fun Context.stickerClip(uri: Uri): ClipData = ClipData.newUri(contentResolver, "Nutrition sticker", uri)

internal fun Context.prepareStory(picture: Bitmap): Uri {
    val folder = File(cacheDir, "camera/stories").apply { mkdirs() }
    val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
    folder.listFiles()?.filter { it.isFile && it.extension == "png" && it.lastModified() < cutoff }
        ?.forEach { it.delete() }
    val target = File(folder, "Nouri-${UUID.randomUUID()}.png")
    try {
        picture.writeStory(target.outputStream())
        return FileProvider.getUriForFile(this, "$packageName.capture", target)
    } catch (e: Exception) {
        target.delete()
        throw e
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
internal fun Context.saveStoryToPhotos(picture: Bitmap, name: String): Uri {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Nouri")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = requireNotNull(contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
    try {
        picture.writeStory(contentResolver.openOutputStream(uri))
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        check(contentResolver.update(uri, values, null, null) == 1)
        return uri
    } catch (e: Exception) {
        contentResolver.delete(uri, null, null)
        throw e
    }
}

internal fun Context.readStoryPhoto(uri: Uri): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val size = info.size
        val side = maxOf(size.height, size.width)
        if (side > 2160) decoder.setTargetSize(
            (size.width * 2160L / side).toInt().coerceAtLeast(1),
            (size.height * 2160L / side).toInt().coerceAtLeast(1),
        )
    }
