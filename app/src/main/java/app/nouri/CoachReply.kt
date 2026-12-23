package app.nouri

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.*
import org.commonmark.parser.Parser

/** A view of the original response, independent of today's diary and the connected provider. */
internal sealed interface ReplyBlock

internal enum class ReplyStyle {
    Body,
    Heading,
    Quote,
    Code,
}

internal data class ReplyLine(
    val body: AnnotatedString,
    val style: ReplyStyle = ReplyStyle.Body,
    val marker: String = "",
    val depth: Int = 0,
) : ReplyBlock

internal data object ReplyDivider : ReplyBlock

internal data class ReplyTable(val rows: List<List<AnnotatedString>>) : ReplyBlock

internal data class ReplyGoal(
    val metric: Metric,
    val label: String,
    val value: String,
    val goal: String,
    val detail: String,
    val fraction: Float,
)

internal data class ReplyGoals(val rows: List<ReplyGoal>, val note: ReplyLine?) : ReplyBlock

internal data class FormattedReply(val blocks: List<ReplyBlock>, val plain: String)

private val markdown by lazy {
    Parser.builder().extensions(listOf(TablesExtension.create())).build()
}

private fun Node.children() = generateSequence(firstChild) { it.next }

private fun AnnotatedString.Builder.appendNode(node: Node, depth: Int) {
    require(depth < 48)
    fun content() {
        node.children().forEach { appendNode(it, depth + 1) }
    }
    when (node) {
        is Text -> append(node.literal)
        is StrongEmphasis -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { content() }
        is Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { content() }
        is Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(node.literal) }
        is HardLineBreak,
        is SoftLineBreak -> append('\n')
        // Provider output is untrusted. Display the words without fetching URLs or running HTML.
        is Image -> {
            if (node.firstChild == null) append("[Image]") else content()
        }
        is Link -> {
            content()
            val url = node.destination
            if (
                url != (node.firstChild as? Text)?.literal &&
                    (url.startsWith("https://") || url.startsWith("http://"))
            )
                append(" ($url)")
        }
        is HtmlInline ->
            if (node.literal.lowercase() in listOf("<br>", "<br/>", "<br />")) append('\n')
            else append(node.literal)
        else -> content()
    }
}

private fun Node.rich() = buildAnnotatedString { appendNode(this@rich, 0) }

private fun MutableList<ReplyBlock>.visit(
    item: Node,
    depth: Int = 0,
    marker: String = "",
    quoted: Boolean = false,
) {
    require(depth < 32 && size < 1024)
    when (item) {
        is ListBlock -> {
            val start = (item as? OrderedList)?.markerStartNumber
            item.children().forEachIndexed { index, li ->
                li.children().forEachIndexed { part, child ->
                    val prefix =
                        when {
                            part > 0 -> ""
                            start == null -> "•"
                            else -> "${start + index}."
                        }
                    visit(child, depth + 1, prefix, quoted)
                }
            }
        }
        is BlockQuote -> item.children().forEach { visit(it, depth + 1, marker, true) }
        is ThematicBreak -> add(ReplyDivider)
        is TableBlock -> {
            var count = 0
            val rows =
                item
                    .children()
                    .flatMap { it.children() }
                    .map { row ->
                        val cells = row.children().map { it.rich() }.toList()
                        count += cells.size
                        require(cells.size <= 24 && count <= 512)
                        cells
                    }
                    .toList()
            if (rows.isNotEmpty()) add(ReplyTable(rows))
        }
        else -> {
            val literal =
                when (item) {
                    is FencedCodeBlock -> item.literal
                    is IndentedCodeBlock -> item.literal
                    is HtmlBlock -> item.literal
                    else -> null
                }
            val style =
                when {
                    literal != null -> ReplyStyle.Code
                    item is Heading -> ReplyStyle.Heading
                    quoted -> ReplyStyle.Quote
                    else -> ReplyStyle.Body
                }
            val body = literal?.let { AnnotatedString(it.trimEnd()) } ?: item.rich()
            if (style == ReplyStyle.Body && marker.isEmpty() && '\n' in body) {
                // Some providers send the same list with soft line breaks and no bullet markers.
                val lines = mutableListOf<ReplyLine>()
                var start = 0
                for (end in 0..body.length) {
                    if (end == body.length || body[end] == '\n') {
                        lines.add(ReplyLine(body.subSequence(start, end)))
                        start = end + 1
                    }
                }
                if (lines.size in 2..32 && lines.all { it.asGoal() != null }) {
                    addAll(lines)
                    return
                }
            }
            if (body.isNotBlank()) add(ReplyLine(body, style, marker, depth))
        }
    }
}

// Only turn unambiguous pairs in the same units into progress bars. All other text stays readable.
private const val amount = """(?:\d{1,3}(?:,\d{3})+|\d{1,9})(?:\.\d{1,6})?"""
private val goalPattern =
    Regex(
        """^([a-z ]{1,28}):\s*($amount)\s*([a-z]*)\s*(?:/|\bof\b)\s*($amount)\s*([a-z]+)(?:\s+(.+))?$""",
        RegexOption.IGNORE_CASE,
    )
private val footnote = Regex("""^(?:fiber|fibre|sugar|sodium):\s+""", RegexOption.IGNORE_CASE)

private fun ReplyBlock.asGoal(): ReplyGoal? {
    if (this !is ReplyLine || style != ReplyStyle.Body || depth > 1 || marker !in listOf("", "•"))
        return null
    val text = body.text.trim()
    if (text.length > 180) return null
    val (label, now, leftUnit, target, unit, suffix) =
        goalPattern.matchEntire(text)?.destructured ?: return null
    if (leftUnit.isNotEmpty() && !leftUnit.equals(unit, true)) return null
    val m =
        when (label.lowercase()) {
            "calories",
            "energy" -> Metric.Energy
            "protein" -> Metric.Protein
            "carbs",
            "carbohydrates" -> Metric.Carbs
            "fat",
            "fats",
            "total fat" -> Metric.Fat
            "water",
            "hydration" -> Metric.Water
            "fiber",
            "fibre" -> Metric.Fiber
            "sugar" -> Metric.Sugar
            "sodium" -> Metric.Sodium
            else -> return null
        }
    val units =
        when (m) {
            Metric.Energy -> listOf("kcal", "cal", "kj")
            Metric.Water -> listOf("ml", "l", "oz")
            else -> listOf("g", "mg")
        }
    if (unit.lowercase() !in units) return null
    val current = now.replace(",", "").toDoubleOrNull() ?: return null
    val limit = target.replace(",", "").toDoubleOrNull() ?: return null
    if (limit <= 0 || !limit.isFinite() || !current.isFinite()) return null
    return ReplyGoal(
        m,
        label,
        now,
        "$target $unit",
        suffix.removeSurrounding("(", ")"),
        (current / limit).coerceIn(0.0, 1.0).toFloat(),
    )
}

private fun groupGoals(input: List<ReplyBlock>): List<ReplyBlock> = buildList {
    var i = 0
    while (i < input.size) {
        val first = input[i].asGoal()
        if (first == null) {
            add(input[i++])
            continue
        }
        val goals = mutableListOf(first)
        i++
        while (i < input.size) {
            val next = input[i].asGoal() ?: break
            goals.add(next)
            i++
        }
        val extra =
            (input.getOrNull(i) as? ReplyLine)?.takeIf {
                it.style == ReplyStyle.Body &&
                    it.depth == 1 &&
                    it.marker == "•" &&
                    footnote.containsMatchIn(it.body.text) &&
                    it.body.length <= 180
            }
        if (extra != null) i++
        add(ReplyGoals(goals, extra))
    }
}

internal fun formatCoachReply(raw: String): FormattedReply {
    if (raw.isBlank()) return FormattedReply(emptyList(), "")
    fun fallback() = FormattedReply(listOf(ReplyLine(AnnotatedString(raw))), raw)
    if (raw.length > 64000) return fallback()
    return try {
        val blocks = buildList { markdown.parse(raw).children().forEach { visit(it) } }
        val plain =
            blocks
                .joinToString("\n") {
                    when (it) {
                        is ReplyLine ->
                            if (it.marker.isEmpty()) it.body.text
                            else "${it.marker} ${it.body.text}"
                        is ReplyTable ->
                            it.rows.joinToString("\n") { row -> row.joinToString(" · ") }
                        else -> ""
                    }
                }
                .trim()
        if (plain.isEmpty()) fallback() else FormattedReply(groupGoals(blocks), plain)
    } catch (_: Exception) {
        fallback()
    }
}
