package com.coredoit.panel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class OverlayStatus(
    val running: Boolean=false,
    val locked: Boolean=false,
    val minimized: Boolean=false
)

/** Explicitly started and stopped by the user. Never restarted at boot or after process death. */
class OverlayService : Service() {
    companion object {
        internal const val START="overlay.start"
        internal const val STOP="overlay.stop"
        internal const val LOCK="overlay.toggle_touch_lock"
        internal const val MINIMIZE="overlay.toggle_minimize"
        private const val CHANNEL="coredoit_panel_overlay"
        private const val NOTIFICATION=20151
        private val status=MutableStateFlow(OverlayStatus())
        internal val state=status.asStateFlow()
    }

    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var sampling: Job?=null
    private var overlay: OverlayWindow?=null
    private var config=OverlayConfig()
    private val notices by lazy { getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }
    private val changes=SharedPreferences.OnSharedPreferenceChangeListener { prefs,key ->
        if (key!="px" && key!="py") {
            val next=OverlayConfig.load(prefs)
            if (next!=config && status.value.running) {
                config=next
                render()
                restart()
            }
        }
    }
    private val screen=object: BroadcastReceiver() {
        override fun onReceive(context: Context,intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> sampling?.cancel()
                Intent.ACTION_SCREEN_ON -> restart()
            }
        }
    }
    override fun onCreate() {
        super.onCreate()
        config=OverlayConfig.load(overlayPrefs())
        overlayPrefs().registerOnSharedPreferenceChangeListener(changes)
        ContextCompat.registerReceiver(this,screen,IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        },ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?,flags: Int,startId: Int): Int {
        val action=intent?.action
        if (action==START) {
            try {
                notices.createNotificationChannel(NotificationChannel(CHANNEL,"플로팅 모니터",NotificationManager.IMPORTANCE_LOW))
                val type=if(Build.VERSION.SDK_INT>=34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
                ServiceCompat.startForeground(this,NOTIFICATION,notification(),type)
                if (!Settings.canDrawOverlays(this)) {
                    toast("다른 앱 위에 표시 권한이 필요합니다.")
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (overlay==null) overlay=OverlayWindow(displayContext(),::command)
                status.value=status.value.copy(running=true)
                render()
                restart()
            } catch (_: RuntimeException) {
                toast("플로팅 모니터를 열 수 없습니다. 표시 권한과 앱 제한을 확인하세요.")
                stopSelf()
            }
        } else if (status.value.running && action!=null) command(action)
        else stopSelf()
        return START_NOT_STICKY
    }

    private fun displayContext(): Context {
        if (Build.VERSION.SDK_INT<30) return this
        val display=getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return this
        return createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null)
    }

    private fun notification(): Notification {
        fun commandIntent(action: String) = PendingIntent.getService(this,NOTIFICATION,
            Intent(this,OverlayService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open=PendingIntent.getActivity(this,NOTIFICATION,
            Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val locked=status.value.locked
        return NotificationCompat.Builder(this,CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_coredoit)
            .setContentTitle(getString(R.string.overlay_name,getString(R.string.app_name)))
            .setContentText(if(locked) "터치 통과 중 · 아래 버튼으로 해제하세요." else "화면이 켜진 동안 기기 상태를 측정합니다.")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .addAction(0,if(locked)"터치 잠금 해제" else "터치 잠금",commandIntent(LOCK))
            .addAction(0,"종료",commandIntent(STOP))
            .build()
    }

    private fun command(action: String) {
        val current=status.value
        status.value=when(action) {
            LOCK -> current.copy(locked=!current.locked)
            MINIMIZE -> current.copy(minimized=!current.minimized)
            else -> { stopSelf(); return }
        }
        render()
        if (action==LOCK && (Build.VERSION.SDK_INT<33 ||
            ContextCompat.checkSelfPermission(this,android.Manifest.permission.POST_NOTIFICATIONS)==
            android.content.pm.PackageManager.PERMISSION_GRANTED)) {
            runCatching { notices.notify(NOTIFICATION,notification()) }
        }
    }

    private fun render() {
        try {
            overlay?.render(config,status.value)
        } catch (_: RuntimeException) {
            toast("표시 권한 또는 화면 크기를 확인하세요.")
            stopSelf()
        }
    }

    private fun restart() {
        sampling?.cancel()
        val power=getSystemService(PowerManager::class.java)
        if (!status.value.running || power?.isInteractive!=true) return
        val active=config
        sampling=scope.launch {
            val sampler=OverlaySampler(applicationContext)
            while (isActive && power.isInteractive) {
                if (!Settings.canDrawOverlays(this@OverlayService)) {
                    stopSelf()
                    break
                }
                val sample=withContext(Dispatchers.IO) {
                    runCatching { sampler.sample(active.fields) }.getOrNull()
                }
                // A failed read must not leave an old "live" value on screen.
                overlay?.show(sample ?: Reading())
                delay(active.interval*1000L)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (status.value.running) render()
    }

    override fun onDestroy() {
        scope.cancel()
        overlayPrefs().unregisterOnSharedPreferenceChangeListener(changes)
        unregisterReceiver(screen)
        overlay?.detach()
        overlay=null
        status.value=OverlayStatus()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
