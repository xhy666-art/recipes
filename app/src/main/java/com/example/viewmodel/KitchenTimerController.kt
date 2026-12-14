package com.example.viewmodel

import android.content.Context
import android.os.SystemClock
import com.example.service.KitchenTimerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.ceil

data class KitchenTimer(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val totalSeconds: Int,
    val remainingSeconds: Int = totalSeconds,
    val running: Boolean = true,
    val finished: Boolean = false,
    val endElapsedRealtimeMs: Long = 0L
) {
    val progress: Float
        get() = if (totalSeconds <= 0) 0f else {
            ((totalSeconds - remainingSeconds).toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * Process-wide single source of truth shared between KitchenTimerService (foreground service)
 * and JournalViewModel (Compose UI), anchored to monotonic elapsedRealtime deadlines so
 * lockscreen / background transitions never drift.
 */
object KitchenTimerStore {

    private val _timers = MutableStateFlow<List<KitchenTimer>>(emptyList())
    val timers: StateFlow<List<KitchenTimer>> = _timers.asStateFlow()

    private val _finishedEvents = MutableSharedFlow<KitchenTimer>(extraBufferCapacity = 8)
    val finishedEvents: SharedFlow<KitchenTimer> = _finishedEvents.asSharedFlow()

    fun addTimer(label: String, totalSeconds: Int, autoStart: Boolean = true) {
        val safeSeconds = totalSeconds.coerceIn(5, 12 * 3600)
        val cleanLabel = label.trim().ifEmpty { "灶台计时" }.take(24)
        val deadline = if (autoStart) {
            SystemClock.elapsedRealtime() + safeSeconds * 1000L
        } else {
            0L
        }
        val newTimer = KitchenTimer(
            label = cleanLabel,
            totalSeconds = safeSeconds,
            remainingSeconds = safeSeconds,
            running = autoStart,
            finished = false,
            endElapsedRealtimeMs = deadline
        )
        _timers.update { listOf(newTimer) + it }
    }

    fun toggleTimer(id: String) {
        val now = SystemClock.elapsedRealtime()
        _timers.update { list ->
            list.map { timer ->
                if (timer.id != id) {
                    timer
                } else if (timer.finished) {
                    timer.copy(
                        remainingSeconds = timer.totalSeconds,
                        running = true,
                        finished = false,
                        endElapsedRealtimeMs = now + timer.totalSeconds * 1000L
                    )
                } else if (timer.running) {
                    val left = computeRemainingSeconds(timer, now)
                    timer.copy(
                        remainingSeconds = left,
                        running = false,
                        endElapsedRealtimeMs = 0L
                    )
                } else {
                    val left = timer.remainingSeconds.coerceAtLeast(1)
                    timer.copy(
                        remainingSeconds = left,
                        running = true,
                        finished = false,
                        endElapsedRealtimeMs = now + left * 1000L
                    )
                }
            }
        }
    }

    fun addOneMinute(id: String) {
        val now = SystemClock.elapsedRealtime()
        _timers.update { list ->
            list.map { timer ->
                if (timer.id != id) {
                    timer
                } else {
                    val currentRemaining = if (timer.running && !timer.finished) {
                        computeRemainingSeconds(timer, now)
                    } else {
                        timer.remainingSeconds
                    }
                    val nextRemaining = currentRemaining + 60
                    val nextTotal = maxOf(timer.totalSeconds, nextRemaining)
                    timer.copy(
                        totalSeconds = nextTotal,
                        remainingSeconds = nextRemaining,
                        finished = false,
                        running = true,
                        endElapsedRealtimeMs = now + nextRemaining * 1000L
                    )
                }
            }
        }
    }

    fun resetTimer(id: String) {
        _timers.update { list ->
            list.map { timer ->
                if (timer.id == id) {
                    timer.copy(
                        remainingSeconds = timer.totalSeconds,
                        running = false,
                        finished = false,
                        endElapsedRealtimeMs = 0L
                    )
                } else {
                    timer
                }
            }
        }
    }

    fun dismissFinished(id: String) {
        _timers.update { list ->
            list.map { timer ->
                if (timer.id == id) {
                    timer.copy(
                        finished = false,
                        running = false,
                        remainingSeconds = timer.totalSeconds,
                        endElapsedRealtimeMs = 0L
                    )
                } else {
                    timer
                }
            }
        }
    }

    fun removeTimer(id: String) {
        _timers.update { list -> list.filterNot { it.id == id } }
    }

    fun pauseAllRunning() {
        val now = SystemClock.elapsedRealtime()
        _timers.update { list ->
            list.map { timer ->
                if (timer.running && !timer.finished) {
                    timer.copy(
                        remainingSeconds = computeRemainingSeconds(timer, now),
                        running = false,
                        endElapsedRealtimeMs = 0L
                    )
                } else {
                    timer
                }
            }
        }
    }

    fun tickFromElapsedRealtime(): List<KitchenTimer> {
        val now = SystemClock.elapsedRealtime()
        val justFinished = mutableListOf<KitchenTimer>()
        _timers.update { list ->
            list.map { timer ->
                if (!timer.running || timer.finished) {
                    timer
                } else {
                    val next = computeRemainingSeconds(timer, now)
                    if (next <= 0) {
                        val done = timer.copy(
                            remainingSeconds = 0,
                            running = false,
                            finished = true,
                            endElapsedRealtimeMs = 0L
                        )
                        justFinished.add(done)
                        done
                    } else if (next != timer.remainingSeconds) {
                        timer.copy(remainingSeconds = next)
                    } else {
                        timer
                    }
                }
            }
        }
        justFinished.forEach { _finishedEvents.tryEmit(it) }
        return justFinished
    }

    private fun computeRemainingSeconds(timer: KitchenTimer, nowMs: Long): Int {
        if (timer.endElapsedRealtimeMs <= 0L) return timer.remainingSeconds.coerceAtLeast(0)
        val remainingMs = (timer.endElapsedRealtimeMs - nowMs).coerceAtLeast(0L)
        return ceil(remainingMs / 1000.0).toInt()
    }
}

class KitchenTimerController(
    private val appContext: Context,
    private val scope: CoroutineScope
) {
    val timers: StateFlow<List<KitchenTimer>> = KitchenTimerStore.timers
    val finishedEvents: SharedFlow<KitchenTimer> = KitchenTimerStore.finishedEvents

    private var fallbackTickerJob: Job? = null

    init {
        KitchenTimerService.ensureNotificationChannels(appContext)
    }

    fun addTimer(label: String, totalSeconds: Int, autoStart: Boolean = true) {
        KitchenTimerStore.addTimer(label, totalSeconds, autoStart)
        syncRuntime()
    }

    fun toggleTimer(id: String) {
        KitchenTimerStore.toggleTimer(id)
        syncRuntime()
    }

    fun addOneMinute(id: String) {
        KitchenTimerStore.addOneMinute(id)
        syncRuntime()
    }

    fun resetTimer(id: String) {
        KitchenTimerStore.resetTimer(id)
        syncRuntime()
    }

    fun dismissFinished(id: String) {
        KitchenTimerStore.dismissFinished(id)
        syncRuntime()
    }

    fun removeTimer(id: String) {
        KitchenTimerStore.removeTimer(id)
        syncRuntime()
    }

    private fun syncRuntime() {
        KitchenTimerService.syncServiceState(appContext)
        val hasRunning = KitchenTimerStore.timers.value.any { it.running && !it.finished }
        if (hasRunning) {
            ensureFallbackTickerRunning()
        } else {
            fallbackTickerJob?.cancel()
            fallbackTickerJob = null
        }
    }

    // Ensures UI stays responsive even if notifications/FGS are restricted by OS settings
    private fun ensureFallbackTickerRunning() {
        if (fallbackTickerJob?.isActive == true) return
        fallbackTickerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                KitchenTimerStore.tickFromElapsedRealtime()
                if (KitchenTimerStore.timers.value.none { it.running && !it.finished }) {
                    break
                }
            }
            fallbackTickerJob = null
        }
    }
}
