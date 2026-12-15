package com.inofarm.jogja.feature.admin

import com.inofarm.jogja.core.design.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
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
import com.inofarm.jogja.core.design.FarmControlIcon
import com.inofarm.jogja.core.design.FarmFact
import com.inofarm.jogja.core.design.FarmIcon
import com.inofarm.jogja.core.design.FarmShape
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.core.design.IdrGrouping
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.FarmEntrySteps
import com.inofarm.jogja.feature.LocalCanopyForm
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.auth.userMessage
import com.inofarm.jogja.feature.sales.SalePricing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val QUALITIES = listOf("saleable" to "Layak", "defective" to "Cacat")
private val WIB = ZoneId.of("Asia/Jakarta")
private val SHORT_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("id-ID"))

/** "Diubah 25 Nov 2026" (WIB). The API sends no editor name, so only the date is shown. */
internal fun changedOn(updatedAt: String?): String? =
    updatedAt?.let { runCatching { "Diubah " + SHORT_DATE.format(Instant.parse(it).atZone(WIB)) }.getOrNull() }

private fun tagKey(name: String) = SalePricing.key(name).replace(' ', '-')

private fun typed(price: ConsumerPrice?): String = price?.let {
    BigDecimal(it.pricePerKg).stripTrailingZeros().let { value -> if (value.scale() < 0) value.setScale(0) else value }.toPlainString().replace('.', ',')
}.orEmpty()

/**
 * Harga perorangan (Kelola, Data master): one per-kg price per variety and quality for the final consumer. It only fills the
 * price when a sale is recorded; the sale keeps its own price. Retail and partner prices are negotiated per sale, so they are not here.
 */
@Composable
internal fun ConsumerPriceScreen(session: FinanceSession, ticket: Long, repository: ConsumerPriceRepository, onBack: () -> Unit) {
    var prices by remember { mutableStateOf<List<ConsumerPrice>?>(null) }
    var varieties by remember { mutableStateOf<List<String>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var saved by remember { mutableStateOf<String?>(null) }
    var conflict by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<ConsumerPriceDraft?>(null) }
    LaunchedEffect(session.scope.key, reload) {
        try {
            coroutineScope {
                val list = async { repository.list(session, ticket) }
                val names = async { repository.varietyNames(session, ticket) }
                prices = list.await(); varieties = names.await(); error = null
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = userMessage(failure); if (prices == null) prices = emptyList() }
    }
    val edit = { name: String, quality: String ->
        val price = ConsumerPrices.find(prices.orEmpty(), name, quality)
        saved = null
        conflict = null
        editing = ConsumerPriceDraft(price?.id, name, quality, typed(price), price?.version)
    }
    BotanicalPriceList(prices, varieties, error, saved, conflict, onBack, { reload++ }, edit, edit)
    editing?.let { draft ->
        ConsumerPriceSheet(session, ticket, repository, draft, varieties = varieties, prices = prices.orEmpty(), previous = ConsumerPrices.find(prices.orEmpty(), draft.varietyName, draft.quality), onDismiss = { editing = null }, onSaved = { price ->
            prices = prices.orEmpty().filterNot { it.id == price.id } + price
            saved = "Harga ${price.varietyName} (${QUALITIES.first { it.first == price.quality }.second}) tersimpan: ${ConsumerPrices.display(price)}."
            conflict = null; editing = null
        }, onConflict = { message -> conflict = message; saved = null; editing = null; reload++ })
    }
}

/** Step 1 of 2 is the price; step 2 is the Ringkasan with Ubah / Simpan. Save goes straight to the server. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConsumerPriceSheet(session: FinanceSession, ticket: Long, repository: ConsumerPriceRepository, start: ConsumerPriceDraft,
                               previous: ConsumerPrice?, varieties: List<String>, prices: List<ConsumerPrice>, onDismiss: () -> Unit, onSaved: (ConsumerPrice) -> Unit, onConflict: (String) -> Unit) {
    var price by rememberSaveable(start.varietyName, start.quality) { mutableStateOf(start.price) }
    var summary by rememberSaveable(start.varietyName, start.quality) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var variety by rememberSaveable(start.varietyName, start.quality) { mutableStateOf(start.varietyName) }
    var quality by rememberSaveable(start.varietyName, start.quality) { mutableStateOf(start.quality) }
    val qualityLabel = QUALITIES.first { it.first == quality }.second
    val draft = start.copy(varietyName = variety, quality = quality, price = price)
    if (!summary) {
        val choices = if (start.id == null) varieties else listOf(start.varietyName)
        val available = { name: String, kind: String -> start.id != null || ConsumerPrices.find(prices, name, kind) == null }
        BotanicalSheet(false, onDismiss) {
            BotanicalPriceFields(choices, variety, quality, price,
                selectVariety = { selected ->
                    variety = selected
                    if (!available(selected, quality)) quality = QUALITIES.firstOrNull { available(selected, it.first) }?.first ?: quality
                    error = null
                }, selectQuality = { quality = it; error = null }, edit = { price = it; error = null },
                canSelectQuality = { available(variety, it) }, error = error, close = onDismiss,
                review = { runCatching { draft.wirePrice() }.onSuccess { summary = true }.onFailure { error = it.message } },
                changing = start.id != null, failure = failure)
        }
        return
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surface, shape = FarmShape.Sheet,
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) }) {
        CompositionLocalProvider(LocalCanopyForm provides true) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = FarmSpace.Page).padding(bottom = FarmSpace.Large).testTag("consumer-price-sheet"),
                verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Ringkasan harga", Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("$variety · $qualityLabel", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.testTag("consumer-price-close")) { FarmControlIcon(FarmIcon.Close, "Batal") }
                }
                FarmEntrySteps(2)
                failure?.let { Notice(it, true) }
                Text("Periksa sekali lagi. Menyimpan perlu internet.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                KelolaCard {
                    Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                        FarmFact("Varietas", variety)
                        FarmFact("Kualitas", qualityLabel)
                        FarmFact("Harga baru", com.inofarm.jogja.feature.financehome.rupiah(BigDecimal(draft.wirePrice())) + "/kg", prominent = true)
                        previous?.let { FarmFact("Harga sebelumnya", ConsumerPrices.display(it)) }
                    }
                }
                Text("Mengubah harga tidak mengubah penjualan yang sudah tersimpan.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                    OutlinedButton(onClick = { summary = false; failure = null }, enabled = !busy, shape = FarmShape.Control,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("consumer-price-back")) { Text("Ubah") }
                    Button(onClick = {
                        busy = true; failure = null
                        scope.launch {
                            runCatching { repository.save(session, ticket, draft) }.onSuccess { onSaved(it) }.onFailure { if (ConsumerPrices.isConflict(it)) onConflict(userMessage(it)) else failure = userMessage(it) }
                            busy = false
                        }
                    }, enabled = !busy, shape = FarmShape.Control, modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("consumer-price-save")) {
                        com.inofarm.jogja.core.design.FarmButtonLabel("Simpan", busy)
                    }
                }
            }
        }
    }
}

@Composable
internal fun BotanicalPriceList(prices: List<ConsumerPrice>?, varieties: List<String>, error: String?, saved: String?, conflict: String?,
    back: () -> Unit, retry: () -> Unit, add: (String, String) -> Unit, open: (String, String) -> Unit) {
    val c = botanical
    val combinations = varieties.flatMap { name -> QUALITIES.map { (quality, title) ->
        PriceOption(name, quality, title, ConsumerPrices.find(prices.orEmpty(), name, quality))
    } }
    val stored = combinations.filter { it.price != null }
    val unset = combinations.filter { it.price == null }
    val next = unset.firstOrNull()
    var showUnset by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(c.background).testTag("consumer-price-page")) {
        BotanicalTop("Harga pembeli perorangan", back, "kelola-back")
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("consumer-price-list"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item("intro") {
                val count = if (prices != null && error == null) " ${stored.size} aktif." else ""
                Text("Dipakai otomatis saat menjual ke pembeli perorangan. Retail dan mitra memakai harga transaksi.$count",
                    Modifier.padding(horizontal = 4.dp), style = BotanicalType.saleDetail, color = c.muted)
            }
            conflict?.let { item("conflict") { Notice("$it Daftar sudah dimuat ulang; ubah lagi bila perlu.", true) } }
            saved?.let { item("saved") { com.inofarm.jogja.feature.FarmInfoNote(it, tone = FarmTone.Sales) } }
            error?.let {
                item("error") {
                    Notice("$it Butuh koneksi untuk melihat dan mengubah harga.", true)
                    BotanicalButton("Coba lagi", "consumer-price-retry", outline = true, click = retry)
                }
            }
            if (prices == null && error == null) item("loading") {
                FarmSkeleton("Memuat harga…", tag = "consumer-price-loading") { SkeletonRows(4, 64.dp) }
            }
            if (prices != null && varieties.isEmpty() && error == null) item("none") {
                Text("Belum ada varietas. Tambah varietas di pengaturan greenhouse, lalu atur harganya di sini.",
                    style = BotanicalType.body, color = c.muted)
            }
            if (stored.isNotEmpty()) item("stored") {
                PriceOptionPanel(stored, open)
            }
            if (prices != null && unset.isNotEmpty()) {
                if (showUnset || stored.isEmpty()) {
                    item("missing-title") { Text("Harga belum diatur", Modifier.padding(start = 4.dp), style = BotanicalType.section, color = c.ink) }
                    item("missing") { PriceOptionPanel(unset, open) }
                }
            }
            item("note") {
                Text("Ketuk untuk mengubah harga. Perubahan harga tidak mengubah transaksi yang sudah tersimpan.",
                    Modifier.padding(horizontal = 4.dp), style = BotanicalType.hint, color = c.muted)
            }
            if (prices != null && unset.isNotEmpty() && stored.isNotEmpty() && !showUnset) item("missing-action") {
                TextButton({ showUnset = true }, Modifier.testTag("consumer-price-unset")) {
                    Text("Lihat harga yang belum diatur", style = BotanicalType.label, color = c.ink)
                }
            }
        }
        BotanicalBottom {
            BotanicalButton("Tambah harga", "consumer-price-new", next != null && prices != null && error == null,
                Modifier.fillMaxWidth(), icon = BotanicalIcon.Plus) { if (next != null) add(next.name, next.quality) }
        }
    }
}

private data class PriceOption(val name: String, val quality: String, val label: String, val price: ConsumerPrice?)

@Composable
private fun PriceOptionPanel(rows: List<PriceOption>, open: (String, String) -> Unit) {
    val c = botanical
    BotanicalPanel {
        rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = c.outline)
            val detail = row.price?.let { ConsumerPrices.display(it).replace("/kg", " per kg") } ?: "Diketik saat menjual"
            ManageLine("${row.name} · ${row.label}", detail, BotanicalIcon.Tag,
                "consumer-price-${row.quality}-${tagKey(row.name)}", true, c.sky, c.onSky) {
                open(row.name, row.quality)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BotanicalPriceFields(varieties: List<String>, variety: String, quality: String, price: String,
    selectVariety: (String) -> Unit, selectQuality: (String) -> Unit, edit: (String) -> Unit,
    canSelectQuality: (String) -> Boolean, error: String?, close: () -> Unit, review: () -> Unit,
    changing: Boolean = false, failure: String? = null) {
    BotanicalSheetBody(if (changing) "Ubah harga" else "Tambah harga", "consumer-price-sheet", "consumer-price-close", true, close) {
        failure?.let { Notice(it, true) }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Varietas", style = BotanicalType.fieldLabel, color = botanical.ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                varieties.forEach { name ->
                    PriceChoice(name, "consumer-variety-${tagKey(name)}", name == variety, !changing) { selectVariety(name) }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Kualitas", style = BotanicalType.fieldLabel, color = botanical.ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QUALITIES.filter { !changing || it.first == quality }.forEach { (key, label) ->
                    PriceChoice(label, "consumer-quality-$key", key == quality, !changing && canSelectQuality(key)) { selectQuality(key) }
                }
            }
            if (!changing && QUALITIES.any { !canSelectQuality(it.first) }) {
                Text("Harga yang sudah ada bisa diubah dari daftar.", style = BotanicalType.hint, color = botanical.muted)
            }
        }
        BotanicalField("Harga per kg", price, edit, "consumer-price-input", error = error, prefix = "Rp",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), visual = IdrGrouping)
        BotanicalButton("Simpan", "consumer-price-submit", canSelectQuality(quality), Modifier.fillMaxWidth(), compact = true, click = review)
    }
}

@Composable
private fun PriceChoice(label: String, tag: String, selected: Boolean, enabled: Boolean, pick: () -> Unit) {
    val c = botanical
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.heightIn(min = 44.dp).clip(shape).background(if (selected) c.sage else c.surface)
        .border(if (selected) 2.dp else 1.5.dp, if (selected) c.ink else c.outline, shape)
        .testTag(tag).selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = pick)
        .padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(label, style = BotanicalType.chip, color = if (selected || enabled) c.ink else c.muted)
    }
}
