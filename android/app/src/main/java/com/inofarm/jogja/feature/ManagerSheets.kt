package com.inofarm.jogja.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.inofarm.jogja.core.design.*

private typealias Admin = com.inofarm.jogja.feature.admin.AdminResource

/** What the manager can record from the "Catat" button. */
internal enum class RecordChoice(val label: String, val detail: String, val icon: FarmIcon) {
    ACTIVITY("Kegiatan", "Ukur, nutrisi, semprot", FarmIcon.Droplet),
    MEASUREMENT("Pengukuran", "EC dan PPM", FarmIcon.Droplet),
    HARVEST("Panen", "Layak dan cacat per varietas", FarmIcon.Basket),
    EXPENSE("Biaya", "Uang keluar", FarmIcon.Wallet),
    SALE("Penjualan", "Lunas atau belum lunas", FarmIcon.TrendUp),
}

/**
 * The greenhouse choice inside the Catat sheet, for both roles: recording only asks for a greenhouse (17 Nov 2026).
 * [onPick] gets the chosen greenhouse id. [onStartPlanting] is offered when [notPlanted] says the greenhouse has no planting.
 */
internal class WorkerRecordTarget(
    val greenhouses: List<org.json.JSONObject>, val chosen: String?, val caption: (String?) -> String?,
    val onPick: (RecordChoice, String?) -> Unit, val onNutritionRun: (() -> Unit)? = null,
    val notPlanted: (String?) -> Boolean = { false }, val onStartPlanting: ((String) -> Unit)? = null,
    val workerDetails: Boolean = true,
    /**
     * Manager only (Fase 4): running farm seasons, asked before the greenhouse. The greenhouse chips then list only open
     * members of the chosen season. [lastSeason] is the season used last in this session; [onSeason] gets the season of a pick.
     */
    val seasons: List<com.inofarm.jogja.feature.farmseason.FarmSeason>? = null,
    val lastSeason: String? = null,
    val onSeason: (String) -> Unit = {},
    val onCreateSeason: (() -> Unit)? = null,
)

private val WorkerRecordDetails = mapOf(
    RecordChoice.ACTIVITY to "Ukur, nutrisi, semprot, stadia",
    RecordChoice.HARVEST to "Layak dan cacat per varietas",
)

/** One "Kegiatan" form holds readings too (17 Nov 2026), so Pengukuran is no longer a separate tile. */
internal val WorkerRecordChoices = listOf(RecordChoice.ACTIVITY, RecordChoice.HARVEST)
internal val ManagerRecordChoices = RecordChoice.entries.filter { it != RecordChoice.MEASUREMENT }

/** Catat pengeluaran follows the eye toggle on the Keuangan tab (spec section 7): hidden while real costs are hidden. */
internal fun managerRecordChoices() = ManagerRecordChoices
private val FieldChoices = setOf(RecordChoice.ACTIVITY, RecordChoice.MEASUREMENT, RecordChoice.HARVEST)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecordSheet(
    onPick: (RecordChoice) -> Unit,
    onDismiss: () -> Unit,
    choices: List<RecordChoice> = RecordChoice.entries,
    contextLine: String? = null,
    worker: WorkerRecordTarget? = null,
    botanicalWorker: Boolean = false,
) {
    val pickSeason = com.inofarm.jogja.feature.farmseason.RecordSeasonPick
    val seasons = worker?.seasons?.filter { it.open }
    // Keyed on the season ids: the list may arrive after the sheet opened.
    val seasonKey = seasons?.map { it.id }
    var season by remember(seasonKey) { mutableStateOf(seasons?.let { pickSeason.default(it, worker.lastSeason) }?.id) }
    val seasonRow = seasons?.find { it.id == season }
    // With seasons the greenhouse chips are the chosen season's members; a greenhouse of another season is never offered.
    val greenhouses = if (seasons != null) pickSeason.greenhouses(seasonRow, worker.greenhouses) else worker?.greenhouses.orEmpty()
    var chosen by remember(seasonKey) { mutableStateOf(if (seasons != null) pickSeason.keepGreenhouse(seasonRow, worker.chosen)
        ?: greenhouses.firstOrNull()?.optString("id") else worker?.chosen) }
    var askStart by remember { mutableStateOf<String?>(null) }
    askStart?.let { ghId ->
        StartSowingDialog(onNo = { askStart = null }, onContinue = { askStart = null; worker?.onStartPlanting?.invoke(ghId) })
    }
    val content: @Composable ColumnScope.() -> Unit = {
            contextLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                // Without a running season, or with a season whose greenhouses are all turned off, the manager can record
                // only what is not filed under a season (Biaya).
                val offered = if (worker != null) pickSeason.choices(choices, seasons, seasonRow, worker.greenhouses) else choices
                val field = offered.filter { it in FieldChoices }
                val money = offered.filterNot { it in FieldChoices }
                if (seasons != null && seasons.isEmpty()) NoRunningSeason(worker.onCreateSeason)
                if (!seasons.isNullOrEmpty()) {
                    val options = seasons.sortedWith(compareByDescending<com.inofarm.jogja.feature.farmseason.FarmSeason> { it.startDate }.thenBy { it.name })
                        .map { org.json.JSONObject().put("id", it.id).put("name", it.name) }
                    FarmChoiceChips("Musim", season, options, "record-season", scroll = true) { id ->
                        season = id
                        val next = seasons.find { it.id == id }
                        // Switching season drops a greenhouse that is not its member and falls to the season's first one.
                        chosen = pickSeason.keepGreenhouse(next, chosen) ?: pickSeason.greenhouses(next, worker.greenhouses).firstOrNull()?.optString("id")
                    }
                }
                if (seasonRow != null && greenhouses.isEmpty()) Text(
                    "${seasonRow.name} belum punya greenhouse aktif. Tambahkan greenhouse di halaman musim untuk mencatat kegiatan, panen atau penjualan.",
                    Modifier.testTag("record-season-no-greenhouse"), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (worker != null && greenhouses.isNotEmpty()) {
                    if (botanicalWorker) {
                        BotanicalChoices("Greenhouse untuk kegiatan dan panen", chosen,
                            greenhouses.map { it.getString("id") to it.getString("name") }, "record-greenhouse") { chosen = it }
                        if (chosen == null) BotanicalHint("Pilih greenhouse untuk mulai mencatat.")
                    } else GreenhousePicker(chosen, greenhouses, "record-greenhouse") { chosen = it }
                    worker.caption(chosen)?.let {
                        Text(it, Modifier.testTag("record-greenhouse-caption"), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val start = worker.onStartPlanting
                    val ghId = chosen
                    if (start != null && ghId != null && worker.notPlanted(ghId)) StartPlantingCard { start(ghId) }
                }
                val pick: (RecordChoice) -> Unit = if (worker != null) { choice ->
                    // Inofarm 20 Nov 2026: a manager recording on a greenhouse not yet sown is asked to start sowing first.
                    val ghId = chosen
                    if (worker.onStartPlanting != null && ghId != null && choice in FieldChoices && worker.notPlanted(ghId)) askStart = ghId
                    else {
                        season?.let(worker.onSeason)
                        worker.onPick(choice, chosen)
                    }
                } else onPick
                if (botanicalWorker && field.isNotEmpty()) {
                    BoxWithConstraints {
                        val columns = if (maxWidth >= 310.dp && LocalDensity.current.fontScale <= 1.3f) 2 else 1
                        RecordGroup("Di kebun", field, columns, 0, pick, WorkerRecordDetails)
                    }
                } else if (field.isNotEmpty()) RecordGroup("Budidaya", field, 2, 0, pick,
                    if (worker?.workerDetails == true) WorkerRecordDetails else emptyMap())
                worker?.onNutritionRun?.let {
                    if (botanicalWorker) HorizontalDivider(
                        Modifier.padding(vertical = FarmSpace.Tiny), color = botanical.outline)
                    NutritionRunRow(it)
                }
                // Revisi pengguna 11 Des 2026: Uang uses the same two-column boxes as Budidaya.
                if (money.isNotEmpty()) RecordGroup("Uang", money, 2, field.size, pick)
                if (money.isNotEmpty() && worker == null) Text(
                    "Greenhouse lain? Pilih dulu di Beranda, atau biaya dan penjualan akan menanyakan greenhouse-nya.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (botanicalWorker) WorkerBotanicalTheme(true) {
        BotanicalSheet(false, onDismiss, allowSwipeDismiss = true) {
            BotanicalSheetBody("Catat", "worker-record-sheet", "worker-record-close", true, onDismiss, content = content)
        }
    } else ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { WindowInsets.safeDrawing }
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = FarmSpace.Page).padding(bottom = FarmSpace.Large)) {
            FarmSheetHeading("Catat", onDismiss)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                Spacer(Modifier.height(FarmSpace.Tiny))
                content()
            }
        }
    }
}

/** The manager's Catat sheet when no farm season is running: recording needs one first. */
@Composable
private fun NoRunningSeason(onCreate: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().clip(FarmShape.Card).background(MaterialTheme.colorScheme.surfaceVariant)
        .padding(FarmSpace.Medium).testTag("record-no-season"), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        Text("Belum ada musim berjalan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Buat musim dan masukkan greenhouse sebelum mencatat kegiatan, panen atau penjualan.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        onCreate?.let {
            Button(onClick = it, shape = FarmShape.Control, modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("record-create-season")) {
                Text("Buat musim")
            }
        }
    }
}

/** Sage row that starts the greenhouse-by-greenhouse nutrition check. */
@Composable
internal fun NutritionRunRow(onClick: (() -> Unit)?) {
    if (LocalBotanicalWorker.current) {
        com.inofarm.jogja.feature.history.BotanicalLinkRow(
            "Cek nutrisi semua greenhouse",
            if (onClick == null) "Belum ada greenhouse siap dicatat" else "Isi berurutan, satu catatan per greenhouse",
            BotanicalIcon.Drop, botanical.sky, botanical.onSky, "record-nutrition-run", enabled = onClick != null,
        ) { onClick?.invoke() }
        return
    }
    if (onClick == null) return
    if (LocalBotanicalUi.current) {
        BotanicalPanel(Modifier.testTag("record-nutrition-run"), color = botanical.variant, onClick = onClick) {
            Row(Modifier.heightIn(min = 64.dp).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                BotanicalMedal(BotanicalIcon.Drop, botanical.sky, botanical.onSky)
                Column(Modifier.weight(1f)) {
                    Text("Cek nutrisi semua greenhouse", style = BotanicalType.cardTitle)
                    Text("Isi berurutan, satu catatan per greenhouse", style = BotanicalType.note, color = botanical.muted)
                }
                BotanicalIcon.Next.Draw(18)
            }
        }
        return
    }
    val interaction = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().farmPressable(interaction).clip(FarmShape.Card).background(FarmColors.Sage)
        .clickable(interaction, androidx.compose.material3.ripple(color = FarmColors.Ink), role = Role.Button, onClick = onClick).testTag("record-nutrition-run").padding(FarmSpace.Medium),
        horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium), verticalAlignment = Alignment.CenterVertically) {
        FarmIconTile(FarmIcon.Droplet, tone = FarmTone.Forest)
        Column(Modifier.weight(1f)) {
            Text("Cek nutrisi semua greenhouse", style = MaterialTheme.typography.titleMedium, color = FarmColors.Ink, fontWeight = FontWeight.Bold)
            Text("Isi berurutan, satu catatan per greenhouse", style = MaterialTheme.typography.bodySmall, color = FarmColors.Ink)
        }
        CompositionLocalProvider(LocalContentColor provides FarmColors.Ink) { FarmControlIcon(FarmIcon.ChevronRight, null) }
    }
}

@Composable
private fun StartSowingDialog(onNo: () -> Unit, onContinue: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        modifier = Modifier.testTag("start-sowing-dialog"),
        title = { Text("Greenhouse belum dimulai semai") },
        text = { Text("Apakah mau mulai semai?") },
        dismissButton = {
            TextButton(onClick = onNo, modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("start-sowing-no")) { Text("Tidak") }
        },
        confirmButton = {
            Button(onClick = onContinue, shape = FarmShape.Control,
                modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("start-sowing-continue")) { Text("Lanjut") }
        },
    )
}

@Composable
private fun StartPlantingCard(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().farmPressable(interaction).clip(FarmShape.Card)
        .background(MaterialTheme.colorScheme.primaryContainer)
        .clickable(interaction, androidx.compose.material3.ripple(), role = Role.Button, onClick = onClick).testTag("record-start-planting")
        .padding(FarmSpace.Medium), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium),
        verticalAlignment = Alignment.CenterVertically) {
        FarmIconTile(FarmIcon.Add, tone = FarmTone.Forest)
        Column(Modifier.weight(1f)) {
            Text("Mulai semai", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text("Greenhouse ini belum dimulai semai", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onPrimaryContainer) { FarmControlIcon(FarmIcon.ChevronRight, null) }
    }
}

/** The colour of each kind of record (mockup 29 Nov 2026): activities teal, harvest sage, sales amber, costs neutral. */
internal val RecordChoice.tone: FarmTone get() = when (this) {
    RecordChoice.ACTIVITY, RecordChoice.MEASUREMENT -> FarmTone.Info
    RecordChoice.HARVEST -> FarmTone.Good
    RecordChoice.SALE -> FarmTone.Sales
    RecordChoice.EXPENSE -> FarmTone.Neutral
}

@Composable
private fun RecordGroup(title: String?, items: List<RecordChoice>, columns: Int, offset: Int, onPick: (RecordChoice) -> Unit,
    details: Map<RecordChoice, String> = emptyMap()) {
    val perRow = if (LocalDensity.current.fontScale > 1.3f) 1 else columns
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Mockup: a quiet 13/600 label over each group.
        title?.let { Text(it, Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
            fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items.chunked(perRow).forEachIndexed { row, rowItems ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowItems.forEachIndexed { col, choice ->
                    RecordTile(choice, offset + row * perRow + col, Modifier.weight(1f).fillMaxHeight(), onPick, details[choice] ?: choice.detail,
                        wide = columns == 1)
                }
                repeat(perRow - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * One kind of record as a tinted card (mockup sheet Catat): a cream icon box, the name and a line in the kind's ink.
 * [wide] lays it out as a row with a chevron, for the money group.
 */
@Composable
private fun RecordTile(choice: RecordChoice, index: Int, modifier: Modifier, onPick: (RecordChoice) -> Unit, detail: String, wide: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val worker = LocalBotanicalWorker.current
    val (container, ink) = if (worker && choice == RecordChoice.HARVEST) botanical.honey to botanical.onHoney
        else if (worker) botanical.sage to botanical.ink else farmToneColors(choice.tone)
    val box: @Composable () -> Unit = {
        Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            if (worker) (if (choice == RecordChoice.HARVEST) BotanicalIcon.Harvest else BotanicalIcon.Activity).Draw(22, ink)
            else CompositionLocalProvider(LocalContentColor provides ink) { FarmControlIcon(choice.icon, null) }
        }
    }
    val words: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(choice.label, style = if (worker) BotanicalType.heading else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, color = ink.takeIf { worker } ?: MaterialTheme.colorScheme.onSurface)
            Text(detail, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = ink)
        }
    }
    val base = modifier.farmStaggerEntrance(index, "record-tile-${choice.name}", 30)
        .farmPressable(interaction, 0.96f).clip(FarmShape.Card).background(container, FarmShape.Card)
        .clickable(interaction, androidx.compose.material3.ripple(), role = Role.Button) { onPick(choice) }
        .testTag("record-${choice.name.lowercase()}")
    if (wide) Row(base.padding(horizontal = FarmSpace.Large, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        box(); words(Modifier.weight(1f))
        CompositionLocalProvider(LocalContentColor provides ink) { FarmControlIcon(FarmIcon.ChevronRight, null) }
    } else Column(base.heightIn(min = if (worker) 108.dp else 150.dp).padding(if (worker) FarmSpace.Medium else FarmSpace.Large),
        verticalArrangement = Arrangement.spacedBy(if (worker) FarmSpace.Small else 14.dp)) {
        box(); words(Modifier)
    }
}

/** Filter chips for the Riwayat tab. Activity, measurement and harvest stay here; money records open Keuangan. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecordTypeChips(selected: String, manager: Boolean = true, mine: Boolean = false, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        listOf("activity" to "Semua kegiatan", "measurement" to "Pengukuran", "harvest" to "Panen").forEach { (id, label) ->
            FilterChip(selected == id, { onSelect(id) }, label = { Text(label) }, modifier = Modifier.testTag("history-chip-$id"))
        }
        if (!manager) FilterChip(mine, { onSelect("mine") }, label = { Text("Catatan saya") }, modifier = Modifier.testTag("history-chip-mine"))
        // Money records live in Keuangan, so these open that tab instead of filtering this list.
        if (manager) listOf("expense" to "Biaya", "sale" to "Penjualan", "asset" to "Aset").forEach { (id, label) ->
            AssistChip({ onSelect(id) }, label = { Text(label) }, trailingIcon = { FarmControlIcon(FarmIcon.ChevronRight, null) },
                modifier = Modifier.testTag("history-chip-$id"))
        }
    }
}
