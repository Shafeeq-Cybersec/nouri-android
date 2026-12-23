package app.nouri

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun ModelDefaults(connect: (ModelUse, Provider) -> Unit) {
    val book = journal
    var chooser by remember { mutableStateOf<ModelUse?>(null) }
    Txt("Default providers", 21, ink, bold)
    Spacer(Modifier.height(12.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(tile)) {
        ModelUse.entries.forEach { use ->
            val selected = book.connections[use]
            if (use == ModelUse.Scan)
                HorizontalDivider(Modifier.padding(start = 72.dp), color = ink.copy(.10f))
            Row(
                Modifier.fillMaxWidth()
                    .testTag("default" + use.name)
                    .clickable(role = Role.Button) { chooser = use }
                    .padding(horizontal = 16.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(43.dp).background(softAccent, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (use == ModelUse.Coach) Icons.Rounded.ChatBubbleOutline
                        else Icons.Rounded.PhotoCamera,
                        null,
                        Modifier.size(23.dp),
                        tint = accent,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Txt(use.title, 17, ink, semi)
                    Txt(
                        selected?.let {
                            it.destination +
                                if (book.isSaved(it.provider)) "" else " · Session only"
                        } ?: use.off,
                        15,
                        muted,
                    )
                }
                if (selected != null) ProviderMark(selected.provider, 24)
                Icon(Icons.Rounded.ExpandMore, null, tint = muted)
            }
        }
    }
    if (book.geminiScanner != null) {
        Spacer(Modifier.height(10.dp))
        GeminiFallback()
    }
    chooser?.let { use ->
        val active = book.connections[use]?.provider
        AlertDialog(
            onDismissRequest = { chooser = null },
            containerColor = panelFill,
            title = { Txt(use.title, 23, ink, bold) },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Txt(
                        if (use == ModelUse.Scan) "Choose where to send meal photos for estimates."
                        else "Choose who answers your Coach questions.",
                        15,
                        muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    val choices =
                        listOf<Provider?>(null) +
                            Provider.entries.sortedByDescending { it in book.connections.sessions }
                    choices.forEach { provider ->
                        val session = book.connections.sessions[provider]
                        val needsImage = use == ModelUse.Scan && session?.supportsScans == false
                        val isActive = active == provider
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(15.dp))
                                .background(if (isActive) softAccent else panelFill)
                                .testTag("choose" + (provider?.name ?: "None"))
                                .clickable {
                                    chooser = null
                                    if (provider != null && (session == null || needsImage))
                                        connect(use, provider)
                                    else if (!isActive) book.useProvider(use, provider)
                                }
                                .heightIn(min = 58.dp)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ProviderMark(provider, 23)
                            Column(Modifier.weight(1f)) {
                                Txt(provider?.label ?: use.off, 16, ink, semi)
                                if (provider != null)
                                    Txt(
                                        when {
                                            needsImage -> "Choose an image model"
                                            session == null -> "Connect"
                                            provider == Provider.Custom -> session.destination
                                            else -> session.model
                                        },
                                        13,
                                        muted,
                                    )
                            }
                            if (isActive) Icon(Icons.Rounded.Check, "Selected", tint = accent)
                            else if (session == null && provider != null || needsImage)
                                Icon(Icons.Rounded.ChevronRight, null, tint = muted)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ chooser = null }) { Txt("Cancel", color = accent) } },
        )
    }
}

@Composable
internal fun UseChoice(
    use: ModelUse,
    checked: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    change: (Boolean) -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .clip(shape)
            .background(if (checked) softAccent else tile)
            .border(1.dp, if (checked) accent.copy(.38f) else ink.copy(.06f), shape)
            .testTag("useFor" + use.name)
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = change)
            .heightIn(min = 51.dp)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            null,
            Modifier.size(20.dp),
            tint = if (checked) accent else muted,
        )
        Txt(use.title, 15, if (enabled || checked) ink else muted, semi, Modifier.weight(1f))
    }
}

@Composable
internal fun GeminiFallback(camera: Boolean = false) {
    val book = journal
    val scanner = book.geminiScanner ?: return
    val enabled = book.automaticScanner != null
    var confirm by remember(scanner) { mutableStateOf(false) }
    val shape = RoundedCornerShape(if (camera) 28.dp else 20.dp)
    val tint = if (camera) swatches[book.profile.accent] else accent
    val foreground = if (camera) Color.White else ink
    Row(
        Modifier.padding(vertical = if (camera) 5.dp else 0.dp)
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (camera) Color.White.copy(.09f) else tile)
            .testTag("geminiFallback")
            .toggleable(
                value = enabled,
                enabled = !book.connectionBusy,
                role = Role.Switch,
                onValueChange = { if (it) confirm = true else book.allowAutomaticGemini(false) },
            )
            .padding(horizontal = 16.dp, vertical = if (camera) 0.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(20.dp), tint = tint)
        Column(Modifier.weight(1f, fill = !camera)) {
            Txt("Gemini if unsure", if (camera) 14 else 17, foreground, semi)
            if (!camera) {
                Spacer(Modifier.height(3.dp))
                Txt(
                    "Send new photos to Gemini automatically when offline recognition is uncertain.",
                    14,
                    muted,
                )
            }
        }
        Switch(
            checked = enabled,
            onCheckedChange = null,
            colors =
                SwitchDefaults.colors(
                    checkedTrackColor = tint,
                    checkedThumbColor = if (tint.luminance() > .18f) Color.Black else Color.White,
                ),
        )
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = panelFill,
            title = { Txt("Use Gemini if unsure?", 22, ink, bold) },
            text = {
                Txt(
                    "Nouri checks each new scan on your phone first. If the match is unclear, it will automatically send that photo to Gemini (" +
                        scanner.model +
                        ") using your saved key. Your provider may charge for requests.\n\nYou can turn this off here or in Settings → Coach access.",
                    16,
                    ink,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (book.geminiScanner === scanner) book.allowAutomaticGemini(true)
                        confirm = false
                    },
                    modifier = Modifier.testTag("allowGeminiFallback"),
                ) {
                    Txt("Turn on", 16, accent, semi)
                }
            },
            dismissButton = { TextButton({ confirm = false }) { Txt("Cancel", 16, muted) } },
        )
    }
}
