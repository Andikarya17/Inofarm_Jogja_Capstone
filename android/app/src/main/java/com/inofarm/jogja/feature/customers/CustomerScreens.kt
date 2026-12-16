package com.inofarm.jogja.feature.customers

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.ShellBleed
import com.inofarm.jogja.feature.admin.DeleteOutcome
import com.inofarm.jogja.feature.auth.userMessage
import com.inofarm.jogja.feature.financehome.ButtonPair
import com.inofarm.jogja.feature.history.BotanicalLinkRow
import com.inofarm.jogja.feature.history.BotanicalOverline
import com.inofarm.jogja.feature.sales.BuyerTypes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

internal val BuyerKinds = listOf("consumer", "retail", "partner")

@Composable
private fun kindLook(type: String) = botanical.run { when (type) { "consumer" -> Triple(Glyph.User, sky, onSky); "retail" -> Triple(Glyph.Receipt, honey, onHoney); else -> Triple(Glyph.Orang, sage, ink) } }

internal fun Customer.note() = listOf(whatsappDisplay ?: "Tanpa WhatsApp", if (purchases == 0) "belum ada transaksi" else "$purchases transaksi").joinToString(" · ")

/** Pembeli (064): every buyer by type, found by name or number. */
@Composable
internal fun BuyerPage(rows: List<Customer>?, query: String, error: String?, search: (String) -> Unit, add: () -> Unit, import: () -> Unit, open: (Customer) -> Unit, retry: () -> Unit) {
    val c = botanical
    Column(Modifier.fillMaxSize().testTag("customers-page").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        ButtonPair({ BotanicalButton("Tambah", "customers-add", modifier = it, icon = Glyph.Plus, compact = true, click = add) }, { BotanicalButton("Impor Excel", "customers-import", modifier = it, icon = Glyph.Down, outline = true, compact = true, click = import) })
        Spacer(Modifier.height(14.dp))
        BotanicalField("Cari pembeli", query, search, "customers-search", placeholder = "Nama atau nomor WhatsApp")
        error?.let { Spacer(Modifier.height(12.dp)); BotanicalBanner(it, BannerTone.Bad); BotanicalLink("Coba lagi", "customers-retry", click = retry) }
        when {
            rows == null && error == null -> FarmSkeleton("Memuat pembeli…", Modifier.padding(top = 18.dp), tag = "customers-loading") { SkeletonRows(4, 72.dp) }
            rows.orEmpty().isEmpty() && error == null -> { Spacer(Modifier.height(12.dp)); BotanicalPanel {
                if (query.isBlank()) BotanicalEmpty(Glyph.Orang, "Belum ada pembeli", "Tambah satu per satu, impor dari Excel, atau catat penjualan dengan pembeli baru.", bg = c.honey, ink = c.onHoney)
                else BotanicalEmpty(Glyph.Orang, "Tidak ada pembeli yang cocok", "Periksa ejaan nama atau nomornya, atau tambah sebagai pembeli baru.", bg = c.honey, ink = c.onHoney) } }
        }
        BuyerKinds.forEach { type ->
            val own = rows.orEmpty().filter { it.type == type }
            if (own.isNotEmpty()) {
                val (icon, bg, ink) = kindLook(type)
                BotanicalOverline(BuyerTypes.label(type))
                BotanicalPanel { own.forEachIndexed { i, buyer -> if (i > 0) HorizontalDivider(color = c.outline)
                    BotanicalLinkRow(buyer.name, buyer.note(), icon, bg, ink, "customer-row-${buyer.id}", badge = "Nonaktif".takeUnless { buyer.active }) { open(buyer) } } }
            }
        }
        BotanicalHint("Ketuk pembeli untuk mengubah, menonaktifkan atau menghapus. Perorangan memakai harga tetap dari Kelola. Retail menawar per transaksi. Mitra memakai grade A, B atau C.", Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp))
    }
}

/** A buyer while it is typed; [id] is null for a new one. */
internal data class BuyerDraft(val id: String?, val name: String, val whatsapp: String, val type: String)

internal object BuyerRules {
    private val allowed = setOf(' ', '.', ',', '&', '(', ')', '\'', '-')
    /** Names of people and shops carry no digits (revisi pemilik 15 Des 2026). */
    fun nameError(name: String): String? = when {
        name.isBlank() -> "Isi nama pembeli."
        name.any(Char::isDigit) -> "Nama tidak boleh memakai angka."
        name.any { !it.isLetter() && it !in allowed } -> "Nama hanya boleh huruf, spasi dan tanda baca biasa."
        name.count(Char::isLetter) < 2 -> "Nama minimal 2 huruf."
        name.trim().length > 200 -> "Nama maksimal 200 karakter."
        else -> null
    }
    /** Digits counted with 62: 0812, +62 812 and 62812 are the same number. */
    fun digits(raw: String): String = raw.filter(Char::isDigit).let { if (it.startsWith("0")) "62" + it.drop(1) else it }
    fun phoneError(raw: String): String? = when {
        raw.isBlank() -> null
        raw.any { !it.isDigit() && it !in "+ -" } -> "Nomor hanya boleh angka, spasi, tanda + dan tanda hubung."
        digits(raw).length !in 10..14 -> "Nomor WhatsApp 10 sampai 14 angka."
        com.inofarm.jogja.feature.sales.WhatsappNumber.normalize(raw) == null -> "Nomor WhatsApp mulai dengan 08 atau 62."
        else -> null
    }
}

/** Tambah pembeli and Ubah pembeli (065, 066), with the same fields read back before anything is sent. */
@Composable
internal fun BuyerSheetBody(draft: BuyerDraft, stored: Customer?, reviewing: Boolean, checked: Boolean, busy: Boolean, message: String?, close: () -> Unit, edit: (BuyerDraft) -> Unit, review: () -> Unit, back: () -> Unit, save: () -> Unit,
    toggle: () -> Unit = {}, delete: () -> Unit = {}) {
    val c = botanical
    val title = if (draft.id == null) "Tambah pembeli" else "Ubah pembeli"
    BotanicalSheetBody(if (reviewing) "Ringkasan pembeli" else title, "customer-sheet", "customer-close", !busy, close) {
        message?.let { BotanicalBanner(it, BannerTone.Bad) }
        if (reviewing) {
            BotanicalKv(listOf(KvRow("Nama", draft.name.trim()), KvRow("Nomor WhatsApp", draft.whatsapp.trim().ifBlank { "Tidak diisi" }), KvRow("Jenis", BuyerTypes.label(draft.type))))
            ButtonPair({ BotanicalButton("Ubah", "customer-edit", !busy, it, outline = true, compact = true, click = back) }, { BotanicalButton(if (busy) "Menyimpan…" else "Simpan", "customer-confirm", !busy, it, Glyph.Check, compact = true, click = save) })
            return@BotanicalSheetBody
        }
        // Digits in a name show at once; an empty name waits for Simpan.
        val nameError = BuyerRules.nameError(draft.name)?.takeIf { checked || draft.name.any(Char::isDigit) && draft.name != stored?.name }
        val phoneError = BuyerRules.phoneError(draft.whatsapp)?.takeIf { checked }
        BotanicalField("Nama pembeli", draft.name, { edit(draft.copy(name = it.take(200))) }, "customer-name", placeholder = "Contoh: Toko Buah D", enabled = !busy, error = nameError)
        BotanicalField("Nomor WhatsApp", draft.whatsapp, { edit(draft.copy(whatsapp = it.take(40))) }, "customer-whatsapp", optional = true, placeholder = "0812-3456-7890", enabled = !busy, error = phoneError, hint = "Hanya terlihat oleh pengelola.",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BotanicalLabel("Jenis")
            val chips: @Composable (Modifier) -> Unit = { m -> BuyerKinds.forEach { type -> BotanicalChip(BuyerTypes.label(type), "customer-type-$type", draft.type == type, !busy, modifier = m) { edit(draft.copy(type = type)) } } }
            if (LocalDensity.current.fontScale > 1.3f) Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) { chips(Modifier.fillMaxWidth()) }
            else Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips(Modifier.weight(1f)) }
            if (stored != null && stored.purchases > 0) BotanicalHint("Sudah ada ${stored.purchases} transaksi. Nama baru ikut tampil di transaksi lama.", Modifier.padding(top = 4.dp))
        }
        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BotanicalButton("Simpan pembeli", "customer-save", !busy, Modifier.fillMaxWidth(), compact = true, click = review)
            if (stored != null) ButtonPair({ BotanicalButton(if (stored.active) "Nonaktifkan" else "Aktifkan lagi", "customer-toggle", !busy, it, outline = true, compact = true, click = toggle) },
                { BotanicalButton("Hapus permanen", "customer-delete", !busy, it, outline = true, danger = true, compact = true, click = delete) })
        }
    }
}

/** One row of the import preview: [state] is "baru", "sudah ada" or the server's reason. */
internal class ImportLine(val name: String, val whatsapp: String?, val type: String, val state: String, val reason: String = "")

/** Impor pembeli (068): pick a file, see what the server makes of it, then import the new rows. */
@Composable
internal fun ImportSheetBody(file: String?, lines: List<ImportLine>?, needsType: Boolean, type: String, busy: Boolean, message: String?, close: () -> Unit, pick: () -> Unit, pickType: (String) -> Unit, run: () -> Unit) {
    val c = botanical
    BotanicalSheetBody("Impor pembeli", "customer-import-sheet", "import-close", !busy, close) {
        message?.let { BotanicalBanner(it, BannerTone.Bad) }
        if (file == null || lines == null) {
            Text("Berkas .xlsx atau .csv dengan kolom Nama, Jenis (Perorangan, Retail, Mitra) dan WhatsApp. WhatsApp boleh kosong. Baris yang nomornya sudah ada dilewati.", style = Type.note, color = c.muted)
            BotanicalButton(if (busy) "Membaca berkas…" else "Pilih berkas", "import-pick", !busy, Modifier.fillMaxWidth(), Glyph.Doc, compact = true, click = pick)
            return@BotanicalSheetBody
        }
        if (needsType) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BotanicalLabel("Jenis untuk semua baris")
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { BuyerKinds.forEach { BotanicalChip(BuyerTypes.label(it), "import-type-$it", it == type, !busy) { pickType(it) } } }
            BotanicalHint("Berkas ini tidak punya kolom Jenis.")
        }
        val fresh = lines.count { it.state == "baru" }; val known = lines.count { it.state == "sudah ada" }; val wrong = lines.size - fresh - known
        val shape = RoundedCornerShape(22.dp)
        Column(Modifier.fillMaxWidth().border(1.dp, c.outline, shape).padding(17.dp)) {
            Text(file, style = Type.action, color = c.ink)
            Text(listOfNotNull("${lines.size} baris", "$fresh baru", "$known sudah ada", "$wrong perlu diperbaiki".takeIf { wrong > 0 }).joinToString(" · "), Modifier.padding(top = 2.dp, bottom = 8.dp), style = Type.note, color = c.muted)
            // New rows first, then what will not be imported; a long file shows its first rows.
            val shown = lines.sortedBy { when (it.state) { "baru" -> 1; "sudah ada" -> 2; else -> 0 } }.take(30)
            shown.forEachIndexed { i, line -> if (i > 0) HorizontalDivider(color = c.outline)
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val good = line.state == "baru"
                    Column(Modifier.weight(1f)) {
                        Text(line.name.ifBlank { "Tanpa nama" }, style = Type.kv, color = if (good) c.ink else c.muted)
                        if (line.state != "sudah ada") Text(if (good) line.whatsapp ?: "Tanpa WhatsApp" else line.reason, style = Type.caption, color = if (good) c.muted else c.error)
                    }
                    Text(if (good) "${BuyerTypes.label(line.type)} · baru" else if (line.state == "sudah ada") "dilewati, sudah ada" else "tidak diimpor", style = Type.kvValue, color = if (good) c.ink else c.muted, textAlign = TextAlign.End)
                }
            }
            if (lines.size > shown.size) BotanicalHint("${lines.size - shown.size} baris lain tidak ditampilkan.")
        }
        BotanicalButton(if (busy) "Mengimpor…" else if (fresh == 0) "Tidak ada pembeli baru" else "Impor $fresh pembeli", "import-run", !busy && fresh > 0, Modifier.fillMaxWidth(), compact = true, click = run)
    }
}

/** The manager's buyers, wired to the server: buyers are farm-wide and need a connection. */
@Composable internal fun CustomerListScreen(session: FinanceSession, ticket: Long, repository: CustomerRepository, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<Customer>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf<BuyerDraft?>(null) }
    var stored by remember { mutableStateOf<Customer?>(null) }
    var reviewing by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf("") }
    var usedBy by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf<String?>(null) }
    BackHandler(onBack = onBack)
    LaunchedEffect(query, reload) {
        if (query.isNotBlank()) delay(250)
        try {
            rows = coroutineScope { BuyerKinds.map { type -> async { repository.search(session, ticket, type, query, 100, includeInactive = true) } }.awaitAll() }.flatten().sortedBy { !it.active }
            error = null
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = "Daftar pembeli butuh koneksi. ${userMessage(failure)}" }
    }
    fun start(buyer: Customer?) { stored = buyer; draft = BuyerDraft(buyer?.id, buyer?.name.orEmpty(), buyer?.whatsappDisplay.orEmpty(), buyer?.type ?: "retail"); reviewing = false; checked = false; message = null }
    fun close() { draft = null; stored = null; ask = "" }
    fun act(work: suspend () -> Unit) {
        if (busy) return
        busy = true; message = null
        scope.launch {
            try { work() } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { message = if (failure is java.io.IOException) "Tidak ada koneksi. Isian tetap di layar; coba lagi." else userMessage(failure); reviewing = false }
            finally { busy = false }
        }
    }
    // One id per open form, so saving again after a lost answer does not add the buyer twice.
    val newId = remember(draft == null) { UUID.randomUUID().toString() }
    Column(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize()) {
        BotanicalTop("Pembeli", onBack, "customers-back")
        done?.let { BotanicalBanner(it, BannerTone.Ok, Modifier.padding(horizontal = 20.dp).padding(bottom = 12.dp)) }
        BuyerPage(rows, query, error, { query = it }, { done = null; start(null) }, { done = null; importing = true }, { done = null; start(it) }, { reload++ })
    }
    draft?.let { typed ->
        val old = stored
        BotanicalSheet(busy, ::close) { BuyerSheetBody(typed, old, reviewing, checked, busy, message, ::close, { draft = it }, {
            checked = true
            if ((BuyerRules.nameError(typed.name) == null || typed.name == old?.name) && BuyerRules.phoneError(typed.whatsapp) == null) { message = null; reviewing = true }
        }, { reviewing = false }, { act {
            if (old == null) {
                val saved = repository.addOne(session, ticket, typed.type, newId, typed.name, typed.whatsapp)
                if (saved != newId) throw IllegalArgumentException("Nomor WhatsApp ini sudah dipakai pembeli lain di jenis yang sama.")
            } else repository.update(session, ticket, old, typed.name, typed.whatsapp, typed.type, old.active)
            done = "${typed.name.trim()} tersimpan."; close(); reload++
        } }, { act { val buyer = old!!; repository.update(session, ticket, buyer, buyer.name, buyer.whatsappDisplay, buyer.type, !buyer.active); done = "${buyer.name} ${if (buyer.active) "dinonaktifkan" else "aktif lagi"}."; close(); reload++ } },
            { ask = if (old!!.purchases > 0) { usedBy = old.purchases; "used" } else "delete" }) }
        val buyer = old
        if (buyer != null) when (ask) {
            "used" -> BuyerInUseDialog(buyer, usedBy, busy, { ask = ""; act { repository.update(session, ticket, buyer, buyer.name, buyer.whatsappDisplay, buyer.type, false); done = "${buyer.name} dinonaktifkan."; close(); reload++ } }) { ask = "" }
            "delete" -> BotanicalDialog("Hapus ${buyer.name}?", "Pembeli ini belum pernah dipakai di penjualan. Penghapusan tidak bisa dibatalkan.", "Hapus", "Kembali", { act {
                when (val outcome = repository.delete(session, ticket, buyer)) {
                    DeleteOutcome.Deleted -> { done = "${buyer.name} dihapus."; close(); reload++ }
                    is DeleteOutcome.InUse -> { usedBy = outcome.reasons.sumOf { it.count }; ask = "used" }
                    is DeleteOutcome.Failed -> { ask = ""; message = outcome.message }
                }
            } }, { ask = "" }, "customer-delete-dialog", "customer-delete-confirm", bg = botanical.terra, ink = botanical.onTerra, busy = busy)
        }
    }
    if (importing) CustomerImport(session, ticket, repository, { importing = false }) { done = it; importing = false; reload++ }
}

/** Hapus pembeli refused (067): what uses the buyer, with Nonaktifkan in its place. */
@Composable
internal fun BuyerInUseDialog(buyer: Customer, used: Int, busy: Boolean, deactivate: () -> Unit, close: () -> Unit) =
    BotanicalDialog("Masih dipakai", usedText(buyer, used), if (buyer.active) "Nonaktifkan" else "Mengerti", "Kembali", if (buyer.active) deactivate else close, close, "customer-in-use", "customer-deactivate-instead",
        bg = botanical.terra, ink = botanical.onTerra, danger = false, busy = busy)

internal fun usedText(buyer: Customer, used: Int) = "${buyer.name} sudah punya $used transaksi, jadi tidak bisa dihapus permanen." + if (buyer.active) " Nonaktifkan supaya tidak muncul di form penjualan." else " Pembeli ini sudah nonaktif."

@Composable
private fun CustomerImport(session: FinanceSession, ticket: Long, repository: CustomerRepository, close: () -> Unit, imported: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var file by remember { mutableStateOf<String?>(null) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var lines by remember { mutableStateOf<List<ImportLine>?>(null) }
    var type by remember { mutableStateOf("retail") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    // One id per row while this file is open: a second Impor reports the rows as already there.
    val ids = remember(sheet) { sheet?.rows?.associate { it.number to UUID.randomUUID().toString() }.orEmpty() }
    fun typeColumn() = sheet?.headers?.indexOfFirst { h -> listOf("jenis", "tipe", "type").any { h.lowercase().contains(it) } }?.takeIf { it >= 0 }
    fun rowType(cells: List<String>): String? = typeColumn()?.let { i -> cells.getOrElse(i) { "" }.trim().lowercase().let { v -> when { v.startsWith("perorang") || v == "consumer" -> "consumer"; v.startsWith("retail") || v.startsWith("toko") -> "retail"; v.startsWith("mitra") || v == "partner" -> "partner"; else -> null } } } ?: type.takeIf { typeColumn() == null }
    suspend fun send(read: Sheet, dry: Boolean): List<ImportLine> {
        val (name, phone) = SpreadsheetReader.guessColumns(read.headers)
        requireNotNull(name) { "Kolom Nama tidak ditemukan. Beri judul kolom \"Nama\" di baris pertama." }
        val typed = read.rows.map { row -> Triple(row, ImportRow(row.number, row.cells.getOrElse(name) { "" }, phone?.let { p -> row.cells.getOrElse(p) { "" }.ifBlank { null } }, ids[row.number] ?: UUID.randomUUID().toString()), rowType(row.cells)) }
        val result = typed.filter { it.third == null }.map { (_, row, _) -> ImportLine(row.name, row.whatsapp, "", "invalid", "Jenis harus Perorangan, Retail atau Mitra.") }.toMutableList()
        BuyerKinds.forEach { kind ->
            // Names with digits follow the form's own rule, so a file cannot bring in what the form refuses.
            val (good, bad) = typed.filter { it.third == kind }.map { it.second }.partition { BuyerRules.nameError(it.name) == null }
            result += bad.map { ImportLine(it.name, it.whatsapp, kind, "invalid", BuyerRules.nameError(it.name).orEmpty()) }
            if (good.isNotEmpty()) {
                val answers = repository.importAnswers(session, ticket, kind, good, dry)
                result += good.map { row -> val answer = answers[row.row]; ImportLine(row.name, row.whatsapp, kind, when (answer?.first) { "created" -> "baru"; "existing" -> "sudah ada"; else -> "invalid" }, answer?.second.orEmpty()) }
            }
        }
        return result
    }
    fun work(block: suspend () -> Unit) { if (busy) return; busy = true; message = null
        scope.launch { try { block() } catch (cancelled: CancellationException) { throw cancelled } catch (failure: Exception) { message = if (failure is java.io.IOException) "Tidak ada koneksi. Coba lagi saat online." else failure.message ?: userMessage(failure) } finally { busy = false } } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let { work {
        val (name, read) = withContext(Dispatchers.IO) {
            val shown = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "pembeli.xlsx"
            val csv = context.contentResolver.getType(uri).orEmpty().contains("csv") || shown.endsWith(".csv", true)
            shown to context.contentResolver.openInputStream(uri)!!.use { SpreadsheetReader.read(if (csv) "pembeli.csv" else "pembeli.xlsx", it) }
        }
        lines = null; sheet = read; file = name
        lines = send(read, true)
    } } }
    BotanicalSheet(busy, close) {
        ImportSheetBody(file, lines, typeColumn() == null, type, busy, message, close,
            { picker.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "text/csv", "text/comma-separated-values", "text/plain")) },
            { type = it; sheet?.let { read -> work { lines = send(read, true) } } }) { sheet?.let { read -> work { val saved = send(read, false); imported("${saved.count { it.state == "baru" }} pembeli diimpor, ${saved.count { it.state == "sudah ada" }} dilewati karena sudah ada.") } } }
    }
}
