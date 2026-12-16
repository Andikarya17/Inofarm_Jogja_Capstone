package com.inofarm.jogja.feature

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * A page opened inside a manager tab (a record detail, the real-cost ledger, Evaluasi musim) names itself in the shell's
 * top bar with a back arrow, instead of a "Kembali ke …" text button in its content (UI audit 28 Nov 2026, U1).
 * The most recently shown page wins; leaving it restores the bar underneath.
 */
internal class ShellBars {
    private val stack = mutableStateListOf<Pair<Any, ManagerBar>>()
    val top: ManagerBar? get() = stack.lastOrNull()?.second
    fun put(owner: Any, bar: ManagerBar) {
        val index = stack.indexOfFirst { it.first === owner }
        if (index >= 0) stack[index] = owner to bar else stack.add(owner to bar)
    }
    fun remove(owner: Any) { stack.removeAll { it.first === owner } }
}

/** True inside a manager record detail, whose header already says "Dibatalkan"; facts then skip their own notice. */
internal val LocalRecordHeaderShown = androidx.compose.runtime.compositionLocalOf { false }

/** Provided only for the manager shell; a worker screen sees null and keeps its own back button. */
internal val LocalShellBars = staticCompositionLocalOf<ShellBars?> { null }

/**
 * Puts [title] and a back arrow in the shell bar while this composable is shown. Returns false when there is no shell
 * bar to put them in, so the caller keeps its own back control.
 */
@Composable
internal fun rememberShellBar(title: String, subtitle: String? = null, backLabel: String, backTag: String = "manager-back",
                              action: BarAction? = null, badge: Pair<String, com.inofarm.jogja.core.design.FarmTone>? = null, onBack: () -> Unit): Boolean {
    val bars = LocalShellBars.current ?: return false
    val back by rememberUpdatedState(onBack)
    val act by rememberUpdatedState(action)
    val owner = remember { Any() }
    DisposableEffect(bars, title, subtitle, backLabel, backTag, action?.icon, action?.label, action?.tag, badge) {
        val shown = act?.let { BarAction(it.icon, it.label, it.tag) { act?.onClick?.invoke() } }
        bars.put(owner, ManagerBar(title, subtitle, { back() }, backLabel, backTag, badge, shown))
        onDispose { bars.remove(owner) }
    }
    return true
}
