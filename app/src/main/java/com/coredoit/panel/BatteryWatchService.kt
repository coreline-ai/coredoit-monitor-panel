package com.coredoit.panel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal object Metering {
    @Volatile var displayed = false
    val watching = MutableStateFlow(false)
    val health = MutableStateFlow(WatchHealth())
    @Volatile var intervalSeconds=15

    @Synchronized fun start() {
        health.value=WatchHealth(startTick=SystemClock.elapsedRealtime())
        watching.value=true
    }
    @Synchronized fun finish(error:String?=null) {
        watching.value=false
        if (error!=null) health.value=health.value.copy(error=error)
    }
    @Synchronized fun accepted(point:BatteryPoint,fromService:Boolean) {
        if (watching.value) health.value=health.value.accept(point,fromService)
    }
}

private data class WatchOptions(val history:Boolean,val alerts:Boolean,val rules:Rules)

// Explicit opt-in session. No boot receiver, auto-restart, backdoor app launch
// or wake lock. Screen-off gaps caused by system sleep are not filled in.
class BatteryWatchService : Service() {
    // Serialize notifications with onDestroy, but keep sensor reads and
    // journal I/O off the main thread. A cancelled read cannot repost status.
    private val worker = CoroutineScope(SupervisorJob()+Dispatchers.Main)
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val statusId=20730
    private val alertId=20731
    private var task:Job?=null
    private val channel="panel_meter"
    private val alertsChannel="panel_limits"
    private val content by lazy {
        PendingIntent.getActivity(this,51,Intent(this,MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    private fun status(line:String):Notification {
        val stop=PendingIntent.getService(this,52,Intent(this,javaClass).setAction("stop"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this,channel).setSmallIcon(R.drawable.ic_stat_coredoit)
            .setContentTitle(getString(R.string.battery_session,getString(R.string.app_name))).setContentText(line)
            .setContentIntent(content).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(R.drawable.ic_stat_coredoit,"측정 종료",stop).build()
    }
    override fun onBind(intent:Intent?)=null
    override fun onStartCommand(intent:Intent?, flags:Int, startId:Int):Int {
        if (intent?.action=="stop") {
            WatchContinuity.mark(this,false)
            task?.cancel()
            Metering.finish()
            stopSelf()
            return START_NOT_STICKY
        }
        if(task?.isActive==true) return START_NOT_STICKY
        try {
            notifications.createNotificationChannel(NotificationChannel(channel,"배터리 측정",NotificationManager.IMPORTANCE_LOW))
            notifications.createNotificationChannel(NotificationChannel(alertsChannel,"충전 및 온도 알림",NotificationManager.IMPORTANCE_DEFAULT))
            val initial=status("화면을 꺼도 기기가 깨어 있는 동안 측정합니다.")
            if (Build.VERSION.SDK_INT>=34) startForeground(statusId,initial,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(statusId,initial)
        } catch (_:RuntimeException) {
            Metering.finish("측정 시작 실패 · 알림 및 백그라운드 실행 설정을 확인하세요.")
            stopSelf(startId)
            return START_NOT_STICKY
        }
        Metering.start()
        WatchContinuity.mark(this,true)
        task=worker.launch {
            try {
                monitor()
            } catch (e:CancellationException) {
                throw e
            } catch (_:Exception) {
                Metering.finish("측정 중단 · 알림 설정과 저장공간을 확인한 뒤 다시 시작하세요.")
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun monitor() {
        var previous=emptySet<String>()
        val powerManager=getSystemService(android.os.PowerManager::class.java)
        // A settings change cancels the current delay and re-checks immediately.
        preferences().map { WatchOptions(it.history,it.alerts,it.rules) }.distinctUntilChanged()
            .collectLatest { options ->
              while(currentCoroutineContext().isActive) {
                if (!options.history && !options.alerts) {
                    WatchContinuity.mark(this,false)
                    Metering.finish()
                    stopSelf()
                    throw CancellationException("No metering options enabled")
                }
                if (!notifications.areNotificationsEnabled() ||
                    notifications.getNotificationChannel(channel)?.importance==NotificationManager.IMPORTANCE_NONE) {
                    Metering.finish("측정 중단 · 종료 버튼이 있는 배터리 측정 알림을 허용하세요.")
                    stopSelf()
                    throw CancellationException("Status notifications disabled")
                }
                val battery=withContext(Dispatchers.IO) {
                    val reading=registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    if (reading!=null && !Metering.displayed) {
                        ensureActive()
                        BatteryJournal.sampleBackground(applicationContext,options.history,reading)
                    }
                    reading
                }
                currentCoroutineContext().ensureActive()
                val raw=battery?.getIntExtra(BatteryManager.EXTRA_LEVEL,-1) ?: -1
                val scale=battery?.getIntExtra(BatteryManager.EXTRA_SCALE,-1) ?: -1
                val level=if (raw in 0..scale) percent(raw.toLong(),scale.toLong()) else null
                val power=battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED,-1) ?: -1
                Metering.intervalSeconds=watchInterval(options.rules.saver,powerManager.isInteractive,power!=0,level)
                val heat=battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Int.MIN_VALUE)
                    ?.takeIf { it in -400..1000 }?.div(10.0)
                val alerts=if(options.alerts) options.rules.alertsFor(level,power>0,heat).toSet() else emptySet()
                updateAlerts(previous,alerts)
                previous=alerts
                val label=when { power<0 -> "전원 미확인"; power>0 -> "전원 연결"; else -> "배터리 사용" }
                notifications.notify(statusId,status(label+"   ·   "+(level?.let { "$it%" } ?: "—")+"   ·   "+temp(heat)))
                delay(Metering.intervalSeconds*1000L)
              }
            }
    }

    private fun updateAlerts(previous:Set<String>,current:Set<String>) {
        when (val change=watchAlertChange(previous,current)) {
            WatchAlertChange.UNCHANGED -> return
            WatchAlertChange.CLEAR -> notifications.cancel(alertId)
            WatchAlertChange.POST, WatchAlertChange.REFRESH -> {
                val info=NotificationCompat.Builder(this,alertsChannel)
                    .setSmallIcon(R.drawable.ic_stat_coredoit)
                    .setContentTitle(getString(R.string.battery_notice,getString(R.string.app_name)))
                    .setContentText(current.joinToString(" · ")).setContentIntent(content)
                    .setSilent(change==WatchAlertChange.REFRESH).setAutoCancel(true).build()
                notifications.notify(alertId,info)
            }
        }
    }
    override fun onDestroy() {
        worker.cancel()
        Metering.finish()
        WatchContinuity.refresh(this)
        Metering.intervalSeconds=15
        runCatching { notifications.cancel(alertId) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
