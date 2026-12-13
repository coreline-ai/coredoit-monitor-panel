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

import android.content.pm.ResolveInfo
import android.content.pm.PackageManager
import android.app.role.RoleManager
import android.provider.Settings
import androidx.compose.foundation.lazy.grid.*
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.*
import androidx.lifecycle.repeatOnLifecycle

private data class Launch(val label:String,val id:String,val info:ResolveInfo)

@Suppress("DEPRECATION")
@Composable private fun apps():List<Launch>? {
    val ctx=LocalContext.current
    val pm=ctx.packageManager
    val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current
    val list by produceState<List<Launch>?>(null,lifecycle){
        lifecycle.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            value=withContext(Dispatchers.IO){
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
                    .filter { it.activityInfo.packageName!=ctx.packageName && it.activityInfo.exported }
                    .map { Launch(it.loadLabel(pm).toString(),ComponentName(it.activityInfo.packageName,it.activityInfo.name).flattenToString(),it) }
                    .distinctBy { it.id }.sortedBy { it.label.lowercase() }
            }
        }
    }
    return list
}
@Composable private fun LaunchIcon(app:Launch,size:Int=44){
    val ctx=LocalContext.current
    val bmp by produceState<ImageBitmap?>(null,app.id) {
        value=withContext(Dispatchers.IO) {
            runCatching { app.info.loadIcon(ctx.packageManager).toBitmap(100,100).asImageBitmap() }.getOrNull()
        }
    }
    val b=bmp
    if(b!=null) Image(b,null,Modifier.size(size.dp)) else Glyph(Icons.Rounded.Apps,p.muted,size)
}
private fun Context.start(app:Launch) {
    openAction(Intent.makeMainActivity(ComponentName.unflattenFromString(app.id)))
}
@Composable fun Apps(s:BoardState){
    val ctx=LocalContext.current
    val entries=apps()
    var query by rememberSaveable { mutableStateOf("") }
    var stars by rememberSaveable { mutableStateOf(false) }
    val favorites=s.options.favorites
    Column(verticalArrangement=Arrangement.spacedBy(14.dp)){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            OutlinedTextField(query,{query=it},Modifier.weight(1f),singleLine=true,shape=RoundedCornerShape(16.dp),
                placeholder={Txt("앱 검색",15,p.muted)},leadingIcon={Glyph(Icons.Rounded.Search)},
                trailingIcon={ if(query.isNotEmpty())Key(Icons.Rounded.Close,"검색어 지우기"){query=""} })
            Choice(if(stars)"전체 앱" else "즐겨찾기",on=stars,icon=Icons.Rounded.Star){stars=!stars}
        }
        val results=entries?.filter { (!stars||it.id in favorites) && it.label.contains(query.trim(),true) }
        if(results.isNullOrEmpty()) Txt(if(entries==null)"앱을 불러오는 중입니다." else if(stars)"앱의 별표를 눌러 즐겨찾기에 추가하세요." else "일치하는 앱이 없습니다.",16,p.muted,lines=2)
        else LazyVerticalGrid(GridCells.Adaptive(if(LocalCompact.current)126.dp else 157.dp),
            horizontalArrangement=Arrangement.spacedBy(10.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            items(results,key={it.id}){app->
                val f=app.id in favorites
                Box(Modifier.height(136.dp).clip(RoundedCornerShape(18.dp)).background(p.surface).clickable {ctx.start(app)}) {
                    Column(Modifier.align(Alignment.Center).padding(horizontal=10.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){
                        LaunchIcon(app)
                        Txt(app.label,14,p.ink,weight=FontWeight.Medium,lines=2)
                    }
                    Box(Modifier.align(Alignment.TopEnd)){
                        Key(if(f) Icons.Rounded.Star else Icons.Rounded.StarBorder,app.label+" 즐겨찾기",c=if(f)tint(orange) else p.muted){
                            s.change(s.options.copy(favorites=if(f)favorites-app.id else favorites+app.id))
                        }
                    }
                }
            }
        }
    }
}
@Composable fun FavoriteTile(s:BoardState,modifier:Modifier){
    val all=apps()
    val list=all?.filter { it.id in s.options.favorites }.orEmpty()
    val ctx=LocalContext.current
    Plate(modifier,onClick={s.goto(Page.Apps)}) {
        Row(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)){
            Glyph(Icons.Rounded.Star,tint(orange))
            if(list.isEmpty())Txt("앱에서 즐겨찾기 추가",14,p.muted)
            list.forEach { app->
                Column(Modifier.width(74.dp).clickable {ctx.start(app)},horizontalAlignment=Alignment.CenterHorizontally){
                    LaunchIcon(app,35)
                    Txt(app.label,12,p.ink)
                }
            }
        }
    }
}

// This grid is inside the launcher's or car view's vertical scroll body.
// Avoid nesting a LazyVerticalGrid with unbounded height.
@Composable fun FavoriteGrid(s:BoardState) {
    val ctx=LocalContext.current
    val entries=apps()
    val favorites=s.options.favorites
    val chosen=remember(entries,favorites) { entries?.filter { it.id in favorites }.orEmpty() }
    var lines by rememberSaveable { mutableIntStateOf(3) }
    Plate(Modifier.fillMaxWidth(),tint(orange)) {
        Title(Icons.Rounded.Star,"즐겨찾기",tint(orange)) {
            Choice("별표 편집",icon=Icons.Rounded.Edit) { s.goto(Page.Apps) }
        }
        Spacer(Modifier.height(12.dp))
        if (chosen.isEmpty()) {
            Txt(if (entries==null) "앱을 불러오는 중입니다."
                else "자주 여는 앱을 여기에 모아보세요. 전체 앱에서 아이콘 옆 별표를 누르면 바로가기가 생깁니다.",
                15,p.muted,lines=4)
        } else {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val minSide=148f*max(1f,LocalDensity.current.fontScale)
                val columns=((maxWidth.value+12f)/(minSide+12f)).toInt().coerceIn(1,8)
                Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    chosen.take(lines*columns).chunked(columns).forEach { group ->
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            group.forEach { app ->
                                key(app.id) {
                                    Column(Modifier.weight(1f).heightIn(min=156.dp)
                                        .clip(RoundedCornerShape(18.dp)).background(p.secondary)
                                        .clickable { ctx.start(app) }.padding(12.dp),
                                        horizontalAlignment=Alignment.CenterHorizontally,
                                        verticalArrangement=Arrangement.spacedBy(12.dp,Alignment.CenterVertically)) {
                                        LaunchIcon(app,60)
                                        Txt(app.label,16,p.ink,weight=FontWeight.SemiBold,lines=2)
                                    }
                                }
                            }
                            repeat(columns-group.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    if (chosen.size>lines*columns) Choice("더 보기") { lines+=3 }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Choice("전체 앱 열기",on=true,icon=Icons.Rounded.Apps) { s.goto(Page.Apps) }
    }
}

// Use the fully qualified alias declared in the manifest.
private fun Context.homeAlias()=ComponentName(packageName,"com.coredoit.panel.HomeEntry")
private enum class HomeState { Disabled, Candidate, Current, Unknown }

@Suppress("DEPRECATION")
private fun Context.homeState(): HomeState = runCatching {
    val pm=packageManager
    val enabled=pm.getComponentEnabledSetting(homeAlias())==PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    if (!enabled) return@runCatching HomeState.Disabled
    val roles=getSystemService(RoleManager::class.java)
    val held=if(roles?.isRoleAvailable(RoleManager.ROLE_HOME)==true)
        roles.isRoleHeld(RoleManager.ROLE_HOME) else null
    val home=pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
        PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    when {
        held==true || home==packageName -> HomeState.Current
        held==false || home!=null -> HomeState.Candidate
        else -> HomeState.Unknown
    }
}.getOrDefault(HomeState.Unknown)

private fun Context.openHomeSettings() {
    try {
        startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
    } catch (_: Exception) {
        openAction(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
    }
}

private fun Context.setCandidate(add:Boolean) {
    // Re-check on click: settings could have changed since the UI was drawn.
    if (homeState() != (if(add) HomeState.Disabled else HomeState.Candidate)) {
        toast("현재 홈 설정을 확인한 후 다시 시도하세요.")
        return
    }
    try {
        packageManager.setComponentEnabledSetting(homeAlias(),
            if(add) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            PackageManager.DONT_KILL_APP)
    } catch (_: Exception) {
        toast("이 기기에서는 홈 앱 후보 설정을 바꿀 수 없습니다.")
    }
}

@Composable fun LauncherView(s:BoardState) {
    val ctx=LocalContext.current
    val owner=androidx.lifecycle.compose.LocalLifecycleOwner.current
    var refresh by remember { mutableIntStateOf(0) }
    val status by produceState<HomeState?>(null,owner,refresh) {
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            value=withContext(Dispatchers.IO) { ctx.homeState() }
        }
    }
    ScrollBody {
        FavoriteGrid(s)
        Section("기본 홈 앱",Icons.Rounded.Home) {
            Txt(when (status) {
                null -> "홈 설정 확인 중…"
                HomeState.Disabled -> "앱 안에서만 사용 중"
                HomeState.Candidate -> "홈 앱 후보로 등록됨"
                HomeState.Current -> "이 앱이 기본 홈입니다"
                HomeState.Unknown -> "기본 홈을 확인할 수 없습니다"
            },17,p.accent,weight=FontWeight.SemiBold)
            Txt(when (status) {
                HomeState.Current -> "원래 홈으로 돌아가려면 먼저 Android에서 다른 홈을 선택하세요. 이후 이 화면에서 홈 후보를 해제할 수 있습니다."
                HomeState.Candidate -> "Android 설정에서 원하는 홈 앱을 직접 선택하세요. 후보에서 해제해도 이 앱의 즐겨찾기는 유지됩니다."
                HomeState.Unknown -> "Android 설정에서 기본 홈을 확인하세요. 현재 홈이 확인되기 전에는 후보를 해제하지 않습니다."
                else -> "홈을 바꾸지 않아도 런처를 사용할 수 있습니다. 기본 홈으로 쓰려면 후보로 추가한 다음 Android 설정에서 직접 선택하세요."
            },14,p.muted,modifier=Modifier.padding(vertical=10.dp),lines=5)
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                when(status) {
                    null -> Unit
                    HomeState.Disabled -> Choice("홈 후보 추가",icon=Icons.Rounded.Add) { ctx.setCandidate(true);refresh++ }
                    else -> {
                        Choice(if(status==HomeState.Current)"다른 홈 선택" else "기본 홈 설정",on=true,icon=Icons.Rounded.Settings) { ctx.openHomeSettings() }
                        if(status==HomeState.Candidate) Choice("후보 해제") { ctx.setCandidate(false);refresh++ }
                    }
                }
                Choice("대시보드",icon=Icons.Rounded.SpaceDashboard) { s.goto(Page.Dash) }
            }
        }
    }
}
