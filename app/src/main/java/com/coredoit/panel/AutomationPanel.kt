package com.coredoit.panel

import android.content.*
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

import android.app.NotificationManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

@Composable private fun Values(label:String,choices:List<Int>,current:Int,unit:String,select:(Int)->Unit){
    Txt(label,14,p.muted)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=8.dp),
        horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        choices.forEach { v-> Choice(if (unit=="분" && v==0)"끄기" else "$v$unit",on=current==v){select(v)} }
    }
}

@Composable internal fun ResumeHint(s:BoardState,page:Page) {
    val hint by WatchContinuity.notice.collectAsStateWithLifecycle()
    val active by Metering.watching.collectAsStateWithLifecycle()
    val ctx=LocalContext.current
    if(active || hint==null) return
    Row(Modifier.fillMaxWidth().padding(bottom=6.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Txt(hint?.label.orEmpty(),14,p.ink,Modifier.weight(1f),lines=3)
        if(page!=Page.Auto) Choice("자동화",on=true){ s.goto(Page.Auto) }
        Key(Icons.Rounded.Close,"측정 안내 닫기"){WatchContinuity.mark(ctx,false)}
    }
}

@Composable private fun WatchControl(o:Options) {
    val ctx=LocalContext.current
    val watching by Metering.watching.collectAsStateWithLifecycle()
    val intent=remember(ctx){Intent(ctx,BatteryWatchService::class.java)}
    fun begin() {
        if (!ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
            ctx.toast("종료 버튼을 표시할 수 있도록 알림을 먼저 허용하세요.")
            ctx.openAction(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName))
            return
        }
        runCatching { ContextCompat.startForegroundService(ctx,intent) }
            .onFailure {ctx.toast("측정을 시작할 수 없습니다. 알림 권한을 확인하세요.")}
    }
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok->
        if (ok) begin() else ctx.toast("알림을 허용하지 않아 측정을 시작하지 않았습니다.")
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
        Txt(if(watching)"백그라운드 측정 중" else "백그라운드 배터리 측정",16,
            if(watching)p.accent else p.ink,Modifier.weight(1f),FontWeight.SemiBold,lines=2)
        Choice(if(watching)"측정 종료" else "측정 시작",on=watching,icon=if(watching)Icons.Rounded.Stop else Icons.Rounded.PlayArrow){
            when {
                watching -> {
                    if(ctx.stopService(intent)) WatchContinuity.mark(ctx,false)
                }
                !o.history && !o.alerts -> ctx.toast("이력 저장이나 임계값 안내를 먼저 켜세요.")
                Build.VERSION.SDK_INT>=33 -> request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                else -> begin()
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    WatchSummary(o.history)
    Txt("직접 시작한 세션만 동작합니다. 화면이 꺼지면 기본 15초, 저전력 모드에서는 최대 30초 간격으로 시도합니다. 깊은 절전 중 공백은 채우지 않습니다. 최근 앱에서 제거하면 종료됩니다.",13,p.muted,lines=6)
}

@Composable internal fun WatchSummary(history:Boolean) {
    val active by Metering.watching.collectAsStateWithLifecycle()
    val status by Metering.health.collectAsStateWithLifecycle()
    val time by produceState(android.os.SystemClock.elapsedRealtime(),active,history) {
        while(active && history) {
            value=android.os.SystemClock.elapsedRealtime()
            kotlinx.coroutines.delay(5_000L)
        }
    }
    status.interruption(active,history,time)?.let { Txt(it,13,tint(orange),lines=5) }
    status.error?.let { Txt(it,14,tint(orange),lines=3) }
    if (!history) {
        Txt("기록 꺼짐 · 알림만 사용하는 동안에는 표본을 남기지 않습니다.",13,p.muted,lines=3)
    } else if (status.samples==0) {
        Txt(if(active)"첫 표본 대기 중" else "자동화에서 배터리 측정을 시작하면 세션 상태가 표시됩니다.",
            14,p.muted,lines=3)
    } else {
        val last=status.lastAt?.let { date(it,"MM.dd HH:mm:ss") } ?: "—"
        val gap=if(status.gaps>0) " · 최장 ${status.longestGap/1000}초" else ""
        Txt((if(active)"측정 중" else "마지막 세션")+" · 최근 표본 "+last,14,
            if(active)p.accent else p.muted,weight=FontWeight.Medium,lines=2)
        Txt("총 ${status.samples}회 · 백그라운드 ${status.background}회 · 화면 꺼짐 ${status.screenOff}회",14,p.ink,lines=3)
        Txt("45초 초과 공백 ${status.gaps}회"+gap,13,if(status.gaps>0)tint(orange) else p.muted,lines=2)
    }
    Spacer(Modifier.height(8.dp))
}

@Composable internal fun WatchCheckButton(r:Rules) {
    var visible by rememberSaveable { mutableStateOf(false) }
    Choice("알림·전환 점검",icon=Icons.AutoMirrored.Rounded.FactCheck){ visible=true }
    if (!visible) return
    val results=remember(r){ r.watchChecks() }
    val passed=results.count { it.passed }
    AlertDialog(
        onDismissRequest={ visible=false },
        title={ Txt("규칙 모의 점검  $passed / ${results.size}",19,p.ink,weight=FontWeight.Bold) },
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Txt("설정된 기준값으로 규칙만 확인합니다. 실제 알림·화면 전환은 실행하지 않으며, 측정 기록과 설정을 변경하지 않습니다.",14,p.muted,lines=6)
                Rule()
                results.forEach { item ->
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Txt(item.label,14,p.ink,Modifier.weight(1f),lines=3)
                        Txt(if(item.passed)"통과" else "실패",14,if(item.passed)tint(mint) else tint(rose))
                    }
                }
            }
        },
        confirmButton={ TextButton(onClick={visible=false}){ Text("닫기") } }
    )
}

@Composable fun AutomationPanel(s:BoardState) {
    val o=s.options
    val r=o.rules
    fun save(v:Rules)=s.change(o.copy(rules=v))
    ScrollBody {
        MacOptions(LocalMac.current)
        Section("시작 화면",Icons.Rounded.Widgets){
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                startModes.forEach {mode->Choice(mode.title,on=startPage(r)==mode,icon=mode.icon) {save(r.copy(start=mode.name))} }
            }
            Spacer(Modifier.height(8.dp))
            Txt("앱을 새로 시작할 때 적용합니다. 기기의 기본 홈 앱은 바뀌지 않습니다.",13,p.muted,lines=2)
        }
        PairRow({m->
            Section("화면 전환",Icons.Rounded.AutoAwesome,m){
                Toggle("충전 연결 시 배터리 화면",r.chargeView){save(r.copy(chargeView=it))}
                Txt("홈·시계에서 연결하면 배터리로, 배터리·시계에서 분리하면 홈으로 이동합니다. 다른 앱을 가리지 않습니다.",13,p.muted,lines=4)
                Toggle("시간대에 맞춰 어두운 테마 사용",r.night){save(r.copy(night=it))}
                if(r.night) {
                    Values("야간 시작",listOf(18,19,20,21,22,23,0),r.from,"시"){save(r.copy(from=it))}
                    Values("야간 종료",listOf(5,6,7,8,9,10),r.until,"시"){save(r.copy(until=it))}
                }
                Spacer(Modifier.height(10.dp))
                Values(if(r.galleryIdle) "입력이 없을 때 갤러리로 전환" else "입력이 없을 때 탁상시계로 전환",listOf(0,1,2,5,10,30),r.idleMinutes,"분"){
                    save(r.copy(idleMinutes=it))
                }
                Txt("대시보드·성능·배터리·네트워크·런처에서만 동작합니다. 0분은 자동 전환을 끕니다.",13,p.muted,lines=4)
                Toggle("무입력 시 갤러리 사용",r.galleryIdle){save(r.copy(galleryIdle=it))}
                Toggle("충전 연결 시 갤러리 우선",r.galleryCharge){save(r.copy(galleryCharge=it))}
                Toggle("충전 분리 시 액자에서 홈으로",r.galleryUnplug){save(r.copy(galleryUnplug=it))}
                Toggle("액자 → 야간 시계 → 아침 복귀",r.galleryNight){save(r.copy(galleryNight=it))}
                if(r.galleryNight) Txt("야간 ${r.from}시~${r.until}시 · 어두운 테마 설정에서 시간 변경",13,p.muted,lines=2)
                Toggle("배터리 15% 이하 액자 종료",r.galleryLow){save(r.copy(galleryLow=it))}
                Toggle("앱을 보는 동안 화면 유지",o.keep){s.change(o.copy(keep=it))}
            }
        },{m->
            Section("전원 및 알림",Icons.Rounded.BatteryChargingFull,m) {
                Toggle("배터리 사용 시 저전력 측정",r.saver){save(r.copy(saver=it))}
                if(r.saver) Txt("20% 이하에서 화면 측정은 10초, 화면 꺼짐 시 배터리 측정은 25~30초 간격입니다.",13,p.muted,lines=4)
                Toggle("충전량 · 온도 안내",o.alerts){s.change(o.copy(alerts=it))}
                Values("충전 알림",listOf(60,70,80,85,90,95,100),r.chargeLimit,"%"){save(r.copy(chargeLimit=it))}
                Values("배터리 온도 알림",listOf(35,38,40,42,45,48),r.warm,"°C"){save(r.copy(warm=it))}
                Txt("앱에서 배너로 안내합니다. 아래 측정 세션을 켜면 알림으로도 안내합니다. 충전 자체를 차단하지 않습니다.",13,p.muted,lines=4)
                Spacer(Modifier.height(12.dp));Rule();Spacer(Modifier.height(12.dp))
                WatchControl(o)
            }
        })
        OverlayControls()
    }
}
