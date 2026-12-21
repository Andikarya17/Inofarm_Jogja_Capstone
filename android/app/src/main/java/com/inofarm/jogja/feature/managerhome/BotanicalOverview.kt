package com.inofarm.jogja.feature.managerhome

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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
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

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.geometry.Offset
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.ManualMeasurement
import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.farmseason.FarmSeasonMember
import java.time.LocalDate
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.math.BigDecimal
import org.json.JSONObject

private val indonesian = Locale.forLanguageTag("id-ID")
private fun LocalDate.label(format: String = "d MMM") = format(DateTimeFormatter.ofPattern(format, indonesian))
private fun String?.date() = this?.let { runCatching { Instant.parse(it).atZone(ActivityDraft.WIB).toLocalDate() }.getOrNull() }

@Composable
internal fun HomeSeasons(running: List<FarmSeason>, open: (String) -> Unit, create: () -> Unit) {
    val c = botanical
    Column(Modifier.padding(horizontal = 20.dp).padding(top = 26.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Musim", Modifier.weight(1f).semantics { heading() }, style = Type.heading, color = c.ink)
            Row(Modifier.heightIn(min = 44.dp).testTag("farm-season-create").clickable(role = Role.Button, onClick = create)
                .padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph.Plus.Draw(18)
                Spacer(Modifier.width(4.dp))
                Text("Buat musim", style = Type.action, textDecoration = TextDecoration.Underline, color = c.ink)
            }
        }
        if (running.isEmpty()) Text("Belum ada musim berjalan", style = Type.body, color = c.muted)
        running.forEach { farm ->
            val count = farm.members.count { it.greenhouseActive && it.open }
            BotanicalPanel(Modifier.testTag("farm-season-${farm.id}"), c.background, { open(farm.id) }) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    BotanicalMedal(Glyph.Musim)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(farm.name, style = Type.action, color = c.ink)
                        Text("Berjalan sejak ${farm.startDate.label()} · $count GH", style = Type.saleDetail, color = c.muted)
                    }
                    if (LocalDensity.current.fontScale < 1.4f) Text("Berjalan",
                        Modifier.background(c.successContainer, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
                        style = Type.caption, fontWeight = FontWeight.Bold, color = c.success)
                    Glyph.Next.Draw(20)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeHouse(card: JSONObject, farm: FarmSeason?, member: FarmSeasonMember?, measurement: ManualMeasurement?,
    today: LocalDate, missing: Boolean, open: () -> Unit, sow: () -> Unit) {
    val id = card.getString("id")
    val name = card.getString("name")
    val period = card.getJSONObject("period")
    val group = member?.groups?.find { it.id == period.text("group_id") } ?: member?.groups?.firstOrNull()
    val sowing = group?.sowingDate
    val future = sowing != null && sowing > today
    val empty = group == null && period.text("state") !in listOf("ready", "needs_review")
    val c = botanical
    val large = LocalDensity.current.fontScale > 1.15f
    val modifier = Modifier.padding(horizontal = 20.dp).padding(top = 12.dp).testTag("manager-greenhouse-$id")
    val season = farm?.name ?: period.text("season_name")
    val variety = member?.varieties ?: period.text("variety")
    if (empty) {
        Row(modifier.fillMaxWidth().drawBehind {
            drawRoundRect(c.outline, cornerRadius = CornerRadius(22.dp.toPx()),
                style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))))
        }
            .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BotanicalMedal(Glyph.Gh, c.variant)
            Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = open)) {
                Text(name, style = Type.page, color = c.ink)
                Text(season?.let { "$it · belum semai" } ?: "Kosong, belum ikut musim", style = Type.saleDetail, color = c.muted)
            }
            OutlinedButton(onClick = sow, modifier = Modifier.widthIn(min = 124.dp, max = 145.dp).heightIn(min = 48.dp),
                border = BorderStroke(1.5.dp, c.ink), shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(12.dp)) {
                Text("Mulai semai", style = Type.action, color = c.ink)
            }
        }
        return
    }
    BotanicalPanel(modifier, if (future) c.background else c.surface, open) {
        Column(Modifier.padding(if (future) 16.dp else 18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val date = if (future) "tanggal semai ${sowing?.label()}, belum tiba" else sowing?.let { "semai ${it.label("d MMM yyyy")}" }
            GreenhouseCardHead(name, variety, listOfNotNull(season ?: "Belum ikut musim", date).joinToString(" · "), future)
            if (!future) {
                val age = period.optJSONObject("manual_age")
                val last = age?.text("occurred_at").date()
                val ageText = age?.text("day")?.let { "${age.text("basis").orEmpty().uppercase()} $it" }
                GreenhouseCardStats(ageText, last, period.optJSONObject("phase")?.text("value"), measurement, large)
                val measured = measurement?.at?.atZone(ActivityDraft.WIB)?.toLocalDate() == today
                val status = when {
                    measurement?.queued == true -> "Pengukuran belum terkirim"
                    missing -> "Belum diukur hari ini"
                    measured -> "Sudah diukur hari ini"
                    else -> null
                }
                if (status != null) {
                    val ok = measured && !missing && measurement?.queued == false
                    val ink = if (ok) c.success else c.onTerra
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (if (ok) Glyph.Check else Glyph.Alert).Draw(18, ink)
                        Text(status, style = Type.fieldLabel, color = ink)
                    }
                }
            }
        }
    }
}

@Composable
internal fun GreenhouseCardHead(name: String, variety: String?, detail: String, future: Boolean = false,
    showNext: Boolean = true, worker: Boolean = false) {
    val c = botanical
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (future) BotanicalMedal(Glyph.Musim, c.honey, c.onHoney)
        else Box(Modifier.size(56.dp).background(c.sage, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
            Glyph.Tunas.Draw(32, line = true)
        }
        Column(Modifier.weight(1f)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, if (worker) Modifier.semantics { heading() } else Modifier, style = Type.page, color = c.ink)
                if (variety != null) Text(variety, Modifier.padding(top = 6.dp), style = Type.body,
                    fontWeight = FontWeight.SemiBold, color = c.ink)
            }
            Text(detail, style = Type.saleDetail, color = c.muted)
        }
        if (showNext) Glyph.Next.Draw(20)
    }
}

@Composable
internal fun GreenhouseCardStats(age: String?, ageDate: LocalDate?, phase: String?, measurement: ManualMeasurement?,
    large: Boolean, worker: Boolean = false) {
    val c = botanical
    val stats = listOf(
        Triple("Umur terakhir", age ?: "Belum", ageDate?.let { "dicatat ${it.label()}" } ?: if (age == null) "dicatat" else ""),
        Triple("Fase", phase ?: "—", ""),
        Triple("EC terakhir", measurement?.ec?.replace('.', ',') ?: "—", measurement?.takeIf { !worker || it.ec != null }?.let {
            "mS/cm · PPM ${it.ppm ?: "kosong"}" } ?: "Belum tersedia"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        stats.chunked(if (large) 1 else 3).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, value, hint) ->
                    val sky = label == "EC terakhir"
                    val ink = if (sky) c.onSky else c.muted
                    Column(Modifier.weight(1f).fillMaxHeight().background(if (sky) c.sky else c.background, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(label, style = Type.caption, color = ink)
                        // A third of the card is narrower than "pembesaran", so a long phase name goes word by word.
                        if (label == "Fase" && !large && value.split(' ').any { it.length > 8 })
                            value.split(' ').forEach { FitText(it, Type.cardTitle.copy(fontSize = 13.5.sp, lineHeight = 18.sp), c.ink) }
                        else Text(value, style = if (label == "Fase") Type.cardTitle else Type.action.copy(fontSize = 18.sp, lineHeight = 25.sp), color = c.ink)
                        if (hint.isNotBlank()) Text(hint, style = Type.caption, color = ink)
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeHouseTitle(season: String?, count: Int, total: Int) {
    HeadWithNote("Greenhouse saya", if (season == null) "$total GH" else "$season · $count dari $total GH", Type.heading, Type.saleDetail,
        botanical.ink, botanical.muted, Modifier.padding(horizontal = 20.dp).padding(top = 26.dp), center = true, noteMax = 154.dp)
}

@Composable
internal fun HomeCash(cash: JSONObject, open: () -> Unit) {
    val c = botanical
    val ink = Color(0xFFF6F1E4)
    val muted = Color(0xFFDCE6CB)
    val first = LocalDate.parse(cash.getString("from"))
    val last = LocalDate.parse(cash.getString("until"))
    val amounts = listOf("receipts", "payments").map { cash.optJSONObject(it)?.text("amount")?.toBigDecimalOrNull() }
    val highest = amounts.filterNotNull().maxOrNull()
    val leaf = remember { PathParser().parsePathString("M20 130C20 60 60 20 130 10c0 70-40 120-110 120zM20 130L100 50").toPath() }
    Box(Modifier.padding(horizontal = 20.dp).padding(top = 26.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(c.cash)) {
        Canvas(Modifier.align(Alignment.TopEnd).offset(x = 26.dp, y = (-26).dp).size(140.dp)) {
            scale(size.width / 140f, pivot = Offset.Zero) { drawPath(leaf, Color(0xFFC9D9B0), .16f, style = Stroke(3f)) }
        }
        Column(Modifier.padding(20.dp)) {
            HeadWithNote("Kas ${first.label("MMMM yyyy")}", "semua GH", Type.heading, Type.caption, ink, muted, center = true)
            Spacer(Modifier.height(16.dp))
            val large = LocalDensity.current.fontScale > 1.05f || amounts.any { (it?.precision() ?: 0) - (it?.scale() ?: 0) > 8 }
            amounts.indices.chunked(if (large) 1 else 2).forEach { indices ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    indices.forEach { i ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(if (i == 0) "Uang masuk" else "Uang keluar", style = Type.saleDetail, color = muted)
                            FitText(amounts[i]?.let { FarmFormat.money(it) } ?: "—", Type.amount, ink)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            if (highest != null && highest.signum() > 0 && amounts.none { it == null }) {
                amounts.forEachIndexed { i, value ->
                    val ratio = value!!.divide(highest, 6, java.math.RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
                    Spacer(Modifier.fillMaxWidth(ratio).height(8.dp).background(if (i == 0) Color(0xFFB9D38A) else Color(0xFFEFB48F), CircleShape))
                    Spacer(Modifier.height(6.dp))
                }
            }
            Text("Dari DP, pelunasan, dan pembayaran tercatat, ${first.dayOfMonth} sampai ${last.label()}.",
                Modifier.padding(top = 8.dp, bottom = 2.dp), style = Type.caption, color = muted)
            Row(Modifier.heightIn(min = 44.dp).testTag("home-finance").clickable(role = Role.Button, onClick = open).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Buka Keuangan", style = Type.action, color = ink, textDecoration = TextDecoration.Underline)
                Glyph.Next.Draw(18, ink)
            }
        }
    }
}
