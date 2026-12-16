package com.inofarm.jogja.feature.admin

import com.inofarm.jogja.core.contracts.WireContract
import org.json.JSONObject
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

data class AdminField(val key:String,val label:String,val optional:Boolean=false,val choices:Map<String,String> = emptyMap(),val source:String?=null,val type:String="text")
enum class AdminResource(val path:String,val kind:String,val label:String) {
    GREENHOUSE("greenhouses","greenhouses","Greenhouse"), SEASON("seasons","seasons","Musim"),
    GROUP("planting-groups","planting_groups","Kelompok tanam"), VARIETY("varieties","varieties","Varietas"),
    UNIT("units","units","Satuan"), MATERIAL("materials","materials","Bahan"), GRADE("grades","grades","Grade panen"),
    CATEGORY("expense-categories","expense_categories","Kategori biaya"), USER("users","users","Akun"),
    ASSIGNMENT("assignments","greenhouse_assignments","Pekerja greenhouse"), SCHEDULE("schedules","schedules","Jadwal"), TARGET("targets","targets","Target");

    fun fields(update:Boolean,action:String):List<AdminField> = buildList {
        // Closing a season with unsold fruit needs the note (server rule), so the label says when it is required.
        if(action in setOf("close","reopen")) { add(AdminField("reason",if(action=="close") "Catatan (wajib bila masih ada buah belum terjual)" else "Catatan",true));return@buildList }
        if((!update && this@AdminResource !in setOf(GREENHOUSE,GROUP,SCHEDULE,TARGET)) || this@AdminResource==USER)
            add(AdminField("greenhouse_id","Greenhouse",source="greenhouses"))
        when(this@AdminResource) {
            ASSIGNMENT -> {
                if(!update) add(AdminField("user_id","Pekerja",source="assignment-users"))
                add(AdminField("effective_from","Mulai bertugas",type="timestamp"));add(AdminField("effective_until","Akhir bertugas",true,type="timestamp"))
            }
            SCHEDULE,TARGET -> {
                if(!update) add(AdminField("planting_group_id","Kelompok tanam",source="planting-groups"))
                add(AdminField("activity_type","Jenis kegiatan",choices=mapOf("measurement" to "Pengukuran manual","nutrition" to "Nutrisi","spray" to "Penyemprotan","general" to "Pekerjaan umum","stage" to "Stadia/Fase")))
                if(this@AdminResource==SCHEDULE) {add(AdminField("planned_at","Waktu rencana",type="timestamp"));add(AdminField("notes","Catatan",true))}
                else {
                    add(AdminField("parameter","Parameter",choices=mapOf("manual_ec" to "EC manual","manual_ppm" to "PPM manual","manual_ph" to "pH manual")))
                    add(AdminField("unit","Satuan",choices=mapOf("mS/cm" to "mS/cm","ppm" to "ppm","pH" to "pH")))
                    add(AdminField("effective_from","Mulai berlaku",type="timestamp"));add(AdminField("effective_until","Akhir berlaku",true,type="timestamp"))
                    listOf("target_value" to "Nilai target","minimum" to "Batas minimum","maximum" to "Batas maksimum","tolerance" to "Toleransi").forEach { (key,label) -> add(AdminField(key,label,true,type="decimal")) }
                }
            }
            else -> {
                add(AdminField("name","Nama"))
                when(this@AdminResource) {
                    SEASON -> {add(AdminField("start_date","Tanggal mulai",type="date"));add(AdminField("end_date","Tanggal akhir",true,type="date"))}
                    GROUP -> {
                        if(!update) add(AdminField("season_id","Musim",source="seasons"))
                        add(AdminField("variety_id","Varietas",source="varieties"));add(AdminField("population","Populasi tanaman",type="integer"))
                        add(AdminField("sowing_date","Tanggal semai",type="date"));add(AdminField("transplant_date","Tanggal pindah",true,type="date"))
                        add(AdminField("target_fruit_count","Target panen (buah)",true,type="integer"))
                        add(AdminField("target_weight_kg","Target panen (kg)",true,type="decimal"))
                        add(AdminField("target_basis","Dasar target panen",true))
                    }
                    UNIT,MATERIAL -> add(AdminField("dimension","Dimensi",choices=mapOf("mass" to "Massa","volume" to "Volume","count" to "Jumlah")))
                    USER -> {
                        add(AdminField("email","Email",type="email"))
                        add(AdminField("role","Peran",choices=mapOf("worker" to "Pekerja","manager" to "Pengelola")))
                    }
                    else -> Unit
                }
            }
        }
        if(update) {
            if(this@AdminResource!=SEASON) add(AdminField("active","Aktif",type="boolean"))
            add(AdminField("reason","Catatan",true))
        }
    }
}

data class AdminForm(val resource:AdminResource,val id:String=UUID.randomUUID().toString(),val version:Long?=null,val action:String=if(version==null) "create" else "update",val values:Map<String,String> = emptyMap()) {
    val fields get()=resource.fields(version!=null,action)
    fun payload(password:String=""):JSONObject = JSONObject().apply {
        fields.forEach { field ->
            val rawValue=values[field.key].orEmpty()
            val value=if (field.type=="email") rawValue.trim().lowercase(Locale.ROOT) else rawValue
            require(field.optional || value.isNotBlank()) {"${field.label} wajib diisi."}
            if(field.key=="reason" && value.isBlank()) return@forEach
            put(field.key,when {
                value.isBlank() && field.optional && field.key!="notes" -> JSONObject.NULL
                field.type=="boolean" -> {require(value in setOf("true","false"));value.toBooleanStrict()}
                field.type=="integer" -> value.toInt().also {require(it>=0) {"${field.label} tidak boleh negatif."}}
                field.type=="date" -> LocalDate.parse(value).toString()
                field.type=="timestamp" -> wireTimestamp(field.label,value)
                field.type=="decimal" -> value.replace(',','.').also {require(it.matches(Regex("[0-9]+(\\.[0-9]+)?"))) {"${field.label} harus angka tanpa pemisah ribuan."}}
                else -> value.also {
                    require(field.choices.isEmpty() || it in field.choices) {"Pilihan ${field.label} tidak sah."}
                    if(field.source!=null) WireContract.uuid(it)
                    val maximum=when(field.key) {"name" -> if(resource==AdminResource.USER) 100 else 150;"email" -> 254;"reason" -> 1000;"target_basis" -> 500;else -> 2000}
                    require(it.length<=maximum) {"${field.label} maksimal $maximum karakter."}
                }
            })
        }
        listOf("start_date" to "end_date","sowing_date" to "transplant_date").forEach {(from,until) ->
            if(has(from) && has(until) && !isNull(until)) require(getString(until)>=getString(from)) {"Tanggal akhir/pindah tidak boleh sebelum tanggal mulai/semai."}
        }
        if(has("effective_from") && has("effective_until") && !isNull("effective_until")) require(OffsetDateTime.parse(getString("effective_until")).toInstant()>OffsetDateTime.parse(getString("effective_from")).toInstant()) {"Akhir berlaku harus sesudah awal."}
        if (resource == AdminResource.TARGET) {
            val unit = TARGET_UNITS.getValue(getString("parameter"))
            require(getString("unit") == unit) { "Satuan parameter ini harus $unit." }
            fun number(key: String) = if (isNull(key)) null else getString(key).toBigDecimalOrNull()
            val low = number("minimum"); val high = number("maximum")
            require(low == null || high == null || low <= high) { "Batas minimum tidak boleh melebihi batas maksimum." }
            if (getString("parameter") == "manual_ph") listOf("target_value", "minimum", "maximum").forEach { key ->
                number(key)?.let { require(it >= java.math.BigDecimal.ZERO && it <= java.math.BigDecimal(14)) { "Nilai pH harus 0 sampai 14." } }
            }
        }
        if (resource == AdminResource.GROUP && fields.any { it.key == "target_fruit_count" }) {
            val count = remove("target_fruit_count")
            val weight = remove("target_weight_kg")
            val basis = remove("target_basis")
            if (count != JSONObject.NULL || weight != JSONObject.NULL || basis != JSONObject.NULL) {
                require((count != JSONObject.NULL || weight != JSONObject.NULL) && (count == JSONObject.NULL || count is Int && count > 0) && basis is String && basis.isNotBlank()) { "Isi target berat atau buah lebih dari nol beserta dasarnya." }
                put("harvest_target", JSONObject().put("fruit_count", count).put("weight_kg", weight).put("basis", basis))
            } else put("harvest_target", JSONObject.NULL)
        }
        if(resource==AdminResource.USER) {
            require(getString("email").matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))) {"Format email belum sesuai."}
            require(version!=null || password.length>=12) {"Password akun baru minimal 12 karakter."}
            if(password.isNotEmpty()) {require(password.length in 12..256);put("password",password)}
        }
    }
    fun json()=JSONObject().put("resource",resource.name).put("id",id).put("version",version ?: JSONObject.NULL).put("action",action).put("values",JSONObject(values))
    companion object {
        val TARGET_UNITS=mapOf("manual_ec" to "mS/cm", "manual_ppm" to "ppm", "manual_ph" to "pH")
        private val WIRE_TIME=DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx")
        /**
         * Times are shown and sent in WIB with an explicit +07:00 offset. The server answers in UTC with micro-
         * seconds ("...00.000000Z") but only accepts Y-m-d\TH:i:sP, which rejects both "Z" and fractions; editing a
         * schedule used to resend it as is and always fail (QA 28 Nov 2026).
         */
        fun wireTimestamp(label:String,value:String):String {
            val parsed=runCatching { OffsetDateTime.parse(value.trim()) }.getOrNull()
                ?: throw IllegalArgumentException("$label belum sesuai. Tulis seperti 2026-11-29T07:00:00+07:00.")
            return parsed.atZoneSameInstant(com.inofarm.jogja.core.cultivation.ManualTime.WIB).withNano(0).format(WIRE_TIME)
        }
        fun parse(json:JSONObject):AdminForm {
            val values=json.getJSONObject("values")
            return AdminForm(AdminResource.valueOf(json.getString("resource")),json.getString("id"),if(json.isNull("version")) null else json.getLong("version"),json.getString("action"),values.keys().asSequence().associateWith {values.getString(it)})
        }
        fun edit(resource:AdminResource,row:JSONObject,action:String="update"):AdminForm {
            val form=AdminForm(resource,row.getString("id"),row.getLong("version"),action)
            return form.copy(values=form.fields.associate {field -> field.key to when {
                resource == AdminResource.GROUP && field.key.startsWith("target_") -> row.optJSONObject("harvest_target")?.let { target ->
                    val key = field.key.removePrefix("target_")
                    target.optString(key).takeUnless { target.isNull(key) }
                }.orEmpty()
                field.key=="reason" || row.isNull(field.key) -> ""
                field.type=="timestamp" -> runCatching { wireTimestamp(field.label,row.getString(field.key)) }.getOrDefault(row.get(field.key).toString())
                field.type=="boolean" -> when(row.get(field.key).toString()) {"1","true" -> "true";"0","false" -> "false";else -> error("Status aktif tidak dikenali.")}
                else -> row.get(field.key).toString()
            }})
        }
    }
}
