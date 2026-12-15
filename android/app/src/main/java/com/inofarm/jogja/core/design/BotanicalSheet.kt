package com.inofarm.jogja.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.VisualTransformation

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BotanicalSheet(busy: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = { if (!busy) dismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != SheetValue.Hidden }),
        containerColor = botanical.surface, scrimColor = botanical.scrim, shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = null, contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) },
        content = content)
}

@Composable
internal fun BotanicalSheetBody(title: String, tag: String, closeTag: String, enabled: Boolean, dismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit) {
    val c = botanical
    Column(Modifier.fillMaxWidth().background(c.surface, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
        .testTag(tag).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(40.dp, 4.dp).background(c.outline, RoundedCornerShape(100)))
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = BotanicalType.sheetTitle, color = c.ink)
            IconButton(dismiss, Modifier.testTag(closeTag).semantics { contentDescription = "Tutup" }, enabled = enabled) {
                BotanicalIcon.Close.Draw(20, c.ink)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(13.dp), content = content)
    }
}

@Composable
internal fun BotanicalField(label: String, value: String, edit: (String) -> Unit, tag: String,
    optional: Boolean = false, placeholder: String = "", enabled: Boolean = true, error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, prefix: String? = null, visual: VisualTransformation = VisualTransformation.None, suffix: String? = null, singleLine: Boolean = true, invalid: Boolean = error != null) {
    val c = botanical
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = BotanicalType.fieldLabel, color = c.ink)
            if (optional) Text("opsional", style = BotanicalType.saleDetail, color = c.muted)
        }
        BasicTextField(value, edit, Modifier.fillMaxWidth().testTag(tag).semantics { contentDescription = label },
            enabled = enabled, singleLine = singleLine, textStyle = BotanicalType.field.copy(color = c.ink),
            keyboardOptions = keyboardOptions, visualTransformation = visual, cursorBrush = SolidColor(c.ink), decorationBox = { inner ->
                Row(Modifier.fillMaxWidth().heightIn(min = 50.dp)
                    .border(1.5.dp, if (invalid) c.error else c.outline, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (prefix != null) Text(prefix, style = BotanicalType.body, color = c.muted)
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty()) Text(placeholder, style = BotanicalType.field, color = c.muted)
                        inner()
                    }
                    if (suffix != null) Text(suffix, style = BotanicalType.hint, color = c.muted)
                }
            })
        if (error != null) Text(error, style = BotanicalType.label, color = c.error)
    }
}
