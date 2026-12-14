package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.data.KitchenToolsEngine
import com.example.viewmodel.KitchenTimer
import com.example.viewmodel.KitchenTimerStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps multi-burner kitchen countdown timers ticking accurately
 * even when the user switches apps or locks the phone screen, displaying a live lockscreen
 * notification and firing a high-priority alarm notification when each timer finishes.
 */
class KitchenTimerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ALL) {
            KitchenTimerStore.pauseAllRunning()
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        val activeTimers = KitchenTimerStore.timers.value.filter { it.running && !it.finished }
        if (activeTimers.isEmpty()) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        val ongoingNotification = buildRunningNotification(activeTimers)
        val startedForeground = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    RUNNING_NOTIFICATION_ID,
                    ongoingNotification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(RUNNING_NOTIFICATION_ID, ongoingNotification)
            }
            true
        }.getOrDefault(false)

        if (!startedForeground) {
            stopSelf()
            return START_NOT_STICKY
        }

        startTickLoopIfNeeded()
        return START_STICKY
    }

    private fun startTickLoopIfNeeded() {
        if (tickJob?.isActive == true) return
        tickJob = serviceScope.launch {
            val notificationManager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            while (isActive) {
                val justFinished = KitchenTimerStore.tickFromElapsedRealtime()
                justFinished.forEach { finished ->
                    postFinishedAlertNotification(notificationManager, finished)
                }

                val runningNow = KitchenTimerStore.timers.value.filter { it.running && !it.finished }
                if (runningNow.isEmpty()) {
                    stopSelfCleanly()
                    break
                } else {
                    runCatching {
                        notificationManager.notify(
                            RUNNING_NOTIFICATION_ID,
                            buildRunningNotification(runningNow)
                        )
                    }
                }
                delay(1000L)
            }
            tickJob = null
        }
    }

    private fun buildRunningNotification(runningTimers: List<KitchenTimer>): Notification {
        val nearest = runningTimers.minByOrNull { it.remainingSeconds } ?: runningTimers.first()
        val clock = KitchenToolsEngine.formatCountdownClock(nearest.remainingSeconds)
        val title = if (runningTimers.size == 1) {
            "灶台计时中 · ${nearest.label}"
        } else {
            "共 ${runningTimers.size} 路计时中 · 最近：${nearest.label}"
        }
        val contentText = if (runningTimers.size == 1) {
            "剩余 $clock"
        } else {
            runningTimers
                .sortedBy { it.remainingSeconds }
                .take(3)
                .joinToString("  |  ") {
                    "${it.label} ${KitchenToolsEngine.formatCountdownClock(it.remainingSeconds)}"
                }
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, KitchenTimerService::class.java).apply {
            action = ACTION_STOP_ALL
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_RUNNING_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(contentPendingIntent)
            .addAction(0, "全部暂停", stopPendingIntent)
            .build()
    }

    private fun postFinishedAlertNotification(
        notificationManager: NotificationManager,
        timer: KitchenTimer
    ) {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            timer.id.hashCode(),
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ALERT_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("⏰ 计时结束：${timer.label}")
            .setContentText("设定的 ${KitchenToolsEngine.formatDurationLabel(timer.totalSeconds)} 已到，请留意锅中火候！")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(contentPendingIntent)
            .build()

        runCatching {
            notificationManager.notify(
                ALERT_NOTIFICATION_BASE_ID + (timer.id.hashCode() and 0x0FFF),
                notification
            )
        }
    }

    private fun stopSelfCleanly() {
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    override fun onDestroy() {
        tickJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_RUNNING_ID = "kitchen_timer_running"
        const val CHANNEL_ALERT_ID = "kitchen_timer_alert"
        private const val RUNNING_NOTIFICATION_ID = 4101
        private const val ALERT_NOTIFICATION_BASE_ID = 4200
        private const val ACTION_STOP_ALL = "com.example.action.STOP_ALL_KITCHEN_TIMERS"

        fun ensureNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return

            val runningChannel = NotificationChannel(
                CHANNEL_RUNNING_ID,
                "厨房进行中计时",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "下厨期间在通知栏和锁屏实时显示灶台剩余倒计时"
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(null, null)
            }

            val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val alertChannel = NotificationChannel(
                CHANNEL_ALERT_ID,
                "厨房到点强提醒",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "菜肴炖煮、蒸制等倒计时结束时响铃与震动提醒"
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 150, 300, 150, 450)
                setSound(alarmSound, audioAttrs)
            }

            nm.createNotificationChannel(runningChannel)
            nm.createNotificationChannel(alertChannel)
        }

        fun syncServiceState(context: Context) {
            val hasRunning = KitchenTimerStore.timers.value.any { it.running && !it.finished }
            val intent = Intent(context, KitchenTimerService::class.java)
            if (hasRunning) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                }
            } else {
                runCatching {
                    context.stopService(intent)
                }
            }
        }
    }
}
