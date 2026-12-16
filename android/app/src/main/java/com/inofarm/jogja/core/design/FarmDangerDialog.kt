package com.inofarm.jogja.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.inofarm.jogja.feature.admin.DeleteOutcome
import com.inofarm.jogja.feature.admin.label

/**
 * The one confirmation before a permanent delete: what goes with it, that it cannot be undone, a red Hapus beside
 * Batal. When the server refuses ([outcome]), the same dialog lists what still uses the data and offers
 * Nonaktifkan instead, when that applies. [failure] is any other refusal, kept in the dialog so the manager can retry.
 */
@Composable
fun FarmDangerDialog(
    title: String,
    consequences: List<String>,
    busy: Boolean,
    outcome: DeleteOutcome.InUse?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onDeactivateInstead: (() -> Unit)?,
    failure: String? = null,
) {
    Dialog({ if (!busy) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        (LocalView.current.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
        DangerOverlay(title, consequences, busy, outcome, onConfirm, onDismiss, onDeactivateInstead, failure)
    }
}

@Composable
internal fun DangerOverlay(
    title: String, consequences: List<String>, busy: Boolean, outcome: DeleteOutcome.InUse?,
    onConfirm: () -> Unit, onDismiss: () -> Unit, onDeactivateInstead: (() -> Unit)?, failure: String? = null,
) {
    val c = botanical
    val type = BotanicalType
    Box(Modifier.fillMaxSize().background(c.scrim), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null, enabled = !busy, onClick = onDismiss))
        Column(Modifier.padding(24.dp).widthIn(max = 420.dp).fillMaxWidth().testTag("danger-dialog")
            .background(c.surface, RoundedCornerShape(28.dp)).verticalScroll(rememberScrollState()).padding(22.dp)) {
            BotanicalMedal(BotanicalIcon.Warn, c.terra, c.onTerra)
            Spacer(Modifier.height(12.dp))
            Text(if (outcome == null) title else "Masih dipakai", style = type.page, color = c.ink)
            Spacer(Modifier.height(8.dp))
            if (outcome == null) {
                consequences.forEach { Text(it, style = type.body, color = c.muted) }
                Text("Tidak bisa dibatalkan.", style = type.body, color = c.muted)
                failure?.let { Text(it, Modifier.testTag("danger-failure"), style = type.body, color = c.error) }
            } else {
                val name = title.removePrefix("Hapus ").removeSuffix("?")
                val materialInUse = outcome.reasons.isNotEmpty() && outcome.reasons.all { it.kind == "activity_materials" }
                val usage = outcome.reasons.joinToString(", ") { it.label() }
                val reason = if (usage.isBlank()) "$name tidak bisa dihapus permanen."
                    else "$name dipakai di $usage, jadi tidak bisa dihapus permanen."
                val advice = if (onDeactivateInstead != null && materialInUse)
                    "Nonaktifkan supaya tidak muncul di pilihan baru."
                else outcome.advice() + if (onDeactivateInstead != null) " Nonaktifkan saja supaya tidak muncul di form." else ""
                Text("$reason $advice", style = if (materialInUse) type.body.copy(fontSize = 14.5.sp, lineHeight = 20.sp) else type.body,
                    color = c.muted)
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotanicalButton("Kembali", "danger-cancel", !busy, Modifier.weight(1f), outline = true, compact = true, click = onDismiss)
                if (outcome == null) BotanicalButton(if (busy) "Menghapus…" else "Hapus", "danger-confirm", !busy,
                    Modifier.weight(1f), danger = true, compact = true, click = onConfirm)
                else if (onDeactivateInstead != null) BotanicalButton("Nonaktifkan", "danger-deactivate", !busy,
                    Modifier.weight(1f), compact = true, click = onDeactivateInstead)
            }
        }
    }
}
