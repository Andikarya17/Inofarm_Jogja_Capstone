package com.inofarm.jogja.feature.financehome

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.FarmIcon
import com.inofarm.jogja.core.design.FarmIconTile
import com.inofarm.jogja.core.design.FarmShape
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.core.design.FarmTone
import com.inofarm.jogja.core.design.ForestScheme
import com.inofarm.jogja.core.design.farmRowFocus

/**
 * Fase 5: Laporan musim and Kelayakan kebun, which used to sit in the Alat keuangan sheet, on the Keuangan page itself.
 * Shown in every state of the page (no season, loading, offline): both destinations handle those on their own.
 */
@Composable internal fun ReportShortcuts(onSeasonReports: () -> Unit, onFarmFeasibility: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        Text("Laporan dan kelayakan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        // At large font the two cards stack full width, so neither label is cut.
        val stack = LocalDensity.current.fontScale > 1.3f
        val cards: @Composable (Modifier) -> Unit = { m ->
            ResultCard("Laporan musim", "Biaya musim dan penjualan per greenhouse, dari salinan saat ditutup", FarmIcon.Report, "report-open", m, onSeasonReports)
            ResultCard("Kelayakan kebun", "Modal, arus kas per tahun, NPV, IRR dan waktu balik modal", FarmIcon.Investment, "investment-open", m, onFarmFeasibility)
        }
        if (stack) Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) { cards(Modifier.fillMaxWidth()) }
        else Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            cards(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable internal fun ResultCard(label: String, detail: String, icon: FarmIcon, tag: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.testTag(tag).clip(FarmShape.Card).background(ForestScheme.background, FarmShape.Card)
        .border(1.dp, ForestScheme.outlineVariant, FarmShape.Card).farmRowFocus().clickable(role = Role.Button, onClick = onClick).padding(FarmSpace.Medium),
        verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        FarmIconTile(icon, tone = FarmTone.Forest)
        Text(label, style = MaterialTheme.typography.titleMedium, color = ForestScheme.onBackground)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = ForestScheme.onSurfaceVariant)
    }
}
