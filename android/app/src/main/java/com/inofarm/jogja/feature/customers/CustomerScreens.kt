package com.inofarm.jogja.feature.customers

import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.FarmFormBar
import com.inofarm.jogja.feature.FinanceField
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.auth.userMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Buyer list with per-buyer totals (the accumulation Inofarm asked for) and the Excel import entry point. */
@Composable internal fun CustomerListScreen(session: FinanceSession, ticket: Long, repository: CustomerRepository, onBack: () -> Unit) {
    var type by rememberSaveable { mutableStateOf("consumer") }
    var query by rememberSaveable { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<Customer>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var importing by rememberSaveable { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    var showInactive by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Customer?>(null) }
    if (importing) { CustomerImportScreen(session, ticket, repository, type) { importing = false; reload++ }; return }
    LaunchedEffect(type, query, reload, showInactive) {
        delay(250); rows = null
        runCatching { repository.search(session, ticket, type, query, 100, includeInactive = showInactive) }.onSuccess { rows = it; error = null }.onFailure { rows = emptyList(); error = userMessage(it) }
    }
    editing?.let { customer -> CustomerEditSheet(session, ticket, repository, customer, onDone = { editing = null; reload++ }, onDismiss = { editing = null }) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = FarmSpace.Small, bottom = FarmSpace.Medium),
        verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        // Mockup Pembeli: back chevron, title with "Dipilih di form penjualan", the buyer types as a cream segmented control.
        Row(Modifier.offset(x = (-8).dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.size(FarmSpace.Touch).testTag("customers-back")) { FarmControlIcon(FarmIcon.ChevronLeft, "Kembali ke Keuangan") }
            Column(Modifier.weight(1f)) {
                Text("Daftar pembeli", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp), fontWeight = FontWeight.Bold)
                Text("Dipilih di form penjualan", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = colors.onSurfaceVariant)
            }
        }
        FarmSegmentedTabs(listOf("consumer" to "Perorangan", "retail" to "Retail", "partner" to "Mitra"), type, { type = it }, tagPrefix = "customers-type-",
            equalWidth = true, lifted = true)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().farmShadow(RoundedCornerShape(13.dp), listOf(FarmShadowLayer(1.dp, 2.dp, 0.08f)), colors.surface)
            .testTag("customers-search"), singleLine = true, placeholder = { Text("Cari nama atau nomor WhatsApp") },
            leadingIcon = { FarmControlIcon(FarmIcon.Search, null) }, shape = RoundedCornerShape(13.dp),
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = colors.surface, focusedContainerColor = colors.surface,
                unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent, focusedBorderColor = colors.primary))
        // Deactivated buyers leave the sale picker; the list can still show them to turn them back on.
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(showInactive, role = Role.Switch) { showInactive = it }
            .heightIn(min = FarmSpace.Touch).testTag("customers-show-inactive"), verticalAlignment = Alignment.CenterVertically) {
            Text("Tampilkan nonaktif", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Switch(showInactive, onCheckedChange = null)
        }
        error?.let { Notice("Daftar pembeli butuh koneksi. $it", true) }
        when (val list = rows) {
            null -> com.inofarm.jogja.core.design.FarmSkeleton("Memuat pembeli…", tag = "customers-loading") {
                com.inofarm.jogja.core.design.SkeletonBlock(64.dp * 4)
            }
            else -> if (list.isEmpty()) Text(if (query.isBlank()) "Belum ada pembeli. Impor dari Excel, atau catat penjualan dengan pembeli baru." else "Tidak ada pembeli yang cocok.",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            else Surface(Modifier.fillMaxWidth().farmCardShadow(), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
                Column {
                    val (tileIcon, tileTone) = when (type) { "partner" -> FarmIcon.Truck to FarmTone.Sales; "retail" -> FarmIcon.Store to FarmTone.Info
                        else -> FarmIcon.Account to FarmTone.Amber }
                    list.forEachIndexed { index, c ->
                        if (index > 0) HorizontalDivider(color = colors.surfaceVariant)
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Ubah pembeli") { editing = c }
                            .semantics(mergeDescendants = true) {}.testTag("customer-row-${c.id}").padding(horizontal = FarmSpace.Large, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            FarmIconTile(tileIcon, tone = tileTone)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(c.name, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
                                Text(listOf(c.whatsappDisplay ?: "Tanpa WhatsApp", if (c.purchases == 0) (if (c.source == "import") "dari impor, belum ada transaksi" else "belum ada transaksi")
                                    else "${c.purchases} transaksi").joinToString(" · "), style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                            }
                            if (!c.active) FarmStatusChip("Nonaktif", tone = FarmTone.Muted)
                            if (c.purchases > 0) Text(com.inofarm.jogja.feature.financehome.kg(java.math.BigDecimal(c.totalKg)),
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
    }
    // Buyers are added from the sale form; this page imports a list. The import is the bar's one action.
    val dark = LocalFarmTheme.current.dark
    Surface(Modifier.layout { measurable, constraints ->
        val bleed = FarmSpace.Page.roundToPx()
        val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + bleed * 2, minWidth = constraints.maxWidth + bleed * 2))
        layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
    }.then(if (dark) Modifier else Modifier.farmShadow(androidx.compose.ui.graphics.RectangleShape, listOf(FarmShadowLayer((-6).dp, 18.dp, 0.08f)), colors.surface)),
        color = colors.surface) {
        Button({ importing = true }, Modifier.fillMaxWidth().padding(start = FarmSpace.Page, end = FarmSpace.Page, top = 12.dp, bottom = 18.dp)
            .heightIn(min = 52.dp).testTag("customers-import"), shape = RoundedCornerShape(16.dp)) {
            FarmControlIcon(FarmIcon.Upload, null); Spacer(Modifier.width(8.dp)); Text("Impor dari Excel", fontWeight = FontWeight.Bold)
        }
    }
    }
}

/**
 * Ubah pembeli (2 Dec 2026): name, WhatsApp and type with Simpan; Nonaktifkan / Aktifkan lagi; Hapus for a buyer no sale
 * names. Every action waits for the server; a refused delete says the buyer is on a sale and leaves Nonaktifkan.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun CustomerEditSheet(session: FinanceSession, ticket: Long, repository: CustomerRepository, customer: Customer,
                                          onDone: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by rememberSaveable(customer.id) { mutableStateOf(customer.name) }
    var whatsapp by rememberSaveable(customer.id) { mutableStateOf(customer.whatsappDisplay.orEmpty()) }
    var type by rememberSaveable(customer.id) { mutableStateOf(customer.type) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var askDelete by remember { mutableStateOf(false) }
    var refusal by remember { mutableStateOf<com.inofarm.jogja.feature.admin.DeleteOutcome.InUse?>(null) }
    var deleteFailure by remember { mutableStateOf<String?>(null) }
    fun save(active: Boolean) {
        if (busy) return
        busy = true; error = null
        scope.launch {
            try { repository.update(session, ticket, customer, name, whatsapp, type, active); onDone() }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) { error = userMessage(failure) }
            finally { busy = false }
        }
    }
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface, shape = FarmShape.Sheet) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = FarmSpace.Page).padding(bottom = FarmSpace.Large)
            .testTag("customer-sheet"), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            Text("Ubah pembeli", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp), fontWeight = FontWeight.Bold)
            error?.let { Notice(it, true) }
            FinanceField("Nama", name, { name = it }, "customer-name", enabled = !busy)
            FinanceField("Nomor WhatsApp", whatsapp, { whatsapp = it }, "customer-whatsapp", keyboard = androidx.compose.ui.text.input.KeyboardType.Phone,
                hint = "Kosongkan bila tidak ada", enabled = !busy)
            FarmSegmentedTabs(listOf("consumer" to "Perorangan", "retail" to "Retail", "partner" to "Mitra"), type, { if (!busy) type = it },
                tagPrefix = "customer-type-", equalWidth = true)
            Button(onClick = { save(customer.active) }, enabled = !busy && name.isNotBlank(), shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("customer-save")) {
                com.inofarm.jogja.core.design.FarmButtonLabel("Simpan", busy)
            }
            OutlinedButton(onClick = { save(!customer.active) }, enabled = !busy, shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("customer-toggle")) {
                Text(if (customer.active) "Nonaktifkan" else "Aktifkan lagi", color = MaterialTheme.colorScheme.onSurface)
            }
            if (customer.active) Text("Pembeli nonaktif tidak muncul di form penjualan baru, tetapi tetap ada di penjualan lama.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { refusal = null; deleteFailure = null; askDelete = true }, enabled = !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("customer-delete")) {
                FarmControlIcon(FarmIcon.Trash, null); Spacer(Modifier.width(FarmSpace.Small)); Text("Hapus pembeli", fontWeight = FontWeight.SemiBold)
            }
        }
    }
    if (askDelete) FarmDangerDialog("Hapus ${customer.name}?", emptyList(), busy, refusal,
        onConfirm = {
            if (!busy) {
                busy = true; deleteFailure = null
                scope.launch {
                    try {
                        when (val outcome = repository.delete(session, ticket, customer)) {
                            com.inofarm.jogja.feature.admin.DeleteOutcome.Deleted -> { askDelete = false; onDone() }
                            is com.inofarm.jogja.feature.admin.DeleteOutcome.InUse -> refusal = outcome
                            is com.inofarm.jogja.feature.admin.DeleteOutcome.Failed -> deleteFailure = outcome.message
                        }
                    } finally { busy = false }
                }
            }
        },
        onDismiss = { if (!busy) askDelete = false },
        onDeactivateInstead = if (customer.active) { { askDelete = false; save(false) } } else null, failure = deleteFailure)
}

/** Pick an .xlsx or .csv, match columns, check on the server (dry run), then import. Duplicate numbers are skipped. */
@Composable private fun CustomerImportScreen(session: FinanceSession, ticket: Long, repository: CustomerRepository, type: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fileName by remember { mutableStateOf<String?>(null) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var nameColumn by remember { mutableStateOf<Int?>(null) }
    var phoneColumn by remember { mutableStateOf<Int?>(null) }
    var check by remember { mutableStateOf<ImportOutcome?>(null) }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var busy by remember { mutableStateOf(false) }
    // One id per sheet row for as long as this file is open, so pressing Impor again reports rows as already there.
    val rowIds = remember(sheet) { sheet?.rows?.associate { it.number to java.util.UUID.randomUUID().toString() }.orEmpty() }
    fun rows(): List<ImportRow> {
        val s = sheet ?: return emptyList()
        val n = nameColumn ?: return emptyList()
        return s.rows.map { ImportRow(it.number, it.cells.getOrElse(n) { "" }, phoneColumn?.let { p -> it.cells.getOrElse(p) { "" }.ifBlank { null } }, rowIds.getValue(it.number)) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            busy = true; check = null; message = null
            runCatching {
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "pembeli.xlsx"
                val type0 = context.contentResolver.getType(uri).orEmpty()
                val effective = if (type0.contains("csv") || name.endsWith(".csv", true)) "pembeli.csv" else "pembeli.xlsx"
                name to withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { SpreadsheetReader.read(effective, it) } }
            }.onSuccess { (name, read) ->
                fileName = name; sheet = read
                SpreadsheetReader.guessColumns(read.headers).let { (n, p) -> nameColumn = n; phoneColumn = p }
            }.onFailure { message = (it.message ?: "File belum bisa dibaca.") to true }
            busy = false
        }
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = FarmSpace.Medium),
            verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onDone, Modifier.size(FarmSpace.Touch).testTag("import-close")) { FarmControlIcon(FarmIcon.Close, "Batal") }
                Column(Modifier.weight(1f)) {
                    Text("Impor pembeli", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                    Text(com.inofarm.jogja.feature.sales.BuyerTypes.label(type), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            message?.let { (text, error) -> Notice(text, error) }
            OutlinedButton({ picker.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "text/csv", "text/comma-separated-values", "text/plain")) },
                Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("import-pick"), shape = RoundedCornerShape(14.dp), enabled = !busy) {
                Text(fileName?.let { "Ganti file ($it)" } ?: "Pilih file Excel (.xlsx) atau .csv")
            }
            val s = sheet
            if (s != null) {
                Text("${s.rows.size} baris dibaca. Kolom nama wajib; WhatsApp boleh kosong.", style = MaterialTheme.typography.bodyMedium)
                val options = s.headers.mapIndexed { i, h -> org.json.JSONObject().put("id", i.toString()).put("name", h.ifBlank { "Kolom ${i + 1}" }) }
                FarmChoiceChips("Kolom nama", nameColumn?.toString(), options, "import-name-column", scroll = true) { nameColumn = it.toInt(); check = null }
                FarmChoiceChips("Kolom WhatsApp", phoneColumn?.toString() ?: "none", options + org.json.JSONObject().put("id", "none").put("name", "Tidak ada"),
                    "import-phone-column", scroll = true) { phoneColumn = it.toIntOrNull(); check = null }
                check?.let { o ->
                    Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                        Count("${o.created}", "Pembeli baru", Modifier.weight(1f), FarmTone.Brand)
                        Count("${o.existing}", "Sudah ada, dilewati", Modifier.weight(1f), FarmTone.Neutral)
                        Count("${o.invalid}", "Perlu dicek", Modifier.weight(1f), FarmTone.Amber)
                    }
                    o.problems.take(20).forEach { (row, reason) -> Text("Baris $row: $reason", style = MaterialTheme.typography.bodySmall, color = FarmColors.Warning) }
                    if (o.invalid > 0) Text("Baris yang perlu dicek tidak diimpor. Perbaiki di Excel lalu impor lagi; pembeli yang sudah ada tidak akan dobel.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (sheet != null) FarmFormBar(saveTag = "import-cancel", onSave = onDone, mainTag = if (check == null) "import-check" else "import-run",
            mainLabel = if (check == null) "Periksa" else "Impor ${check!!.created} pembeli", saveLabel = "Batal", busy = busy,
            enabled = !busy && nameColumn != null, mainEnabled = !busy && nameColumn != null && (check == null || check!!.created > 0),
            onMain = {
                busy = true
                scope.launch {
                    val dry = check == null
                    runCatching { repository.importRows(session, ticket, type, rows(), dryRun = dry) }
                        .onSuccess { if (dry) check = it else { message = "${it.created} pembeli diimpor; ${it.existing} sudah ada." to false; onDone() } }
                        .onFailure { message = userMessage(it) to true }
                    busy = false
                }
            })
    }
}

@Composable private fun Count(value: String, label: String, modifier: Modifier, tone: FarmTone) {
    Column(modifier.background(if (tone == FarmTone.Brand) MaterialTheme.colorScheme.primaryContainer else if (tone == FarmTone.Amber) FarmColors.WarningSurface
        else MaterialTheme.colorScheme.surfaceVariant, FarmShape.Tile).padding(FarmSpace.Medium)) {
        Text(value, style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
