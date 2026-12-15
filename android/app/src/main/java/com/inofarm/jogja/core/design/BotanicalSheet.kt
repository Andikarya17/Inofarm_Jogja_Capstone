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
import androidx.compose.runtime.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.error
import com.inofarm.jogja.feature.farmErrorAnchor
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
        containerColor = botanical.surface, scrimColor = botanical.scrim, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null, contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) },
        content = content)
}

@Composable
internal fun BotanicalSheetBody(title: String, tag: String, closeTag: String, enabled: Boolean, dismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit) {
    val c = botanical
    Column(Modifier.fillMaxWidth().background(c.surface, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
        .testTag(tag).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Box(Modifier.fillMaxWidth().height(24.dp).padding(top = 10.dp), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.size(40.dp, 4.dp).background(c.outline, RoundedCornerShape(100)))
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = BotanicalType.sheetTitle, color = c.ink)
            IconButton(dismiss, Modifier.testTag(closeTag).semantics { contentDescription = "Tutup" }, enabled = enabled) {
                BotanicalIcon.Close.Draw(20, c.ink)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

@Composable
internal fun BotanicalField(label: String, value: String, edit: (String) -> Unit, tag: String,
    optional: Boolean = false, placeholder: String = "", enabled: Boolean = true, error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, prefix: String? = null, visual: VisualTransformation = VisualTransformation.None, suffix: String? = null, singleLine: Boolean = true, invalid: Boolean = error != null,
    hint: String? = null, leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    val c = botanical
    var focused by remember { mutableStateOf(false) }
    val ring = if (invalid) c.errorContainer else if (focused) c.pill else Color.Transparent
    Column(Modifier.fillMaxWidth().farmErrorAnchor(error), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotEmpty()) BotanicalLabel(label, optional)
        BasicTextField(value, edit, Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.testTag(tag)
            .semantics { contentDescription = label; if (error != null) error(error) },
            enabled = enabled, singleLine = singleLine, textStyle = BotanicalType.field.copy(color = if (enabled) c.ink else c.muted),
            keyboardOptions = keyboardOptions, visualTransformation = visual, cursorBrush = SolidColor(c.ink), decorationBox = { inner ->
                Row(Modifier.fillMaxWidth().heightIn(min = if (singleLine) 52.dp else 88.dp)
                    .drawBehind {
                        val w = (if (invalid) 2.dp else 3.dp).toPx()
                        drawRoundRect(ring, Offset(-w, -w), Size(size.width + 2 * w, size.height + 2 * w), CornerRadius(14.dp.toPx() + w))
                    }
                    .background(c.surface, RoundedCornerShape(14.dp))
                    .border(1.5.dp, if (invalid) c.error else if (focused) c.ink else c.outline, RoundedCornerShape(14.dp))
                    .padding(start = 15.dp, end = if (trailing == null) 15.dp else 4.dp, top = if (singleLine) 4.dp else 12.dp, bottom = if (singleLine) 4.dp else 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top) {
                    leading?.invoke()
                    if (prefix != null) Text(prefix, style = BotanicalType.unit, color = c.muted)
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty()) Text(placeholder, style = BotanicalType.field, color = c.muted.copy(alpha = .85f),
                            maxLines = if (singleLine) 1 else 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        inner()
                    }
                    if (suffix != null) Text(suffix, style = BotanicalType.unit, color = c.muted)
                    trailing?.invoke()
                }
            })
        if (error != null) BotanicalError(error)
        if (hint != null) BotanicalHint(hint)
    }
}
