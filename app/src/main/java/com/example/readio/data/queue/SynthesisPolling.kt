package com.example.readio.data.queue

import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.readio.data.db.dao.SynthesisJobDao
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Looking for news while somebody is actually looking at the app.
 *
 * A chapter takes the server hours, so the durable schedule is deliberately slow — half
 * an hour, in [SynthesisWorker] — and that is right for a reader who queued a book and
 * put the phone away. It is wrong for a reader standing there watching the list, who
 * will see a chapter that finished two minutes ago still described as in progress.
 *
 * The temptation is to poll wherever that could be noticed: opening the chapter list,
 * opening the player, returning to the shelf. That way lies a checkNow at every entry
 * point, each firing once on entry and never again, and a new one owed every time a
 * screen is added. The question is not which screen is open. It is whether anyone is
 * watching at all — which the process lifecycle already answers, once, for the whole
 * app.
 *
 * So: while the app is in the foreground and the queue still owes work, ask every
 * [INTERVAL_MS]. Backgrounded, the ticker stops and the half-hourly schedule takes
 * over. With nothing outstanding, neither runs.
 */
@Singleton
class SynthesisPolling @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: SynthesisJobDao,
) : DefaultLifecycleObserver {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var ticker: Job? = null

    override fun onStart(owner: LifecycleOwner) {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                // Asked every time rather than observed: the count is a cheap indexed
                // read, and it has to be right at the moment of asking rather than at
                // the moment something last changed.
                if (dao.outstanding() > 0) SynthesisWorker.checkNow(context)
                delay(INTERVAL_MS)
            }
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        ticker?.cancel()
        ticker = null
    }

    private companion object {
        /**
         * Slow enough to be invisible on a battery, quick enough that a chapter never
         * looks stuck. Nothing here waits on it: a reader who presses "cache" gets an
         * immediate [SynthesisWorker.checkNow] for that action.
         */
        const val INTERVAL_MS = 20_000L
    }
}
