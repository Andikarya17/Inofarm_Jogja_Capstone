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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.auth.userMessage
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.util.Locale

internal data class MaterialCopyRow(val name: String, val alreadyExists: Boolean)

internal fun materialCopyRows(source: List<JSONObject>, target: List<JSONObject>): List<MaterialCopyRow> {
    fun key(row: JSONObject) = row.getString("name").trim().lowercase(Locale.ROOT) to row.optString("dimension")
    val seen = target.mapTo(mutableSetOf(), ::key)
    return source.filter { it.optBoolean("active", true) }.sortedBy { it.getString("name").lowercase(Locale.ROOT) }
        .map { MaterialCopyRow(it.getString("name"), !seen.add(key(it))) }
}

@Composable
internal fun MaterialCopySheet(sources: List<JSONObject>, dismiss: () -> Unit,
    load: suspend (String) -> List<MaterialCopyRow>, confirm: (String) -> Unit) {
    val available = sources.map { it.getString("id") }
    var selected by rememberSaveable { mutableStateOf(available.firstOrNull()) }
    val source = selected?.takeIf { it in available } ?: available.firstOrNull()
    var rows by remember { mutableStateOf<List<MaterialCopyRow>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(source, retry) {
        rows = null
        error = null
        if (source != null) {
            try { rows = load(source) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { error = userMessage(failure) }
        }
    }
    BotanicalSheet(false, dismiss) {
        MaterialCopyBody(sources, source, { id -> if (id != source) { selected = id; rows = null; error = null } }, rows, error, { retry++ }, dismiss) {
            if (source != null && rows != null) confirm(source)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MaterialCopyBody(sources: List<JSONObject>, source: String?, select: (String) -> Unit,
    rows: List<MaterialCopyRow>?, error: String?, retry: () -> Unit, dismiss: () -> Unit, confirm: () -> Unit) {
    val c = botanical
    BotanicalSheetBody("Salin daftar bahan", "copy-material-body", "admin-copy-close", true, dismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Ambil dari", style = Type.fieldLabel, color = c.ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                sources.forEach {
                    val id = it.getString("id")
                    val picked = id == source
                    val shape = RoundedCornerShape(13.dp)
                    Box(Modifier.heightIn(min = 44.dp).clip(shape).background(if (picked) c.sage else c.surface)
                        .border(if (picked) 2.dp else 1.5.dp, if (picked) c.ink else c.outline, shape)
                        .testTag("admin-copy-source-$id").selectable(picked, role = Role.RadioButton) { select(id) }
                        .padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(it.getString("name"), style = Type.chip, color = c.ink)
                    }
                }
            }
        }
        if (source == null) Text("Belum ada greenhouse sumber.", style = Type.body, color = c.muted)
        else if (error != null) {
            Notice(error, true)
            BotanicalButton("Coba lagi", "admin-copy-retry", outline = true, click = retry)
        } else if (rows == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.primary)
        else if (rows.isEmpty()) Text("Belum ada bahan aktif di greenhouse ini.", style = Type.body, color = c.muted)
        else {
            val shape = RoundedCornerShape(22.dp)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp).clip(shape).border(1.5.dp, c.outline, shape),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                itemsIndexed(rows) { index, row ->
                    if (index > 0) HorizontalDivider(color = c.outline)
                    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(row.name, Modifier.weight(1f), style = Type.body, color = c.ink)
                        Text(if (row.alreadyExists) "sudah ada, dilewati" else "akan disalin", style = Type.label, color = c.ink)
                    }
                }
            }
        }
        Text("Varietas, satuan, grade panen, dan kategori biaya aktif juga ikut disalin. Data yang sudah ada dilewati.",
            style = Type.hint, color = c.muted)
        val count = rows?.count { !it.alreadyExists }
        val label = if (count != null && count > 0) "Salin $count bahan dan data lain" else "Salin data master"
        BotanicalButton(label, "admin-copy-confirm", source != null && rows != null && error == null, Modifier.fillMaxWidth(),
            compact = true, click = confirm)
    }
}
