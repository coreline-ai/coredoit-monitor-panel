package com.coredoit.panel

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import java.time.Instant
import java.time.ZoneId

internal data class UsageLine(val id: String, val ms: Long, val starts: Int)

// Only foreground spans count, not services, notifications, or system time.
// Merge overlapping activities within an app. Short internal screen changes
// don't become extra openings, but a switch to another package does.
internal class UsageLedger(private val from: Long, private val until: Long) {
    private class App {
        val visible = mutableSetOf<String>()
        var since = 0L
        var lastEnd: Long? = null
        var time = 0L
        var starts = 0
    }
    private val apps = mutableMapOf<String,App>()
    private var previous: String? = null

    fun resume(id: String, screen: String, at: Long) {
        if (at >= until) return
        val app = apps.getOrPut(id) { App() }
        if (app.visible.isEmpty()) {
            app.since = at
            val gap = app.lastEnd?.let { at - it }
            if (at >= from && (previous != id || gap == null || gap >= 2000L)) app.starts++
        }
        app.visible += screen
        previous = id
    }

    fun pause(id: String, screen: String, at: Long) {
        val app = apps[id] ?: return
        if (app.visible.remove(screen) && app.visible.isEmpty()) finish(app,at)
    }

    private fun finish(app: App, at: Long) {
        app.time += (minOf(at,until)-maxOf(app.since,from)).coerceAtLeast(0L)
        app.lastEnd = at
    }

    fun breakAt(at: Long, discardUnclosed: Boolean = false) {
        previous = null
        apps.values.forEach { app ->
            if (app.visible.isNotEmpty()) {
                // A boot without a corresponding shutdown cannot be reconstructed.
                if (!discardUnclosed) finish(app,at)
                app.visible.clear()
            }
        }
    }

    fun lines(): List<UsageLine> = apps.mapNotNull { (id,a) ->
        if (a.time == 0L && a.starts == 0) null else UsageLine(id,a.time,a.starts)
    }
}

internal fun usageStart(now: Long, days: Int, zone: ZoneId): Long =
    Instant.ofEpochMilli(now).atZone(zone).toLocalDate().minusDays((days-1).toLong())
        .atStartOfDay(zone).toInstant().toEpochMilli()

internal sealed interface UsageView {
    object Checking: UsageView
    object Denied: UsageView
    object Error: UsageView
    data class Stats(val entries: List<UsageLine>,val names: Map<String,String>,val from: Long,val at: Long): UsageView
}

@Suppress("DEPRECATION")
private fun appLaunchers(context:Context)=context.packageManager
    .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
    .filter { it.activityInfo.exported }.associateBy { it.activityInfo.packageName }

internal suspend fun queryUsage(
    context:Context,days:Int,includeLabels:Boolean=true,refresh:Boolean=false
):UsageView {
    if(!canQueryApps(context)) {
        ScanReads.clearApps()
        return UsageView.Denied
    }
    val now=System.currentTimeMillis()
    val start=usageStart(now,days,ZoneId.systemDefault())
    val raw=ScanReads.usage.get(start,refresh) { readUsage(context,start,now) }
    val result=if(includeLabels && raw is UsageView.Stats) {
        val pm=context.packageManager
        val launchers=appLaunchers(context)
        raw.copy(names=raw.entries.associate { line->
            currentCoroutineContext().ensureActive()
            line.id to runCatching { launchers[line.id]?.loadLabel(pm)?.toString()?.take(160) }
                .getOrNull().orEmpty().ifBlank { line.id }
        })
    } else raw
    if(!canQueryApps(context)) {
        ScanReads.clearApps()
        return UsageView.Denied
    }
    return result
}

private suspend fun readUsage(context:Context,start:Long,now:Long):UsageView {
    val service=context.getSystemService(UsageStatsManager::class.java)
    val launchers=appLaunchers(context)
    // Read a little before midnight so an app already open at midnight counts
    // for the time but not as a new start. All durations are clipped to range.
    val ledger=UsageLedger(start,now)
    val event=UsageEvents.Event()
    var since=start-60*MINUTE
    while (since<now) {
        currentCoroutineContext().ensureActive()
        val end=minOf(now,since+24*60*MINUTE)
        val events=service.queryEvents(since,end) ?: return UsageView.Error
        while (events.getNextEvent(event)) {
            currentCoroutineContext().ensureActive()
            val pkg=event.packageName
            val at=event.timeStamp
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> if (pkg != null && pkg in launchers)
                    ledger.resume(pkg,event.className.orEmpty(),at)
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED ->
                    if (pkg != null) ledger.pause(pkg,event.className.orEmpty(),at)
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN,
                UsageEvents.Event.DEVICE_SHUTDOWN -> ledger.breakAt(at)
                UsageEvents.Event.DEVICE_STARTUP -> ledger.breakAt(at,discardUnclosed=true)
            }
        }
        since=end
    }
    ledger.breakAt(now)
    return UsageView.Stats(ledger.lines(),emptyMap(),start,now)
}

internal fun Context.openUsageAccess() {
    try {
        startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS,Uri.fromParts("package",packageName,null)))
    } catch (_: Exception) {
        openAction(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }
}

@Composable internal fun AppUsagePanel(modifier: Modifier) {
    val ctx=LocalContext.current
    val owner=LocalLifecycleOwner.current
    var days by rememberSaveable { mutableIntStateOf(1) }
    var byStarts by rememberSaveable { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val current by produceState<UsageView>(UsageView.Checking,owner,days,refresh) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            value=UsageView.Checking
            value=try {
                withContext(Dispatchers.IO) { queryUsage(ctx,days,refresh=refresh>0) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: SecurityException) {
                UsageView.Denied
            } catch (_: Exception) {
                UsageView.Error
            }
        }
    }
    Section("앱 사용 시간 · 실행 빈도",Icons.Rounded.History,modifier) {
        when (val view=current) {
            UsageView.Checking -> Txt("사용 기록 확인 중…",14,p.muted)
            UsageView.Denied -> {
                Txt("어떤 앱을 얼마나 사용했는지 보려면 Android 설정에서 이 앱의 ‘사용 정보 접근’을 허용하세요.",15,p.ink,lines=4)
                Spacer(Modifier.height(10.dp))
                Txt("접근은 선택 사항입니다. 앱별 통계는 기기에서만 계산하며 파일이나 서버에 저장하지 않습니다.",13,p.muted,lines=4)
                Spacer(Modifier.height(16.dp))
                Choice("사용 정보 접근 설정",on=true){ ctx.openUsageAccess() }
            }
            UsageView.Error -> {
                Txt("보관된 사용 기록을 읽을 수 없습니다.",14,p.muted,lines=2)
                Choice("다시 확인"){ refresh++ }
            }
            is UsageView.Stats -> {
                var limit by remember(days,byStarts,refresh) { mutableIntStateOf(8) }
                Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    Choice("오늘",on=days==1){ days=1 }
                    Choice("최근 7일",on=days==7){ days=7 }
                    Choice(if (byStarts) "실행순" else "시간순"){ byStarts=!byStarts }
                    Key(Icons.Rounded.Refresh,"새로고침"){ refresh++ }
                }
                val ordered=remember(view,byStarts) {
                    if (byStarts) view.entries.sortedByDescending { it.starts }
                    else view.entries.sortedByDescending { it.ms }
                }
                Txt(date(view.from,"M월 d일")+" 00:00 – "+date(view.at,"M월 d일 HH:mm"),13,p.muted,
                    modifier=Modifier.padding(vertical=10.dp))
                if (ordered.isEmpty()) Txt("이 기간에 확인할 수 있는 사용 기록이 없습니다.",14,p.muted,lines=2)
                ordered.take(limit).forEach { line ->
                    val elapsed=if (line.ms<MINUTE) (line.ms/1000).toString()+"초" else duration(line.ms)
                    Row(Modifier.fillMaxWidth().padding(vertical=7.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Txt(view.names[line.id] ?: line.id,14,p.ink,Modifier.weight(1f),FontWeight.Medium)
                        Txt(elapsed,14,if (!byStarts) p.accent else p.muted)
                        Txt(line.starts.toString()+"회",14,if (byStarts) p.accent else p.muted)
                    }
                    Rule()
                }
                if (ordered.size>limit) Choice("더 보기"){ limit+=8 }
                Spacer(Modifier.height(12.dp))
                Txt("실행 가능한 앱의 전면 사용 시간과 진입 횟수 추정치입니다. 같은 앱 안의 짧은 화면 전환은 묶습니다. Android가 보관한 기록이 짧으면 일부 기간이 빠집니다.",
                    13,p.muted,lines=6)
                Spacer(Modifier.height(10.dp))
                Choice("접근 권한 관리"){ ctx.openUsageAccess() }
            }
        }
    }
}
