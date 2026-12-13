package com.coredoit.panel

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private fun Context.floatingCommand(action: String) {
    val intent = Intent(this,OverlayService::class.java).setAction(action)
    try {
        when (action) {
            OverlayService.START -> ContextCompat.startForegroundService(this,intent)
            OverlayService.STOP -> stopService(intent)
            else -> startService(intent)
        }
    } catch (_: RuntimeException) {
        toast("플로팅 모니터를 실행할 수 없습니다. 표시 권한과 앱 제한을 확인하세요.")
    }
}

@Composable
private fun SettingsRow(label: String, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical=4.dp),
        horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically) {
        Txt(label,14,p.muted,modifier=Modifier.widthIn(min=80.dp))
        content()
    }
}

@Composable
fun OverlayControls() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val prefs = remember(context) { context.overlayPrefs() }
    var config by remember(prefs) { mutableStateOf(OverlayConfig.load(prefs)) }
    val status by OverlayService.state.collectAsStateWithLifecycle()
    var canDraw by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var canNotify by remember { mutableStateOf(false) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        canNotify = it
    }
    DisposableEffect(context,owner) {
        val watcher = LifecycleEventObserver { _,event ->
            if (event==Lifecycle.Event.ON_RESUME) {
                canDraw = Settings.canDrawOverlays(context)
                canNotify = context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled()==true
            }
        }
        owner.lifecycle.addObserver(watcher)
        onDispose { owner.lifecycle.removeObserver(watcher) }
    }
    fun update(next: OverlayConfig) {
        config=next
        next.save(prefs)
    }
    Plate(Modifier.fillMaxWidth()) {
        Title(Icons.Rounded.PictureInPictureAlt,"플로팅 모니터",tint(blue)) {
            Txt(when {
                status.locked -> "터치 통과 중"
                status.minimized -> "최소화"
                status.running -> "실행 중"
                else -> "꺼짐"
            },14,if(status.running)p.accent else p.muted)
        }
        Spacer(Modifier.height(12.dp))
        Txt("다른 앱 위에 기기 상태를 표시합니다. 상단 손잡이를 끌어 이동하고 접은 창은 한 번 탭해 펼칩니다. 화면을 끄면 측정을 쉽니다.",14,p.muted,lines=5)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            if (!canDraw) {
                Choice("다른 앱 위에 표시 허용",on=true) {
                    val uri = Uri.fromParts("package",context.packageName,null)
                    context.openAction(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,uri))
                }
            } else if (!status.running) {
                Choice("모니터 시작",on=true) { context.floatingCommand(OverlayService.START) }
            }
            if (status.running) {
                Choice("종료",on=true) { context.floatingCommand(OverlayService.STOP) }
                Choice(if(status.locked)"터치 잠금 해제" else "터치 잠금",on=status.locked) {
                    context.floatingCommand(OverlayService.LOCK)
                }
                Choice(if(status.minimized)"펼치기" else "최소화") { context.floatingCommand(OverlayService.MINIMIZE) }
            }
            if (!canNotify) {
                Choice("제어 알림 허용") {
                    if (Build.VERSION.SDK_INT>=33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else context.openAction(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))
                }
            }
        }
        Rule()
        Spacer(Modifier.height(8.dp))
        SettingsRow("표시 항목") {
            for (field in OverlayField.entries) Choice(field.label,on=field in config.fields) {
                val changed=config.toggle(field)
                if(changed==config) context.toast("한 항목 이상 선택하세요.") else update(changed)
            }
        }
        SettingsRow("글자 크기") {
            for ((size,label) in listOf(12 to "작게", 14 to "보통", 18 to "크게")) {
                Choice(label,on=config.font==size) { update(config.copy(font=size)) }
            }
        }
        SettingsRow("불투명도") {
            for (n in listOf(40,60,75,90,100)) Choice("$n%",on=config.opacity==n) {
                update(config.copy(opacity=n))
            }
        }
        SettingsRow("측정 주기") {
            for (n in listOf(1,2,5,10)) Choice(n.toString()+"초",on=config.interval==n) {
                update(config.copy(interval=n))
            }
        }
        Spacer(Modifier.height(8.dp))
        Txt("터치 잠금 시 창 아래의 앱으로 터치가 전달됩니다. 해제는 이 설정이나 알림에서 할 수 있습니다. 이때 불투명도는 최대 78%입니다.",13,p.muted,lines=5)
        Txt("≈는 추정 사용률, MHz는 동작 주파수입니다. 읽을 수 없는 값은 —로 표시합니다.",13,p.muted,lines=3)
    }
}
