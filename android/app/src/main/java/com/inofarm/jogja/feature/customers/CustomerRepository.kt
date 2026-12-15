package com.inofarm.jogja.feature.customers

import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.network.FinanceApi
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.session.FinanceSessionVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.inofarm.jogja.feature.admin.DeleteOutcome
import com.inofarm.jogja.feature.admin.deleteOperation
import com.inofarm.jogja.feature.admin.runDelete
import org.json.JSONArray
import org.json.JSONObject

/** One buyer as the list and the sale form show it. */
data class Customer(val id: String, val type: String, val name: String, val whatsappDisplay: String?, val purchases: Int, val totalKg: String, val source: String,
    val version: Long = 1, val active: Boolean = true, val whatsapp: String? = null) {
    companion object {
        fun from(row: JSONObject) = Customer(row.getString("id"), row.getString("type"), row.getString("name"),
            row.optString("whatsapp_display").takeIf { !row.isNull("whatsapp_display") && it.isNotBlank() },
            row.optInt("purchase_count"), row.optString("total_kg", "0"), row.optString("source"),
            row.optLong("version", 1), row.optString("record_state", "active") == "active",
            row.optString("whatsapp").takeIf { !row.isNull("whatsapp") && it.isNotBlank() })
    }
}

/** [id] is created once per parsed row, so retrying an import never creates the same buyer twice. */
data class ImportRow(val row: Int, val name: String, val whatsapp: String?, val id: String = java.util.UUID.randomUUID().toString())

internal fun importBody(type: String, rows: List<ImportRow>, dryRun: Boolean): JSONObject =
    JSONObject().put("dry_run", dryRun).put("type", type).put("rows", JSONArray().also { array ->
        rows.forEach { array.put(JSONObject().put("row", it.row).put("name", it.name).put("whatsapp", it.whatsapp ?: JSONObject.NULL).put("id", it.id)) }
    })

data class ImportOutcome(val created: Int, val existing: Int, val invalid: Int, val problems: List<Pair<Int, String>>)

/** Farm-wide buyer list (online; buyers are not in the greenhouse sync feed). */
class CustomerRepository(private val vault: FinanceSessionVault, private val api: FinanceApi) {
    private fun check(session: FinanceSession, ticket: Long) {
        check(vault.matches(ticket, session.scope)) { "Akun yang masuk berubah. Muat ulang daftar pembeli." }
        require(session.role == UserRole.MANAGER) { "Daftar pembeli hanya untuk pengelola." }
    }

    suspend fun search(session: FinanceSession, ticket: Long, type: String, q: String, limit: Int = 20, includeInactive: Boolean = false): List<Customer> = withContext(Dispatchers.IO) {
        check(session, ticket)
        val query = mutableMapOf("type" to type, "limit" to limit.toString())
        if (includeInactive) query["include_inactive"] = "1"
        if (q.isNotBlank()) query["q"] = q.trim()
        val data = api.request(session.scope.server, session.token, "customers", query = query).getJSONArray("data")
        (0 until data.length()).map { Customer.from(data.getJSONObject(it)) }
    }

    /**
     * Saves one new buyer before the sale (revisi 11 Des 2026), through the idempotent import with the form's id. Returns
     * the buyer's id: the new one, or the buyer that already has this WhatsApp number. Throws the server's reason when
     * the name or number is refused. Online only.
     */
    suspend fun addOne(session: FinanceSession, ticket: Long, type: String, id: String, name: String, whatsapp: String?): String =
        withContext(Dispatchers.IO) {
            check(session, ticket)
            val result = api.request(session.scope.server, session.token, "customers/import", "POST",
                importBody(type, listOf(ImportRow(1, name.trim(), whatsapp?.trim()?.takeIf { it.isNotEmpty() }, id)), dryRun = false))
            val row = result.getJSONArray("rows").getJSONObject(0)
            require(row.getString("status") != "invalid") { row.optString("reason").ifBlank { "Pembeli tidak dapat disimpan." } }
            row.getString("customer_id")
        }

    /** Renames, retypes or (with [active] false) deactivates a buyer; a deactivated buyer stays on old sales. Online only. */
    suspend fun update(session: FinanceSession, ticket: Long, customer: Customer, name: String, whatsapp: String?, type: String, active: Boolean): Customer =
        withContext(Dispatchers.IO) {
            check(session, ticket)
            val epoch = api.request(session.scope.server, session.token, "sync/status").getString("sync_epoch")
            val payload = JSONObject().put("name", name.trim()).put("whatsapp", whatsapp?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                .put("type", type).put("record_state", if (active) "active" else "cancelled")
            val operation = JSONObject().put("schema_version", "2").put("sync_epoch", epoch).put("operation_id", java.util.UUID.randomUUID().toString())
                .put("entity_id", customer.id).put("entity_type", "customer").put("action", "update").put("base_version", customer.version).put("payload", payload)
            Customer.from(api.request(session.scope.server, session.token, "customers/${customer.id}", "PATCH", operation).getJSONObject("data"))
        }

    /** Deletes a buyer no sale names; others get [DeleteOutcome.InUse] and keep "Nonaktifkan". */
    suspend fun delete(session: FinanceSession, ticket: Long, customer: Customer): DeleteOutcome = withContext(Dispatchers.IO) {
        check(session, ticket)
        runDelete {
            val epoch = api.request(session.scope.server, session.token, "sync/status").getString("sync_epoch")
            api.request(session.scope.server, session.token, "customers/${customer.id}/delete", "POST", deleteOperation(epoch, customer.id, "customer", customer.version))
        }
    }

    /** Active buyers of every type, or null when a list is longer than one page. */
    suspend fun count(session: FinanceSession, ticket: Long): Int? = listOf("consumer", "retail", "partner").map { search(session, ticket, it, "", 100).size }.takeIf { sizes -> sizes.none { it >= 100 } }?.sum()

    /** The server's answer per sheet row: "created", "existing" or "invalid" with its reason. */
    suspend fun importAnswers(session: FinanceSession, ticket: Long, type: String, rows: List<ImportRow>, dryRun: Boolean): Map<Int, Pair<String, String>> = withContext(Dispatchers.IO) {
        check(session, ticket)
        buildMap { rows.chunked(200).forEach { part ->
            val lines = api.request(session.scope.server, session.token, "customers/import", "POST", importBody(type, part, dryRun)).getJSONArray("rows")
            for (i in 0 until lines.length()) lines.getJSONObject(i).let { put(it.getInt("row"), it.getString("status") to it.optString("reason").takeUnless { _ -> it.isNull("reason") }.orEmpty()) }
        } }
    }

    /** Sends rows in chunks of [chunk] (the server takes up to 1.000 / 128 KiB per request) and sums the outcome. */
    suspend fun importRows(session: FinanceSession, ticket: Long, type: String, rows: List<ImportRow>, dryRun: Boolean, chunk: Int = 200): ImportOutcome =
        withContext(Dispatchers.IO) {
            check(session, ticket)
            var created = 0; var existing = 0; var invalid = 0
            val problems = mutableListOf<Pair<Int, String>>()
            rows.chunked(chunk).forEach { part ->
                val result = api.request(session.scope.server, session.token, "customers/import", "POST", importBody(type, part, dryRun))
                val summary = result.getJSONObject("summary")
                created += summary.getInt("created"); existing += summary.getInt("existing"); invalid += summary.getInt("invalid")
                val lines = result.getJSONArray("rows")
                for (i in 0 until lines.length()) lines.getJSONObject(i).takeIf { it.getString("status") == "invalid" }
                    ?.let { problems += it.getInt("row") to it.optString("reason") }
            }
            ImportOutcome(created, existing, invalid, problems)
        }
}
