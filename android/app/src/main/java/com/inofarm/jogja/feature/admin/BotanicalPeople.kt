package com.inofarm.jogja.feature.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.history.BotanicalLinkRow
import com.inofarm.jogja.feature.history.BotanicalOverline
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.security.SecureRandom

/** One account as its pages show it. */
internal class AccountView(val id: String, val name: String, val email: String, val manager: Boolean, val active: Boolean, val self: Boolean) {
    val role get() = if (manager) "Pengelola" else "Pekerja"
    val status get() = if (active) "Aktif" else "Nonaktif"

    companion object {
        fun of(row: JSONObject, self: String) = AccountView(row.getString("id"), row.optString("name"), row.optString("email"), row.optString("role") == "manager", row.optBoolean("active", true), row.optString("id") == self)
    }
}

internal object AccountRules {
    /** People's names carry no digits (revisi pemilik 15 Des 2026); a name kept from before is left alone. */
    fun nameError(name: String, stored: String? = null): String? = when {
        stored != null && name.trim() == stored.trim() -> null
        name.isBlank() -> "Isi nama."
        name.any(Char::isDigit) -> "Nama tidak boleh memakai angka."
        name.count(Char::isLetter) < 2 -> "Nama minimal 2 huruf."
        name.trim().length > 100 -> "Nama maksimal 100 karakter."
        else -> null
    }
    fun emailError(email: String): String? = when {
        email.isBlank() -> "Isi email."
        !email.trim().matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) -> "Format email belum sesuai. Contoh: nama@contoh.id."
        else -> null
    }
    fun passwordError(password: String): String? = if (password.length < 12) "Password minimal 12 karakter." else null

    fun errors(form: AdminForm, password: String, stored: String?): Map<String, String> = buildMap {
        nameError(form.values["name"].orEmpty(), stored)?.let { put("name", it) }
        emailError(form.values["email"].orEmpty())?.let { put("email", it) }
        if (form.version == null) passwordError(password)?.let { put("password", it) }
    }

    private val words = listOf("melon", "kebun", "daun", "bunga", "semai", "panen", "akar", "buah", "pupuk", "tunas", "sulur", "benih")
    /** Two garden words and four digits, easy to read out: "melon-kebun-4821". */
    fun temporary(random: SecureRandom = SecureRandom()): String {
        val first = words[random.nextInt(words.size)]
        val second = (words - first).let { it[random.nextInt(it.size)] }
        return "$first-$second-${1000 + random.nextInt(9000)}".let { if (it.length < 12) "$it-inofarm" else it }
    }
}

/** A long address wraps after its hyphen, never right before ".id". */
private fun mailBreaks(email: String) = email.replace(".", "\u2060.\u2060").replace("-", "-\u200B")

/** Kelola akun (076). */
@Composable
internal fun AccountListPage(rows: List<AccountView>?, message: String?, busy: Boolean, canAdd: Boolean, back: () -> Unit, open: (String) -> Unit, add: () -> Unit, retry: () -> Unit, resume: @Composable () -> Unit = {}) {
    val c = botanical
    Column(Modifier.fillMaxSize().background(c.background)) {
        var filter by rememberSaveable { mutableIntStateOf(0) }
        BotanicalTop("Kelola akun", back, "kelola-back")
        Column(Modifier.weight(1f).testTag("people-list").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            resume()
            Text("Akun bisa dibuat sebelum ada greenhouse.", Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp), style = Type.note, color = c.muted)
            message?.let { BotanicalBanner(it, if (rows == null) BannerTone.Bad else BannerTone.Info, Modifier.padding(bottom = 12.dp)); if (rows == null) BotanicalLink("Coba lagi", "people-retry", enabled = !busy, click = retry) }
            if (rows == null) { if (message == null) FarmSkeleton("Memuat akun…", tag = "people-loading") { SkeletonRows(4, 88.dp) }; return@Column }
            BotanicalSegments(listOf("Semua", "Pengelola", "Pekerja"), filter,
                tags = listOf("accounts-all", "accounts-manager", "accounts-worker")) { filter = it }
            Spacer(Modifier.height(12.dp))
            val visible = rows.filter { filter == 0 || it.manager == (filter == 1) }
            if (visible.isEmpty()) BotanicalHint("Belum ada akun untuk pilihan ini.")
            else BotanicalPanel { visible.forEachIndexed { i, row ->
                if (i > 0) HorizontalDivider(color = c.outline)
                BotanicalLinkRow(row.name + if (row.self) " (Anda)" else "", "${row.role} · ${mailBreaks(row.email)}", Glyph.User, if (row.manager) c.sage else c.sky, if (row.manager) c.ink else c.onSky, "person-${row.id}", !busy,
                    badge = row.status, badgeGood = row.active) { open(row.id) }
            } }
        }
        BotanicalBottom { BotanicalButton("Buat akun", "admin-new", !busy && canAdd, Modifier.fillMaxWidth(), Glyph.Plus, click = add) }
    }
}

/** One account (077, 078): role and status, then what can be done. [temporary] is the password just set, shown once. */
@Composable
internal fun AccountDetailPage(row: AccountView?, temporary: String?, message: String?, busy: Boolean, back: () -> Unit, edit: () -> Unit, reset: () -> Unit, delete: () -> Unit) {
    val c = botanical
    Column(Modifier.fillMaxSize().background(c.background)) {
        BotanicalTop(row?.name ?: "Akun", back, "kelola-back") { if (row != null) BotanicalTag(row.status, if (row.active) c.successContainer else c.variant, if (row.active) c.success else c.muted, Modifier.padding(end = 12.dp)) }
        Column(Modifier.weight(1f).testTag("account-page").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            if (row == null) { if (busy) FarmSkeleton("Memuat akun…", tag = "account-loading") { SkeletonBlock(90.dp); SkeletonBlock(110.dp) } else BotanicalBanner(message ?: "Akun ini tidak ada di daftar.", BannerTone.Bad); return@Column }
            BotanicalFormCard { Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(56.dp).border(1.5.dp, c.ink, CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) { Text(row.name.take(1).uppercase(), style = Type.action.copy(fontSize = 20.sp), color = c.ink) }
                Column(Modifier.weight(1f)) { Text(row.name, style = Type.heading, color = c.ink); Text(row.email, style = Type.note, color = c.muted) }
            } }
            if (temporary != null) BotanicalBanner("", BannerTone.Ok, Modifier.padding(top = 12.dp).testTag("account-temporary"), Glyph.Lock, value = Triple("Password sementara: ", temporary, ". Berikan langsung kepada ${row.name}, jangan lewat grup chat."))
            else message?.let { BotanicalBanner(it, BannerTone.Info, Modifier.padding(top = 12.dp).testTag("account-message")) }
            if (row.self) BotanicalBanner("Ini akun Anda. Peran dan status akun sendiri tidak bisa diubah, supaya selalu ada pengelola aktif.", BannerTone.Info, Modifier.padding(top = 12.dp))
            BotanicalFormCard(Modifier.padding(top = 12.dp), gap = 0.dp) { BotanicalKv(listOf(KvRow("Peran", row.role), KvRow("Status", row.status))) }
            BotanicalOverline("Tindakan")
            BotanicalPanel {
                BotanicalLinkRow("Ubah akun", if (row.self) "Nama" else "Nama, peran dan status", Glyph.Pencil, c.sage, c.ink, "account-edit", !busy, click = edit)
                HorizontalDivider(color = c.outline)
                BotanicalLinkRow("Reset password", "Membuat password sementara baru", Glyph.Lock, c.honey, c.onHoney, "account-password", !busy, click = reset)
            }
            BotanicalHint("Setiap perubahan akun mengeluarkan akun itu dari semua perangkat.", Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp))
            if (!row.self) BotanicalButton("Hapus akun", "account-delete", !busy, Modifier.fillMaxWidth().padding(top = 24.dp), Glyph.Close, outline = true, danger = true, compact = true, click = delete)
        }
    }
}

/** Buat akun and Ubah akun (079, 134) with their Ringkasan. [stored] is the account being changed. */
@Composable
internal fun AccountForm(form: AdminForm, stored: AccountView?, step: Int, password: String, pending: Boolean, busy: Boolean, errors: Map<String, String>, message: String?, saveEnabled: Boolean, edit: (String, String) -> Unit, setPassword: (String) -> Unit,
    back: () -> Unit, next: () -> Unit, conflict: (@Composable () -> Unit)? = null) {
    val c = botanical
    val manager = form.values["role"] == "manager"
    val active = form.values["active"] != "false"
    val enabled = !busy && !pending
    BotanicalForm(if (stored == null) "Buat akun" else "Ubah akun", step, busy, back, next, "account-form", errors = errors, message = message, closeTag = "admin-close", liveErrors = true, top = 10.dp,
        backTag = if (step == 1) "admin-cancel" else "admin-summary-back", saveTag = if (step == 1) "admin-submit" else "admin-save", saveLabel = if (pending) "Kirim ulang" else "Simpan", saveEnabled = saveEnabled,
        hint = if (step == 1) FORM_HINT else "Simpan untuk menyimpan akun ini. Ubah untuk kembali mengisi.") {
        BotanicalScope(stored?.name ?: "Akun baru", if (stored == null) "Pekerja atau pengelola" else stored.email, Glyph.User)
        conflict?.invoke()
        if (step == 2) {
            BotanicalFormCard(gap = 0.dp) { BotanicalKv(listOfNotNull(KvRow("Nama", form.values["name"].orEmpty().trim()), KvRow("Email", form.values["email"].orEmpty().trim()), KvRow("Peran", if (manager) "Pengelola" else "Pekerja"),
                if (stored == null) KvRow("Password sementara", password) else KvRow("Status", if (active) "Aktif" else "Nonaktif"))) }
            if (stored != null) BotanicalBanner("Akun ini keluar dari semua perangkat dan perlu masuk lagi.", BannerTone.Info)
            return@BotanicalForm
        }
        BotanicalFormCard(invalid = "name" in errors || "email" in errors) {
            BotanicalField("Nama", form.values["name"].orEmpty(), { edit("name", it.take(100)) }, "admin-name", placeholder = "Nama lengkap", enabled = enabled, error = errors["name"])
            BotanicalField("Email", form.values["email"].orEmpty(), { edit("email", it.take(254)) }, "admin-email", placeholder = "nama@contoh.id", enabled = enabled, error = errors["email"], keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        }
        BotanicalFormCard(gap = 0.dp) {
            val free = enabled && stored?.self != true
            Text("Peran", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
            Spacer(Modifier.height(10.dp))
            BotanicalSegments(listOf("Pekerja", "Pengelola"), if (manager) 1 else 0, tags = listOf("admin-role-worker", "admin-role-manager"), enabled = { free }) { edit("role", if (it == 1) "manager" else "worker") }
            BotanicalHint(if (stored?.self == true) "Peran akun sendiri tidak bisa diubah." else if (manager) "Pengelola bisa mengatur semua GH, keuangan dan akun." else "Pekerja mencatat kegiatan, pengukuran dan panen di semua GH aktif.", Modifier.padding(top = 8.dp))
            if (stored != null) {
                Box(Modifier.padding(top = 14.dp, bottom = 6.dp)) { BotanicalLabel("Status") }
                BotanicalSegments(listOf("Aktif", "Nonaktif"), if (active) 0 else 1, tags = listOf("admin-active-on", "admin-active-off"), enabled = { free }) { edit("active", (it == 0).toString()) }
            }
        }
        if (stored == null) BotanicalFormCard(invalid = "password" in errors) {
            // A retry must carry the same password; it is never kept on the phone.
            BotanicalField("Password sementara", password, { setPassword(it.take(256)) }, "admin-password", placeholder = "Minimal 12 karakter", enabled = !busy, error = errors["password"],
                hint = if (pending) "Tulis password yang sama untuk mengirim ulang." else "Berikan langsung kepada pemilik akun.", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        }
    }
}

/** One condition before turning a greenhouse off; [good] is met, [bad] is blocking. */
internal class OffCheck(val title: String, val detail: String, val icon: Glyph, val good: Boolean, val bad: Boolean = false)

/** Nonaktifkan GH (082, 083). [blocked] says why it cannot go on; [clear] empties Tanam saat ini when that is the reason. */
@Composable
internal fun TurnOffPage(name: String, checks: List<OffCheck>?, blocked: String?, note: String?, message: String?, busy: Boolean, back: () -> Unit, off: () -> Unit, retry: () -> Unit, clear: (() -> Unit)? = null) {
    val c = botanical
    Column(Modifier.fillMaxSize().background(c.background)) {
        BotanicalTop("Nonaktifkan $name", back, "kelola-back")
        Column(Modifier.weight(1f).testTag("deactivate-page").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("GH nonaktif tidak muncul di Beranda dan Catat. Semua catatan lama tetap tersimpan.", Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp), style = Type.note, color = c.muted)
            message?.let { BotanicalBanner(it, if (checks == null) BannerTone.Bad else BannerTone.Info, Modifier.padding(bottom = 12.dp)) }
            if (checks == null) { if (busy) FarmSkeleton("Memeriksa greenhouse…", tag = "deactivate-loading") { SkeletonRows(2, 76.dp) } else if (message != null) BotanicalLink("Coba lagi", "deactivate-retry", click = retry); return@Column }
            BotanicalPanel { checks.forEachIndexed { i, line ->
                if (i > 0) HorizontalDivider(color = c.outline)
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (line.good) BotanicalMedal(line.icon) else if (line.bad) BotanicalMedal(line.icon, c.terra, c.onTerra) else BotanicalMedal(line.icon, c.honey, c.onHoney)
                    Column(Modifier.weight(1f)) { Text(line.title, style = Type.action, color = c.ink); Text(line.detail, style = Type.linkDetail, color = c.muted) }
                }
            } }
            blocked?.let { BotanicalBanner(it, BannerTone.Bad, Modifier.padding(top = 12.dp).testTag("deactivate-blocked"), Glyph.Warn) }
            if (clear != null) BotanicalLink("Kosongkan tanam saat ini", "deactivate-clear-period", enabled = !busy, click = clear)
            note?.let { BotanicalBanner(it, BannerTone.Info, Modifier.padding(top = 12.dp).testTag("deactivate-money")) }
        }
        BotanicalBottom {
            BotanicalButton("Batal", "deactivate-cancel", !busy, Modifier.weight(1f), outline = true, click = back)
            BotanicalButton("Nonaktifkan", "admin-toggle-active-off", !busy && checks != null && blocked == null, Modifier.weight(1.305f), danger = true, click = off)
        }
    }
}

/** "GH 1", "gh1" and "GH1" are one name here as they are when a greenhouse is saved. */
internal fun sameHouse(a: String, b: String): Boolean = a.filterNot(Char::isWhitespace).equals(b.filterNot(Char::isWhitespace), ignoreCase = true)

/** Hapus GH (085): the name is typed before the permanent delete; [refused] says what still uses it. */
@Composable
internal fun DeleteHouseBody(name: String, typed: String, refused: String?, failure: String?, note: String?, busy: Boolean, type: (String) -> Unit, close: () -> Unit, delete: () -> Unit) {
    BotanicalSheetBody("Hapus $name?", "delete-house-sheet", "delete-house-close", !busy, close) {
        if (refused != null) {
            BotanicalBanner(refused, BannerTone.Bad, icon = Glyph.Warn)
            BotanicalButton("Biarkan nonaktif", "delete-house-keep", modifier = Modifier.fillMaxWidth(), outline = true, compact = true, click = close)
            return@BotanicalSheetBody
        }
        Text("Hapus permanen tidak bisa dibatalkan. $name hanya terhapus bila belum pernah dipakai catatan." + note?.let { " $it" }.orEmpty(), style = Type.note, color = botanical.muted)
        failure?.let { BotanicalBanner(it, BannerTone.Bad) }
        BotanicalField("Ketik $name untuk memastikan", typed, type, "delete-house-name", enabled = !busy)
        BotanicalButton(if (busy) "Menghapus…" else "Hapus permanen", "danger-confirm", !busy && sameHouse(typed, name), Modifier.fillMaxWidth(), danger = true, compact = true, click = delete)
    }
}
