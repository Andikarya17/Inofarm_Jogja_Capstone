package com.inofarm.jogja.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.BotanicalLink
import com.inofarm.jogja.core.design.BotanicalType
import com.inofarm.jogja.core.design.botanical

internal fun Modifier.workerRefreshAction(syncing: Boolean, onSync: () -> Unit): Modifier =
    semantics {
        if (!syncing) customActions = listOf(CustomAccessibilityAction("Perbarui data") {
            onSync()
            true
        })
    }

@Composable
internal fun WorkerRefresh(updated: String?, syncing: Boolean, onSync: () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        val status = if (syncing) "Memperbarui…" else updated
        status?.let {
            Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = BotanicalType.note, color = botanical.muted)
        }
        BotanicalLink("Perbarui", "worker-refresh", enabled = !syncing, click = onSync)
    }
}
