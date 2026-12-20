package com.inofarm.jogja.feature.admin

import com.inofarm.jogja.core.network.FinanceApiFailure
import org.json.JSONObject

/** One thing that still uses the data, as the server counts it (409 in_use). */
data class InUseReason(val kind: String, val count: Int)

fun InUseReason.label(): String = when (kind) {
    "activity_materials" -> "$count catatan semprot/nutrisi"
    "planting_groups" -> "$count kelompok tanam"
    "sales", "sale_lines" -> "$count penjualan"
    "activities" -> "$count kegiatan"
    "harvests", "harvest_items" -> "$count panen"
    "expenses" -> "$count biaya"
    "cost_allocations" -> "$count alokasi biaya"
    "assets" -> "$count aset"
    "depreciation_allocations" -> "$count penyusutan"
    "report_snapshots" -> "$count laporan"
    "investment_scenarios" -> "$count skenario investasi"
    "record_attachments" -> "$count lampiran"
    "audit_logs" -> "$count riwayat perubahan"
    "last_member_of_farm_season" -> "satu-satunya anggota musim"
    "member_of_closed_farm_season" -> "anggota musim yang sudah ditutup"
    "farm_season_archives" -> "salinan beku"
    "season_cost_lines" -> "Biaya Tetap (Fix Cost) terisi"
    "running_group" -> "periode berjalan"
    "closed_farm_season" -> "musim sudah ditutup"
    else -> "$count catatan lain"
}

/** What a permanent delete ended in. Deletes are online only; nothing is queued. */
sealed interface DeleteOutcome {
    data object Deleted : DeleteOutcome
    data class InUse(val reasons: List<InUseReason>) : DeleteOutcome {
        /** What the manager can do about it; a membership refusal is about the season, not about history. */
        fun advice(): String = when {
            reasons.any { it.kind == "member_of_closed_farm_season" } -> "Musim yang sudah ditutup harus tetap utuh, jadi anggotanya tidak bisa dihapus."
            reasons.any { it.kind == "last_member_of_farm_season" } -> "Hapus musimnya dulu, atau tambahkan greenhouse lain ke musim itu."
            reasons.isNotEmpty() && reasons.all { it.kind == "running_group" } -> "Kosongkan dulu tanam saat ini di halaman greenhouse, lalu hapus lagi."
            else -> "Riwayatnya tetap perlu data ini."
        }
    }
    data class Failed(val message: String) : DeleteOutcome

    companion object {
        fun from(failure: Throwable): DeleteOutcome {
            if (failure !is FinanceApiFailure) return Failed("Butuh koneksi internet untuk menghapus.")
            // Already deleted from another phone: what the manager asked for is true, and the list reloads without it.
            if (failure.status == 404) return Deleted
            return when (failure.code) {
                "in_use" -> InUse(reasons(failure.detail))
                "version_conflict" -> Failed("Data ini baru diubah di HP lain. Muat ulang lalu coba lagi.")
                else -> Failed(failure.message?.takeIf { it.isNotBlank() } ?: "Belum berhasil menghapus. Coba lagi.")
            }
        }

        private fun reasons(detail: JSONObject): List<InUseReason> {
            val list = detail.optJSONArray("reasons") ?: return emptyList()
            return (0 until list.length()).mapNotNull { list.optJSONObject(it) }
                .map { InUseReason(it.optString("kind"), it.optInt("count")) }
        }
    }
}

/** The ordinary mutation envelope with action "delete"; [baseVersion] is the version the manager just saw. */
internal fun deleteOperation(epoch: String, id: String, entityType: String, baseVersion: Long, payload: JSONObject = JSONObject()): JSONObject =
    JSONObject().put("schema_version", "2").put("sync_epoch", epoch).put("operation_id", java.util.UUID.randomUUID().toString())
        .put("entity_id", id).put("entity_type", entityType).put("action", "delete").put("base_version", baseVersion).put("payload", payload)

/** Runs one online delete; server refusals and lost connections become outcomes, anything else (account changed) still throws. */
internal suspend fun runDelete(send: suspend () -> Unit): DeleteOutcome = try {
    send()
    DeleteOutcome.Deleted
} catch (failure: FinanceApiFailure) {
    DeleteOutcome.from(failure)
} catch (failure: java.io.IOException) {
    DeleteOutcome.from(failure)
}
