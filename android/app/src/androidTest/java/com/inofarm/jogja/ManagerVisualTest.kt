package com.inofarm.jogja

import android.graphics.Bitmap
import com.inofarm.jogja.feature.admin.*
import com.inofarm.jogja.feature.farmseason.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.inofarm.jogja.feature.managerhome.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

class ManagerVisualTest {
    @get:Rule val rule = createComposeRule()
    private var theme by mutableStateOf(ThemeMode.LIGHT)

    private fun show(content: @Composable () -> Unit) {
        rule.setContent { InofarmTheme(FarmThemeControl(theme) { theme = it }, content) }
    }

    private fun capture(id: String, tag: String) {
        rule.waitForIdle()
        rule.onNodeWithTag(tag).assertIsDisplayed()
        if (InstrumentationRegistry.getArguments().getString("capture") != "true") return
        val image = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        File(cache, "catat-$id.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun account() {
        var action = ""
        show { AccountContent("Pengelola", "pengelola@kebun-contoh.id", false, { action = "back" }, { action = "logout" }) }
        capture("050", "manager-account")
        rule.onNodeWithText("Gelap").performScrollTo().performClick()
        rule.onNodeWithText("Gelap").assertIsSelected()
        capture("050-dark", "manager-account")
        rule.onNodeWithTag("finance-logout").performScrollTo().performClick()
        assertEquals("logout", action)
        rule.onNodeWithTag("manager-back").performClick()
        assertEquals("back", action)
    }

    @Test fun expense() {
        var action = ""
        show { ExpenseShortcutSheet({ action = "close" }, { action = "supplies" }, { action = "asset" }) }
        capture("012", "expense-shortcut")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("012-dark", "expense-shortcut")
        for (key in listOf("supplies", "asset", "close")) {
            rule.onNodeWithTag("expense-$key").performScrollTo().performClick()
            assertEquals(key, action)
        }
    }

    private fun home(id: String, pending: Int = 0, body: @Composable () -> Unit) {
        var action = ""
        show {
            Column(Modifier.fillMaxSize().background(botanical.background).testTag("home")) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    BotanicalGreeting("Pengelola", java.time.ZonedDateTime.parse("2026-12-13T08:00:00+07:00"), pending, false,
                        { action = "profile" }, { action = "queue" })
                    body()
                }
                ManagerNavigation(0, { action = "tab-$it" }, { action = "record" }, true)
            }
        }
        capture(id, "home")
        rule.onNodeWithTag("theme-toggle").performClick()
        capture("$id-dark", "home")
        rule.onNodeWithTag("finance-account").performClick()
        assertEquals("profile", action)
        rule.onNodeWithTag("finance-tab-2").performClick()
        assertEquals("tab-2", action)
        rule.onNodeWithTag("finance-record-fab").performClick()
        assertEquals("record", action)
        if (pending > 0) {
            rule.onNodeWithTag("finance-unsent").performClick()
            assertEquals("queue", action)
        }
    }

    @Test fun homeLoading() = home("006") { HomeLoading() }

    private fun exampleTasks() = listOf(
        HomeTask("GH1 belum diukur hari ini", "Sweet Hami · Musim 4 · terakhir 11 Des", "Catat pengukuran", BotanicalIcon.Drop) {},
        HomeTask("2 catatan pekerja menunggu", "Kegiatan GH1, dikirim kemarin", "Cek", BotanicalIcon.Cek) {},
        HomeTask("GH2 belum mulai semai", "Masukkan ke musim lalu mulai semai", "Mulai", BotanicalIcon.Gh) {},
    )
    @Test fun homeError() {
        var retried = false
        home("007") {
            HomeFailure("Gagal memuat data terbaru. Yang tampil adalah data tersimpan 12 Des, 23.10.") { retried = true }
            BotanicalShortcuts({}, {}, {}, {})
            HomeTasks(exampleTasks())
        }
        rule.onNodeWithTag("home-retry").performScrollTo().performClick()
        assertEquals(true, retried)
    }

    @Test fun homePending() = home("008", 2) {
        BotanicalShortcuts({}, {}, {}, {})
        HomeTasks(exampleTasks())
    }

    @Test fun overview() = overviewScenario("005")
    @Test fun allClear() = overviewScenario("009")
    private fun overviewScenario(id: String) {
        val date = java.time.LocalDate.of(2026, 12, 11)
        val members = listOf(1, 3).map { number ->
            val variety = if (number == 1) "Sweet Hami" else "Yellow Hami"
            FarmSeasonMember("s$number", "$number", "GH$number", true, true, listOf(
                MemberGroup("g$number", variety, if (number == 1) date else date.plusDays(9))), java.math.BigDecimal.ZERO)
        }
        val farm = FarmSeason("4", "Musim 4", date, null, true, null, null, 1, members, java.math.BigDecimal.ZERO)
        val cards = listOf(1, 3, 2).map { number ->
            val period = org.json.JSONObject().put("state", if (number == 2) "empty" else "ready")
                .put("manual_age", org.json.JSONObject().put("day", 7).put("basis", "hss").put("occurred_at", "2026-12-11T03:00:00Z"))
                .put("phase", org.json.JSONObject().put("value", "Vegetatif"))
            org.json.JSONObject().put("id", "$number").put("name", "GH$number").put("period", period)
        }
        val cash = org.json.JSONObject("""{"from":"2026-12-01","until":"2026-12-13","receipts":{"amount":"22885000"},"payments":{"amount":"4050000"}}""")
        var opened = false
        home(id) {
            BotanicalShortcuts({}, {}, {}, {})
            HomeTasks(if (id == "009") listOf(allClearTask()) else exampleTasks())
            HomeSeasons(listOf(farm), {}, {})
            HomeHouseTitle(farm.name, 2, 3)
            cards.forEachIndexed { i, card ->
                HomeHouse(card, farm.takeIf { i != 2 }, members.getOrNull(i),
                    com.inofarm.jogja.feature.activities.domain.ManualMeasurement("1", java.time.Instant.parse("2026-12-11T01:00:00Z"),
                        "1.8", null, null, false), date.plusDays(2), i == 0, {}, {})
            }
            HomeCash(cash) { opened = true }
            Spacer(Modifier.height(androidx.compose.ui.unit.Dp(30f)).testTag("end"))
        }
        rule.onNodeWithTag("home-finance").performScrollTo().performClick()
        assertEquals(true, opened)
        rule.onNodeWithTag("end").performScrollTo()
        capture("$id-bottom-dark", "home")
        rule.runOnIdle { theme = ThemeMode.LIGHT }
        capture("$id-bottom", "home")
    }

    @Test fun manage() = manageScenario(false)
    @Test fun inactive() = manageScenario(true)
    private fun manageScenario(inactive: Boolean) {
        val id = if (inactive) "084" else "049"
        var picked = ""
        val data = KelolaOverview(listOf(
            KelolaGreenhouse("1", "GH1", true, "ready", "Sweet Hami", null, 1, true),
            KelolaGreenhouse("3", "GH3", true, "no_active_period", null, null, 1, null, SownSummary("Yellow Hami", "2026-12-20")),
            KelolaGreenhouse("2", "GH2", !inactive, "no_active_period", null, null, 0, null)), 1, 2, 0)
        val farm = FarmSeason("4", "Musim 4", java.time.LocalDate.of(2026, 12, 11), null, true, null, null, 1,
            data.greenhouses.take(2).map { FarmSeasonMember(it.id, it.id, it.name, true, true, emptyList(), java.math.BigDecimal.ZERO) }, java.math.BigDecimal.ZERO)
        val actions = ManageActions({}, { picked = it }, { picked = "sow" }, {}, { picked = it }, {}, { picked = "buyers" },
            { picked = it.name }, {}, {}, { picked = "me" }, { _, action -> picked = action.name })
        show {
            Column(Modifier.fillMaxSize().background(botanical.background).testTag("manage")) {
                ManagerTitle("Kelola", "Pengelola", actions.account)
                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                    ManageContent(data, listOf(farm), true, emptyMap(), null, "Pengelola", actions)
                }
                ManagerNavigation(3, {}, {}, true)
            }
        }
        capture(id, "manage")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("$id-dark", "manage")
        if (inactive) {
            for (action in InactiveAction.entries) {
                rule.onNodeWithTag("manage-${action.name}-2").performScrollTo().performClick()
                assertEquals(action.name, picked)
            }
            return
        }
        for ((tag, result) in listOf("gh-1" to "1", "start-2" to "sow", "season-4" to "4", "buyers" to "buyers",
            "material" to "MATERIAL", "account" to "me")) {
            rule.onNodeWithTag("manage-$tag").performScrollTo().performClick()
            assertEquals(result, picked)
        }
    }

    @Test fun varieties() {
        val rows = listOf("Sweet Hami", "Yellow Hami", "Golden Aroma", "Inthanon").mapIndexed { i, name ->
            org.json.JSONObject().put("id", "$i").put("name", name).put("description",
                listOf("Melon jaring, daging hijau · dipakai 20 catatan", "Kulit kuning · dipakai 6 catatan", "Uji coba di GH1 · dipakai 2 catatan", "belum dipakai")[i])
        }
        var result = ""
        show {
            BotanicalMasterList(AdminResource.VARIETY, "semua GH", AdminState(AdminResource.VARIETY, "gh", rows, listChecked = true),
                { result = "back" }, {}, { result = "new" }, { result = it.getString("name") }, {})
        }
        capture("032", "master-page")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("032-dark", "master-page")
        rule.onNodeWithTag("admin-row-1").performScrollTo().performClick()
        assertEquals("Yellow Hami", result)
        rule.onNodeWithTag("admin-new").performClick()
        assertEquals("new", result)
    }

    private val materials = listOf("AB Mix", "Kalsium", "Abamektin", "Pupuk daun").mapIndexed { i, name ->
        org.json.JSONObject().put("id", "$i").put("name", name).put("description", listOf("Nutrisi · L · dipakai 18 catatan",
            "Nutrisi tambahan · gram · dipakai 3 catatan", "Penyemprotan · mL · dipakai 9 catatan", "Nutrisi tambahan · mL · belum dipakai")[i])
    }

    @Test fun materials() {
        var action = ""
        show {
            BotanicalMasterList(AdminResource.MATERIAL, "semua GH", AdminState(AdminResource.MATERIAL, "gh", materials, listChecked = true),
                {}, {}, {}, { action = it.getString("name") }, {}, controls = {
                    MaterialControls(true, true, true, { action = "copy" }, { action = "select" })
                })
        }
        capture("086", "master-page")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("086-dark", "master-page")
        rule.onNodeWithTag("admin-copy-masters-list").performScrollTo().performClick()
        assertEquals("copy", action)
        rule.onNodeWithTag("admin-select").performScrollTo().performClick()
        assertEquals("select", action)
    }
    @Test fun materialPick() {
        var picked by mutableStateOf(emptyList<String>())
        show {
            BotanicalMasterList(AdminResource.MATERIAL, "semua GH", AdminState(AdminResource.MATERIAL, "gh", materials, listChecked = true),
                { picked = emptyList() }, {}, {}, {}, {}, picked = picked, toggle = { picked = picked + it })
        }
        for (id in listOf("1","3")) rule.onNodeWithTag("admin-row-$id").performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(700)
        capture("126", "master-page")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("126-dark", "master-page")
        rule.onNodeWithTag("admin-select-cancel").performClick()
        rule.runOnIdle { assertEquals(0, picked.size) }
    }
    @Test fun bulkConfirm() {
        var confirmed = false
        show {
            Box(Modifier.fillMaxSize().testTag("confirm-screen")) {
                BotanicalMasterList(AdminResource.MATERIAL, "semua GH", AdminState(AdminResource.MATERIAL, "gh", materials, listChecked = true),
                    {}, {}, {}, {}, {}, picked = listOf("1", "3"))
                DangerOverlay("Hapus 2 bahan?", listOf("Kalsium, Pupuk daun. Hanya bahan yang belum dipakai di catatan yang akan dihapus permanen."), false, null,
                    { confirmed = true }, {}, null)
            }
        }
        capture("127", "confirm-screen")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("127-dark", "confirm-screen")
        rule.onNodeWithTag("danger-confirm").performClick()
        assertEquals(true, confirmed)
    }
    @Test fun materialUsed() {
        var deactivate = false
        show {
            Box(Modifier.fillMaxSize().testTag("used-screen")) {
                BotanicalMasterList(AdminResource.MATERIAL, "semua GH", AdminState(AdminResource.MATERIAL, "gh", materials, listChecked = true),
                    {}, {}, {}, {}, {}, controls = { MaterialControls(true, true, true, {}, {}) })
                DangerOverlay("Hapus AB Mix?", emptyList(), false, DeleteOutcome.InUse(listOf(InUseReason("activity_materials", 18))),
                    {}, {}, { deactivate = true })
            }
        }
        capture("088", "used-screen")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("088-dark", "used-screen")
        rule.onNodeWithTag("danger-deactivate").performClick()
        assertEquals(true, deactivate)
    }
    @Test fun materialEditor() {
        val row = org.json.JSONObject(materials.first().toString()).put("dimension", "volume").put("active", true)
        var form by mutableStateOf(AdminForm(AdminResource.MATERIAL, "0", 1L, values = mapOf("name" to "AB Mix", "dimension" to "volume", "active" to "true")))
        var reviewed = false
        show {
            Box(Modifier.fillMaxSize().testTag("material-editor")) {
                BotanicalMasterList(AdminResource.MATERIAL, "semua GH", AdminState(AdminResource.MATERIAL, "gh", materials, listChecked = true),
                    {}, {}, {}, {}, {}, controls = { MaterialControls(true, true, true, {}, {}) })
                Box(Modifier.matchParentSize().background(botanical.scrim))
                Box(Modifier.align(androidx.compose.ui.Alignment.BottomCenter).fillMaxWidth()) {
                    BotanicalMasterEditor(AdminResource.MATERIAL, form, row, false, false, false, {},
                        { key, value -> form = form.copy(values = form.values + (key to value)) }, {}, { reviewed = true }, {})
                }
            }
        }
        capture("087", "material-editor")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("087-dark", "material-editor")
        rule.onNodeWithTag("admin-active").performScrollTo().performClick()
        rule.onNodeWithTag("admin-submit").performScrollTo().performClick()
        assertEquals("false", form.values["active"])
        assertEquals(true, reviewed)
    }
    @Test fun varietyEditor() {
        val rows = listOf("Sweet Hami", "Yellow Hami", "Golden Aroma", "Inthanon").mapIndexed { i, name ->
            org.json.JSONObject().put("id", "$i").put("name", name).put("active", true).put("description",
                listOf("Melon jaring, daging hijau · dipakai 20 catatan", "Kulit kuning · dipakai 6 catatan", "Uji coba di GH1 · dipakai 2 catatan", "belum dipakai")[i])
        }
        var form by mutableStateOf(AdminForm(AdminResource.VARIETY, "3", 1L, values = mapOf("name" to "Inthanon", "active" to "true")))
        var deleted = false
        show {
            Box(Modifier.fillMaxSize().testTag("variety-editor")) {
                BotanicalMasterList(AdminResource.VARIETY, "semua GH", AdminState(AdminResource.VARIETY, "gh", rows, listChecked = true),
                    {}, {}, {}, {}, {})
                Box(Modifier.matchParentSize().background(botanical.scrim))
                Box(Modifier.align(androidx.compose.ui.Alignment.BottomCenter).fillMaxWidth()) {
                    BotanicalMasterEditor(AdminResource.VARIETY, form, rows.last(), false, false, false, {},
                        { key, value -> form = form.copy(values = form.values + (key to value)) }, {}, {}, { deleted = true })
                }
            }
        }
        capture("089", "variety-editor")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("089-dark", "variety-editor")
        rule.onNodeWithTag("admin-reason").performScrollTo().performTextInput("Nama disesuaikan")
        rule.runOnIdle { assertEquals("Nama disesuaikan", form.values["reason"]) }
        rule.onNodeWithTag("admin-delete").performScrollTo().performClick()
        assertEquals(true, deleted)
    }
    @Test fun copyMaterialsSheet() {
        val target = listOf(org.json.JSONObject().put("name", " ab mix ").put("dimension", "volume").put("active", false))
        val source = listOf("AB Mix", "Kalium nitrat", "Mankozeb", "Tidak aktif").mapIndexed { i, name ->
            org.json.JSONObject().put("name", name).put("dimension", if (i == 0) "volume" else "mass").put("active", i < 3)
        }
        val rows = materialCopyRows(source, target)
        assertEquals(listOf(true, false, false), rows.map { it.alreadyExists })
        val greenhouses = listOf(org.json.JSONObject().put("id", "3").put("name", "GH3 · Yellow Hami"))
        var copied = false
        show {
            Box(Modifier.fillMaxSize().testTag("copy-material")) {
                BotanicalMasterList(AdminResource.MATERIAL, "semua GH", AdminState(AdminResource.MATERIAL, "gh", materials, listChecked = true),
                    {}, {}, {}, {}, {}, controls = { MaterialControls(true, true, true, {}, {}) })
                Box(Modifier.matchParentSize().background(botanical.scrim))
                Box(Modifier.align(androidx.compose.ui.Alignment.BottomCenter).fillMaxWidth()) {
                    MaterialCopyBody(greenhouses, "3", {}, rows, null, {}, {}, { copied = true })
                }
            }
        }
        capture("091", "copy-material")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("091-dark", "copy-material")
        rule.onNodeWithTag("admin-copy-confirm").performScrollTo().performClick()
        assertEquals(true, copied)
    }
    private val priceVarieties = listOf("Sweet Hami", "Yellow Hami", "Golden Aroma")
    private val perKgPrices = listOf("25000", "12000", "27000", "28000", "13000").mapIndexed { i, value ->
        ConsumerPrice("$i", priceVarieties[if (i < 2) 0 else if (i < 3) 1 else 2],
            if (i == 1 || i == 4) "defective" else "saleable", value, 1, null)
    }

    @Test fun consumerPrices() {
        var result = ""
        show {
            BotanicalPriceList(perKgPrices, priceVarieties, null, null, null, {}, {},
                { name, quality -> result = "$name $quality" }, { name, quality -> result = "$name $quality" })
        }
        capture("090", "consumer-price-page")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("090-dark", "consumer-price-page")
        rule.onNodeWithTag("consumer-price-saleable-sweet-hami").performClick()
        assertEquals("Sweet Hami saleable", result)
        rule.onNodeWithTag("consumer-price-new").performClick()
        assertEquals("Yellow Hami defective", result)
    }
    @Test fun consumerPriceFields() {
        var variety by mutableStateOf("Yellow Hami")
        var quality by mutableStateOf("defective")
        var price by mutableStateOf("13000")
        var reviewed = false
        show {
            Box(Modifier.fillMaxSize().testTag("price-editor")) {
                BotanicalPriceList(perKgPrices, priceVarieties, null, null, null, {}, {}, { _, _ -> }, { _, _ -> })
                Box(Modifier.matchParentSize().background(botanical.scrim))
                Box(Modifier.align(androidx.compose.ui.Alignment.BottomCenter).fillMaxWidth()) {
                    BotanicalPriceFields(priceVarieties + "Inthanon", variety, quality, price, { variety = it }, { quality = it },
                        { price = it }, { true }, null, {}, { reviewed = true })
                }
            }
        }
        capture("136", "price-editor")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("136-dark", "price-editor")
        rule.onNodeWithTag("consumer-variety-inthanon").performScrollTo().performClick()
        rule.onNodeWithTag("consumer-quality-saleable").performScrollTo().performClick()
        rule.onNodeWithTag("consumer-price-submit").performScrollTo().performClick()
        assertEquals("Inthanon", variety)
        assertEquals("saleable", quality)
        assertEquals(true, reviewed)
    }
    @Test fun botanicalActivity() {
        var entry by mutableStateOf(com.inofarm.jogja.feature.activities.domain.EntryDraft("entry", "gh", "m",
            date = "2026-12-13", time = "09:15", measurements = listOf(com.inofarm.jogja.feature.activities.domain.MeasurementDraft("before_injection"))))
        var reviewed = false
        show {
            com.inofarm.jogja.feature.activities.BotanicalActivityContent(entry, emptyMap(), null, false, "GH1 · Sweet Hami",
                "Musim 4 · semai 11 Des", "HSS 7 · dicatat 11 Des", {}, { reviewed = true }, { update -> entry = update(entry) }, {}, {})
        }
        capture("014", "botanical-activity")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("014-dark", "botanical-activity")
        rule.onNodeWithTag("entry-age-basis-option-hss").performScrollTo().performClick()
        rule.onNodeWithTag("entry-age-day").performScrollTo().performTextInput("9")
        rule.onNodeWithTag("entry-ec").performScrollTo().performTextReplacement("1,8")
        rule.onNodeWithTag("finance-review").performClick()
        assertEquals("hss", entry.ageBasis)
        assertEquals("9", entry.ageDay)
        assertEquals("1,8", entry.measurements.single().ec)
        assertEquals(true, reviewed)
    }
    @Test fun botanicalActivityValidation() {
        val entry = com.inofarm.jogja.feature.activities.domain.EntryDraft("entry-error", "gh", "m",
            date = "2026-12-13", time = "09:15")
        var errors by mutableStateOf(emptyMap<String, String>())
        show {
            com.inofarm.jogja.feature.activities.BotanicalActivityContent(entry, errors, null, false, "GH1 · Sweet Hami",
                "Musim 4 · semai 11 Des", "HSS 7 · dicatat 11 Des", {}, { errors = entry.validation() }, {}, {}, {})
        }
        rule.onNodeWithTag("finance-review").performClick()
        capture("015", "botanical-activity")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("015-dark", "botanical-activity")
        rule.onNodeWithTag("entry-validation").assertTextContains("Periksa 2 isian", substring = true)
        rule.onNodeWithText("Pilih HSS atau HST.").assertExists()
    }
}
