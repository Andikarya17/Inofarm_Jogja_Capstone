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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextDecoration
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.context.*
import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.sales.saleStock
import java.time.LocalDate

internal data class RecordHouse(
    val id: String, val name: String, val variety: String, val seasonId: String?,
    val saleDetail: String, val planted: Boolean, val warning: String? = null,
)

internal fun recordHouses(context: CultivationUiState, farms: List<FarmSeason>?, today: LocalDate): List<RecordHouse> {
    val stock = saleStock(context)
    val details = farms.orEmpty().filter { it.open }.associate { farm ->
        val members = farm.members.filter { it.open && it.greenhouseActive }
        val kg = members.flatMap { stock.options(it.seasonId) }.sumOf { it.availableKg }
        val label = when {
            context.lastSyncedAt == null -> "stok belum diketahui"
            kg.signum() > 0 -> "stok ${FarmFormat.kg(kg.toPlainString())}"
            else -> "stok panen belum ada"
        }
        farm.id to "${farm.name} · $label"
    }
    return context.greenhouses.filter { it.optBoolean("active", true) }.map { gh ->
        val id = gh.getString("id")
        val target = context.recordingTarget(gh, today)
        val farm = farms?.filter { f -> f.members.any { it.greenhouseId == id && (it.open || !f.open) } }
            ?.maxWithOrNull(compareBy<FarmSeason> { it.open }.thenBy { it.startDate })
        val ready = target as? RecordingTarget.Ready
        val member = farm?.members?.find { it.greenhouseId == id }
        val closedVariety = member?.takeIf { farm.open.not() }?.groups?.map { it.varietyName }
            ?.distinct()?.joinToString(", ")?.takeIf { it.isNotBlank() }
        val cached = when (target) {
            is RecordingTarget.Ready -> target.season
            is RecordingTarget.NotPlanted -> target.season
            is RecordingTarget.NotSown -> target.season
        }?.takeUnless { it.isNull("farm_season_id") }
        val warning = when {
            farm != null && !farm.open -> "${farm.name} sudah ditutup. Buka kembali musim atau buat musim baru untuk mencatat."
            farms != null && farm == null -> "${gh.optString("name")} belum ikut musim. Buat musim baru untuk mencatat."
            target is RecordingTarget.NotSown -> target.caption(true)
            else -> null
        }
        RecordHouse(id, gh.optString("name"), ready?.varieties?.joinToString(", ") ?: closedVariety ?: "Belum semai",
            farm?.id ?: cached?.optString("farm_season_id"),
            details[farm?.id] ?: farm?.let { "${it.name} · stok belum diketahui" } ?: cached?.optString("farm_season_name")?.takeIf { it.isNotBlank() } ?: "Stok belum diketahui",
            ready != null || closedVariety != null, warning)
    }.sortedByDescending { it.planted }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ManagerRecordSheet(
    houses: List<RecordHouse>, preferred: String?, lastSeason: String?,
    onDismiss: () -> Unit, onPick: (RecordChoice, RecordHouse) -> Unit, onAsset: (RecordHouse) -> Unit,
    onOpenSeason: (String?) -> Unit, onSow: (String) -> Unit,
    worker: Boolean = false, onNutritionRun: (() -> Unit)? = null,
) {
    val c = botanical
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val current = houses.find { it.id == (picked ?: preferred) }
        ?: if (worker) null else houses.find { it.planted && it.warning == null && it.seasonId == lastSeason }
            ?: houses.find { it.planted && it.warning == null }
            ?: houses.firstOrNull()
    val moneyEnabled = current != null && current.warning == null && (current.planted || current.seasonId != null)
    val enabled = moneyEnabled && current?.planted == true
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val large = density.fontScale > 1.1f || with(density) { window.width.toDp() } < 380.dp
    val safe = WindowInsets.safeDrawing
    val maxHeight = with(density) { (window.height - safe.getTop(this) - safe.getBottom(this)).coerceAtLeast(0).toDp() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface, contentColor = c.ink, scrimColor = c.scrim,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), dragHandle = null,
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom) }) {
        SheetWindowBars()
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)
            .testTag(if (worker) "worker-record-sheet" else "manager-record-sheet").verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 24.dp)) {
            Spacer(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).background(c.outline, CircleShape))
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Mau mencatat apa?", Modifier.weight(1f).semantics { heading() }, style = Type.sheetTitle)
                Box(Modifier.size(48.dp).clip(CircleShape).background(c.variant)
                    .then(if (worker) Modifier.testTag("worker-record-close") else Modifier)
                    .clickable(role = Role.Button, onClick = onDismiss).semantics { contentDescription = "Tutup" },
                    contentAlignment = Alignment.Center) { BotanicalGlyph(BotanicalIcon.Close, 20, c.ink, c.duo) }
            }
            if (worker && !enabled) {
                val warning = when {
                    current?.warning != null -> current.warning
                    current != null -> "Pengelola perlu memulai semai sebelum pekerja bisa mencatat."
                    houses.isEmpty() -> "Belum ada greenhouse aktif."
                    else -> "Pilih greenhouse untuk mulai mencatat."
                }
                BotanicalBanner(warning, BannerTone.Warn, Modifier.padding(top = 10.dp).testTag("record-greenhouse-caption"))
            } else if (!enabled) {
                val sow = current?.takeIf { it.warning == null && it.seasonId != null }
                Row(Modifier.padding(top = 10.dp).fillMaxWidth().background(c.honey, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BotanicalGlyph(BotanicalIcon.Musim, 20, c.onHoney, Color.Transparent)
                    Text(current?.warning ?: if (sow != null) "Mulai semai dulu untuk mencatat." else "Belum ada musim berjalan",
                        Modifier.weight(1f), style = Type.chip, fontWeight = FontWeight.Normal, color = c.onHoney)
                    Text(if (sow != null) "Mulai semai" else if (current?.seasonId == null) "Buat musim" else "Buka",
                        Modifier.widthIn(max = if (large) 100.dp else 90.dp)
                            .testTag(if (sow != null) "record-start-planting" else "record-open-season")
                            .clickable(role = Role.Button) { if (sow != null) onSow(sow.id) else onOpenSeason(current?.seasonId) }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        style = Type.action, color = c.onHoney, textDecoration = TextDecoration.Underline)
                }
            }
            Text("Greenhouse untuk kegiatan dan panen", Modifier.padding(top = 12.dp, bottom = 8.dp),
                color = c.muted, style = Type.label)
            Column(Modifier.selectableGroup().then(if (worker) Modifier.testTag("record-greenhouse") else Modifier),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val columns = if (large) 1 else if (worker) houses.size.coerceIn(1, 3) else 3
                houses.chunked(columns).forEach { row ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { house ->
                            HouseChip(house, house == current, Modifier.weight(1f).fillMaxHeight()) { picked = house.id }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Section("Di kebun")
            ActionPair(large, 1.25f, {
                FieldCard(true, enabled, it) { current?.let { onPick(RecordChoice.ACTIVITY, it) } }
            }, {
                FieldCard(false, enabled, it, current) { current?.let { onPick(RecordChoice.HARVEST, it) } }
            })
            if (worker) {
                HorizontalDivider(Modifier.padding(top = 14.dp, bottom = 6.dp), color = c.outline)
                NutritionRunRow(onNutritionRun)
                return@Column
            }
            Section("Soal uang")
            Column(Modifier.fillMaxWidth().background(c.background, RoundedCornerShape(22.dp)).padding(12.dp)) {
                Row(Modifier.padding(start = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotanicalGlyph(BotanicalIcon.Expense, 20, c.onTerra, c.duo)
                    Text("Pengeluaran", style = Type.action)
                }
                ActionPair(large, 1f, {
                    ExpenseCard(false, moneyEnabled, it) { current?.let { onPick(RecordChoice.EXPENSE, it) } }
                }, {
                    ExpenseCard(true, moneyEnabled, it) { current?.let(onAsset) }
                })
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().heightIn(min = 70.dp).clip(RoundedCornerShape(22.dp))
                .action("record-sale", moneyEnabled) { current?.let { onPick(RecordChoice.SALE, it) } }.background(c.background)
                .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                BotanicalGlyph(BotanicalIcon.Receipt, 28, c.ink, c.duo)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Penjualan", style = Type.action)
                    Text(current?.saleDetail ?: "Stok belum diketahui", style = Type.saleDetail, color = c.muted)
                }
                BotanicalGlyph(BotanicalIcon.Next, 20, c.ink, c.duo)
            }
        }
    }
}

@Composable
private fun HouseChip(house: RecordHouse, selected: Boolean, modifier: Modifier, pick: () -> Unit) {
    val c = botanical
    val shape = RoundedCornerShape(14.dp)
    val border = when {
        !house.planted -> Modifier.alpha(.45f).drawBehind {
            drawRoundRect(c.outline, cornerRadius = CornerRadius(14.dp.toPx()),
                style = Stroke(3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))))
        }
        selected -> Modifier.background(c.sage).border(2.dp, c.ink, shape)
        else -> Modifier.border(1.5.dp, c.outline, shape)
    }
    Column(modifier.heightIn(min = 56.dp).clip(shape).then(border).testTag("record-greenhouse-option-${house.id}")
        .selectable(selected, enabled = house.planted, role = Role.RadioButton, onClick = pick)
        .padding(horizontal = 15.5.dp, vertical = 10.dp), horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center) {
        Text(house.name, style = Type.chip, color = if (house.planted) c.ink else c.muted,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold)
        Text(house.variety, style = Type.chipDetail, color = c.muted)
    }
}

@Composable
private fun Section(title: String) {
    Text(title, Modifier.padding(top = 18.dp, bottom = 10.dp).semantics { heading() }, style = Type.section)
}

private fun Modifier.action(tag: String, enabled: Boolean, onClick: () -> Unit) =
    testTag(tag).alpha(if (enabled) 1f else .45f).clickable(enabled = enabled, role = Role.Button, onClick = onClick)

@Composable
private fun ActionPair(stack: Boolean, ratio: Float, first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (stack) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        first(Modifier.fillMaxWidth())
        second(Modifier.fillMaxWidth())
    } else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        first(Modifier.weight(ratio).fillMaxHeight())
        second(Modifier.weight(1f).fillMaxHeight())
    }
}

@Composable
private fun FieldCard(activity: Boolean, enabled: Boolean, modifier: Modifier, house: RecordHouse? = null, click: () -> Unit) {
    val c = botanical
    Box(modifier.heightIn(min = 132.dp).clip(RoundedCornerShape(22.dp))
        .action(if (activity) "record-activity" else "record-harvest", enabled, click)
        .background(if (activity) c.sage else c.honey)) {
        Box(Modifier.align(Alignment.TopEnd).padding(10.dp)) {
            BotanicalGlyph(if (activity) BotanicalIcon.Activity else BotanicalIcon.Harvest, 48, c.ink, c.duo, 1.4f)
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, bottom = 14.dp, top = if (LocalDensity.current.fontScale > 1.1f) 58.dp else 37.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (activity) "Kegiatan dan pengukuran" else "Panen", Modifier.widthIn(max = if (LocalDensity.current.fontScale > 1.1f) 280.dp else 150.dp),
                style = if (activity) Type.activity else Type.section)
            Text(if (activity) "EC, PPM, nutrisi, semprot, fase" else if (house != null && !house.planted)
                "Belum bisa, ${house.name} belum panen" else "Layak dan cacat per varietas",
                color = if (activity) c.muted else c.onHoney, style = Type.caption)
        }
    }
}

@Composable
private fun ExpenseCard(asset: Boolean, enabled: Boolean, modifier: Modifier, click: () -> Unit) {
    val c = botanical
    Column(modifier.heightIn(min = 84.dp).clip(RoundedCornerShape(16.dp))
        .action(if (asset) "money-out-asset" else "money-out-variable", enabled, click)
        .background(c.surface).padding(horizontal = 10.dp, vertical = 9.5.dp)) {
        BotanicalGlyph(if (asset) BotanicalIcon.Asset else BotanicalIcon.Seed, 28, c.ink, c.duo)
        Spacer(Modifier.height(6.dp))
        Text(if (asset) "Beli aset" else "Belanja bahan", style = Type.expense)
        Text(if (asset) "Satu atau beberapa" else "(Variabel Cost)", style = Type.detail, color = c.muted)
    }
}
