package com.inofarm.jogja.feature

import com.inofarm.jogja.core.network.FinanceApiFailure
import com.inofarm.jogja.feature.auth.userMessage
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class UserMessageTest {
    @Test fun throttledRequestSaysHowLongToWait() {
        val failure = FinanceApiFailure(429, JSONObject("""{"code":"rate_limited","message":"Too Many Attempts."}"""), 42)
        assertEquals("Terlalu banyak permintaan dalam waktu singkat. Tunggu 42 detik, lalu coba lagi.", userMessage(failure))
    }

    @Test fun throttledRequestWithoutRetryAfterStillReadsInIndonesian() {
        val failure = FinanceApiFailure(429, JSONObject("""{"message":"Too Many Attempts."}"""))
        assertEquals("Terlalu banyak permintaan dalam waktu singkat. Tunggu sebentar, lalu coba lagi.", userMessage(failure))
    }

    @Test fun otherFailuresKeepServerMessageAndReasons() {
        val failure = FinanceApiFailure(422, JSONObject("""{"message":"Data belum lengkap.","field_errors":{"name":["Nama wajib diisi."]}}"""))
        assertEquals("Data belum lengkap.\nNama wajib diisi.", userMessage(failure))
    }
}
