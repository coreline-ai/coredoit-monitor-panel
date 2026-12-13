package com.coredoit.panel

import android.content.*
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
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
                watching -> ctx.stopService(intent)
                !o.history && !o.alerts -> ctx.toast("이력 저장이나 임계값 안내를 먼저 켜세요.")
                Build.VERSION.SDK_INT>=33 -> request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                else -> begin()
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Txt("직접 시작한 세션만 알림을 표시합니다. 화면이 꺼지면 약 15초 간격으로 시도하며, 깊은 절전 중 공백은 채우지 않습니다. 앱을 최근 목록에서 제거하면 종료됩니다.",13,p.muted,lines=5)
}

@Composable fun AutomationPanel(s:BoardState) {
    val o=s.options
    val r=o.rules
    fun save(v:Rules)=s.change(o.copy(rules=v))
    ScrollBody {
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
                Values("입력이 없을 때 탁상시계로 전환",listOf(0,1,2,5,10,30),r.idleMinutes,"분"){
                    save(r.copy(idleMinutes=it))
                }
                Txt("대시보드·성능·배터리·네트워크·런처에서만 동작합니다. 야간에는 야간 시계가 열립니다.",13,p.muted,lines=4)
                Toggle("앱을 보는 동안 화면 유지",o.keep){s.change(o.copy(keep=it))}
            }
        },{m->
            Section("전원 및 알림",Icons.Rounded.BatteryChargingFull,m) {
                Toggle("20% 이하 방전 시 10초 간격 측정",r.saver){save(r.copy(saver=it))}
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
