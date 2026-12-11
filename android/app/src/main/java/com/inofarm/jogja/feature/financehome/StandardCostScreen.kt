package com.inofarm.jogja.feature.financehome

import org.json.JSONObject
import com.inofarm.jogja.feature.farmErrorAnchor
import com.inofarm.jogja.feature.CanopyFieldShape
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.FarmFormBar
import com.inofarm.jogja.feature.FinanceField
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.auth.userMessage
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.UUID

private fun raw(amount: BigDecimal?): String = CostSheet.typed(amount)

/**
 * Biaya standar (Inofarm 20-21 Nov 2026): one sheet per season number, the same for every greenhouse. Required lines keep
 * their names; extra lines can be added and removed. Batal / Simpan, then Ringkasan / Simpan like every manager form.
 */
@Composable internal fun StandardCostScreen(session: FinanceSession, ticket: Long, repository: FinanceHomeRepository,
    /** Fase 4: the farm season shown on Keuangan; its one sheet opens. Null lists the numbered sheets of older seasons. */
    farmSeasonId: String? = null, onBack: () -> Unit) {
    var sheets by remember { mutableStateOf<List<CostSheet>?>(null) }
    var sheetId by rememberSaveable { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<CostSheet?>(null) }
    val amounts = remember { mutableStateMapOf<String, String>() }
    var summary by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val scope = rememberCoroutineScope()
    fun pick(sheet: CostSheet) {
        sheetId = sheet.id; draft = sheet; summary = false
        amounts.clear(); sheet.lines.forEach { amounts[it.id] = raw(it.amount) }
    }
    LaunchedEffect(session.scope.key, farmSeasonId) {
        runCatching { repository.sheets(session, ticket, farmSeasonId) }.onSuccess { list ->
            sheets = list.sortedBy { it.sequence ?: Int.MAX_VALUE }
            (list.firstOrNull { it.id == sheetId } ?: list.maxByOrNull { it.sequence ?: Int.MAX_VALUE })?.let(::pick)
        }.onFailure { message = "Biaya standar belum bisa dimuat. ${userMessage(it)} Butuh koneksi untuk mengubah biaya standar." to true }
    }
    /** Applies typed amounts; returns field errors keyed by line id. */
    fun applied(): Pair<CostSheet?, Map<String, String>> {
        val base = draft ?: return null to emptyMap()
        val errors = mutableMapOf<String, String>()
        var sheet = base
        base.lines.forEach { line ->
            runCatching { FinanceHomeRepository.amount(amounts[line.id].orEmpty()) }
                .onSuccess { sheet = sheet.withAmount(line.id, it) }
                .onFailure { errors[line.id] = "Isi nominal rupiah, tidak negatif dan maksimal 2 angka di belakang koma. Kosong berarti belum diisi." }
        }
        return sheet to errors
    }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // QA 10 Dec 2026 (P1-1): Kembali, the chevron and Batal ask "Buang isian ini?" once something was typed, like every manager form.
    val loaded = sheets?.firstOrNull { it.id == sheetId }
    val leave = com.inofarm.jogja.feature.rememberEntryCancel(busy, { val base = draft; loaded != null && base != null && loaded.changedBy(base, amounts) }, onBack)
    androidx.activity.compose.BackHandler(enabled = summary && !busy) { summary = false }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = FarmSpace.Medium),
            verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            // Mockup Biaya standar: back chevron, title, the season on the second line.
            Row(Modifier.padding(top = FarmSpace.Small).offset(x = (-8).dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ if (summary) summary = false else leave() }, Modifier.size(FarmSpace.Touch).testTag("cost-close")) { FarmControlIcon(FarmIcon.ChevronLeft, "Kembali") }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(if (summary) "Ringkasan biaya standar" else "Biaya standar", style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, letterSpacing = (-0.2).sp),
                        fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                    val season = draft?.let { "${it.title()} · " }.orEmpty()
                    Text(if (summary) "${season}langkah 2 dari 2" else "${season}sama untuk setiap GH", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            message?.let { (text, error) -> Notice(text, error) }
            val list = sheets
            val sheet = draft
            sheet?.copiedNote()?.let { note -> Box(Modifier.testTag("cost-copied-from")) { Notice(note) } }
            if (list == null && message == null) com.inofarm.jogja.core.design.FarmSkeleton("Memuat biaya standar…", tag = "standard-cost-loading") {
                com.inofarm.jogja.core.design.SkeletonBlock(48.dp); com.inofarm.jogja.core.design.SkeletonRows(7, 56.dp)
            }
            if (list != null && list.isEmpty()) Text("Belum ada musim. Buat musim dulu; lembar biaya standarnya dibuat otomatis.")
            if (list != null && sheet != null) {
                if (list.size > 1 && !summary) FarmSegmentedTabs(list.map { it.id to it.title() }, sheet.id,
                    { id -> list.single { it.id == id }.let(::pick) }, tagPrefix = "cost-season-", separate = true)
                val preview = applied().first ?: sheet
                // Revisi pengguna 11 Des 2026: a farm season's sheet is FC only; VC is entered per greenhouse.
                val fcOnly = sheet.farmSeasonId != null
                FarmHeroCard(motif = false) {
                    val muted = MaterialTheme.colorScheme.onSurfaceVariant
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (fcOnly) "Biaya tetap satu GH" else "Biaya total satu GH", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = muted)
                        Text((if (fcOnly) preview.total("FC") else preview.tc())?.let(::rupiah) ?: "Belum lengkap", style = FarmType.HeroNumber.copy(fontFeatureSettings = "tnum"), modifier = Modifier.testTag("cost-tc"))
                    }
                    if (!fcOnly) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("FC" to "Biaya tetap (FC)", "VC" to "Biaya variabel (VC)").forEach { (costClass, label) ->
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = muted)
                                Text(preview.total(costClass)?.let(::rupiah) ?: "Belum lengkap", style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    HorizontalDivider(color = FarmColors.ForestPill)
                    Text(if (fcOnly) "${sheet.greenhouseCount} GH ikut musim ini" + (preview.total("FC")?.let { " · ${rupiah(it.multiply(java.math.BigDecimal(sheet.greenhouseCount)))} per musim" } ?: "")
                        else "${sheet.greenhouseCount} GH" + (preview.farmTotal()?.let { " · ${rupiah(it)} per musim" } ?: ""),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, fontFeatureSettings = "tnum"), color = muted)
                }
                if (sheet.locked) Notice(if (sheet.farmSeasonId != null) "${sheet.title()} sudah ditutup. Buka kembali musim itu dulu untuk mengubah biaya standar."
                    else "Musim ${sheet.sequence} sudah ditutup di ${sheet.closedGreenhouses.joinToString(", ")}. Buka kembali musim itu dulu untuk mengubah biaya standar.", true)
                listOf("FC" to "Biaya tetap (FC)", "VC" to "Biaya variabel (VC)").filter { !fcOnly || it.first == "FC" }.forEach { (costClass, title) ->
                    CostCard(title, costClass, preview.total(costClass)) {
                        val lines = (if (summary) preview else sheet).lines.filter { it.costClass == costClass }
                        lines.forEachIndexed { index, line ->
                            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            CostRow(line, summary, amounts[line.id].orEmpty(), { amounts[line.id] = it }, errors[line.id], sheet.recorded[line.id],
                                onRemove = if (line.required || summary) null else ({ draft = sheet.withoutLine(line.id); amounts.remove(line.id) }))
                        }
                        if (costClass == "VC") sheet.recordedOther?.let { other ->
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            Text("Belanja lain tercatat rata-rata per GH ${rupiah(other)}", Modifier.padding(horizontal = 16.dp, vertical = 13.dp).testTag("cost-recorded-other"),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (summary) {
                    if (fcOnly) { if (preview.total("FC") == null) Notice("Masih ada baris yang kosong. Biaya tetap tampil sebagai Belum lengkap sampai semua baris terisi.") }
                    else if (preview.tc() == null) Notice("Masih ada baris yang kosong. Biaya total (TC) tampil sebagai Belum diisi sampai semua baris terisi.")
                } else {
                    // Mockup: one secondary "Tambah baris biaya" under both cards; the sheet asks FC or VC.
                    FilledTonalButton({ adding = "FC" }, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("cost-add"), shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface)) {
                        FarmControlIcon(FarmIcon.Add, null); Spacer(Modifier.width(8.dp)); Text("Tambah baris biaya", fontWeight = FontWeight.SemiBold)
                    }
                    Text(if (fcOnly) "Biaya variabel (benih, media tanam, nutrisi, pestisida) dicatat per GH lewat Catat → Uang keluar → Biaya variabel per GH."
                        else "Baris wajib dari Inofarm tidak bisa dihapus atau diganti namanya. Perubahan berlaku untuk semua GH yang ikut ${sheet.title()}; laporan yang sudah terbit tidak berubah.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (draft != null) FarmFormBar(saveTag = if (summary) "cost-back" else "cost-cancel", onSave = { if (summary) summary = false else leave() },
            mainTag = if (summary) "cost-save" else "cost-review", mainLabel = "Simpan", saveLabel = if (summary) "Ubah" else "Batal",
            mainIcon = summary, busy = busy, enabled = !busy && draft?.locked != true,
            onMain = {
                val (sheet, found) = applied()
                errors = found
                if (found.isNotEmpty() || sheet == null) return@FarmFormBar
                if (!summary) { summary = true; return@FarmFormBar }
                busy = true
                scope.launch {
                    runCatching { repository.save(session, ticket, sheet) }
                        .onSuccess { saved ->
                            sheets = sheets.orEmpty().map { if (it.id == saved.id) saved else it }
                            pick(saved); message = "Biaya standar ${saved.title()} tersimpan untuk ${saved.greenhouseCount} GH." to false
                        }
                        .onFailure { message = userMessage(it) to true }
                    busy = false
                }
            })
    }
    adding?.let { first -> AddCostSheet(first, draft?.farmSeasonId == null, { adding = null }) { costClass, name, amount ->
        val base = draft ?: return@AddCostSheet "Lembar belum dimuat."
        if (base.lines.any { it.name.trim().equals(name.trim(), ignoreCase = true) }) return@AddCostSheet "Nama biaya sudah ada di lembar ini."
        val value = runCatching { FinanceHomeRepository.amount(amount) }.getOrElse { return@AddCostSheet "Isi nominal rupiah, tidak negatif. Kosong berarti belum diisi." }
        val line = CostLine(UUID.randomUUID().toString(), name.trim(), costClass, value, required = false, sortOrder = base.lines.size)
        draft = base.withLine(line); amounts[line.id] = raw(value); adding = null
        null
    } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun AddCostSheet(initialClass: String, chooseClass: Boolean, onDismiss: () -> Unit, onAdd: (String, String, String) -> String?) {
    var costClass by rememberSaveable { mutableStateOf(initialClass) }
    var name by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = FarmSpace.Page).padding(bottom = FarmSpace.Section), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            FarmSheetHeading("Tambah baris biaya", onDismiss)
            if (chooseClass) FarmChoiceChips("Jenis biaya", costClass, listOf(JSONObject().put("id", "FC").put("name", "Biaya tetap (FC)"),
                JSONObject().put("id", "VC").put("name", "Biaya variabel (VC)")), "cost-new-class") { costClass = it }
            FinanceField("Nama pengeluaran", name, { name = it; error = null }, "cost-new-name", error?.takeIf { name.isBlank() || it.contains("Nama") }, hint = "Contoh: listrik pompa")
            FinanceField("Jumlah per GH per musim", amount, { amount = it }, "cost-new-amount", null, KeyboardType.Decimal, visual = IdrGrouping, suffix = "IDR",
                hint = "Masuk ke setiap GH. Kosong berarti belum diisi.")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                OutlinedButton(onDismiss, Modifier.weight(1f).heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) { Text("Batal") }
                Button({ error = if (name.isBlank()) "Isi nama pengeluaran." else onAdd(costClass, name, amount) }, Modifier.weight(1.4f).heightIn(min = 52.dp).testTag("cost-new-add"),
                    shape = RoundedCornerShape(16.dp)) { Text("Tambah") }
            }
        }
    }
}

/** One cost class as a card (mockup Biaya standar): colour key, title and the class total, then one row per line. */
@Composable private fun CostCard(title: String, costClass: String, total: BigDecimal?, rows: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = LocalFarmTheme.current.dark
    val key = when { costClass == "FC" && dark -> FinanceChart.FcOnDark; costClass == "FC" -> FinanceChart.Fc; dark -> FinanceChart.VcOnDark; else -> FinanceChart.Vc }
    Column(Modifier.fillMaxWidth().farmCardShadow().background(colors.surface, FarmShape.Card)
        .then(farmCardEdge()?.let { Modifier.border(it, FarmShape.Card) } ?: Modifier).testTag("cost-card-$costClass")) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(8.dp).background(key, RoundedCornerShape(2.dp)))
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), fontWeight = FontWeight.Bold)
            Text(total?.let(::rupiah) ?: "Belum lengkap", style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
        }
        rows()
    }
}

/** Name on the left, a compact right-aligned amount on the right; the summary step shows the amount as text. */
@Composable private fun CostRow(line: CostLine, summary: Boolean, value: String, onChange: (String) -> Unit, error: String?, recorded: BigDecimal?, onRemove: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().farmErrorAnchor(error).padding(horizontal = 16.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(line.name, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.5.sp), fontWeight = FontWeight.SemiBold)
                if (!line.required) Text("Tambahan", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                recorded?.let { Text("tercatat rata-rata per GH ${rupiah(it)}", Modifier.testTag("cost-recorded-${line.id}"),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant) }
            }
            if (summary) Text(line.amount?.let(::rupiah) ?: "Belum diisi", style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold, color = if (line.amount == null) colors.onSurfaceVariant else colors.onSurface)
            else {
                onRemove?.let { IconButton(it, Modifier.size(FarmSpace.Touch).testTag("cost-remove-${line.id}")) { FarmControlIcon(FarmIcon.Trash, "Hapus ${line.name}") } }
                CostAmountField(line.name, value, onChange, "cost-line-${line.id}", error != null)
            }
        }
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.error) }
    }
}

/** Mockup `.in` at 150 x 44: grouped IDR, right-aligned; a typed dot becomes the decimal comma like [FinanceField]. */
@Composable private fun CostAmountField(label: String, value: String, onChange: (String) -> Unit, tag: String, error: Boolean) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val edge = when { error -> BorderStroke(1.5.dp, colors.error); focused -> BorderStroke(1.5.dp, colors.primary); else -> BorderStroke(1.dp, colors.outlineVariant) }
    BasicTextField(value, { onChange(it.replace('.', ',')) },
        Modifier.width(150.dp).heightIn(min = 44.dp).testTag(tag).semantics { contentDescription = label; if (error) error("Nominal belum benar") },
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.End,
            color = colors.onSurface, fontFeatureSettings = "tnum"),
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), visualTransformation = IdrGrouping,
        interactionSource = interaction, cursorBrush = SolidColor(colors.primary)) { inner ->
        Box(Modifier.background(colors.surface, CanopyFieldShape).border(edge, CanopyFieldShape).padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterEnd) {
            if (value.isEmpty()) Text("Belum diisi", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            inner()
        }
    }
}
