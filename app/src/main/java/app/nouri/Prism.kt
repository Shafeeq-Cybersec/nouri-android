package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*

val swatches =
    listOf(
            0xFFBDFF00,
            0xFF8EADFF,
            0xFFFF94C2,
            0xFF86F1C0,
            0xFFC5F46B,
            0xFFFFB367,
            0xFF8CDDFD,
            0xFFFF817E,
            0xFFE59DFB,
            0xFFFFD566,
            0xFFB7C7DF,
            0xFF6DEBDF,
            0xFF96DD70,
            0xFFEEC89F,
            0xFFFF8C65,
            0xFFAAA6FF,
            0xFF7FCCFF,
            0xFFD0EAA1,
            0xFFE5E3FA,
            0xFFB9A1FF, // New default. Preserve all existing palette indices.
        )
        .map { Color(it) }
val mint = Color(0xFF60E1B2)
val sky = Color(0xFF65BEFF)
val gold = Color(0xFFFFAB65)
val rose = Color(0xFFFF849F)
val accent: Color
    @Composable get() = MaterialTheme.colorScheme.primary
val ink: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface
val muted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val base: Color
    @Composable get() = MaterialTheme.colorScheme.background
val tile: Color
    @Composable get() = MaterialTheme.colorScheme.surface
val dark: Boolean
    @Composable get() = base.luminance() < 0.4f
internal val inter = FontFamily(
    Font(R.font.inter_400), Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_600, FontWeight.SemiBold), Font(R.font.inter_700, FontWeight.Bold)
)
internal val numbers = FontFamily(
    Font(R.font.dmsans_600, FontWeight.SemiBold), Font(R.font.dmsans_700, FontWeight.Bold)
)
val bold = FontWeight.Bold
val semi = FontWeight.SemiBold

fun Color.deep(): Color {
    // Keep light-mode text legible on tinted white surfaces, including lime and yellow.
    var result = lerp(this, Color(0xFF101022), .40f)
    while (result.luminance() > .126f) result = lerp(result, Color.Black, .08f)
    return result
}

@Composable fun readable(c: Color) = if (dark) c else c.deep()

@Composable
fun Metric.hue() =
    when (this) {
        Metric.Energy -> accent
        Metric.Protein -> if (dark) mint else Color(0xFF08835E)
        Metric.Training -> readable(mint)
        Metric.Carbs,
        Metric.Water -> if (dark) sky else Color(0xFF096BB8)
        Metric.Fat -> if (dark) gold else Color(0xFFB5570C)
        Metric.Steps -> readable(gold)
        else -> readable(rose)
    }

@Composable
fun Prism(content: @Composable () -> Unit) {
    val p = journal.profile
    val isNight =
        when (p.style) {
            "Light" -> false
            "System" -> isSystemInDarkTheme()
            else -> true
        }
    val c = swatches[p.accent]
    val scheme =
        if (isNight)
            darkColorScheme(
                primary = c,
                background = Color(0xFF08080B),
                surface = Color(0xFF1C1C1F),
                onSurface = Color(0xFFF9F9FC),
                onSurfaceVariant = Color(0xFFADADB8),
                onPrimary = Color(0xFF101210),
                surfaceContainer = Color(0xFF2B2B30),
            )
        else
            lightColorScheme(
                primary = if (p.accent == 19) Color(0xFF6542D6) else c.deep(),
                background = Color(0xFFF3F3F8),
                surface = Color.White,
                onSurface = Color(0xFF15151A),
                onSurfaceVariant = Color(0xFF686873),
            )
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun Txt(s: String, modifier: Modifier = Modifier, color: Color = ink, weight: FontWeight = FontWeight.Normal,
        center: Boolean = false, fit: Boolean = false) =
    Txt(s, 15, color, weight, modifier, center, fit)

@Composable
fun Txt(s: String, size: Int, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal,
        center: Boolean = false, fit: Boolean = false) =
    Txt(s, size, ink, weight, modifier, center, fit)

@Composable
fun Txt(s: String, size: Int, color: Color, modifier: Modifier = Modifier, center: Boolean = false, fit: Boolean = false) =
    Txt(s, size, color, FontWeight.Normal, modifier, center, fit)

@Composable
fun Txt(
    s: String,
    size: Int,
    color: Color,
    weight: FontWeight,
    modifier: Modifier = Modifier,
    center: Boolean = false,
    fit: Boolean = false,
) {
    Text(
        s,
        modifier,
        color,
        fontSize = size.sp,
        fontWeight = weight,
        fontFamily = if (weight >= semi && s.firstOrNull()?.isDigit() == true) numbers else inter,
        lineHeight = (size * 1.24f).sp,
        letterSpacing = (if (size >= 28) -0.9 else if (size >= 17) -0.35 else -0.1).sp,
        textAlign = if (center) TextAlign.Center else TextAlign.Start,
        maxLines = if (fit) 1 else Int.MAX_VALUE,
        autoSize =
            if (fit)
                TextAutoSize.StepBased(
                    minFontSize = (size * 0.63f).coerceAtLeast(9f).sp,
                    maxFontSize = size.sp,
                    stepSize = 0.5.sp,
                )
            else null,
    )
}

@Composable
fun Modifier.halo(c: Color = accent, strength: Float = 0.2f): Modifier = drawBehind {
    drawCircle(
        Brush.radialGradient(
            listOf(c.copy(alpha = strength), Color.Transparent),
            center,
            size.maxDimension * 0.8f,
        ),
        size.maxDimension * 0.8f,
    )
}

@Composable
fun Glass(
    modifier: Modifier = Modifier,
    radius: Int = 25,
    padding: Int = 16,
    tint: Color = Color.Transparent,
    onTap: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.clip(RoundedCornerShape(radius.dp))
            .background(if (tint == Color.Transparent) tile else lerp(tile, tint, .04f))
            .then(if (onTap != null) Modifier.clickable(onClick = onTap) else Modifier)
            .padding(padding.dp),
        content = content,
    )
}

@Composable
fun Glyph(icon: ImageVector, color: Color = accent, size: Int = 38, desc: String? = null) {
    Box(Modifier.size(size.dp).background(color.copy(alpha = .13f), RoundedCornerShape((size * .3f).dp)),
        contentAlignment = Alignment.Center) {
        Icon(icon, desc, Modifier.size((size * .62f).dp), tint = color)
    }
}

@Composable
fun Orb(
    icon: ImageVector,
    label: String,
    size: Int = 46,
    main: Boolean = false,
    tint: Color = accent,
    tag: String = label,
    onTap: () -> Unit,
) {
    Box(
        Modifier.size(size.coerceAtLeast(48).dp).testTag(tag)
            .clip(CircleShape)
            .background(if (main) accent else ink.copy(alpha = .065f))
            .clickable(role = Role.Button, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(24.dp), tint = if (main) (if (dark) buttonInk else Color.White) else tint)
    }
}

private val buttonInk = Color(0xFF101210)

@Composable
fun Action(text: String, modifier: Modifier = Modifier, primary: Boolean = true,
           enabled: Boolean = true, onTap: () -> Unit) =
    Action(text, null, modifier, primary, enabled, onTap)

@Composable
fun Action(
    text: String,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    onTap: () -> Unit,
) {
    val shape = RoundedCornerShape(27.dp)
    val fill = when {
        !primary -> SolidColor(ink.copy(alpha = .08f))
        journal.profile.accent == 19 -> Brush.horizontalGradient(listOf(Color(0xFFC7AEFF), Color(0xFFA78BFF)))
        else -> SolidColor(swatches[journal.profile.accent])
    }
    Row(
        modifier.heightIn(min = 52.dp)
            .alpha(if (enabled) 1f else .55f)
            .clip(shape)
            .background(fill)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onTap,
            )
            .padding(vertical = 10.dp, horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null)
            Icon(icon, null, Modifier.size(20.dp), tint = if (primary) buttonInk else accent)
        Txt(
            text,
            16,
            if (primary) buttonInk else ink,
            semi,
            Modifier.weight(1f, fill = false),
            center = true,
            fit = text.length <= 12 && !text.contains(" "),
        )
    }
}

@Composable
fun Link(text: String, color: Color = accent, click: () -> Unit) {
    Txt(
        text,
        14,
        color,
        semi,
        Modifier.clip(RoundedCornerShape(12.dp))
            .clickable(onClick = click)
            .defaultMinSize(minHeight = 48.dp, minWidth = 48.dp)
            .padding(horizontal = 6.dp, vertical = 14.dp),
    )
}

@Composable
fun Cell(
    icon: ImageVector,
    label: String,
    desc: String = "",
    color: Color = accent,
    detail: String = "",
    tap: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .then(if (tap != null) Modifier.clickable(onClick = tap) else Modifier)
            .padding(vertical = 7.dp, horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Glyph(icon, color, 36)
        Column(Modifier.weight(1f)) {
            Txt(label, 16, ink, semi)
            if (desc.isNotBlank()) Txt(desc, 13, muted)
            if (detail.isNotBlank()) Txt(detail, 14, color, semi)
        }
        if (tap != null) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = muted)
    }
}

@Composable
fun nutrientRows(items: List<Metric>): List<List<Metric>> {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val width = windowDp.width.value
    if (fontScale > 1.18f || width < 340) return items.map { listOf(it) }
    return items.chunked(2).flatMap { pair ->
        if (pair.any { it.title.length + it.unit.length > 13 }) pair.map { listOf(it) }
        else listOf(pair)
    }
}

@Composable
fun Field(caption: String, value: String, modifier: Modifier = Modifier, hidden: Boolean = false,
          lines: Int = 1, edit: (String) -> Unit) =
    Field(caption, value, false, modifier, hidden, lines, edit)

@Composable
fun Field(
    caption: String,
    value: String,
    number: Boolean,
    modifier: Modifier = Modifier,
    hidden: Boolean = false,
    lines: Int = 1,
    edit: (String) -> Unit,
) {
    OutlinedTextField(
        value,
        { raw ->
            if (!number || raw.matches(Regex("\\d{0,6}([.,]\\d{0,6})?"))) edit(raw.take(2000))
        },
        modifier.fillMaxWidth(),
        label = { Text(caption) },
        singleLine = lines == 1,
        minLines = lines,
        shape = RoundedCornerShape(15.dp),
        visualTransformation =
            if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            KeyboardOptions(
                keyboardType =
                    if (number) KeyboardType.Decimal
                    else if (hidden) KeyboardType.Password else KeyboardType.Text
            ),
        colors =
            OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = Color.Transparent,
                unfocusedContainerColor = ink.copy(alpha = .058f),
                focusedContainerColor = accent.copy(alpha = .06f),
                focusedBorderColor = accent.copy(alpha = .72f),
                unfocusedLabelColor = muted,
            ),
    )
}

@Composable
fun Choices(labels: List<String>, selected: String, choose: (String) -> Unit) {
    if (labels.size > 6) {
        var expanded by remember { mutableStateOf(false) }
        Box {
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(ink.copy(alpha = .07f))
                    .clickable { expanded = true }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(selected, 16, accent, semi, Modifier.weight(1f))
                Icon(Icons.Rounded.ExpandMore, "Select", tint = accent)
            }
            DropdownMenu(expanded, { expanded = false }, containerColor = tile) {
                labels.forEach { label ->
                    DropdownMenuItem(
                        text = { Txt(label, 16, if (label == selected) accent else ink) },
                        onClick = {
                            choose(label)
                            expanded = false
                        },
                    )
                }
            }
        }
        return
    }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        labels.forEach { label ->
            val active = label == selected
            Txt(
                label,
                14,
                if (active) accent else ink,
                semi,
                Modifier.clip(CircleShape)
                    .background(
                        (if (active) accent else ink).copy(alpha = if (active) .18f else .065f)
                    )
                    .semantics { this.selected = active }
                    .clickable { choose(label) }
                    .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 14.dp),
            )
        }
    }
}

@Composable
fun Meter(fraction: Float, color: Color = accent, height: Int = 6) {
    Box(Modifier.fillMaxWidth().height(height.dp).clip(CircleShape).background(color.copy(alpha = .18f))) {
        if (fraction > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceAtMost(1f)).background(color, CircleShape))
    }
}

@Composable
fun Heading(s: String, aside: String = "", tap: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Txt(s, 21, ink, bold, Modifier.weight(1f))
        if (aside.isNotEmpty()) Link(aside, click = tap)
    }
}

@Composable fun Hint(s: String) = Txt(s, 14, muted)

@Composable
fun Page(title: String, sub: String = "", trailing: (@Composable () -> Unit)? = null, body: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt(title, 35, ink, bold, Modifier.weight(1f), fit = true)
            trailing?.invoke()
        }
        if (sub.isNotEmpty()) Hint(sub)
        body()
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun SwitchLine(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { change(!checked) }.padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Txt(label, 16, ink, semi, Modifier.weight(1f))
        Switch(checked, change)
    }
}

val appLocale: java.util.Locale
    @Composable get() = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]

val windowDp: DpSize
    @Composable
    get() {
        val size = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
        return with(androidx.compose.ui.platform.LocalDensity.current) {
            DpSize(size.width.toDp(), size.height.toDp())
        }
    }
