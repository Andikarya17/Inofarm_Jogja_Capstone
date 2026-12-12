package com.inofarm.jogja.feature.farmseason

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import kotlinx.coroutines.CancellationException
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private val WIB: ZoneId = ZoneId.of("Asia/Jakarta")

/** The list for the Beranda and whether a read is still running; [list] null after loading means "no list at all". */
internal data class FarmSeasonHomeState(val list: FarmSeasonList? = null, val loading: Boolean = true)

/**
 * The farm season list for the Beranda, read next to manager-home and never in its way. The device's copy shows first,
 * then the server's list replaces it. When a read fails, whatever is on screen stays and is marked as saved data with its
 * time; with nothing to show, [FarmSeasonHomeState.list] stays null and the Beranda keeps its plain greenhouse list.
 */
@Composable
internal fun rememberFarmSeasons(repository: FarmSeasonRepository, session: FinanceSession, ticket: Long, vararg refresh: Any?): FarmSeasonHomeState {
    var state by remember(session.token) { mutableStateOf(FarmSeasonHomeState()) }
    LaunchedEffect(session.token, *refresh) {
        if (state.list == null) try {
            repository.cached(session, ticket)?.let { state = state.copy(list = it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
        state = try {
            val fresh = repository.list(session, ticket)
            // A server answer remembers when it came, so a later failure can say how old it is.
            FarmSeasonHomeState(if (fresh.fromCache) fresh else fresh.copy(savedAt = System.currentTimeMillis()), false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            FarmSeasonHomeState(state.list?.copy(fromCache = true), false)
        }
    }
    return state
}

/** A quiet outline of the season section while its first read runs and the device has no copy yet. */
@Composable
internal fun FarmSeasonHomePlaceholder() {
    val shade = MaterialTheme.colorScheme.surfaceVariant
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "Memuat musim berjalan" }
        .testTag("farm-season-loading"), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        Box(Modifier.padding(top = FarmSpace.Small).width(180.dp).height(24.dp).background(shade, RoundedCornerShape(8.dp)))
        repeat(2) { Box(Modifier.fillMaxWidth().height(168.dp).background(shade, FarmShape.Card)) }
    }
}

/**
 * "Musim berjalan" on the Beranda (mockup Main and BerandaKosong): one card per running farm season with a row per
 * greenhouse, then the greenhouses that are in no running season. Without a running season it shows the empty state
 * that leads to Buat musim. [onOpenGreenhouse] opens a greenhouse's own page, as its old card did.
 */
@Composable
internal fun FarmSeasonHomeSection(
    sections: HomeSections,
    today: LocalDate,
    cachedAt: Long?,
    onOpenSeason: (String) -> Unit,
    onCreate: () -> Unit,
    onStartPlanting: (greenhouseId: String) -> Unit,
    onAddToSeason: (greenhouseId: String) -> Unit,
    onOpenGreenhouse: (greenhouseId: String, bounds: Rect?) -> Unit = { _, _ -> },
    /** Revisi pengguna 11 Des 2026: the Beranda shows the running seasons, then Catatan terbaru, then "Belum ikut musim" last. */
    showRunning: Boolean = true,
    showOutside: Boolean = true,
) {
    val running = sections.running
    Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        if (!showRunning) Unit
        else if (running.isNotEmpty()) {
            val create: @Composable () -> Unit = {
                TextButton(onCreate, Modifier.heightIn(min = FarmSpace.Touch).testTag("farm-season-create"),
                    contentPadding = PaddingValues(horizontal = FarmSpace.Small)) {
                    Box(Modifier.size(18.dp)) { FarmControlIcon(FarmIcon.Add, null) }
                    Spacer(Modifier.width(4.dp))
                    Text("Buat musim", style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp), fontWeight = FontWeight.SemiBold)
                }
            }
            // With a large font the link drops under the title rather than squeezing it into three lines.
            if (LocalDensity.current.fontScale > 1.3f) Column(Modifier.fillMaxWidth().padding(top = FarmSpace.Small)) {
                Heading("Musim berjalan · ${running.size}")
                create()
            } else Row(Modifier.fillMaxWidth().padding(top = FarmSpace.Small), verticalAlignment = Alignment.CenterVertically) {
                Heading("Musim berjalan · ${running.size}", Modifier.weight(1f))
                create()
            }
            cachedAt?.let { Updated(it, today) }
            running.forEach { SeasonCard(it, today, onOpenSeason, onStartPlanting, onOpenGreenhouse) }
        } else {
            Surface(Modifier.farmCardShadow().fillMaxWidth().testTag("farm-season-empty"), shape = FarmShape.Card,
                color = MaterialTheme.colorScheme.surface, border = farmCardEdge()) {
                FarmEmptyState(FarmIcon.Calendar, "Belum ada musim berjalan",
                    "Buat musim dulu, pilih greenhouse yang ikut, lalu mulai semai di tiap greenhouse. Panen, penjualan dan biaya akan dikelompokkan per musim.",
                    tone = FarmTone.Good, action = "Buat musim" to onCreate, actionTag = "farm-season-create")
            }
            cachedAt?.let { Updated(it, today) }
        }
        if (showOutside && sections.outside.isNotEmpty()) {
            val waiting = running.isNotEmpty()
            if (waiting) Heading("Belum ikut musim", Modifier.padding(top = FarmSpace.Small, start = FarmSpace.Tiny), size = 15)
            else Row(Modifier.fillMaxWidth().padding(top = FarmSpace.Small), verticalAlignment = Alignment.CenterVertically) {
                Heading("Belum ikut musim", Modifier.weight(1f))
                Text("${sections.outside.size} greenhouse", style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Card {
                sections.outside.forEachIndexed { index, gh ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    val id = gh.optString("id")
                    val name = gh.optString("name")
                    GreenhouseRow(
                        Modifier.testTag("farm-season-outside-$id"), name,
                        tile = { if (waiting) CodeTile(name) else FarmIconTile(FarmIcon.Greenhouse, tone = FarmTone.Good, size = 36.dp, shape = RoundedCornerShape(12.dp)) },
                        title = name,
                        detail = if (waiting) "Tidak bisa dicatat sebelum masuk musim" else "Belum ikut musim",
                        onClick = { bounds -> onOpenGreenhouse(id, bounds) },
                    ) { if (waiting) RowButton("Masukkan", outlined = true) { onAddToSeason(id) } }
                }
            }
            if (!waiting) Text("Pekerja hanya bisa mencatat di greenhouse yang sudah masuk musim.", Modifier.padding(horizontal = FarmSpace.Tiny),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Heading(label: String, modifier: Modifier = Modifier, size: Int = 18) {
    Text(label, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = size.sp),
        fontWeight = FontWeight.Bold)
}

/** Shown only when the list comes from the device's copy (the server could not be reached). */
@Composable
private fun Updated(savedAt: Long, today: LocalDate) {
    val at = Instant.ofEpochMilli(savedAt).atZone(WIB)
    val clock = "%02d.%02d WIB".format(at.hour, at.minute)
    val text = if (at.toLocalDate() == today) "Terakhir diperbarui $clock"
        else "Terakhir diperbarui ${FarmFormat.date(at.toLocalDate().toString())}, $clock"
    Text(text, Modifier.padding(horizontal = FarmSpace.Tiny).testTag("farm-season-cached"),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = MaterialTheme.colorScheme.surface, border = farmCardEdge()) {
        Column(content = content)
    }
}

@Composable
private fun SeasonCard(
    season: FarmSeason, today: LocalDate, onOpen: (String) -> Unit, onStartPlanting: (String) -> Unit, onOpenGreenhouse: (String, Rect?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val large = LocalDensity.current.fontScale > 1.3f
    val shown = FarmSeasonRules.visibleHomeMembers(season, emptyList())
    val harvested = shown.fold(BigDecimal.ZERO) { sum, m -> sum + m.harvestedKg }
    val ghCount = "${shown.size} greenhouse"
    Surface(Modifier.farmCardShadow().fillMaxWidth().testTag("farm-season-card-${season.id}"), shape = FarmShape.Card,
        color = colors.surface, border = farmCardEdge()) {
        Column {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Buka musim") { onOpen(season.id) }
                .padding(FarmSpace.Large),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(season.name, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp), fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("Mulai ${FarmFormat.date(season.startDate.toString())} · $ghCount",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                    if (large) FarmStatusChip("Berjalan", Modifier.padding(top = FarmSpace.Tiny), tone = FarmTone.Good)
                }
                if (!large) FarmStatusChip("Berjalan", tone = FarmTone.Good)
                Box(Modifier.size(18.dp)) {
                    CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { FarmControlIcon(FarmIcon.ChevronRight, null) }
                }
            }
            // Only once there is something to count, as in the mockup's second season.
            if (harvested.signum() > 0 || season.salesAmount.signum() > 0) {
                val values = SpanStyle(fontWeight = FontWeight.Bold, color = colors.onSurface)
                val labels = SpanStyle(color = colors.onSurfaceVariant)
                Text(buildAnnotatedString {
                    withStyle(values) { append(FarmFormat.kg(harvested.toPlainString())) }
                    withStyle(labels) { append(" dipanen · ") }
                    withStyle(values) { append(FarmFormat.money(season.salesAmount)) }
                    withStyle(labels) { append(" terjual") }
                }, Modifier.padding(start = FarmSpace.Large, end = FarmSpace.Large, bottom = FarmSpace.Medium).testTag("farm-season-totals-${season.id}"),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp))
            }
            HorizontalDivider(Modifier.padding(horizontal = FarmSpace.Large), color = colors.surfaceVariant)
            shown.forEachIndexed { index, member ->
                if (index > 0) HorizontalDivider(color = colors.surfaceVariant)
                MemberRow(season, member, today, onStartPlanting, onOpenGreenhouse)
            }
        }
    }
}

@Composable
private fun MemberRow(season: FarmSeason, member: FarmSeasonMember, today: LocalDate, onStartPlanting: (String) -> Unit, onOpenGreenhouse: (String, Rect?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val name = member.greenhouseName
    val varieties = member.groups.map { it.varietyName }.filter { it.isNotBlank() }.distinct().joinToString(" · ")
    val sowing = member.groups.mapNotNull { it.sowingDate }.minOrNull()
    val planted = member.groups.isNotEmpty()
    // The tile carries the greenhouse only when its whole name fits; a longer name leads the title instead.
    val prefix = if (tileCode(name) == name) "" else "$name · "
    val title = prefix + if (planted) varieties.ifBlank { "Varietas belum tercatat" } else "Belum mulai semai"
    val detail = when {
        !member.greenhouseActive -> "Greenhouse tidak aktif"
        sowing != null -> "Semai ${FarmFormat.dayMonth(sowing)} · HSS ${FarmSeasonRules.hss(sowing, today)}"
        planted -> "Tanggal semai belum tercatat"
        else -> "Musim mulai ${FarmFormat.date(season.startDate.toString())}"
    }
    GreenhouseRow(Modifier.testTag("farm-season-member-${member.greenhouseId}"), name, { CodeTile(name) }, title, detail,
        onClick = { bounds -> onOpenGreenhouse(member.greenhouseId, bounds) }) {
        when {
            !planted && member.greenhouseActive -> RowButton("Mulai semai") { onStartPlanting(member.greenhouseId) }
            member.harvestedKg.signum() > 0 -> Text(FarmFormat.kg(member.harvestedKg.toPlainString()),
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
            planted -> Text("Belum panen", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
        }
    }
}

/**
 * One greenhouse line: tile, bold title over a short line, and a trailing amount or action. With a large font the trailing
 * part moves under the text so neither is squeezed.
 */
@Composable
internal fun GreenhouseRow(
    modifier: Modifier, name: String, tile: @Composable () -> Unit, title: String, detail: String, onClick: (Rect?) -> Unit,
    trailing: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val large = LocalDensity.current.fontScale > 1.3f
    // Where the row sits on screen, so the greenhouse page can open out of it as it does from the old card.
    val bounds = remember { arrayOfNulls<Rect>(1) }
    Row(modifier.fillMaxWidth().onGloballyPositioned { bounds[0] = it.boundsInRoot() }
        .clickable(role = Role.Button, onClickLabel = "Buka $name") { onClick(bounds[0]) }
        .padding(horizontal = FarmSpace.Large, vertical = 13.dp),
        verticalAlignment = if (large) Alignment.Top else Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        tile()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
            if (large) Box(Modifier.padding(top = FarmSpace.Tiny)) { trailing() }
        }
        if (!large) trailing()
    }
}

/** The mockup's short greenhouse tile: the name itself when it is short ("GH1"), else its initials. */
@Composable
internal fun CodeTile(name: String) {
    val (container, content) = farmToneColors(FarmTone.Neutral)
    // The same square on every row (mockup 36), grown by exactly as much as its 12 sp code grows. Font scaling is not
    // linear, so 36.sp would grow less than the label and clip it at font 2,0.
    val side = 36.dp * with(LocalDensity.current) { 12.sp.toDp() / 12.dp }
    val code = tileCode(name)
    Box(Modifier.size(side).background(container, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        Text(code, style = MaterialTheme.typography.labelMedium.copy(fontSize = if (code.length > 3) 10.sp else 12.sp, lineHeight = 14.sp),
            fontWeight = FontWeight.ExtraBold, color = content, maxLines = 1, softWrap = false)
    }
}

internal fun tileCode(name: String): String {
    val clean = name.trim()
    if (clean.length <= 4) return clean
    val words = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
    return words.joinToString("") { word -> if (word.all(Char::isDigit)) word else word.first().uppercase() }.take(4)
}

@Composable
internal fun RowButton(label: String, outlined: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val padding = PaddingValues(horizontal = 14.dp)
    val text: @Composable RowScope.() -> Unit = { Text(label, style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp), fontWeight = FontWeight.SemiBold) }
    if (outlined) OutlinedButton(onClick, Modifier.heightIn(min = FarmSpace.Touch), shape = shape, contentPadding = padding,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface), content = text)
    else Button(onClick, Modifier.heightIn(min = FarmSpace.Touch), shape = shape, contentPadding = padding,
        colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceVariant, contentColor = colors.onSurface), content = text)
}
