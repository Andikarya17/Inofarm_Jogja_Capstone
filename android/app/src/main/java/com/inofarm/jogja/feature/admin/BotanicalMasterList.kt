package com.inofarm.jogja.feature.admin

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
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

import com.inofarm.jogja.feature.Notice
import org.json.JSONObject

@Composable
internal fun BotanicalMasterList(resource: AdminResource, name: String, state: AdminState, back: () -> Unit,
    resume: @Composable () -> Unit, add: () -> Unit, open: (JSONObject) -> Unit, more: () -> Unit,
    controls: @Composable () -> Unit = {}, picked: List<String>? = null, toggle: (String) -> Unit = {}, delete: () -> Unit = {}) {
    val c = botanical
    val title = masterListTitle(resource)
    val rows = state.rows
    val active = rows.count { masterRowOn(resource, it) }
    var inactive by rememberSaveable(resource, name) { mutableStateOf(false) }
    var search by rememberSaveable(resource, name) { mutableStateOf("") }
    val visible = rows.filter { masterRowOn(resource, it) != inactive &&
        (search.isBlank() || masterRowTitle(resource, it).contains(search.trim(), true) ||
            masterRowDetail(resource, it)?.contains(search.trim(), true) == true) }
    val icon = when (resource) {
        AdminResource.VARIETY -> Glyph.Tunas
        AdminResource.UNIT -> Glyph.Ruler
        AdminResource.GRADE -> Glyph.Harvest
        else -> Glyph.Bag
    }
    Column(Modifier.fillMaxSize().background(c.background).testTag("master-page")) {
        BotanicalTop(if (picked == null) title else "${picked.size} bahan dipilih", back, "kelola-back")
        Column(Modifier.weight(1f).fillMaxWidth().testTag("admin-list").verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            resume()
            val scope = name.ifBlank { "Greenhouse belum dipilih" }
            val count = if (state.listChecked && state.cursor == null) " $active aktif." else ""
            Text(if (resource == AdminResource.VARIETY) "Dipakai saat mulai semai dan mencatat panen di $scope.$count"
                else "Berlaku untuk $scope.$count", Modifier.padding(horizontal = 4.dp).padding(bottom = 12.dp),
                style = Type.saleDetail, color = c.muted)
            state.message?.let { Notice(it) }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.primary)
            if (state.message != null && !state.listChecked && !state.busy) TextButton(onClick = more) { Text("Coba lagi") }
            if (rows.size > 6) com.inofarm.jogja.feature.FinanceField("Cari ${title.lowercase()}", search, { search = it }, "admin-search")
            if (active < rows.size || inactive) {
                BotanicalSegments(listOf("Aktif · $active", "Nonaktif · ${rows.size - active}"), if (inactive) 1 else 0, tags = listOf("admin-filter-on", "admin-filter-off")) { inactive = it == 1 }
                Spacer(Modifier.height(12.dp))
            }
            if (picked == null) controls()
            if (visible.isEmpty() && state.listChecked) Text(if (rows.isEmpty()) "Belum ada ${title.lowercase()}."
                else "Tidak ada yang cocok.", style = Type.body, color = c.muted)
            if (visible.isNotEmpty()) BotanicalPanel {
                visible.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider(color = c.outline)
                    val id = row.getString("id")
                    val detail = listOfNotNull(masterRowDetail(resource, row),
                        row.optString("description").takeUnless { row.isNull("description") || it.isBlank() })
                        .joinToString(" · ").ifBlank { null }
                    if (picked != null) MaterialPick(row, id in picked, !state.busy, detail) { toggle(id) }
                    else ManageLine(masterRowTitle(resource, row), detail, icon, "admin-row-$id", !state.busy, c.sky, c.onSky) { open(row) }
                }
            }
            if (state.cursor != null) TextButton(onClick = more, enabled = !state.busy) { Text("Muat berikutnya") }
            Text(if (picked != null) "Bahan yang masih dipakai di catatan akan dilewati. Nonaktifkan saja supaya tidak muncul di form."
                else "Ketuk untuk mengubah, menonaktifkan atau menghapus. Yang sudah dipakai di catatan tidak bisa dihapus, hanya dinonaktifkan.",
                Modifier.padding(horizontal = 4.dp).padding(top = 8.dp), style = Type.hint, color = c.muted)
        }
        BotanicalBottom {
            if (picked != null) {
                BotanicalButton("Batal", "admin-select-cancel", !state.busy, Modifier.weight(1f), outline = true, click = back)
                BotanicalButton("Hapus (${picked.size})", "admin-delete-selected", !state.busy && picked.isNotEmpty(),
                    Modifier.weight(1.32f), danger = true, click = delete)
            }
            else BotanicalButton(masterAddLabel(resource), "admin-new", !state.busy && state.greenhouse != null,
                Modifier.fillMaxWidth(), icon = Glyph.Plus, click = add)
        }
    }
}

@Composable
internal fun MaterialControls(enabled: Boolean, hasRows: Boolean, canCopy: Boolean, copy: () -> Unit, select: () -> Unit) {
    if (canCopy) {
        BotanicalButton("Salin daftar dari GH lain", if (hasRows) "admin-copy-masters-list" else "admin-copy-masters",
            enabled, Modifier.fillMaxWidth(), Glyph.Doc, outline = true, compact = true, click = copy)
        Spacer(Modifier.height(12.dp))
    }
    if (hasRows) Box(Modifier.fillMaxWidth().padding(bottom = 4.dp), contentAlignment = Alignment.CenterEnd) {
        Box(Modifier.heightIn(min = 44.dp).testTag("admin-select").clickable(enabled = enabled, role = Role.Button, onClick = select)
            .padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
            Text("Pilih untuk dihapus", style = Type.action, color = botanical.ink, textDecoration = TextDecoration.Underline)
        }
    }
}


@Composable
private fun MaterialPick(row: JSONObject, selected: Boolean, enabled: Boolean, detail: String?, toggle: () -> Unit) {
    val c = botanical
    val shape = RoundedCornerShape(8.dp)
    Row(Modifier.fillMaxWidth().testTag("admin-row-${row.getString("id")}")
        .toggleable(selected, enabled = enabled, role = Role.Checkbox) { toggle() }
        .padding(horizontal = 16.dp, vertical = 14.5.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(26.dp).then(if (selected) Modifier.background(c.ink, shape) else Modifier.border(2.dp, c.muted, shape)),
            contentAlignment = Alignment.Center) {
            if (selected) Glyph.Check.Draw(18, c.surface)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(row.getString("name"), style = Type.action, color = c.ink)
            if (detail != null) Text(detail, style = Type.saleDetail, color = c.muted)
        }
    }
}
