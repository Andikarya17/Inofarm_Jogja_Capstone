package com.inofarm.jogja.feature

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExpenseShortcutSheet(close: () -> Unit, supplies: () -> Unit, asset: () -> Unit) {
    val c = botanical
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface, contentColor = c.ink, scrimColor = c.scrim, dragHandle = null,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        SheetWindowBars()
        Column(Modifier.fillMaxWidth().heightIn(max = sheetMaxHeight()).testTag("expense-shortcut").verticalScroll(rememberScrollState())
            .padding(start = 20.dp, top = 10.dp, end = 20.dp, bottom = 24.dp)) {
            Spacer(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).background(c.outline, CircleShape))
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Catat pengeluaran", Modifier.weight(1f).semantics { heading() }, style = Type.sheetTitle)
                IconButton(onClick = close, modifier = Modifier.testTag("expense-close").semantics { contentDescription = "Tutup" }) {
                    Glyph.Close.Draw(20)
                }
            }
            Text("Gaji dan sewa sudah masuk biaya tetap di Biaya standar, jadi tidak dicatat di sini.",
                Modifier.padding(top = 7.dp, bottom = 12.dp), style = Type.saleDetail, color = c.muted)
            val shape = RoundedCornerShape(22.dp)
            Column(Modifier.clip(shape).border(1.dp, c.outline, shape).padding(1.dp)) {
                ExpenseRow("supplies", "Belanja bahan (Variabel Cost)", "Benih, media tanam, nutrisi, pestisida",
                    Glyph.Seed, c.sage, c.ink, supplies)
                HorizontalDivider(color = c.outline)
                ExpenseRow("asset", "Beli aset", "Peralatan dan bangunan, satu aset per transaksi",
                    Glyph.Asset, c.sky, c.onSky, asset)
            }
        }
    }
}

@Composable
private fun ExpenseRow(tag: String, title: String, detail: String, icon: Glyph, tint: Color, ink: Color, pick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = if (tag == "asset") 91.dp else 72.dp).testTag("expense-$tag").clickable(role = Role.Button, onClick = pick)
        .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        BotanicalMedal(icon, tint, ink)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = Type.action)
            Text(detail, style = Type.saleDetail, color = botanical.muted)
        }
        Glyph.Next.Draw(20)
    }
}
