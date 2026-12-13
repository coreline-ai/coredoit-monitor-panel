package com.coredoit.panel

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class WatchNotice(val label:String) {
    UPDATE("업데이트 후 측정이 필요하면 자동화에서 다시 시작하세요."),
    INTERRUPTED("이전 배터리 측정이 종료됐습니다. 자동화에서 다시 시작할 수 있습니다.")
}
internal fun watchNotice(active:Boolean,armed:Boolean,seen:Long,installed:Long,updated:Long):WatchNotice? = when {
    active -> null
    armed -> WatchNotice.INTERRUPTED
    updated>installed && updated>seen -> WatchNotice.UPDATE
    else -> null
}

// This is a hint, never a request to auto-start a service. A device upgrade
// from 2.3.1 has no old marker: do not claim a service used to be active.
internal object WatchContinuity {
    private val warning=MutableStateFlow<WatchNotice?>(null)
    val notice=warning.asStateFlow()
    private fun prefs(ctx:Context)=ctx.getSharedPreferences("watch-continuity",Context.MODE_PRIVATE)
    @Suppress("DEPRECATION")
    fun refresh(ctx:Context) {
        val pkg=runCatching { ctx.packageManager.getPackageInfo(ctx.packageName,0) }.getOrNull() ?: return
        val p=prefs(ctx)
        warning.value=watchNotice(Metering.watching.value,p.getBoolean("armed",false),
            p.getLong("ack",0),pkg.firstInstallTime,pkg.lastUpdateTime)
    }
    @Suppress("DEPRECATION")
    fun mark(ctx:Context,armed:Boolean) {
        val update=runCatching { ctx.packageManager.getPackageInfo(ctx.packageName,0).lastUpdateTime }.getOrNull()
        prefs(ctx).edit {
            putBoolean("armed",armed)
            update?.let { putLong("ack",it) }
        }
        warning.value=null
    }
}

internal fun watchInterval(saver:Boolean,interactive:Boolean,plugged:Boolean,level:Int?):Int = when {
    !saver || plugged -> 15
    !interactive && level!=null && level<=20 -> 30
    !interactive -> 25
    level!=null && level<=20 -> 20
    else -> 15
}

internal fun WatchHealth.interruption(active:Boolean,history:Boolean,now:Long=SystemClock.elapsedRealtime()):String? {
    if(!active || !history) return null
    val wait=now-(lastTick ?: startTick)
    if(wait>BATTERY_MAX_GAP)
        return "새 표본이 ${wait/1000}초 동안 없습니다. 절전 상태와 배터리 센서·알림을 확인하고 계속되면 측정을 다시 시작하세요."
    if(gaps>0) return "기록에 공백이 있습니다. 절전이나 센서 지연이 원인일 수 있으며, 누락 구간은 추정에 쓰지 않습니다."
    return null
}
