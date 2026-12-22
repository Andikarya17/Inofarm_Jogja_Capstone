package com.inofarm.jogja.feature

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

import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import com.inofarm.jogja.feature.auth.LastLoginEmail

/** The APK is handed out by hand, so the account menu says which one this phone runs. */
internal val appVersion = "Versi ${com.inofarm.jogja.BuildConfig.VERSION_NAME} (${com.inofarm.jogja.BuildConfig.VERSION_CODE})"

@Composable
internal fun ManagerAccount(name: String, writing: Boolean, back: () -> Unit, logout: () -> Unit) {
    val context = LocalContext.current
    val email = remember(context) { LastLoginEmail.read(context) }
    FarmFullScreenDialog(back) {
        BackHandler(onBack = back)
        Column(Modifier.fillMaxSize().background(botanical.background).safeDrawingPadding()) {
            AccountContent(name, email, writing, back, logout)
        }
    }
}

@Composable
internal fun AccountContent(name: String, email: String, writing: Boolean, back: () -> Unit, logout: () -> Unit) {
    val c = botanical
    val theme = LocalFarmTheme.current
    Column(Modifier.fillMaxSize().background(c.background).testTag("manager-account")) {
        BotanicalTop("Akun saya", back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            BotanicalPanel {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(56.dp).border(1.5.dp, c.ink, CircleShape), contentAlignment = Alignment.Center) {
                        Text(initialsOf(name), style = Type.action.copy(fontSize = 20.sp), color = c.ink)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(name, style = Type.name, color = c.ink)
                        if (email.isNotBlank()) Text(email, style = Type.saleDetail, color = c.muted)
                    }
                }
            }
            Text("Tema", Modifier.padding(start = 4.dp, top = 22.dp, bottom = 8.dp), style = Type.fieldLabel, color = c.ink)
            BotanicalSegments(listOf("Terang", "Gelap"), if (theme.dark) 1 else 0, listOf(Glyph.Sun, Glyph.Moon)) {
                theme.select(if (it == 0) ThemeMode.LIGHT else ThemeMode.DARK)
            }
            Text("Tema gelap membantu saat mencatat malam hari di greenhouse.",
                Modifier.padding(horizontal = 4.dp).padding(top = 8.dp, bottom = 40.dp), style = Type.hint, color = c.muted)
            OutlinedButton(onClick = logout, enabled = !writing, shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, c.error), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("finance-logout")) {
                Glyph.Logout.Draw(20, c.error)
                Spacer(Modifier.width(8.dp))
                Text("Keluar", style = Type.action, color = c.error)
            }
            Text(appVersion, Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp).testTag("app-version"), style = Type.hint, color = c.muted)
            Spacer(Modifier.height(24.dp))
        }
    }
}
