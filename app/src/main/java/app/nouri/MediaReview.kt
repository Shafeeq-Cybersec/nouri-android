package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Attachment(val linked: List<Entry>, val bytes: Long)

internal fun summarizePhotos(folder: File, entries: List<Entry>) =
    entries
        .filter { it.photo.isNotBlank() }
        .groupBy { it.photo }
        .map { (name, links) -> Attachment(links, File(folder, name).length()) }
        .sortedByDescending { it.bytes }

private fun Long.fileSize() =
    if (this < 1024L * 1024) "${(this/1024.0).pretty()} KB" else "${(this/1048576.0).pretty()} MB"

@Composable
fun PhotoStorage() {
    val b = journal
    val rows = b.entries
    val stats by
        produceState<List<Attachment>?>(null, rows) {
            value = withContext(Dispatchers.IO) { summarizePhotos(b.archive.images, rows) }
        }
    SheetTop("Photo storage")
    val photos = stats
    if (photos == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        return
    }
    Glass(Modifier.fillMaxWidth(), tint = readable(sky)) {
        Txt(photos.sumOf { it.bytes }.fileSize(), 31, ink, bold)
        Txt("${photos.size} files  ·  ${photos.sumOf{it.linked.size}} attachments", 15, muted, semi)
        val missing = photos.count { it.bytes == 0L }
        if (missing > 0) Txt("$missing unavailable", 15, readable(gold), semi)
    }
    if (photos.isEmpty()) {
        Hint("Your diary and exercise photos will appear here.")
        Action("Open photo diary", Icons.Rounded.PhotoCamera, Modifier.fillMaxWidth()) {
            b.open(Panel.Photos)
        }
        return
    }
    Hint(
        "Largest first. Shared photos count once. Removing a photo keeps your logged values. Unlinked files are cleared the next time Nouri starts."
    )
    var limit by remember { mutableIntStateOf(15) }
    var focus by rememberSaveable { mutableStateOf("") }
    var remove by rememberSaveable { mutableStateOf("") }
    var viewer by rememberSaveable { mutableStateOf("") }
    rows.find { it.id == viewer }?.let { PhotoViewer(it) { viewer = "" } }
    photos.take(limit).forEach { info ->
        val row = info.linked.first()
        Glass(Modifier.fillMaxWidth(), padding = 12) {
            Row(
                Modifier.fillMaxWidth().clickable {
                    focus = if (focus == row.photo) "" else row.photo
                    remove = ""
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (info.bytes > 0) Thumbnail(row, 53)
                else Glyph(Icons.Rounded.BrokenImage, readable(gold))
                Column(Modifier.weight(1f)) {
                    Txt(row.label, 16, ink, semi)
                    Txt("${info.bytes.fileSize()}  ·  ${info.linked.size} linked", 14, muted)
                }
                Icon(
                    if (focus == row.photo) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    "Review",
                    tint = accent,
                )
            }
            if (focus == row.photo) {
                if (info.bytes > 0) Link("View or export photo") { viewer = row.id }
                info.linked.forEach { link ->
                    HorizontalDivider(color = muted.copy(alpha = .25f))
                    Txt(
                        "${link.label}  ·  ${link.kind}  ·  ${link.day.format(shortDate)}",
                        14,
                        ink,
                        semi,
                        Modifier.padding(top = 10.dp),
                    )
                    when {
                        link.kind == Kind.Photo -> Link("Review diary entry") { b.edit(link) }
                        remove == link.id -> {
                            Hint("Remove the photo from this entry?")
                            Row {
                                Link("Keep") { remove = "" }
                                Link("Remove photo", readable(rose)) {
                                    b.entries
                                        .firstOrNull { it.id == link.id && it.photo == row.photo }
                                        ?.let { b.save(it.copy(photo = ""), "Photo removed") }
                                }
                            }
                        }
                        else -> Link("Unlink photo", readable(rose)) { remove = link.id }
                    }
                }
            }
        }
    }
    if (photos.size > limit) Link("More files") { limit += 15 }
}
