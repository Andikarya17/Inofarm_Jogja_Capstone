package com.inofarm.jogja.feature.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import com.inofarm.jogja.R
import com.inofarm.jogja.core.design.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.inofarm.jogja.core.design.FarmMotion
import com.inofarm.jogja.core.network.LocalNetworkAccess

@Composable
internal fun FinanceLogin(
    state: AuthUiState,
    endpoint: String?,
    onLogin: (String, String, String) -> Unit
) {
    val context = LocalContext.current
    var rememberedEmail by remember { mutableStateOf(LastLoginEmail.read(context)) }
    var rememberedName by remember { mutableStateOf(LastLoginEmail.name(context)) }
    var email by rememberSaveable { mutableStateOf(rememberedEmail) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var awaitingPermission by remember { mutableStateOf(false) }
    var permissionMessage by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val autofill = LocalAutofillManager.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (awaitingPermission && granted && endpoint != null) onLogin(endpoint, email, password)
        if (!granted) permissionMessage = "Izinkan akses jaringan lokal untuk tersambung ke Inofarm."
        awaitingPermission = false
    }
    val enabled = endpoint != null && !state.loading && !awaitingPermission &&
        email.isNotBlank() && password.isNotBlank()
    val submit: () -> Unit = {
        if (enabled) {
            focus.clearFocus()
            passwordVisible = false
            permissionMessage = null
            // Lets a password manager offer to save or update what was typed.
            autofill?.commit()
            if (LocalNetworkAccess.requiredFor(endpoint, Build.VERSION.SDK_INT) &&
                ContextCompat.checkSelfPermission(context, LocalNetworkAccess.PERMISSION) != PackageManager.PERMISSION_GRANTED
            ) {
                awaitingPermission = true
                permission.launch(LocalNetworkAccess.PERMISSION)
            } else onLogin(endpoint, email, password)
        }
    }
    val shake = remember { Animatable(0f) }
    val haptics = com.inofarm.jogja.core.design.rememberFarmHaptics()
    LaunchedEffect(state.error) {
        if (state.error != null) {
            // The refusal is felt together with the shake, once per message.
            haptics.reject()
            repeat(3) { shake.animateTo(6f, tween(50)); shake.animateTo(-6f, tween(50)) }
            shake.animateTo(0f, tween(50))
        }
    }
    val c = botanical
    val dark = LocalFarmTheme.current.dark
    val known = rememberedEmail.isNotEmpty() && email == rememberedEmail
    val busy = state.loading || awaitingPermission
    var forgot by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(c.background).imePadding().verticalScroll(rememberScrollState())) {
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        Box(Modifier.fillMaxWidth().background(c.variant).padding(top = top).heightIn(min = 250.dp)) {
            Image(painterResource(if (dark) R.drawable.botanical_masuk_lanskap_gelap else R.drawable.botanical_masuk_lanskap_terang), null, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(250.dp), contentScale = ContentScale.FillBounds)
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { BotanicalIcon.Leaf.Draw(28); Text("inofarm", style = BotanicalType.brand, color = c.ink) }
                Text("Catatan kebun melon\ndalam satu genggaman", Modifier.padding(top = 18.dp).semantics { heading() }, style = BotanicalType.greeting, color = c.ink)
            }
        }
        Column(Modifier.fillMaxWidth().widthIn(max = 480.dp).align(Alignment.CenterHorizontally).navigationBarsPadding().graphicsLayer { translationX = shake.value.dp.toPx() }.padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 24.dp)) {
            val banner: @Composable (String, BannerTone, BotanicalIcon?) -> Unit = { text, tone, icon -> BotanicalBanner(text, tone, Modifier.testTag("login-banner"), icon) }
            val wrong = state.failure == LoginFailure.Credentials
            when {
                endpoint == null -> banner("Alamat aplikasi belum diatur. Hubungi pengelola.", BannerTone.Bad, null)
                state.loading -> Unit
                permissionMessage != null -> banner(permissionMessage.orEmpty(), BannerTone.Bad, null)
                wrong -> banner("Email atau password salah. Periksa lagi, huruf besar dan kecil dibedakan.", BannerTone.Bad, null)
                state.failure == LoginFailure.Offline -> banner("Tidak ada koneksi internet. Sambungkan ke Wi-Fi atau data seluler, lalu coba lagi.", BannerTone.Bad, BotanicalIcon.Cloudoff)
                state.error != null -> banner(state.error, BannerTone.Bad, null)
                state.expired -> banner("Sesi Anda berakhir. Masuk lagi untuk melanjutkan, catatan yang belum terkirim tetap aman di perangkat.", BannerTone.Warn, BotanicalIcon.Clock)
                state.logoutStatus == LogoutStatus.Confirmed -> banner("Sudah keluar. Draf dan catatan yang belum terkirim tetap tersimpan.", BannerTone.Info, null)
                state.logoutStatus == LogoutStatus.RevocationUnconfirmed -> banner("Sudah keluar dari perangkat ini. Draf tetap tersimpan. Akses akun belum dipastikan tercabut.", BannerTone.Warn, null)
            }
            val fieldsEnabled = !busy
            val emailBad = checked && email.isBlank(); val passwordBad = checked && password.isBlank()
            if (known) {
                val shape = RoundedCornerShape(22.dp)
                Row(Modifier.padding(top = 12.dp).fillMaxWidth().border(1.dp, c.outline, shape).background(c.surface, shape).padding(17.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BotanicalMedal(BotanicalIcon.User)
                    Column(Modifier.weight(1f).testTag("login-known").semantics(mergeDescendants = true) {}) { Text(rememberedName.ifBlank { "Akun terakhir" }, style = BotanicalType.action, color = c.ink); Text(email.replace("-", "-\u200B"), style = BotanicalType.note, color = c.muted) }
                    BotanicalLink("Akun lain", "finance-forget-email", enabled = fieldsEnabled) { LastLoginEmail.forget(context); rememberedEmail = ""; rememberedName = ""; email = "" }
                }
            } else {
                Spacer(Modifier.height(14.dp))
                Box(Modifier.semantics { contentType = ContentType.EmailAddress + ContentType.Username }) {
                    BotanicalField("Email", email, { email = it }, "finance-email", placeholder = "nama@contoh.id", enabled = fieldsEnabled, error = "Isi email.".takeIf { emailBad },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next), keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }), content = ContentType.EmailAddress + ContentType.Username)
                }
            }
            Spacer(Modifier.height(14.dp))
            BotanicalField("Password", password, { password = it }, "finance-password", enabled = fieldsEnabled, invalid = wrong || passwordBad, error = "Isi password.".takeIf { passwordBad },
                visual = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { checked = true; submit() }), content = ContentType.Password, trailing = {
                    IconButton({ passwordVisible = !passwordVisible }, Modifier.size(44.dp).testTag("finance-password-toggle").semantics { contentDescription = if (passwordVisible) "Sembunyikan password" else "Tampilkan password" }, enabled = fieldsEnabled) {
                        (if (passwordVisible) BotanicalIcon.Eyeoff else BotanicalIcon.Eye).Draw(20, c.ink, line = true) }
                })
            BotanicalButton(if (busy) "Memproses…" else "Masuk", "finance-login", endpoint != null && !busy, Modifier.fillMaxWidth().padding(top = 20.dp).semantics { liveRegion = LiveRegionMode.Polite }) { checked = true; submit() }
            BotanicalLink("Lupa password?", "login-forgot", Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)) { forgot = true }
        }
    }
    if (forgot) BotanicalDialog("Lupa password", "Password hanya bisa direset oleh pengelola lain atau pemilik kebun dari Kelola, Pekerja dan akun. Hubungi mereka untuk password baru.", "Mengerti", "Tutup", { forgot = false }, { forgot = false }, "login-forgot-dialog",
        icon = BotanicalIcon.Lock, bg = c.sky, ink = c.onSky, danger = false)
}

/**
 * After a login in this process, the landscape band stays where the login drew it and folds up to the top edge while the
 * Beranda appears underneath: the same plane, carried into the shell. Drawing only (scale and alpha), no layout per
 * frame, no touch handling, hidden from TalkBack. With animations off it ends at once.
 */
@Composable
internal fun LoginCanopyHandoff(onDone: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val start = 250.dp + statusTop
        val progress = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(Unit) {
            // Linear in time; the fold eases in the draw step, so solid and fading each get a fair share of the 400 ms.
            progress.animateTo(1f, tween(FarmMotion.Focal, easing = androidx.compose.animation.core.LinearEasing))
            onDone()
        }
        Box(Modifier.fillMaxWidth().height(start).graphicsLayer {
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
            scaleY = 1f - androidx.compose.animation.core.FastOutSlowInEasing.transform(progress.value)
            // Solid for the first half, so the plane reads as the same canopy, then it fades as it reaches the bar.
            alpha = ((1f - progress.value) * 2f).coerceAtMost(1f)
        }.background(botanical.variant))
    }
}
