package com.inofarm.jogja.feature.farmseason

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import kotlinx.coroutines.CancellationException
import java.time.ZoneId

private val WIB: ZoneId = ZoneId.of("Asia/Jakarta")

/** The list for the Beranda and whether a read is still running; [list] null after loading means "no list at all". */
internal data class FarmSeasonHomeState(val list: FarmSeasonList? = null, val loading: Boolean = true)

/**
 * The farm season list for the Beranda, read next to manager-home and never in its way. The device's copy shows first,
 * then the server's list replaces it. When a read fails, whatever is on screen stays and is marked as saved data with its
 * time; with nothing to show, [FarmSeasonHomeState.list] stays null and the Beranda keeps its plain greenhouse list.
 */
@Composable
internal fun rememberFarmSeasons(repository: FarmSeasonRepository, session: FinanceSession, ticket: Long, vararg refresh: Any?): FarmSeasonHomeState {
    var state by remember(session.token) { mutableStateOf(FarmSeasonHomeState()) }
    LaunchedEffect(session.token, *refresh) {
        if (state.list == null) try {
            repository.cached(session, ticket)?.let { state = state.copy(list = it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
        state = try {
            val fresh = repository.list(session, ticket)
            // A server answer remembers when it came, so a later failure can say how old it is.
            FarmSeasonHomeState(if (fresh.fromCache) fresh else fresh.copy(savedAt = System.currentTimeMillis()), false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            FarmSeasonHomeState(state.list?.copy(fromCache = true), false)
        }
    }
    return state
}
