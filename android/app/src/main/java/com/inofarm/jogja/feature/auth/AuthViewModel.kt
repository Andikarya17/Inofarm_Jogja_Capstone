package com.inofarm.jogja.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inofarm.jogja.core.network.FinanceApiFailure
import com.inofarm.jogja.core.session.FinanceSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

fun userMessage(error:Throwable):String = when(error) {
    is android.database.sqlite.SQLiteException, is java.security.GeneralSecurityException -> "Belum bisa menyimpan di perangkat. Isian tetap tersedia; coba simpan lagi."
    // Laravel's throttle answers in English ("Too Many Attempts."); say it in the app's words with the wait it sent.
    is FinanceApiFailure -> if (error.status == 429)
        "Terlalu banyak permintaan dalam waktu singkat. Tunggu ${error.retryAfterSeconds?.takeIf { it > 0 }?.let { "$it detik" } ?: "sebentar"}, lalu coba lagi."
    else {
        val messages=mutableListOf(error.message.orEmpty())
        error.detail.optJSONArray("reasons")?.let { reasons -> repeat(reasons.length()) { messages.add(reasons.getString(it)) } }
        error.detail.optJSONObject("field_errors")?.let { fields ->
            fields.keys().forEach { key -> fields.optJSONArray(key)?.let { values -> repeat(values.length()) { messages.add(values.getString(it)) } } }
        }
        messages.distinct().joinToString("\n")
    }
    is IOException -> "Tidak ada koneksi. Periksa internet; draf tetap tersimpan di perangkat."
    else -> error.message ?: "Belum berhasil. Coba lagi."
}
/** Why a login was refused, so the page can mark the field or the connection. */
enum class LoginFailure { Credentials, Offline, Other }
enum class LogoutStatus { Confirmed, RevocationUnconfirmed }

data class AuthUiState(
    val loading: Boolean = true,
    val session: FinanceSession? = null,
    val error: String? = null,
    val logoutStatus: LogoutStatus? = null,
    val failure: LoginFailure? = null,
    /** The session ended by itself (too old, or withdrawn by the server) and the user then left it. */
    val expired: Boolean = false
)
class AuthViewModel(private val repository:AuthRepository):ViewModel() {
    private val mutable=MutableStateFlow(AuthUiState());val state=mutable.asStateFlow()
    init { viewModelScope.launch {
        try { mutable.value=AuthUiState(false,repository.restore()) } catch(error:Exception) { mutable.value=AuthUiState(false,error="Sesi tersimpan belum bisa dibuka. Masuk lagi; draf di perangkat tetap tersimpan.") }
        repository.vault.sessions.collect {session -> if(state.value.session!=session) mutable.value=state.value.copy(session=session)}
    } }
    fun login(base:String,email:String,password:String) {
        if(state.value.loading) return
        mutable.value=AuthUiState(loading=true)
        viewModelScope.launch { try { mutable.value=AuthUiState(false,repository.login(base,email,password)) }
            catch(cancelled:CancellationException) { throw cancelled } catch(error:Exception) { mutable.value=AuthUiState(false,error=userMessage(error),failure=when {
                error is FinanceApiFailure && (error.status==401 || error.status==422 && error.detail.optJSONObject("field_errors")?.has("email")==true) -> LoginFailure.Credentials
                error is IOException && error !is FinanceApiFailure -> LoginFailure.Offline
                else -> LoginFailure.Other
            }) } }
    }
    fun clearError() {mutable.value=state.value.copy(error=null)}
    fun logout(beforeRelease:suspend ()->Unit={}) {
        if(state.value.loading) return
        val previous=state.value
        mutable.value=previous.copy(loading=true,error=null)
        viewModelScope.launch {
            var draftFlushed=false
            try {
                beforeRelease();draftFlushed=true
                val (previous,ticket)=repository.logoutLocal()
                mutable.value=AuthUiState(false,logoutStatus=LogoutStatus.Confirmed,expired=previous?.expired()==true)
                if(previous!=null) try { repository.revoke(previous) } catch(cancelled:CancellationException) {throw cancelled}
                catch(error:Exception) { if(repository.vault.generation==ticket && repository.vault.current==null) mutable.value=AuthUiState(false,logoutStatus=LogoutStatus.RevocationUnconfirmed) }
            } catch(cancelled:CancellationException) {throw cancelled} catch(error:Exception) {
                mutable.value=AuthUiState(false,repository.vault.current,error=if(!draftFlushed) "Isian terakhir belum berhasil disimpan. Anda tetap di akun ini; coba simpan draf kembali." else userMessage(error))
            }
        }
    }
}
