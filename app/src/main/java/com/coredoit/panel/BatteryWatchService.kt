package com.coredoit.panel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow

internal object Metering {
    @Volatile var displayed = false
    val watching = MutableStateFlow(false)
}

// Explicit opt-in session. No boot receiver, auto-restart, backdoor app launch
// or wake lock. Screen-off gaps caused by system sleep are not filled in.
class BatteryWatchService : Service() {
    private val worker = CoroutineScope(SupervisorJob()+Dispatchers.IO)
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
            stopSelf()
            return START_NOT_STICKY
        }
        if(task?.isActive==true) return START_NOT_STICKY
        notifications.createNotificationChannel(NotificationChannel(channel,"배터리 측정",NotificationManager.IMPORTANCE_LOW))
        notifications.createNotificationChannel(NotificationChannel(alertsChannel,"충전 및 온도 알림",NotificationManager.IMPORTANCE_DEFAULT))
        val initial=status("화면을 꺼도 기기가 깨어 있는 동안 측정합니다.")
        if (Build.VERSION.SDK_INT>=34) startForeground(statusId,initial,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(statusId,initial)
        Metering.watching.value=true
        task=worker.launch {
            var previous=emptySet<String>()
            val tick=flow { while(currentCoroutineContext().isActive) { emit(Unit); delay(15_000L) } }
            preferences().combine(tick) { options,_ -> options }.collect { options ->
                if (!options.history && !options.alerts) {
                    stopSelf()
                    return@collect
                }
                val battery=registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                if (!Metering.displayed) {
                    runCatching { BatteryJournal.sampleBackground(applicationContext,options.history) }
                }
                val level=battery?.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)?.takeIf { it>=0 }?.let {
                    percent(it.toLong(),battery.getIntExtra(BatteryManager.EXTRA_SCALE,100).toLong())
                }
                val plugged=(battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED,0) ?: 0)>0
                val heat=battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Int.MIN_VALUE)
                    ?.takeIf { it in -400..1000 }?.div(10.0)
                val alerts=if(options.alerts) options.rules.alertsFor(level,plugged,heat).toSet() else emptySet()
                if((alerts-previous).isNotEmpty()) {
                    val info=NotificationCompat.Builder(this@BatteryWatchService,alertsChannel)
                        .setSmallIcon(R.drawable.ic_stat_coredoit).setContentTitle(getString(R.string.battery_notice,getString(R.string.app_name)))
                        .setContentText(alerts.joinToString(" · ")).setContentIntent(content).setAutoCancel(true).build()
                    runCatching { notifications.notify(alertId,info) }
                }
                if(alerts.isEmpty() && previous.isNotEmpty()) notifications.cancel(alertId)
                previous=alerts
                val label=if(plugged)"전원 연결" else "배터리 사용"
                runCatching { notifications.notify(statusId,status(label+"   ·   "+(level?.let { "$it%" } ?: "—")+"   ·   "+temp(heat))) }
            }
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        worker.cancel()
        Metering.watching.value=false
        notifications.cancel(alertId)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
