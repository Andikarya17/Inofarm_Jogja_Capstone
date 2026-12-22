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

import org.json.JSONObject

internal fun masterEditorNoun(resource: AdminResource) =
    if (resource == AdminResource.GRADE) "kualitas panen" else resource.label.lowercase()

@Composable
internal fun BotanicalMasterEditor(resource: AdminResource, form: AdminForm, stored: JSONObject?, busy: Boolean,
    pending: Boolean, rejected: Boolean, messages: @Composable () -> Unit,
    change: (String, String) -> Unit, close: () -> Unit, review: () -> Unit, delete: () -> Unit) {
    val c = botanical
    val active = form.values["active"] == "true"
    val wasActive = stored?.optBoolean("active", true)
    val editing = form.version != null
    val enabled = !pending && !busy
    val noun = masterEditorNoun(resource)
    val simple = resource == AdminResource.UNIT || resource == AdminResource.GRADE
    BotanicalSheetBody("${if (editing) "Ubah" else "Tambah"} $noun", "admin-sheet", "admin-close", !busy, close) {
        messages()
        BotanicalField("Nama $noun", form.values["name"].orEmpty(), { change("name", it) }, "admin-name", enabled = enabled)
        if (resource == AdminResource.UNIT) {
            val field = form.fields.first { it.key == "dimension" }
            BotanicalChoices(field.label, form.values[field.key], field.choices.toList(), "admin-dimension",
                enabled = { enabled }) { change(field.key, it) }
        }
        if (resource == AdminResource.MATERIAL) {
            val field = form.fields.first { it.key == "dimension" }
            val dimension = form.values[field.key].orEmpty()
            var choose by remember { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Jenis dan satuan", style = Type.fieldLabel, color = c.ink)
                val value = stored?.optString("description")?.substringBefore(" · dipakai")
                    ?.takeIf { it.isNotBlank() && dimension == stored.optString("dimension") }
                    ?: field.choices[dimension] ?: "Pilih dimensi"
                Box {
                    val shape = RoundedCornerShape(14.dp)
                    Box(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(shape).border(1.5.dp, c.fieldEdge, shape)
                        .testTag("admin-dimension").clickable(enabled, role = Role.Button) { choose = true }
                        .padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                        Text(value, style = Type.field, color = c.ink)
                    }
                    DropdownMenu(choose, { choose = false }, containerColor = c.surface) {
                        field.choices.forEach { (key, label) ->
                            DropdownMenuItem({ Text(label, style = Type.body, color = c.ink) },
                                onClick = { change("dimension", key); choose = false })
                        }
                    }
                }
            }
            if (editing) Text("Perubahan nama ikut tampil di catatan lama.", style = Type.hint, color = c.muted)
        } else if (editing && (simple || resource == AdminResource.VARIETY)) {
            BotanicalField(if (simple) "Catatan" else "Catatan perubahan", form.values["reason"].orEmpty(), { change("reason", it) }, "admin-reason",
                optional = true, placeholder = "Tulis catatan perubahan", enabled = enabled)
        }
        Spacer(Modifier.height(0.dp))
        if (simple && editing) {
            BotanicalButton(if (active) "Nonaktifkan" else "Aktifkan", "admin-active", enabled,
                Modifier.fillMaxWidth(), outline = true, compact = true) { change("active", (!active).toString()) }
        }
        if (wasActive != null && active != wasActive) {
            Text(if (active) "Data ini akan tampil lagi di pilihan." else "Data ini tidak akan tampil di pilihan baru.",
                style = Type.hint, color = c.muted)
        }
        BotanicalButton(if (pending) "Kirim ulang" else "Simpan", "admin-submit", !busy && !rejected,
            Modifier.fillMaxWidth(), compact = true, click = review)
        if (simple) {
            BotanicalButton("Batal", "admin-cancel", !busy, Modifier.fillMaxWidth(), outline = true, compact = true, click = close)
            if (editing && stored != null && !pending && form.action == "update") {
                BotanicalButton("Hapus permanen", "admin-delete", enabled, Modifier.fillMaxWidth(),
                    outline = true, danger = true, compact = true, click = delete)
            }
        } else if (editing && stored != null && !pending) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotanicalButton(if (active) "Nonaktifkan" else "Aktifkan", "admin-active", enabled, Modifier.weight(1f),
                    outline = true, compact = true) { change("active", (!active).toString()) }
                BotanicalButton("Hapus permanen", "admin-delete", enabled, Modifier.weight(1f), outline = true,
                    danger = true, compact = true, click = delete)
            }
        }
    }
}
