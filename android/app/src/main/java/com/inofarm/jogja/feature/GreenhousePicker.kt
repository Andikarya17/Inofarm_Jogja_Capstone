package com.inofarm.jogja.feature

import androidx.compose.runtime.Composable
import com.inofarm.jogja.core.design.FarmChoiceChips
import org.json.JSONObject

/**
 * Greenhouse picker for record forms (revisi pengguna 11 Des 2026): one greenhouse stays a single chip,
 * more than one becomes a dropdown so a long row of chips does not push the form down.
 */
@Composable
internal fun GreenhousePicker(
    selected: String?, options: List<JSONObject>, tag: String,
    error: String? = null, showLabel: Boolean = true, onSelect: (String) -> Unit
) {
    if (options.size > 1) Choice("Greenhouse", selected, options, tag, error = error, onSelect = onSelect)
    else FarmChoiceChips("Greenhouse", selected, options, tag, error = error, showLabel = showLabel, scroll = true, onSelect = onSelect)
}
