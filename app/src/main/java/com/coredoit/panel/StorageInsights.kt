package com.coredoit.panel

import android.Manifest.permission
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import java.util.ArrayDeque

internal fun storageSize(bytes: Long): String = when {
    bytes < 0 -> "—"
    bytes >= 1_000_000_000 -> bytesGB(bytes)+" GB"
    bytes >= 1_000_000 -> decimal(bytes/1e6)+" MB"
    bytes >= 1000 -> decimal(bytes/1e3)+" KB"
    else -> "$bytes B"
}

// A missing or invalid length is not an empty file. Never add Download to
// media totals: a picture saved under Download can appear in both queries.
internal class SizeTally {
    var count=0
        private set
    var unknown=0
        private set
    var bytes=0L
        private set
    fun include(size: Long?) {
        count++
        if (size == null || size<0L || Long.MAX_VALUE-bytes<size) unknown++ else bytes+=size
    }
    fun label(): String {
        val sizes=if (unknown==count && count!=0) "크기 미상" else storageSize(bytes)
        return "$count"+"개  ·  "+sizes+if (unknown in 1 until count) " 외 "+unknown+"개 미상" else ""
    }
}

internal data class MediaAccess(val images: Boolean,val movies: Boolean,val audio: Boolean,val partial: Boolean) {
    val fullVisual get() = images && movies
    val any get() = images || movies || audio || partial
}
internal fun Context.mediaAccess(): MediaAccess {
    fun allowed(name: String) = checkSelfPermission(name)==PackageManager.PERMISSION_GRANTED
    if (Build.VERSION.SDK_INT<33) {
        val read=allowed(permission.READ_EXTERNAL_STORAGE)
        return MediaAccess(read,read,read,false)
    }
    return MediaAccess(allowed(permission.READ_MEDIA_IMAGES),allowed(permission.READ_MEDIA_VIDEO),
        allowed(permission.READ_MEDIA_AUDIO),
        Build.VERSION.SDK_INT>=34 && allowed(permission.READ_MEDIA_VISUAL_USER_SELECTED))
}

internal data class MediaReport(
    val access: MediaAccess, val rows: List<Pair<String,String>> = emptyList(), val checking: Boolean = false,
    val complete:Boolean=false
)

private suspend fun mediaReport(ctx: Context,access: MediaAccess): MediaReport {
    if (!access.any) return MediaReport(access)
    var complete=access.fullVisual && access.audio
    val data=mutableListOf<Pair<String,String>>()
    val volume=MediaStore.VOLUME_EXTERNAL_PRIMARY
    suspend fun category(label: String,uri: Uri,allowed: Boolean,download: Boolean=false) {
        if (!allowed) {
            data+=label to "접근 안 함"
            return
        }
        val tally=SizeTally()
        val value=try {
            val selection=if (download) MediaStore.MediaColumns.RELATIVE_PATH+" LIKE ?" else null
            val args=if (download) arrayOf("Download/%") else null
            ctx.contentResolver.query(uri,arrayOf(MediaStore.MediaColumns.SIZE),selection,args,null)?.use { rows ->
                while (rows.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    tally.include(if (rows.isNull(0)) null else rows.getLong(0))
                }
                if(tally.unknown>0) complete=false
                tally.label()
            } ?: run { complete=false;"조회 불가" }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            complete=false
            "조회 불가"
        }
        data+=label to value
    }
    category("사진",MediaStore.Images.Media.getContentUri(volume),access.images || access.partial)
    category("동영상",MediaStore.Video.Media.getContentUri(volume),access.movies || access.partial)
    category("오디오",MediaStore.Audio.Media.getContentUri(volume),access.audio)
    category("다운로드 내 항목",MediaStore.Files.getContentUri(volume),true,download=true)
    return MediaReport(access,data,complete=complete)
}

// Only query IDs, types and lengths under the tree explicitly selected in
// Android's local picker. No file content, persistent grants or writes.
private suspend fun sumTree(ctx: Context,tree: Uri): String {
    val visited=hashSetOf<String>()
    val dirs=ArrayDeque<String>()
    val tally=SizeTally()
    var skipped=0
    dirs.add(DocumentsContract.getTreeDocumentId(tree))
    val projection=arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_SIZE)
    while (dirs.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        val dir=dirs.removeFirst()
        if (!visited.add(dir)) continue
        if (visited.size>1000) return tally.label()+" · 일부만 집계"
        val children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,dir)
        try {
            ctx.contentResolver.query(children,projection,null,null,null)?.use { rows ->
                while (rows.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    if (tally.count>=100_000 || dirs.size>=1000) return tally.label()+" · 일부만 집계"
                    if (rows.getString(1)==DocumentsContract.Document.MIME_TYPE_DIR)
                        dirs.add(rows.getString(0))
                    else tally.include(if(rows.isNull(2)) null else rows.getLong(2))
                }
            } ?: run { skipped++ }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            skipped++
        }
    }
    if (skipped==visited.size) return "조회 불가"
    return tally.label()+if(skipped!=0) " · 일부 제외" else ""
}

@Composable private fun SelectedFolder() {
    val ctx=LocalContext.current
    var tree by remember { mutableStateOf<Uri?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode==Activity.RESULT_OK) {
            result=null
            tree=res.data?.data
        }
    }
    LaunchedEffect(tree) {
        val uri=tree ?: return@LaunchedEffect
        result=try {
            withContext(Dispatchers.IO) { withTimeout(20_000L) { sumTree(ctx,uri) } }
        } catch (_: TimeoutCancellationException) {
            "시간 초과 · 작은 하위 폴더를 선택하세요."
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            "이 폴더를 읽을 수 없습니다."
        }
        tree=null
    }
    Rule()
    Spacer(Modifier.height(10.dp))
    Txt("폴더별 크기",15,p.ink,weight=FontWeight.SemiBold)
    Txt("다운로드 폴더나 하위 폴더를 직접 선택하면 문서도 포함합니다. Android가 상위 폴더 선택을 제한할 수 있습니다.",13,p.muted,
        modifier=Modifier.padding(vertical=8.dp),lines=4)
    Choice(if (tree==null) "로컬 폴더 선택" else "계산 중 · 취소",icon=Icons.Rounded.Folder) {
        if (tree!=null) tree=null
        else try {
            picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .putExtra(Intent.EXTRA_LOCAL_ONLY,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (_: Exception) {
            ctx.toast("이 기기에서 폴더 선택기를 열 수 없습니다.")
        }
    }
    result?.let { Info("선택한 폴더",it,color=p.accent) }
}

@Composable internal fun StoragePanel(s: BoardState,modifier: Modifier) {
    val ctx=LocalContext.current
    val owner=LocalLifecycleOwner.current
    var refresh by remember { mutableIntStateOf(0) }
    var denied by remember { mutableStateOf(false) }
    val permissions=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        denied=it.values.none { granted -> granted }
        refresh++
    }
    val report by produceState(MediaReport(ctx.mediaAccess(),checking=true),owner,refresh) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val access=ctx.mediaAccess()
            value=MediaReport(access,checking=true)
            value=withContext(Dispatchers.IO) {
                val report=if(access.any)
                    ScanReads.media.get(access,refresh>0,cacheable=access.fullVisual && access.audio) { mediaReport(ctx,access) }
                else {
                    ScanReads.clearMedia()
                    mediaReport(ctx,access)
                }
                val current=ctx.mediaAccess()
                if(current==access) report
                else {
                    ScanReads.clearMedia()
                    MediaReport(current)
                }
            }
        }
    }
    val access=report.access
    val d=s.data
    Section("미디어별 용량",Icons.Rounded.Storage,modifier) {
        Info("사용 가능",if(d.storage>0) storageSize(d.free)+" / "+storageSize(d.storage) else "—")
        Usage(d.storagePercent,tint(purple))
        if(report.checking) Txt("크기 확인 중…",14,p.muted)
        else if (!access.any) Txt("이 요약은 미디어 크기만 확인합니다. 파일 분석에서 중복 비교를 직접 시작할 때만 내용을 읽습니다.",14,p.muted,lines=4)
        else {
            report.rows.forEach { (title,value) -> Info(title,value) }
            Txt("기본 저장소에서 접근 가능한 항목만 표시합니다. 다운로드는 위 분류와 겹치며, 문서 등은 누락될 수 있습니다.",13,p.muted,lines=4)
            if(access.partial && !access.fullVisual) Txt("선택한 사진·영상만 집계될 수 있습니다.",13,tint(orange),lines=2)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=10.dp),
            horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically) {
            if (Build.VERSION.SDK_INT<33) {
                if (!access.any) Choice("미디어 접근 허용",on=true) {
                    permissions.launch(arrayOf(permission.READ_EXTERNAL_STORAGE))
                }
            } else {
                if (!access.fullVisual) Choice(if(access.partial) "선택 변경" else "사진·영상 허용",on=true) {
                    permissions.launch(if(Build.VERSION.SDK_INT>=34)
                        arrayOf(permission.READ_MEDIA_IMAGES,permission.READ_MEDIA_VIDEO,permission.READ_MEDIA_VISUAL_USER_SELECTED)
                        else arrayOf(permission.READ_MEDIA_IMAGES,permission.READ_MEDIA_VIDEO))
                }
                if (!access.audio) Choice("오디오 허용") { permissions.launch(arrayOf(permission.READ_MEDIA_AUDIO)) }
            }
            if (access.any || denied) Choice("앱 권한 설정") {
                ctx.openAction(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",ctx.packageName,null)))
            }
            if (access.any) Key(Icons.Rounded.Refresh,"저장공간 다시 확인") { refresh++ }
        }
        if (denied && !access.any) Txt("접근하지 않아도 아래에서 선택한 폴더만 계산할 수 있습니다.",13,p.muted,lines=3)
        SelectedFolder()
    }
}
