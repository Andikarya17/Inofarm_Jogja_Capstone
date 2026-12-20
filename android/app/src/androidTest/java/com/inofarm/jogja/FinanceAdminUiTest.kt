package com.inofarm.jogja

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.database.*
import com.inofarm.jogja.core.design.ForestScheme
import com.inofarm.jogja.core.network.FinanceApi
import com.inofarm.jogja.core.network.FinanceApiFailure
import com.inofarm.jogja.core.session.*
import com.inofarm.jogja.feature.admin.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.time.Instant
import java.util.UUID

class FinanceAdminUiTest {
    @get:Rule val rule=createComposeRule()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="finance-test-admin-ui-${UUID.randomUUID()}"
    private val epoch=UUID.randomUUID().toString()
    @Volatile private var refusal:FinanceApiFailure?=null
    private lateinit var helper:FinanceDatabase;private lateinit var vault:FinanceSessionVault;private lateinit var repository:AdminRepository;private lateinit var session:FinanceSession
    @Before fun setup() {
        assertTrue(context.packageName.endsWith(".finance") || context.packageName.endsWith(".finance.performance"))
        helper=FinanceDatabase(context,name+".db")
        val store=LocalFinanceStore(helper,FixtureCipher());vault=FinanceSessionVault(context,FixtureCipher(),name+"-session")
        session=FinanceSession(AccountScope("http://fixture.invalid/api/v2/",UUID.randomUUID().toString()),"synthetic-token",Instant.now().plusSeconds(3600).toString(),"Pengelola",UserRole.MANAGER)
        vault.save(vault.generation,session);store.initialize(session.scope.key,epoch,session.role)
        val api=object:FinanceApi {
            override fun validateBase(base:String)=base
            override suspend fun request(base:String,token:String?,path:String,method:String,body:JSONObject?,query:Map<String,String>):JSONObject = when {
                path=="sync/status" -> JSONObject().put("schema_version","2").put("sync_epoch",epoch)
                method=="GET" -> JSONObject("{\"data\":[],\"next_cursor\":null}")
                refusal!=null -> throw refusal!!
                else -> JSONObject().put("operation_id",body!!.getString("operation_id")).put("entity_id",body.getString("entity_id"))
            }
        }
        repository=AdminRepository(context,vault,store,api,FixtureCipher(),name+"-admin")
    }
    @After fun cleanup() {helper.close();context.deleteDatabase(name+".db");listOf("-session","-admin").forEach {context.getSharedPreferences(name+it,0).edit().clear().commit()}}
    @Test fun largeFontCancelAsksBeforeDroppingAChangedForm() {
        rule.setContent {CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density,2f)) {MaterialTheme(colorScheme=ForestScheme) {androidx.compose.material3.Text("Admin fixture");AdminHost(session,repository,{},onClose={})}}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("admin-new").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("admin-new").scrollIfScrollable().performClick()
        rule.onNodeWithTag("admin-name").performScrollTo().performTextInput("GH batal sintetis")
        Espresso.closeSoftKeyboard()
        rule.onAllNodesWithText("Simpan draf dan kembali").assertCountEquals(0)
        captureWorkerRecordingEvidence("wr-admin-dark.png")
        // The form is kept on the device while editing, so closing the app does not lose it.
        rule.waitUntil(5000) {repository.read(session,vault.generation).optJSONObject("form")?.getJSONObject("values")?.optString("name")=="GH batal sintetis"}
        rule.onNodeWithTag("admin-cancel").scrollIfScrollable().performClick()
        rule.onNodeWithText("Buang isian ini?").assertIsDisplayed()
        rule.onNodeWithText("Lanjut mengisi").performClick()
        rule.onNodeWithTag("admin-name").assertTextContains("GH batal sintetis")
        rule.onNodeWithTag("admin-cancel").scrollIfScrollable().performClick()
        rule.onNodeWithTag("admin-cancel-confirm").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("admin-new").fetchSemanticsNodes().isNotEmpty()}
        rule.onAllNodesWithTag("admin-resume").assertCountEquals(0)
        assertFalse(repository.read(session,vault.generation).has("form"))
    }
    @Test fun anUnfinishedFormNeverBlocksAddingAnotherRecord() {
        val stale=AdminForm(AdminResource.GREENHOUSE,values=mapOf("name" to "GH lama sintetis"))
        repository.write(session,vault.generation,JSONObject().put("revision",1).put("form",stale.json()).put("dirty",true))
        rule.setContent {MaterialTheme {androidx.compose.material3.Text("Admin fixture");AdminHost(session,repository,{},onClose={})}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("admin-resume").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("admin-resume").assertTextContains("Lanjutkan isian",substring=true)
        rule.onNodeWithTag("admin-new").scrollIfScrollable().assertIsEnabled().performClick()
        rule.onNodeWithText("Buang isian sebelumnya?").assertIsDisplayed()
        rule.onNodeWithTag("admin-replace-confirm").performClick()
        rule.onNodeWithTag("admin-name").performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("GH lama sintetis",substring=true).assertCountEquals(0)
        rule.waitUntil(5000) {repository.read(session,vault.generation).optJSONObject("form")?.getJSONObject("values")?.has("name")==false}
    }
    @Test fun aFinalRefusalUnlocksTheFormInsteadOfLeavingOnlyRetry() {
        refusal=FinanceApiFailure(409,JSONObject().put("code","season_closed").put("message","Musim ditutup. Buka kembali dengan alasan sebelum mengubah kelompok."))
        var accepted=0
        rule.setContent {MaterialTheme {androidx.compose.material3.Text("Admin fixture");AdminHost(session,repository,{accepted++},onClose={})}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("admin-new").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("admin-new").scrollIfScrollable().performClick()
        rule.onNodeWithTag("admin-name").performScrollTo().performTextInput("GH ditolak sintetis")
        Espresso.closeSoftKeyboard()
        rule.onNodeWithTag("admin-submit").scrollIfScrollable().performClick()
        rule.onNodeWithTag("admin-save").scrollIfScrollable().performClick()
        rule.waitUntil(10000) {rule.onAllNodesWithText("Musim ditutup",substring=true).fetchSemanticsNodes().isNotEmpty()}
        assertFalse(repository.read(session,vault.generation).has("pending"))
        rule.onAllNodesWithText("Kirim ulang",substring=true).assertCountEquals(0)
        rule.onNodeWithTag("admin-name").performScrollTo().performTextReplacement("GH diperbaiki sintetis")
        Espresso.closeSoftKeyboard()
        refusal=null
        rule.onNodeWithTag("admin-submit").scrollIfScrollable().performClick()
        rule.onNodeWithTag("admin-save").scrollIfScrollable().performClick()
        rule.waitUntil(10000) {accepted==1}
    }
    /** Saves the screen, dialog included, to the app's external files for a visual check of both steps. */
    private fun shot(name:String) {
        rule.waitForIdle();val bitmap=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),"$name.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun savingAnAdminChangeShowsTheSummaryThenSends() {
        var accepted=0
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {androidx.compose.material3.Text("Admin fixture");AdminHost(session,repository,{accepted++},onClose={})}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("admin-new").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("admin-new").scrollIfScrollable().performClick()
        rule.onNodeWithTag("admin-name").performScrollTo().performTextInput("GH diterima sintetis")
        Espresso.closeSoftKeyboard();shot("admin-form-step1")
        rule.onNodeWithTag("admin-submit").scrollIfScrollable().performClick()
        rule.onNodeWithText("Ringkasan greenhouse").assertExists();shot("admin-summary-step2")
        rule.onNodeWithTag("admin-save").scrollIfScrollable().performClick()
        rule.waitUntil(10000) {accepted==1}
        rule.waitForIdle();assertFalse(repository.read(session,vault.generation).has("pending"))
    }

    /**
     * A small stateful server for the Kelola pages: two greenhouses, one with a running period, and two accounts.
     * Like the real `GET greenhouses`, rows carry only id, name, active and version; the running period comes from manager-home.
     */
    private inner class KelolaServer {
        /** A real server takes a moment, during which the page still holds what it read before. */
        var latency=0L
        val me=session.scope.accountId
        val sent=java.util.Collections.synchronizedList(mutableListOf<Triple<String,String,JSONObject>>())
        @Volatile var running:String?="grp1";@Volatile var ghVersion=3L
        /** Delete fixtures: an inactive third greenhouse, a used material, server refusals per path, and what was deleted. */
        @Volatile var withInactive=false;@Volatile var withDithane=false;@Volatile var withFresh=false
        val deleted=java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val refusals=java.util.concurrent.ConcurrentHashMap<String,JSONObject>()
        private fun page(vararg rows:JSONObject)=JSONObject().put("data",org.json.JSONArray(rows.toList())).put("next_cursor",JSONObject.NULL)
        private fun greenhouse(id:String)=if(id=="G1") JSONObject().put("id","G1").put("name","GH Satu").put("active",true).put("version",ghVersion)
             else JSONObject().put("id","G2").put("name","GH Dua").put("active",true).put("version",1)
        private fun period(id:String)=if(id=="G1" && running!=null) JSONObject().put("state","ready").put("group_id","grp1").put("group_name","Kelompok A")
            .put("variety","Yellow hami").put("season_name","Musim 1").put("sowing_date","2026-11-01") else JSONObject().put("state","no_active_period").put("group_id",JSONObject.NULL)
        val api=object:FinanceApi {
            override fun validateBase(base:String)=base
            override suspend fun request(base:String,token:String?,path:String,method:String,body:JSONObject?,query:Map<String,String>):JSONObject {
            kotlinx.coroutines.delay(latency)
                val gh=query["greenhouse_id"]
                if(path=="sync/status") return JSONObject().put("schema_version","2").put("sync_epoch",epoch)
                if(method!="GET") {
                    sent+=Triple(method,path,body!!)
                    refusals[path]?.let {throw FinanceApiFailure(409,it)}
                    if(path.endsWith("/delete")) deleted+=path.split("/")[1]
                    if(path=="greenhouses/G1/running-period") {running=null;ghVersion++}
                    return JSONObject().put("operation_id",body.getString("operation_id")).put("entity_id",body.getString("entity_id"))
                }
                return when(path) {
                    "greenhouses" -> if(gh=="G3") page(inactiveGreenhouse()) else if(gh!=null) page(greenhouse(gh))
                        else page(*(listOf(greenhouse("G1"),greenhouse("G2"))+if(withInactive && "G3" !in deleted) listOf(inactiveGreenhouse()) else emptyList()).toTypedArray())
                    "manager-home" -> JSONObject().put("greenhouse_id",gh ?: JSONObject.NULL).put("greenhouses",org.json.JSONArray(
                        (if(gh!=null) listOf(gh) else listOf("G1","G2")).map {JSONObject().put("id",it).put("period",period(it))}))
                    "seasons" -> if(gh=="G1" || gh==null) page(JSONObject().put("id","S1").put("greenhouse_id","G1").put("name","Musim 1").put("status","open").put("start_date","2026-11-01")
                        .put("farm_season_id","F1").put("farm_season_name","Musim 1").put("version",1))
                        else if(gh=="G3") page(JSONObject().put("id","S3").put("greenhouse_id","G3").put("name","Musim 1").put("status","open").put("start_date","2026-11-01")
                        .put("farm_season_id","F1").put("farm_season_name","Musim 1").put("version",1)) else page()
                    "planting-groups" -> if(gh=="G1" || gh==null) page(JSONObject().put("id","grp1").put("name","Kelompok A").put("season_id","S1").put("variety_id","V1")
                        .put("sowing_date","2026-11-01").put("active",true).put("version",1)) else page()
                    "varieties" -> if(gh=="G1" || gh==null) page(JSONObject().put("id","V1").put("greenhouse_id","G1").put("name","Yellow hami").put("active",true).put("version",1)) else page()
                    "materials" -> if(gh=="G1") page(*listOfNotNull(JSONObject().put("id","M1").put("greenhouse_id","G1").put("name","Daconil").put("dimension","mass").put("purpose","spray").put("active",true).put("version",2),
                        JSONObject().put("id","M2").put("greenhouse_id","G1").put("name","Lama").put("dimension","mass").put("active",false).put("version",1),
                        if(withDithane) JSONObject().put("id","M3").put("greenhouse_id","G1").put("name","Dithane").put("dimension","mass").put("purpose","spray").put("active",true).put("version",1) else null)
                        .filter {it.getString("id") !in deleted}.toTypedArray())
                        else if(gh=="G3") page(JSONObject().put("id","M9").put("greenhouse_id","G3").put("name","Bion M").put("dimension","mass").put("purpose","spray").put("active",true).put("version",1)) else page()
                    "units" -> if(gh=="G1") page(JSONObject().put("id","U1").put("name","gram").put("dimension","mass").put("active",true).put("version",1)) else page()
                    "grades" -> if(gh=="G1") page(JSONObject().put("id","R1").put("name","Layak").put("active",true).put("version",1)) else page()
                    "assignments" -> page(JSONObject().put("id","A1").put("greenhouse_id","G1").put("user_name","Pekerja Satu").put("active",true).put("effective_until",JSONObject.NULL).put("version",1))
                    "users" -> page(JSONObject().put("id",me).put("name","Pengelola").put("email","pengelola@example.invalid").put("role","manager").put("active",true).put("version",1).put("greenhouse_id","1d2c7a52-0000-4000-8000-000000000001"),
                        *listOfNotNull(JSONObject().put("id","W1").put("name","Pekerja Satu").put("email","pekerja@example.invalid").put("role","worker").put("active",true).put("version",5).put("greenhouse_id","1d2c7a52-0000-4000-8000-000000000001").put("deletable",false),
                        if(withFresh && "W2" !in deleted) JSONObject().put("id","W2").put("name","Akun Salah").put("email","salah@example.invalid").put("role","worker").put("active",true).put("version",1).put("greenhouse_id","1d2c7a52-0000-4000-8000-000000000001").put("deletable",true) else null).toTypedArray())
                    else -> page()
                }
            }
        }
        private fun inactiveGreenhouse()=JSONObject().put("id","G3").put("name","GH Uji").put("active",false).put("version",2)
        fun repository()=AdminRepository(context,vault,LocalFinanceStore(helper,FixtureCipher()),api,FixtureCipher(),name+"-admin")
    }
    private fun inUse(kind:String,count:Int)=JSONObject().put("code","in_use").put("message","Data ini sudah dipakai catatan lain. Nonaktifkan saja.")
        .put("reasons",org.json.JSONArray().put(JSONObject().put("kind",kind).put("count",count)))
    private fun openMaterials(server:KelolaServer) {
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {AdminHost(session,server.repository(),{},AdminResource.GREENHOUSE,onClose={},initialGreenhouse="G1")}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("gh-materials").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("gh-settings").performScrollToNode(hasTestTag("gh-materials"))
        rule.onNodeWithTag("gh-materials").performClick()
        rule.waitUntil(10000) {rule.onAllNodesWithTag("admin-row-M1").fetchSemanticsNodes().isNotEmpty()}
    }
    @Test fun deleteUnusedMaterialShowsDialogAndRemovesRow() {
        val server=KelolaServer();openMaterials(server)
        rule.onNodeWithTag("admin-row-M1").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("admin-delete").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("admin-delete").performScrollTo().performClick()
        rule.onNodeWithTag("danger-dialog").assertIsDisplayed()
        rule.onNodeWithText("Hapus Daconil?").assertIsDisplayed();rule.onNodeWithText("Data dihapus permanen",substring=true).assertIsDisplayed();shot("kelola-delete-dialog")
        rule.onNodeWithTag("danger-confirm").performClick()
        rule.waitUntil(10000) {server.sent.any {it.second=="materials/M1/delete"}}
        val body=server.sent.single {it.second=="materials/M1/delete"}.third
        assertEquals("delete",body.getString("action"));assertEquals(2,body.getInt("base_version"));assertEquals("materials",body.getString("entity_type"))
        rule.waitUntil(10000) {rule.onAllNodesWithText("Daconil dihapus.").fetchSemanticsNodes().isNotEmpty()}
        rule.onAllNodesWithTag("admin-row-M1").assertCountEquals(0);rule.onAllNodesWithTag("danger-dialog").assertCountEquals(0)
    }
    @Test fun deleteUsedMaterialOffersDeactivate() {
        val server=KelolaServer();server.refusals["materials/M1/delete"]=inUse("activity_materials",4);openMaterials(server)
        rule.onNodeWithTag("admin-row-M1").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("admin-delete").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("admin-delete").performScrollTo().performClick()
        rule.onNodeWithTag("danger-confirm").performClick()
        rule.waitUntil(10000) {rule.onAllNodesWithText("4 catatan semprot/nutrisi",substring=true).fetchSemanticsNodes().isNotEmpty()};shot("kelola-delete-in-use")
        rule.onAllNodesWithTag("danger-confirm").assertCountEquals(0)
        rule.onNodeWithTag("danger-deactivate").performClick()
        rule.waitUntil(10000) {server.sent.any {it.second=="materials/M1" && it.first=="PATCH"}}
        assertFalse(server.sent.single {it.second=="materials/M1"}.third.getJSONObject("payload").getBoolean("active"))
    }
    @Test fun greenhouseDeleteOnlyForInactive() {
        val server=KelolaServer();server.withInactive=true
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {AdminHost(session,server.repository(),{},AdminResource.GREENHOUSE,onClose={},initialGreenhouse="G1")}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("gh-materials").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("gh-settings").performScrollToNode(hasTestTag("admin-toggle-active"))
        // An active greenhouse offers Nonaktifkan only; Hapus permanen comes after it is off.
        rule.onNodeWithTag("admin-toggle-active").assertTextContains("Nonaktifkan greenhouse")
        rule.onAllNodesWithTag("admin-delete-greenhouse").assertCountEquals(0)
    }
    @Test fun inactiveGreenhouseDeletesAfterTheDialog() {
        val server=KelolaServer();server.withInactive=true;var closed=false
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {AdminHost(session,server.repository(),{},AdminResource.GREENHOUSE,onClose={closed=true},initialGreenhouse="G3")}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("gh-materials").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("gh-settings").performScrollToNode(hasTestTag("admin-delete-greenhouse"))
        rule.onNodeWithTag("admin-toggle-active").assertTextContains("Aktifkan lagi")
        rule.onNodeWithTag("admin-delete-greenhouse").performClick()
        rule.onNodeWithText("Hapus GH Uji?").assertIsDisplayed()
        rule.onNodeWithText("Kelompok tanam, keanggotaan di Musim 1 dan 1 bahan bawaannya ikut terhapus.",substring=true).assertIsDisplayed();shot("kelola-delete-greenhouse")
        rule.onNodeWithTag("danger-confirm").assertIsNotEnabled()
        rule.onNodeWithTag("delete-house-name").performTextInput("gh uji");Espresso.closeSoftKeyboard()
        rule.onNodeWithTag("danger-confirm").performClick()
        rule.waitUntil(10000) {server.sent.any {it.second=="greenhouses/G3/delete"}}
        assertEquals(2,server.sent.single {it.second=="greenhouses/G3/delete"}.third.getInt("base_version"))
        // The page of a greenhouse that no longer exists leaves (here the host closes: it was the first page).
        rule.waitUntil(10000) {closed}
    }
    /** Kelola → Hapus right after that greenhouse's own page was open: the question must stay, not vanish with its page. */
    @Test fun quickDeleteOfAGreenhouseJustViewedStillAsks() {
        val server=KelolaServer();server.withInactive=true;server.latency=150
        val repository=server.repository();val action=androidx.compose.runtime.mutableStateOf<com.inofarm.jogja.feature.admin.InactiveAction?>(null);var closed=false
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {androidx.compose.runtime.key(action.value) {AdminHost(session,repository,{},AdminResource.GREENHOUSE,onClose={closed=true},initialGreenhouse="G3",inactiveAction=action.value)}}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("gh-materials").fetchSemanticsNodes().isNotEmpty()}
        rule.runOnIdle {action.value=com.inofarm.jogja.feature.admin.InactiveAction.DELETE}
        rule.waitUntil(10000) {closed || rule.onAllNodesWithText("Hapus GH Uji?").fetchSemanticsNodes().isNotEmpty()}
        assertFalse(closed);rule.onNodeWithText("Hapus GH Uji?").assertIsDisplayed()
    }
    @Test fun bulkDeleteMaterialsReportsSkipped() {
        val server=KelolaServer();server.withDithane=true;server.refusals["materials/M3/delete"]=inUse("activity_materials",4);openMaterials(server)
        rule.onNodeWithTag("admin-select").performClick()
        rule.onNodeWithTag("admin-row-M1").performClick();rule.onNodeWithTag("admin-row-M3").performClick()
        rule.onNodeWithTag("admin-delete-selected").assertTextContains("Hapus (2)").performClick()
        rule.onNodeWithText("Hapus 2 bahan?").assertIsDisplayed()
        rule.onNodeWithTag("danger-confirm").performClick()
        rule.waitUntil(10000) {rule.onAllNodesWithText("1 dihapus, 1 dilewati: Dithane dipakai di 4 catatan semprot/nutrisi.").fetchSemanticsNodes().isNotEmpty()};shot("kelola-bulk-delete")
        assertTrue(server.sent.any {it.second=="materials/M1/delete"});assertTrue(server.sent.any {it.second=="materials/M3/delete"})
        rule.onAllNodesWithTag("admin-row-M1").assertCountEquals(0)
    }
    @Test fun deactivateDialogNamesTheSeasonMoney() {
        val server=KelolaServer().apply {running=null}
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {AdminHost(session,server.repository(),{},AdminResource.GREENHOUSE,onClose={},initialGreenhouse="G1")}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("gh-materials").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("gh-settings").performScrollToNode(hasTestTag("admin-toggle-active"))
        rule.onNodeWithTag("admin-toggle-active").performClick()
        rule.waitUntil(10000) {rule.onAllNodesWithTag("deactivate-money").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("deactivate-money").performScrollTo()
        rule.onNodeWithText("Biaya Tetap (Fix Cost) dan penjualan GH Satu tidak lagi dihitung di Keuangan Musim 1. Musim yang sudah selesai tetap menghitungnya.").assertIsDisplayed()
    }
    @Test fun greenhouseSettingsShowCountsAndASheetChangesOneRowThroughItsSummary() {
        val server=KelolaServer()
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {AdminHost(session,server.repository(),{},AdminResource.GREENHOUSE,onClose={},initialGreenhouse="G1")}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("gh-materials").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithText("Yellow hami").assertExists()
        rule.onNodeWithText("1 musim berjalan").assertExists()
        rule.onNodeWithText("Belum diatur").assertExists();shot("kelola-gh-settings")
        rule.onNodeWithTag("gh-settings").performScrollToNode(hasTestTag("gh-materials"))
        rule.onNodeWithTag("gh-materials").performClick()
        rule.waitUntil(10000) {rule.onAllNodesWithTag("admin-row-M1").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("admin-filter-on").assertTextContains("Aktif · 1");rule.onNodeWithTag("admin-filter-off").assertTextContains("Nonaktif · 1")
        rule.onAllNodesWithTag("admin-row-M2").assertCountEquals(0);shot("kelola-master-list")
        rule.onNodeWithTag("admin-row-M1").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("admin-active").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("admin-active").performScrollTo().performClick();shot("kelola-sheet-step1")
        rule.onNodeWithTag("admin-submit").performScrollTo().performClick()
        rule.onNodeWithText("Ringkasan bahan").assertExists();rule.onNodeWithText("Nonaktif").assertExists();shot("kelola-sheet-summary")
        rule.onNodeWithTag("admin-save").performScrollTo().performClick()
        rule.waitUntil(10000) {server.sent.any {it.second=="materials/M1"}}
        val (method,_,body)=server.sent.single {it.second=="materials/M1"}
        assertEquals("PATCH",method);assertFalse(body.getJSONObject("payload").getBoolean("active"));assertEquals(2,body.getInt("base_version"))
    }
    @Test fun turningAGreenhouseOffWaitsForTheRunningPeriodAndUsesTheFreshVersion() {
        val server=KelolaServer()
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {AdminHost(session,server.repository(),{},AdminResource.GREENHOUSE,onClose={},initialGreenhouse="G1")}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("gh-materials").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("gh-settings").performScrollToNode(hasTestTag("admin-toggle-active"))
        rule.onNodeWithTag("admin-toggle-active").performClick()
        rule.waitUntil(10000) {rule.onAllNodesWithTag("deactivate-clear-period").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("admin-toggle-active-off").assertIsNotEnabled();shot("kelola-deactivate-blocked")
        rule.onNodeWithTag("deactivate-clear-period").performClick()
        rule.waitUntil(10000) {server.sent.any {it.second=="greenhouses/G1/running-period"}}
        val clear=server.sent.single {it.second=="greenhouses/G1/running-period"}.third
        assertTrue(clear.getJSONObject("payload").isNull("planting_group_id"));assertEquals(3,clear.getInt("base_version"))
        rule.waitUntil(10000) {runCatching {rule.onNodeWithTag("admin-toggle-active-off").assertIsEnabled()}.isSuccess};shot("kelola-deactivate-ready")
        rule.onNodeWithTag("admin-toggle-active-off").performClick()
        rule.onNodeWithTag("admin-toggle-confirm").performClick()
        rule.waitUntil(10000) {server.sent.any {it.second=="greenhouses/G1"}}
        val off=server.sent.single {it.second=="greenhouses/G1"}.third
        assertEquals(4,off.getInt("base_version"));assertFalse(off.getJSONObject("payload").getBoolean("active"))
        // Accepted: the page leaves itself and the settings page is back.
        rule.waitUntil(10000) {rule.onAllNodesWithTag("deactivate-page").fetchSemanticsNodes().isEmpty() &&
            rule.onAllNodesWithTag("gh-settings").fetchSemanticsNodes().isNotEmpty()}
    }
    @Test fun createBothRolesWithoutPlacement() {
        val server=KelolaServer()
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {AdminHost(session,server.repository(),{},AdminResource.USER,onClose={})}}
        for (role in listOf("manager","worker")) {
            rule.waitUntil(10000) { rule.onAllNodesWithTag("person-W1").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("admin-new").performClick()
            rule.onNodeWithTag("admin-name").performScrollTo().performTextInput("Akun Uji")
            rule.onNodeWithTag("admin-email").performScrollTo().performTextInput("$role@example.invalid")
            Espresso.closeSoftKeyboard()
            rule.onNodeWithTag("admin-role-$role").performScrollTo().performClick()
            rule.onNodeWithTag("admin-password").performScrollTo().performTextInput("synthetic-password")
            Espresso.closeSoftKeyboard()
            rule.onNodeWithTag("admin-submit").performClick()
            rule.onNodeWithTag("admin-save").performClick()
            rule.waitUntil(10000) { server.sent.any { it.second=="users" && it.third.getJSONObject("payload").getString("role")==role } }
            assertFalse(server.sent.last().third.getJSONObject("payload").has("greenhouse_id"))
        }
    }
    @Test fun accountsMarkTheManagerAndKeepRoleChangesOffTheirOwnAccount() {
        val server=KelolaServer()
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {AdminHost(session,server.repository(),{},AdminResource.USER,onClose={})}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("person-W1").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithText("Pengelola (Anda)").assertExists();shot("kelola-people")
        rule.onNodeWithTag("person-${server.me}").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("account-edit").fetchSemanticsNodes().isNotEmpty()}
        rule.onAllNodesWithTag("account-delete").assertCountEquals(0)
        rule.onNodeWithTag("account-edit").performClick()
        rule.onNodeWithTag("admin-role-worker").performScrollTo().assertIsNotEnabled();rule.onNodeWithTag("admin-active-off").performScrollTo().assertIsNotEnabled()
        rule.onNodeWithTag("admin-cancel").performClick()
        rule.onNodeWithTag("kelola-back").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("person-W1").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("person-W1").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("account-edit").fetchSemanticsNodes().isNotEmpty()};shot("kelola-account")
        rule.onNodeWithTag("account-edit").performScrollTo().performClick()
        rule.onNodeWithTag("admin-role-manager").performScrollTo().performClick()
        rule.onNodeWithTag("admin-submit").performClick()
        rule.onNodeWithText("Akun ini keluar dari semua perangkat",substring=true).assertExists()
        assertTrue(server.sent.isEmpty())
        rule.onNodeWithTag("admin-save").performClick()
        rule.waitUntil(10000) {server.sent.any {it.second=="users/W1"}}
        assertEquals("manager",server.sent.single {it.second=="users/W1"}.third.getJSONObject("payload").getString("role"))
    }
    @Test fun resetShowsTheTemporaryPasswordOnceAndNeverStoresIt() {
        val server=KelolaServer();val admin=server.repository()
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {AdminHost(session,admin,{},AdminResource.USER,onClose={})}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("person-W1").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("person-W1").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("account-password").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("account-password").performClick();assertTrue(server.sent.isEmpty())
        rule.onNodeWithTag("account-reset-confirm").performClick()
        rule.waitUntil(10000) {rule.onAllNodesWithTag("account-temporary").fetchSemanticsNodes().isNotEmpty()}
        val sent=server.sent.single {it.second=="users/W1"}.third.getJSONObject("payload").getString("password")
        assertTrue(sent.length>=12);rule.onNodeWithText(sent,substring=true).assertExists()
        assertFalse(admin.read(session,vault.generation).toString().contains(sent))
        rule.onNodeWithTag("kelola-back").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("person-W1").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("person-W1").performClick()
        rule.onAllNodesWithText(sent,substring=true).assertCountEquals(0)
    }
    @Test fun kelolaHomeListsGreenhousesWithStatusAndTheAccountCounts() {
        val server=KelolaServer();var opened:String?=null;var planted:String?=null
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {KelolaHome(session,server.repository(),0,true,{opened=it},{},{planted=it},{},{})}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("manage-gh-G1").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithText("Yellow hami · aktif").assertExists()
        rule.onNodeWithText("2 akun · 0 nonaktif").assertExists();shot("kelola-home")
        rule.onNodeWithTag("manage-start-G2").performClick();assertEquals("G2",planted)
        rule.onNodeWithTag("manage-gh-G1").performClick();assertEquals("G1",opened)
    }

    @Test fun aSownGreenhouseWithoutARunningPeriodShowsItsVarietyInsteadOfBelumMulaiSemai() {
        // grp1 is active in the open season of G1 but no running period is set: Beranda names the variety, so Kelola does too.
        val server=KelolaServer().apply {running=null}
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {KelolaHome(session,server.repository(),0,true,{},{},{},{},{})}}
        rule.waitUntil(15000) {rule.onAllNodesWithTag("manage-gh-G1").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithText("Yellow hami · aktif").assertExists()
        rule.onAllNodesWithTag("manage-start-G1").assertCountEquals(0)
        rule.onAllNodesWithTag("manage-start-G2").assertCountEquals(1);shot("kelola-home-sown-no-period")
    }
    @Test fun theSettingsHeroOfASownGreenhouseWithoutARunningPeriodNamesTheVariety() {
        val server=KelolaServer().apply {running=null}
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {AdminHost(session,server.repository(),{},AdminResource.GREENHOUSE,onClose={},initialGreenhouse="G1")}}
        rule.waitUntil(15000) {rule.onAllNodesWithTag("gh-materials").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("gh-sown-varieties").assertTextEquals("Yellow hami")
        rule.onAllNodesWithText("Belum mulai semai").assertCountEquals(0)
        rule.onAllNodesWithTag("gh-start-planting").assertCountEquals(0);shot("kelola-gh-sown-no-period")
    }

    /** Consumer prices and varieties for the "Harga perorangan" page; writes are recorded and answered like the server does. */
    private inner class PriceServer {
        val sent=java.util.Collections.synchronizedList(mutableListOf<Triple<String,String,JSONObject>>())
        private val priceId="30000000-0000-4000-8000-000000000001"
        /** When set, the next write is refused with 409 and the list afterwards carries this version. */
        @Volatile var conflictOnce=false;@Volatile var listVersion=2;@Volatile var listPrice="34000.000000"
        private fun variety(name:String,gh:String,active:Boolean=true)=JSONObject().put("id",UUID.randomUUID().toString()).put("name",name).put("greenhouse_id",gh).put("active",active)
        val api=object:FinanceApi {
            override fun validateBase(base:String)=base
            override suspend fun request(base:String,token:String?,path:String,method:String,body:JSONObject?,query:Map<String,String>):JSONObject {
                if(path=="sync/status") return JSONObject().put("schema_version","2").put("sync_epoch",epoch)
                if(method!="GET") {
                    sent+=Triple(method,path,body!!)
                    if(conflictOnce) {conflictOnce=false;listVersion=3;listPrice="35000.000000";throw FinanceApiFailure(409,JSONObject().put("code","version_conflict").put("message","Harga ini baru diubah di tempat lain."))}
                    val payload=body.getJSONObject("payload")
                    return JSONObject().put("data",JSONObject().put("id",body.getString("entity_id")).put("variety_name",payload.getString("variety_name")).put("quality",payload.getString("quality"))
                        .put("price_per_kg",payload.getString("price_per_kg")+"0000").put("version",body.optInt("base_version",0)+1).put("record_state","active").put("updated_at","2026-11-25T03:00:00.000000Z"))
                }
                return when(path) {
                    "varieties" -> JSONObject().put("data",org.json.JSONArray(listOf(variety("Golden Melon","G1"),variety("golden melon ","G2"),variety("Inthanon","G2"),variety("Lama","G2",false)))).put("next_cursor",JSONObject.NULL)
                    "consumer-prices" -> JSONObject().put("data",org.json.JSONArray(listOf(JSONObject().put("id",priceId).put("variety_name","Golden Melon").put("quality","saleable")
                        .put("price_per_kg",listPrice).put("version",listVersion).put("record_state","active").put("updated_at","2026-11-20T03:00:00.000000Z"))))
                    else -> JSONObject().put("data",org.json.JSONArray())
                }
            }
        }
        fun repository()=ConsumerPriceRepository(vault,api)
    }
    @Test fun consumerPriceListAndEdit() {
        val server=PriceServer()
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {KelolaHome(session,repository,0,true,{},{},{},{},{},consumerPrices=server.repository())}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("kelola-consumer-prices").fetchSemanticsNodes().isNotEmpty()}
        rule.waitUntil(10000) {rule.onAllNodesWithText("1 harga").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("kelola-consumer-prices").performClick()
        rule.waitUntil(10000) {rule.onAllNodesWithTag("consumer-price-saleable-golden-melon").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithText("Dipakai otomatis saat menjual ke pembeli perorangan.",substring=true).assertExists()
        rule.onNodeWithText("Rp34.000 per kg").assertExists()
        // The two spellings of Golden Melon are one row, and the deactivated variety has none.
        rule.onNodeWithTag("consumer-price-unset").performClick()
        rule.onAllNodesWithTag("consumer-price-defective-golden-melon").assertCountEquals(1);rule.onAllNodesWithText("Lama").assertCountEquals(0)
        rule.onAllNodesWithText("Diketik saat menjual").assertCountEquals(3);shot("kelola-consumer-prices")
        rule.onNodeWithTag("consumer-price-saleable-golden-melon").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("consumer-price-input").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("consumer-price-input").performTextReplacement("36000")
        Espresso.closeSoftKeyboard();shot("kelola-consumer-price-step1")
        rule.onNodeWithTag("consumer-price-submit").performScrollTo().performClick()
        rule.onNodeWithText("Ringkasan harga").assertExists();shot("kelola-consumer-price-summary")
        rule.onNodeWithTag("consumer-price-save").performScrollTo().performClick()
        rule.waitUntil(10000) {server.sent.any {it.second.startsWith("consumer-prices/")}}
        val (method,_,body)=server.sent.single()
        assertEquals("PATCH",method);assertEquals(2,body.getInt("base_version"));assertEquals("update",body.getString("action"))
        val payload=body.getJSONObject("payload")
        assertEquals("active",payload.getString("record_state"));assertEquals("36000.00",payload.getString("price_per_kg"));assertEquals("saleable",payload.getString("quality"))
        rule.waitUntil(10000) {rule.onAllNodesWithText("Rp36.000 per kg").fetchSemanticsNodes().isNotEmpty()}
    }
    @Test fun customerListFiltersRetail() {
        val queries=java.util.Collections.synchronizedList(mutableListOf<String>())
        val api=object:FinanceApi {
            override fun validateBase(base:String)=base
            override suspend fun request(base:String,token:String?,path:String,method:String,body:JSONObject?,query:Map<String,String>):JSONObject {
                val type=query["type"].orEmpty();queries+=type
                val rows=if(type=="retail") listOf(JSONObject().put("id","C1").put("type","retail").put("name","Toko Sayur Segar").put("whatsapp_display",JSONObject.NULL).put("purchase_count",2).put("total_kg","12.500000").put("source","manual")) else emptyList()
                return JSONObject().put("data",org.json.JSONArray(rows))
            }
        }
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {com.inofarm.jogja.feature.customers.CustomerListScreen(session,vault.generation,com.inofarm.jogja.feature.customers.CustomerRepository(vault,api)) {}}}
        rule.waitUntil(10000) {rule.onAllNodesWithText("Toko Sayur Segar").fetchSemanticsNodes().isNotEmpty()}
        assertTrue("retail" in queries);rule.onNodeWithText("2 transaksi",substring=true).assertExists();shot("customers-retail")
    }
    @Test fun accountDeleteOnlyWhenDeletable() {
        val server=KelolaServer();server.withFresh=true
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {AdminHost(session,server.repository(),{},AdminResource.USER,onClose={})}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("person-W1").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("person-W1").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("account-page").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("account-delete").performScrollTo().performClick()
        rule.onNodeWithText("Pekerja Satu tidak bisa dihapus").assertIsDisplayed()
        rule.onNodeWithTag("dialog-dismiss").performClick()
        assertTrue(server.sent.isEmpty())
        rule.onNodeWithTag("kelola-back").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("person-W2").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("person-W2").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("account-page").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("account-delete").performScrollTo().performClick()
        rule.onNodeWithText("Hapus akun Akun Salah?").assertIsDisplayed();shot("kelola-account-delete")
        rule.onNodeWithTag("danger-confirm").performClick()
        rule.waitUntil(10000) {server.sent.any {it.second=="users/W2/delete"}}
        val body=server.sent.single {it.second=="users/W2/delete"}.third
        assertEquals("users",body.getString("entity_type"));assertEquals(1,body.getInt("base_version"))
        assertFalse(body.getJSONObject("payload").has("greenhouse_id"))
        rule.waitUntil(10000) {rule.onAllNodesWithTag("person-W1").fetchSemanticsNodes().isNotEmpty()}
        rule.onAllNodesWithTag("person-W2").assertCountEquals(0)
    }
    @Test fun customerRenameAndDeactivate() {
        val sent=java.util.Collections.synchronizedList(mutableListOf<Pair<String,JSONObject>>());val queries=java.util.Collections.synchronizedList(mutableListOf<Map<String,String>>())
        var row=JSONObject().put("id","C1").put("type","consumer").put("name","Pembeli salah").put("whatsapp","6281234567890").put("whatsapp_display","0812-3456-7890")
            .put("purchase_count",0).put("total_kg","0").put("source","import").put("record_state","active").put("version",1)
        val api=object:FinanceApi {
            override fun validateBase(base:String)=base
            override suspend fun request(base:String,token:String?,path:String,method:String,body:JSONObject?,query:Map<String,String>):JSONObject {
                if(path=="sync/status") return JSONObject().put("schema_version","2").put("sync_epoch",epoch)
                if(method=="GET") {
                    queries+=query
                    val visible=row.getString("record_state")=="active" || query["include_inactive"]=="1"
                    return JSONObject().put("data",org.json.JSONArray(if(query["type"]=="consumer" && visible) listOf(row) else emptyList()))
                }
                sent+=path to body!!
                val p=body.getJSONObject("payload")
                row=JSONObject(row.toString()).put("name",p.getString("name")).put("record_state",p.getString("record_state")).put("version",row.getInt("version")+1)
                return JSONObject().put("operation_id",body.getString("operation_id")).put("entity_id","C1").put("version",row.getInt("version")).put("data",row)
            }
        }
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {com.inofarm.jogja.feature.customers.CustomerListScreen(session,vault.generation,com.inofarm.jogja.feature.customers.CustomerRepository(vault,api)) {}}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("customer-row-C1").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("customer-row-C1").performClick()
        rule.onNodeWithTag("customer-name").performTextReplacement("Bu Sari")
        Espresso.closeSoftKeyboard();shot("customer-edit")
        rule.onNodeWithTag("customer-save").performScrollTo().performClick();assertTrue(sent.isEmpty())
        rule.onNodeWithTag("customer-confirm").performClick()
        rule.waitUntil(10000) {sent.any {it.first=="customers/C1"}}
        val rename=sent.first {it.first=="customers/C1"}.second
        assertEquals("Bu Sari",rename.getJSONObject("payload").getString("name"));assertEquals(1,rename.getInt("base_version"));assertEquals("update",rename.getString("action"))
        rule.waitUntil(10000) {rule.onAllNodesWithText("Bu Sari").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("customer-row-C1").performClick()
        rule.onNodeWithTag("customer-toggle").performScrollTo().assertTextContains("Nonaktifkan").performClick()
        rule.waitUntil(10000) {sent.count {it.first=="customers/C1"}==2}
        assertEquals("cancelled",sent.last().second.getJSONObject("payload").getString("record_state"));assertEquals(2,sent.last().second.getInt("base_version"))
        rule.waitUntil(10000) {rule.onAllNodesWithText("Nonaktif").fetchSemanticsNodes().isNotEmpty()}
        assertTrue(queries.any {it["include_inactive"]=="1"});rule.onNodeWithTag("customer-row-C1").assertExists()
    }
    @Test fun consumerPriceConflictReloadsTheListAndTheRetryUsesTheFreshVersion() {
        val server=PriceServer();server.conflictOnce=true
        rule.setContent {com.inofarm.jogja.core.design.InofarmTheme {KelolaHome(session,repository,0,true,{},{},{},{},{},consumerPrices=server.repository())}}
        rule.waitUntil(10000) {rule.onAllNodesWithTag("kelola-consumer-prices").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("kelola-consumer-prices").performClick()
        rule.waitUntil(10000) {rule.onAllNodesWithTag("consumer-price-saleable-golden-melon").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("consumer-price-saleable-golden-melon").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("consumer-price-input").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("consumer-price-input").performTextReplacement("36000");Espresso.closeSoftKeyboard()
        rule.onNodeWithTag("consumer-price-submit").performScrollTo().performClick()
        rule.onNodeWithTag("consumer-price-save").performScrollTo().performClick()
        // The sheet closes, the server message shows on the list, and the list now carries the version from the server.
        rule.waitUntil(10000) {rule.onAllNodesWithText("Harga ini baru diubah",substring=true).fetchSemanticsNodes().isNotEmpty()}
        rule.waitUntil(10000) {rule.onAllNodesWithText("Rp35.000 per kg").fetchSemanticsNodes().isNotEmpty()}
        rule.onAllNodesWithTag("consumer-price-input").assertCountEquals(0)
        rule.onNodeWithTag("consumer-price-saleable-golden-melon").performClick()
        rule.waitUntil(5000) {rule.onAllNodesWithTag("consumer-price-input").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("consumer-price-input").performTextReplacement("36000");Espresso.closeSoftKeyboard()
        rule.onNodeWithTag("consumer-price-submit").performScrollTo().performClick()
        rule.onNodeWithTag("consumer-price-save").performScrollTo().performClick()
        rule.waitUntil(10000) {server.sent.size==2}
        assertEquals(2,server.sent[0].third.getInt("base_version"));assertEquals(3,server.sent[1].third.getInt("base_version"))
    }
}
