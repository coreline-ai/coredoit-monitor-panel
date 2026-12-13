package com.coredoit.panel

import android.Manifest.permission
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

internal enum class AccessStep(val title:String, val reason:String) {
    Apps("사용 정보 접근","앱별 용량·캐시와 사용 시간을 분석합니다."),
    Storage("저장공간","사진·영상·오디오 크기를 집계합니다. 이 Android 버전에서는 다른 공유 파일도 읽을 수 있는 권한입니다."),
    Visual("사진·영상","허용한 사진과 동영상의 크기를 집계합니다."),
    Audio("오디오","음악과 녹음 등 오디오 파일의 크기를 집계합니다.")
}

internal fun accessSteps(sdk:Int) = if (sdk<33) listOf(AccessStep.Apps,AccessStep.Storage)
    else listOf(AccessStep.Apps,AccessStep.Visual,AccessStep.Audio)

internal enum class AccessLevel(val label:String) {
    Full("허용됨"), None("미허용"), Selected("선택 항목만"), Photos("사진만"),
    Videos("영상만"), Mixed("일부 허용"), Unknown("확인 불가")
}

internal data class AnalysisAccess(val usage:Boolean?, val media:MediaAccess?) {
    // Only grant bits, never a list of selected items. A partial selection may
    // change without a grant change, so the coordinator rechecks it on resume.
    val key get() = listOf(usage,media?.images,media?.movies,media?.audio,
        media!=null && media.partial && !media.fullVisual).joinToString("") { if (it==true) "1" else "0" }

    fun level(step:AccessStep): AccessLevel {
        fun flag(value:Boolean?) = when (value) {
            true -> AccessLevel.Full
            false -> AccessLevel.None
            null -> AccessLevel.Unknown
        }
        return when (step) {
            AccessStep.Apps -> flag(usage)
            AccessStep.Storage -> flag(media?.let { it.fullVisual && it.audio })
            AccessStep.Audio -> flag(media?.audio)
            AccessStep.Visual -> when {
                media==null -> AccessLevel.Unknown
                media.fullVisual -> AccessLevel.Full
                media.partial && (media.images || media.movies) -> AccessLevel.Mixed
                media.partial -> AccessLevel.Selected
                media.images -> AccessLevel.Photos
                media.movies -> AccessLevel.Videos
                else -> AccessLevel.None
            }
        }
    }
}

private fun Context.readAnalysisAccess() = AnalysisAccess(
    runCatching { canQueryApps(this) }.getOrNull(), runCatching { mediaAccess() }.getOrNull()
)

internal fun Context.analysisAccessKey():String = readAnalysisAccess().key

@Composable internal fun AccessWizard(s:BoardState) {
    val ctx=LocalContext.current
    var access by remember(ctx) { mutableStateOf(ctx.readAnalysisAccess()) }
    var extras by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(ctx) {
        access=ctx.readAnalysisAccess()
        onPauseOrDispose { }
    }
    Section("분석 권한 설정",Icons.Rounded.VerifiedUser) {
        Txt("모두 선택 사항입니다. 건너뛰어도 기본 정보는 표시되며 파일을 삭제하지 않습니다.",
            14,p.muted,lines=4)
        accessSteps(Build.VERSION.SDK_INT).forEachIndexed { index,step ->
            AccessStepRow(index+1,step,access.level(step)) { access=ctx.readAnalysisAccess() }
            Rule()
        }
        Spacer(Modifier.height(10.dp))
        Choice(if(extras) "부가 기능 안내 접기" else "부가 기능 권한 안내",
            icon=if(extras) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore) { extras=!extras }
        if(extras) ExtraAccess(s.options)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun AccessStepRow(number:Int,step:AccessStep,level:AccessLevel,refresh:()->Unit) {
    val ctx=LocalContext.current
    val granted=level==AccessLevel.Full
    var skipped by rememberSaveable(level) { mutableStateOf(false) }
    var attempted by rememberSaveable(level) { mutableStateOf(false) }
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh() // Re-read actual grants, including Android 14 selected photos.
    }
    fun settings() {
        ctx.openAction(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",ctx.packageName,null)))
    }
    fun ask() {
        attempted=true
        val permissions=when {
            step==AccessStep.Apps -> return ctx.openUsageAccess()
            Build.VERSION.SDK_INT<33 -> arrayOf(permission.READ_EXTERNAL_STORAGE)
            step==AccessStep.Audio -> arrayOf(permission.READ_MEDIA_AUDIO)
            Build.VERSION.SDK_INT>=34 ->
                arrayOf(permission.READ_MEDIA_IMAGES,permission.READ_MEDIA_VIDEO,permission.READ_MEDIA_VISUAL_USER_SELECTED)
            else -> arrayOf(permission.READ_MEDIA_IMAGES,permission.READ_MEDIA_VIDEO)
        }
        try { request.launch(permissions) }
        catch (_:RuntimeException) { ctx.toast("권한 요청을 열지 못했습니다. 앱 권한 설정을 확인하세요.") }
    }
    Column(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Txt("$number. ${step.title}",15,p.ink,Modifier.weight(1f),FontWeight.SemiBold,lines=2)
            Txt(level.label,14,when {
                granted -> tint(mint)
                level==AccessLevel.None -> p.muted
                else -> tint(orange)
            })
        }
        if(skipped && !granted) {
            Choice("건너뜀 · 다시 보기") { skipped=false }
        } else {
            val guide=if(step==AccessStep.Apps && !granted) " 설정에서 Coredoit Panel을 선택하세요." else ""
            Txt(step.reason+guide,13,p.muted,lines=6)
            if(attempted && level==AccessLevel.None) {
                Txt(if(step==AccessStep.Apps) "허용하지 않아 앱별 분석은 제외됩니다."
                    else "요청 창이 뜨지 않으면 앱 권한 설정에서 변경할 수 있습니다.",13,p.muted,lines=4)
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                if(step==AccessStep.Apps) {
                    Choice("사용 정보 접근 설정",on=!granted) { ask() }
                } else {
                    if(!granted) Choice(when {
                        level==AccessLevel.Selected || level==AccessLevel.Mixed -> "선택 변경"
                        attempted -> "다시 요청"
                        else -> "${step.title} 허용"
                    },on=true) { ask() }
                    if(granted || attempted || level!=AccessLevel.None) Choice("앱 권한 설정") { settings() }
                }
                if(!granted) Choice("건너뛰기") { skipped=true }
            }
        }
    }
}

@Composable private fun ExtraAccess(options:Options) {
    val ctx=LocalContext.current
    var overlays by remember { mutableStateOf<Boolean?>(null) }
    var notifications by remember { mutableStateOf<Boolean?>(null) }
    LifecycleResumeEffect(ctx) {
        overlays=runCatching { Settings.canDrawOverlays(ctx) }.getOrNull()
        notifications=runCatching { ctx.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() }.getOrNull()
        onPauseOrDispose { }
    }
    fun label(active:Boolean?) = when(active) { true -> "허용됨"; false -> "미허용"; null -> "확인 불가" }
    Spacer(Modifier.height(10.dp))
    Txt("분석과 별개입니다. 아래 기능을 사용할 때만 설정하세요.",13,p.muted,lines=3)
    Info("화면 잠금",label((ctx as? MainActivity)?.screenLock?.active))
    Txt("설정 → 화면 구성 및 저장에서 두 번 탭 잠금용 기기 관리자 권한을 관리합니다.",13,p.muted,lines=4)
    Info("플로팅",label(overlays))
    Txt("설정 → 플로팅 모니터에서 다른 앱 위에 표시할 수 있습니다.",13,p.muted,lines=3)
    Info("알림",label(notifications))
    Txt("설정 → 자동화에서 배터리 측정을 직접 시작하면 측정 알림을 표시합니다.",13,p.muted,lines=4)
    if(!options.history && !options.alerts) Txt("측정하려면 이력 저장이나 안내 배너를 먼저 켜세요.",13,p.muted,lines=3)
}
