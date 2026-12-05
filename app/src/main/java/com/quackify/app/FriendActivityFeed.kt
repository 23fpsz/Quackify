package com.quackify.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.quackify.backend.api.FriendActivity
import com.quackify.backend.core.auth.AccountEpoch
import com.quackify.backend.core.log.Logs
import com.quackify.backend.model.FriendActivityEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val log = Logs.of(Logs.Module.MAIN)

class FriendActivityFeedController(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private var entries by mutableStateOf<List<FriendActivityEntry>>(emptyList())

    /** The account generation [entries] were loaded for. */
    private var entriesEpoch = AccountEpoch.current()

    /**
     * The friends' activity for the signed-in account. Entries loaded under
     * another account are never shown: they used to stay on screen after an
     * account change until the next successful load.
     */
    val feed: List<FriendActivityEntry>
        get() = if (entriesEpoch == AccountEpoch.current()) entries else emptyList()
    var loading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var fetchTick by mutableStateOf(0)
        private set

    fun open() {
        fetchTick++
    }

    suspend fun load() {
        loading = true
        failed = false
        val epoch = AccountEpoch.current()
        val result = runCatching { FriendActivity.feed(context) }.getOrNull()
        if (epoch != AccountEpoch.current()) {
            loading = false
            return
        }
        if (result != null) {
            entriesEpoch = epoch
            entries = result.entries
        }
        failed = result == null
        loading = false
        log.i("friend feed loaded items=${result?.entries?.size ?: 0} failed=${result == null}")
    }

    fun refreshSilently() {
        scope.launch {
            val epoch = AccountEpoch.current()
            val result = runCatching { FriendActivity.feed(context) }.getOrNull() ?: return@launch
            if (epoch != AccountEpoch.current()) return@launch
            entriesEpoch = epoch
            entries = result.entries
            log.i("friend feed refreshed items=${result.entries.size}")
        }
    }
}
