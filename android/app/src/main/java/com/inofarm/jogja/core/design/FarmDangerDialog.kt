package com.inofarm.jogja.core.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        modifier = Modifier.testTag("danger-dialog"),
        containerColor = colors.surface,
        icon = { FarmIconTile(FarmIcon.AlertTriangle, tone = FarmTone.Error, description = null) },
        title = { Text(if (outcome == null) title else "Belum bisa dihapus", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                if (outcome == null) {
                    consequences.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Text("Tidak bisa dibatalkan.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.error)
                    failure?.let { Text(it, Modifier.testTag("danger-failure"), style = MaterialTheme.typography.bodyMedium, color = colors.error) }
                } else {
                    Text("Masih dipakai:", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    outcome.reasons.forEach { Text(it.label(), style = MaterialTheme.typography.bodyMedium) }
                    Text(if (onDeactivateInstead != null) "Riwayatnya tetap perlu data ini. Nonaktifkan saja supaya tidak muncul di form."
                        else "Riwayatnya tetap perlu data ini.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            if (outcome == null) Button(onClick = onConfirm, enabled = !busy, shape = FarmShape.Control,
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
                modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("danger-confirm")) {
                Text(if (busy) "Menghapus…" else "Hapus", fontWeight = FontWeight.Bold)
            } else if (onDeactivateInstead != null) Button(onClick = onDeactivateInstead, enabled = !busy, shape = FarmShape.Control,
                modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("danger-deactivate")) { Text("Nonaktifkan saja", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("danger-cancel")) {
                Text(if (outcome == null) "Batal" else "Tutup")
            }
        },
    )
}
