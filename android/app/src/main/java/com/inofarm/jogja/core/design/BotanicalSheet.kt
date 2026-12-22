package com.inofarm.jogja.core.design

import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.VisualTransformation

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BotanicalSheet(busy: Boolean, dismiss: () -> Unit, allowSwipeDismiss: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = { if (!busy) dismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != SheetValue.Hidden || (allowSwipeDismiss && !busy) }),
        containerColor = botanical.surface, scrimColor = botanical.scrim, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null, contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) },
        content = { SheetWindowBars(); Column(Modifier.heightIn(max = sheetMaxHeight()), content = content) })
}

/** Colours the status and navigation bars of the sheet's own window by the in-app theme, which may differ from the phone's. */
@Composable
internal fun SheetWindowBars() {
    val view = LocalView.current
    val dark = LocalFarmTheme.current.dark
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        @Suppress("DEPRECATION") window.navigationBarColor = android.graphics.Color.TRANSPARENT
        window.isNavigationBarContrastEnforced = false
        androidx.core.view.WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}

/** The window between the status and navigation bars: a sheet taller than this would put its title under the clock. */
@Composable
internal fun sheetMaxHeight(): Dp = with(LocalDensity.current) {
    val safe = WindowInsets.safeDrawing
    (LocalWindowInfo.current.containerSize.height - safe.getTop(this) - safe.getBottom(this)).coerceAtLeast(0).toDp()
}

@Composable
internal fun BotanicalSheetBody(title: String, tag: String, closeTag: String, enabled: Boolean, dismiss: () -> Unit,
    /** Buttons that stay at the bottom while the rest scrolls; the sheet then keeps 8% of the page visible above it. */
    footer: (@Composable RowScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = botanical
    Column(Modifier.fillMaxWidth().then(if (footer == null) Modifier else Modifier.layout { item, limits ->
        val placed = item.measure(if (limits.hasBoundedHeight) limits.copy(minHeight = 0, maxHeight = (limits.maxHeight * .92f).toInt()) else limits)
        layout(placed.width, placed.height) { placed.place(0, 0) }
    }).background(c.surface, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).testTag(tag)) {
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = if (footer == null) 24.dp else 8.dp)) {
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
    if (footer != null) FontCap { Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp).height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, content = footer) }
    }
}

@Composable
internal fun BotanicalField(label: String, value: String, edit: (String) -> Unit, tag: String,
    optional: Boolean = false, placeholder: String = "", enabled: Boolean = true, error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, prefix: String? = null, visual: VisualTransformation = VisualTransformation.None, suffix: String? = null, singleLine: Boolean = true, invalid: Boolean = error != null,
    /** Words after the label in the lighter style, such as "per tahun". */
    labelNote: String? = null,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
    /** What a password manager may fill in here. */
    content: androidx.compose.ui.autofill.ContentType? = null,
    hint: String? = null, leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    val c = botanical
    var focused by remember { mutableStateOf(false) }
    val ring = if (invalid) c.errorContainer else if (focused) c.pill else Color.Transparent
    Column(Modifier.fillMaxWidth().farmErrorAnchor(error), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (labelNote != null) Text(androidx.compose.ui.text.buildAnnotatedString {
            append("$label "); pushStyle(BotanicalType.optional.toSpanStyle().copy(color = c.muted)); append(labelNote)
        }, style = BotanicalType.fieldLabel, color = c.ink)
        else if (label.isNotEmpty()) BotanicalLabel(label, optional)
        BasicTextField(value, edit, Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.testTag(tag)
            .semantics { contentDescription = label; if (error != null) error(error); if (content != null) contentType = content },
            enabled = enabled, singleLine = singleLine, textStyle = BotanicalType.field.copy(color = if (enabled) c.ink else c.muted),
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, visualTransformation = visual, cursorBrush = SolidColor(c.ink), decorationBox = { inner ->
                Row(Modifier.fillMaxWidth().heightIn(min = if (singleLine) 52.dp else 88.dp)
                    .drawBehind {
                        val w = (if (invalid) 2.dp else 3.dp).toPx()
                        drawRoundRect(ring, Offset(-w, -w), Size(size.width + 2 * w, size.height + 2 * w), CornerRadius(14.dp.toPx() + w))
                    }
                    .background(c.surface, RoundedCornerShape(14.dp))
                    .border(1.5.dp, if (invalid) c.error else if (focused) c.ink else c.fieldEdge, RoundedCornerShape(14.dp))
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
