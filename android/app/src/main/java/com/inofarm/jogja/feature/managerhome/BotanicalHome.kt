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

import androidx.compose.animation.core.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.inofarm.jogja.R
import com.inofarm.jogja.feature.ManagerDestinations
import com.inofarm.jogja.feature.WorkerDestinations
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun ManagerNavigation(selected: Int, pick: (Int) -> Unit, record: () -> Unit, enabled: Boolean) {
    BotanicalNavigation(ManagerDestinations.map { it.label }, listOf(Glyph.Home, Glyph.Hist, Glyph.Wallet, Glyph.Kelola),
        selected, pick, record, enabled)
}

@Composable
internal fun WorkerNavigation(selected: Int, pick: (Int) -> Unit, record: () -> Unit, enabled: Boolean) {
    BotanicalNavigation(WorkerDestinations.map { it.label }, listOf(Glyph.Home, Glyph.Hist),
        selected, pick, record, enabled, fitLabels = false)
}

@Composable
private fun BotanicalNavigation(labels: List<String>, icons: List<Glyph>, selected: Int, pick: (Int) -> Unit,
    record: () -> Unit, enabled: Boolean, fitLabels: Boolean = true) {
    val c = botanical
    val centerSlot = labels.size / 2
    Box(Modifier.fillMaxWidth().background(c.surface).navigationBarsPadding()) {
        HorizontalDivider(color = c.outline)
        Row(Modifier.fillMaxWidth().heightIn(min = 84.dp).selectableGroup().padding(top = 18.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Top) {
            repeat(labels.size + 1) { slot ->
                val index = if (slot < centerSlot) slot else slot - 1
                val center = slot == centerSlot
                val active = selected == index && !center
                val color = if (active || center) c.ink else c.muted
                val tap = if (center) Modifier.testTag("finance-record-fab").clickable(enabled, role = Role.Button, onClick = record)
                    else Modifier.testTag("finance-tab-$index").selectable(active, role = Role.Tab) { pick(index) }
                Column(Modifier.weight(1f).then(tap).heightIn(min = 56.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.size(60.dp, 32.dp).background(if (active) c.pill else Color.Transparent, CircleShape),
                        contentAlignment = Alignment.Center) {
                        if (!center) icons[index].Draw(24, color, line = !active, width = if (active) 2.4f else 1.8f)
                    }
                    Spacer(Modifier.height(3.dp))
                    val label = if (center) "Catat" else labels[index]
                    val style = Type.hint.copy(fontWeight = if (active || center) FontWeight.Bold else FontWeight.Medium)
                    if (fitLabels) FontCap { FitText(label, style, color) }
                    else Text(label, style = style, color = color, textAlign = TextAlign.Center)
                }
            }
        }
        Box(Modifier.align(Alignment.TopCenter).offset(y = (-14).dp).size(62.dp).shadow(8.dp, CircleShape)
            .background(c.background, CircleShape).padding(5.dp).clip(CircleShape).background(c.primary)
            .clickable(enabled, role = Role.Button, onClick = record).clearAndSetSemantics {},
            contentAlignment = Alignment.Center) { Glyph.Plus.Draw(28, c.onPrimary, width = 2.4f) }
    }
}

@Composable
internal fun BotanicalGreeting(name: String, now: ZonedDateTime, pending: Int, expired: Boolean,
    account: () -> Unit, queue: () -> Unit, queueReady: Boolean = true, queueFailed: Boolean = false) {
    val c = botanical
    val theme = LocalFarmTheme.current
    val large = LocalDensity.current.fontScale > 1.15f
    BotanicalHomeLandscape(Modifier, 292.dp) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = if (large) 88.dp else 70.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Glyph.Leaf.Draw(28)
                Spacer(Modifier.width(8.dp))
                Text("inofarm", Modifier.weight(1f), style = Type.brand, color = c.ink)
                IconButton(onClick = { theme.select(if (theme.dark) ThemeMode.LIGHT else ThemeMode.DARK) },
                    modifier = Modifier.testTag("theme-toggle").semantics {
                        contentDescription = if (theme.dark) "Ganti ke tampilan terang" else "Ganti ke tampilan gelap"
                    }) { (if (theme.dark) Glyph.Sun else Glyph.Moon).Draw(20) }
                Spacer(Modifier.width(4.dp))
                Box(Modifier.size(44.dp).background(c.surface, CircleShape).border(1.5.dp, c.ink, CircleShape)
                    .clip(CircleShape).testTag("finance-account").clickable(role = Role.Button, onClick = account)
                    .semantics { contentDescription = "Menu akun" }, contentAlignment = Alignment.Center) {
                    Text(name.take(1).uppercase(), style = Type.action, color = c.ink)
                }
            }
            Text("${greetingForWib(now.hour, now.minute)},\n${name.trim().substringBefore(' ')}",
                Modifier.padding(top = 8.dp).semantics { heading() }, style = Type.greeting, color = c.ink)
            Text(now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.forLanguageTag("id-ID"))),
                Modifier.padding(top = 8.dp), style = Type.chip, fontWeight = FontWeight.Normal, color = c.muted)
            Spacer(Modifier.height(10.dp))
            val ink = if (pending > 0 || !queueReady) c.onHoney else if (expired) c.error else c.success
            Row(Modifier.clip(CircleShape).background(if (pending > 0 || !queueReady) c.honey else c.surface)
                .then(if (pending > 0 || queueFailed) Modifier.testTag("finance-unsent").clickable(role = Role.Button, onClick = queue)
                    else if (expired) Modifier.clickable(role = Role.Button, onClick = account) else Modifier)
                .padding(start = 8.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (if (pending > 0) Glyph.Send else if (expired || queueFailed) Glyph.Alert else if (!queueReady) Glyph.Clock else Glyph.Check).Draw(18, ink)
                Text(when {
                    pending > 0 -> "$pending catatan belum terkirim · Kirim"
                    queueFailed -> "Antrean belum bisa dibaca"
                    !queueReady -> "Memeriksa antrean…"
                    expired -> "Sesi berakhir"
                    else -> "Semua catatan terkirim"
                }, style = Type.label, color = ink)
            }
        }
    }
}

@Composable
internal fun BotanicalHomeLandscape(modifier: Modifier, height: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().heightIn(min = height).background(botanical.variant)) {
        Image(painterResource(if (LocalFarmTheme.current.dark) R.drawable.botanical_beranda_lanskap_gelap else R.drawable.botanical_beranda_lanskap_terang),
            null, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(height), contentScale = ContentScale.FillBounds)
        content()
    }
}

@Composable
internal fun botanicalLoadingFill(respectMotion: Boolean = true): Modifier {
    val c = botanical
    var animate by remember { mutableStateOf(!respectMotion) }
    LaunchedEffect(respectMotion) {
        if (respectMotion) animate = (coroutineContext[androidx.compose.ui.MotionDurationScale]?.scaleFactor ?: 1f) > 0f
    }
    if (!animate) return Modifier.background(c.outline)
    val motion = rememberInfiniteTransition(label = "Memuat")
    val x by motion.animateFloat(-.5f, -2.5f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "Kilau")
    return Modifier.drawBehind {
        drawRect(Brush.horizontalGradient(listOf(c.outline, c.variant, c.outline, c.variant, c.outline), size.width * x, size.width * (x + 4f)))
    }
}

@Composable
internal fun HomeLoading() {
    val c = botanical
    val fill = botanicalLoadingFill(respectMotion = false)
    Column(Modifier.padding(horizontal = 20.dp).padding(top = 22.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            repeat(4) { Spacer(Modifier.size(62.dp).clip(CircleShape).then(fill)) }
        }
        Spacer(Modifier.height(26.dp))
        Spacer(Modifier.fillMaxWidth(.6f).height(26.dp).clip(RoundedCornerShape(12.dp)).then(fill))
        Spacer(Modifier.height(14.dp))
        Spacer(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(22.dp)).then(fill))
        Spacer(Modifier.height(26.dp))
        Spacer(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(22.dp)).then(fill))
        Text("Memuat data kebun…", Modifier.fillMaxWidth().padding(vertical = 16.dp), style = Type.saleDetail, color = c.muted, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun HomeFailure(message: String, retry: () -> Unit) {
    val c = botanical
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 16.dp)
        .background(c.errorContainer, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Glyph.Cloudoff.Draw(20, c.error)
        Text(message, Modifier.weight(1f), color = c.error, style = Type.chip, fontWeight = FontWeight.Normal)
        Text("Coba lagi", Modifier.widthIn(max = 90.dp).testTag("home-retry")
            .clickable(role = Role.Button, onClick = retry).padding(horizontal = 4.dp, vertical = 6.dp),
            color = c.error, style = Type.action, textDecoration = TextDecoration.Underline)
    }
}

@Composable
internal fun BotanicalShortcuts(review: () -> Unit, harvest: () -> Unit, expense: () -> Unit, report: () -> Unit) {
    val c = botanical
    val columns = if (LocalDensity.current.fontScale > 1.15f) 2 else 4
    val labels = listOf("Cek catatan", "Rekap panen", "Pengeluaran", "Laporan\nmusim")
    val icons = listOf(Glyph.Cek, Glyph.Rekap, Glyph.Expense, Glyph.Doc)
    val fills = listOf(c.sage, c.honey, c.terra, c.sky)
    val inks = listOf(c.ink, c.onHoney, c.onTerra, c.onSky)
    val tags = listOf("manager-review-inbox", "manager-home-harvest-progress", "manager-expense", "manager-home-season-report")
    val actions = listOf(review, harvest, expense, report)
    Column(Modifier.fillMaxWidth().padding(top = 26.dp, start = 10.dp, end = 10.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        labels.indices.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { i ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).testTag(tags[i])
                        .clickable(role = Role.Button, onClick = actions[i]), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(62.dp).background(fills[i], CircleShape), contentAlignment = Alignment.Center) {
                            icons[i].Draw(32, inks[i], line = true)
                        }
                        Text(labels[i], Modifier.padding(top = 8.dp), style = Type.label.copy(lineHeight = 16.25.sp),
                            color = c.ink, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
internal data class HomeTask(val title: String, val detail: String, val link: String, val icon: Glyph, val action: () -> Unit)

@Composable
internal fun HomeTasks(tasks: List<HomeTask>) {
    if (tasks.isEmpty()) return
    val c = botanical
    val large = LocalDensity.current.fontScale > 1.15f
    Column(Modifier.padding(horizontal = 20.dp).padding(top = 26.dp)) {
        Text("Perlu perhatian hari ini", Modifier.padding(bottom = 12.dp).semantics { heading() }, style = Type.heading, color = c.ink)
        BotanicalPanel {
            tasks.forEachIndexed { index, task ->
                if (index > 0) HorizontalDivider(color = c.outline)
                val primary = task.icon == Glyph.Drop
                val review = task.icon == Glyph.Cek
                val inline = !primary && !large && task.link.length <= 8
                val clickable = if (task.link.isEmpty()) Modifier else Modifier.clickable(role = Role.Button, onClick = task.action)
                Row(Modifier.fillMaxWidth().then(if (review) Modifier.testTag("manager-attention-review") else Modifier)
                    .then(clickable).padding(horizontal = 16.dp, vertical = if (task.icon == Glyph.Check) 16.dp else 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = if (primary) Alignment.Top else Alignment.CenterVertically) {
                    when {
                        primary -> BotanicalMedal(task.icon, c.terra, c.onTerra)
                        review || task.icon == Glyph.Check -> BotanicalMedal(task.icon)
                        else -> BotanicalMedal(task.icon, c.honey, c.onHoney)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(task.title, style = Type.action, color = c.ink)
                        Text(task.detail, Modifier.padding(top = 2.dp), style = Type.saleDetail, color = c.muted)
                        if (!inline && task.link.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Box(Modifier.heightIn(min = 48.dp).background(c.primary, RoundedCornerShape(14.dp))
                                .padding(horizontal = 18.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                                Text(task.link, style = Type.action, color = c.onPrimary)
                            }
                        }
                    }
                    if (inline && task.link.isNotEmpty()) Box(Modifier.heightIn(min = 44.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        Text(task.link, style = Type.action, color = c.ink, textDecoration = TextDecoration.Underline)
                    }
                }
            }
        }
    }
}
internal fun allClearTask() = HomeTask("Semua beres hari ini",
    "Pengukuran tercatat, catatan pekerja sudah dicek, semua terkirim.", "", Glyph.Check) {}
