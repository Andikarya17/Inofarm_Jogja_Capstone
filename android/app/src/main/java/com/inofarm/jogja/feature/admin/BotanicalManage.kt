package com.inofarm.jogja.feature.admin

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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph

import com.inofarm.jogja.feature.farmseason.FarmSeason
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What a greenhouse row or page asks Kelola to open directly. */
enum class InactiveAction { ACTIVATE, DELETE, RENAME, DEACTIVATE }

internal class ManageActions(
    val add: () -> Unit, val greenhouse: (String) -> Unit, val sow: (String) -> Unit,
    val create: () -> Unit, val season: (String) -> Unit, val people: () -> Unit, val buyers: () -> Unit,
    val master: (AdminResource) -> Unit, val prices: () -> Unit, val backup: (() -> Unit)?, val account: () -> Unit,
    val inactive: (String, InactiveAction) -> Unit,
)

@Composable
internal fun ManagerTitle(title: String, name: String, account: () -> Unit) {
    BotanicalTop(title) {
        Box(Modifier.padding(end = 4.dp).size(44.dp).background(botanical.surface, CircleShape)
            .border(1.5.dp, botanical.ink, CircleShape).clip(CircleShape).testTag("finance-account")
            .clickable(role = Role.Button, onClick = account).semantics { contentDescription = "Menu akun" },
            contentAlignment = Alignment.Center) {
            Text(name.take(1).uppercase(), style = Type.action, color = botanical.ink)
        }
    }
}

@Composable
private fun ManageHeading(title: String, button: String? = null, tag: String = "", enabled: Boolean = true, add: () -> Unit = {}) {
    val c = botanical
    val large = LocalDensity.current.fontScale > 1.3f
    val parts: @Composable (Modifier) -> Unit = { room ->
        Text(title, room.semantics { heading() }, style = Type.heading, color = c.ink)
        if (button != null) {
            Row(Modifier.widthIn(max = if (large) Dp.Unspecified else 180.dp).heightIn(min = 44.dp).border(1.5.dp, c.ink, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp)).testTag(tag).clickable(enabled = enabled, role = Role.Button, onClick = add)
                .padding(horizontal = 19.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Glyph.Plus.Draw(20)
                Text(button, style = Type.action, color = c.ink)
            }
        }
    }
    val row = Modifier.fillMaxWidth().padding(bottom = 12.dp)
    if (large) Column(row, verticalArrangement = Arrangement.spacedBy(8.dp)) { parts(Modifier) }
    else Row(row, verticalAlignment = Alignment.CenterVertically) { parts(Modifier.weight(1f)) }
}

@Composable
internal fun ManageLine(title: String, subtitle: String?, glyph: Glyph, tag: String, enabled: Boolean,
    background: Color = botanical.sage, ink: Color = botanical.ink, hint: String? = null,
    trailing: (@Composable () -> Unit)? = null, action: () -> Unit) {
    val c = botanical
    // A greenhouse's buttons go under its name at large fonts; a season's trailing is only its arrow.
    val large = LocalDensity.current.fontScale > 1.3f && glyph == Glyph.Gh
    Row(Modifier.fillMaxWidth().heightIn(min = if (glyph == Glyph.Musim) 91.dp else 72.dp).testTag(tag).clickable(enabled = enabled, role = Role.Button, onClick = action)
        .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        BotanicalMedal(glyph, background, ink)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = Type.action, color = c.ink)
            if (subtitle != null) Text(subtitle, style = Type.saleDetail.copy(lineHeight = 20.5.sp), color = c.muted)
            if (large && trailing != null) trailing()
        }
        if (hint != null && LocalDensity.current.fontScale < 1.4f) Text(hint, style = Type.saleDetail, color = c.muted)
        if (trailing == null) Glyph.Next.Draw(20) else if (!large) trailing()
    }
}

@Composable
private fun ManageNote(text: String) {
    Text(text, Modifier.padding(horizontal = 4.dp).padding(top = 8.dp), style = Type.hint, color = botanical.muted)
}

@Composable
internal fun ManageContent(data: KelolaOverview?, farms: List<FarmSeason>?, enabled: Boolean, counts: Map<AdminResource, Int>,
    priceCount: Int?, name: String, actions: ManageActions, status: @Composable () -> Unit = {}) {
    val c = botanical
    val date = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID"))
    Column(Modifier.fillMaxSize().testTag("manage-list").verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) {
        Column {
            ManageHeading("Greenhouse", "Tambah GH", "manage-add-greenhouse", enabled, actions.add)
            status()
            if (data != null) {
                BotanicalPanel {
                    if (data.greenhouses.isEmpty()) Text("Belum ada greenhouse aktif.", Modifier.padding(16.dp), color = c.muted)
                    data.greenhouses.sortedBy { !it.active }.forEachIndexed { index, gh ->
                        if (index > 0) HorizontalDivider(color = c.outline)
                        val sown = gh.sownAs
                        val sowing = sown?.sowingDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                        val variety = farms.orEmpty().flatMap { it.members }.firstOrNull { it.open && it.greenhouseId == gh.id }?.varieties ?: gh.variety ?: sown?.title ?: gh.groupName
                        val detail = when {
                            !gh.active -> "Nonaktif · catatan lama tetap ada"
                            gh.offersStartPlanting -> "Belum mulai semai"
                            gh.periodState == "needs_review" -> "Tanam saat ini perlu ditetapkan"
                            else -> listOfNotNull(variety, if (sowing != null && sowing > LocalDate.now(com.inofarm.jogja.feature.activities.domain.ActivityDraft.WIB))
                                "semai ${sowing.format(date)}" else "aktif").joinToString(" · ")
                        }
                        ManageLine(gh.name, detail, Glyph.Gh, "manage-gh-${gh.id}", enabled,
                            if (gh.offersStartPlanting) c.honey else if (gh.active) c.sage else c.variant,
                            if (gh.offersStartPlanting) c.onHoney else c.ink, trailing = if (!gh.active) ({
                                InactiveLinks(gh.id, enabled, actions.inactive)
                            }) else if (gh.offersStartPlanting) ({
                                Box(Modifier.widthIn(max = 120.dp).heightIn(min = 44.dp).border(1.5.dp, c.ink, RoundedCornerShape(14.dp))
                                    .testTag("manage-start-${gh.id}").clickable(enabled = enabled, role = Role.Button) { actions.sow(gh.id) }
                                    .padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                    Text("Mulai semai", style = Type.action, color = c.ink)
                                }
                            }) else null) { actions.greenhouse(gh.id) }
                    }
                }
                ManageNote("Ketuk GH untuk mengubah nama, jadwal, target atau menonaktifkan. GH nonaktif bisa diaktifkan lagi atau dihapus.")
            }
        }
        Column {
            ManageHeading("Musim", "Tambah musim", "manage-season-add", enabled, actions.create)
            if (farms.isNullOrEmpty()) Text(if (farms == null) "Data musim belum tersedia" else "Belum ada musim berjalan",
                style = Type.saleDetail, color = c.muted)
            else BotanicalPanel {
                farms.forEachIndexed { index, farm ->
                    if (index > 0) HorizontalDivider(color = c.outline)
                    ManageLine(farm.name, "Berjalan sejak ${farm.startDate.format(date)} · ${farm.members.count { it.greenhouseActive && it.open }} GH",
                        Glyph.Musim, "manage-season-${farm.id}", enabled, trailing = {
                            if (LocalDensity.current.fontScale < 1.4f) Text("Berjalan",
                                Modifier.background(c.successContainer, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
                                style = Type.caption, color = c.success, fontWeight = FontWeight.Bold)
                            Glyph.Next.Draw(20)
                        }) { actions.season(farm.id) }
                }
            }
        }
        Column {
            ManageHeading("Orang")
            BotanicalPanel {
                ManageLine("Pekerja dan akun", data?.let { "${it.managers + it.workers + it.inactiveAccounts} akun · ${it.inactiveAccounts} nonaktif" },
                    Glyph.Orang, "manage-users", enabled, c.sky, c.onSky, action = actions.people)
                HorizontalDivider(color = c.outline)
                ManageLine("Pembeli", "Perorangan, retail, mitra", Glyph.Receipt, "manage-buyers", enabled, c.honey, c.onHoney, action = actions.buyers)
            }
        }
        Column {
            ManageHeading("Data master")
            BotanicalPanel {
                fun count(key: AdminResource) = counts[key]?.let { "$it aktif" }
                ManageLine("Varietas", null, Glyph.Tunas, "manage-variety", enabled, hint = count(AdminResource.VARIETY)) { actions.master(AdminResource.VARIETY) }
                HorizontalDivider(color = c.outline)
                ManageLine("Harga pembeli perorangan", null, Glyph.Tag, "kelola-consumer-prices", enabled, c.honey, c.onHoney,
                    priceCount?.let { "$it harga" }, action = actions.prices)
                HorizontalDivider(color = c.outline)
                ManageLine("Bahan", null, Glyph.Bag, "manage-material", enabled, c.sky, c.onSky, count(AdminResource.MATERIAL)) { actions.master(AdminResource.MATERIAL) }
                HorizontalDivider(color = c.outline)
                ManageLine("Satuan", null, Glyph.Ruler, "manage-unit", enabled, c.variant, c.ink, count(AdminResource.UNIT)) { actions.master(AdminResource.UNIT) }
                HorizontalDivider(color = c.outline)
                ManageLine("Kualitas panen", null, Glyph.Harvest, "manage-grade", enabled, c.honey, c.onHoney, count(AdminResource.GRADE)) { actions.master(AdminResource.GRADE) }
            }
            ManageNote("Setiap data master bisa ditambah, diubah, dinonaktifkan, atau dihapus bila belum dipakai di catatan.")
        }
        actions.backup?.let {
            Column {
                ManageHeading("Pemeliharaan")
                BotanicalPanel { ManageLine("Cadangan data", "Buat dan cek cadangan", Glyph.Box, "recovery-open", enabled, c.variant, action = it) }
            }
        }
        Column {
            ManageHeading("Akun saya")
            BotanicalPanel { ManageLine("Profil, tema dan keluar", name, Glyph.User, "manage-account", enabled, action = actions.account) }
        }
    }
}

@Composable
private fun InactiveLinks(id: String, enabled: Boolean, choose: (String, InactiveAction) -> Unit) {
    @Composable fun Link(action: InactiveAction, label: String, color: Color) {
        Box(Modifier.heightIn(min = 44.dp).testTag("manage-${action.name}-$id")
            .clickable(enabled = enabled, role = Role.Button) { choose(id, action) }
            .padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
            Text(label, style = Type.action, textDecoration = TextDecoration.Underline, color = color)
        }
    }
    if (LocalDensity.current.fontScale > 1.2f) Column(Modifier.widthIn(max = 125.dp)) {
        Link(InactiveAction.ACTIVATE, "Aktifkan", botanical.ink)
        Link(InactiveAction.DELETE, "Hapus", botanical.error)
    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Link(InactiveAction.ACTIVATE, "Aktifkan", botanical.ink)
        Link(InactiveAction.DELETE, "Hapus", botanical.error)
    }
}
