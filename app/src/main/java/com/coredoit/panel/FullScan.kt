package com.coredoit.panel

import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal enum class ScanStatus { COMPLETE, PARTIAL, BLOCKED, FAILED }
internal data class ScanStep(val title:String, val summary:String, val status:ScanStatus)
internal const val SCAN_STEP_COUNT=6

private const val STORAGE="저장공간 구성"
private const val APPS="앱별 용량"
private const val USAGE="앱 사용 시간"
private const val FILES="파일 색인"
private const val MEDIA="미디어 색인"
private const val REVIEW="정리 제안"

// Only counts, sizes and coarse status leave the worker. The index, package
// list and usage events do not enter UI state, logs or persistent storage.
private data class SectionResult(val step:ScanStep, val suggestions:Int?=null, val media:ScanStep?=null)

private suspend fun probe(title:String,query:suspend ()->SectionResult):SectionResult {
    fun missing(note:String,status:ScanStatus=ScanStatus.FAILED)=SectionResult(ScanStep(title,note,status))
    return try {
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(30_000L) { query() } ?: missing("조회 시간 초과")
        }
    } catch (e:CancellationException) {
        throw e
    } catch (_:SecurityException) {
        missing("접근 권한 확인 필요",ScanStatus.BLOCKED)
    } catch (_:Exception) {
        missing("기기에서 통계를 읽을 수 없음")
    }
}

private suspend fun storageStep(ctx:Context):ScanStep {
    val access=canQueryApps(ctx)
    val slice=if(access) cachedPartition(ctx,refresh=true).slice else null
    if(slice!=null) {
        return ScanStep(STORAGE,"사용 ${storageSize(slice.total-slice.free)} · 여유 ${storageSize(slice.free)}",
            ScanStatus.COMPLETE)
    }
    val fs=StatFs(ctx.filesDir.absolutePath)
    val note=if(access) "세부 통계 없음" else "세부 통계에 사용 정보 접근 필요"
    return ScanStep(STORAGE,"여유 ${storageSize(fs.availableBytes)} · $note",ScanStatus.PARTIAL)
}

private fun appResult(view:AppSpaceView):SectionResult = when(view) {
    AppSpaceView.NoAccess -> SectionResult(ScanStep(APPS,"사용 정보 접근 필요",ScanStatus.BLOCKED))
    is AppSpaceView.Result -> {
        val tally=SizeTally()
        view.rows.forEach { tally.include(it.bytes.total) }
        val skipped=view.skipped+tally.unknown
        val note=if(skipped>0) " · ${skipped}개 제외" else ""
        val step=ScanStep(APPS,"${tally.count-tally.unknown}개 그룹 · ${storageSize(tally.bytes)}$note",
            if(skipped>0) ScanStatus.PARTIAL else ScanStatus.COMPLETE)
        SectionResult(step,spaceSuggestions(view.rows,null).size)
    }
    else -> SectionResult(ScanStep(APPS,"앱 용량 조회 불가",ScanStatus.FAILED))
}

private fun usageStep(view:UsageView):ScanStep = when(view) {
    UsageView.Denied -> ScanStep(USAGE,"사용 정보 접근 필요",ScanStatus.BLOCKED)
    is UsageView.Stats -> {
        val ms=view.entries.sumOf { it.ms }
        val time=if(ms<MINUTE) "${ms/1000}초" else duration(ms)
        val summary=if(view.entries.isEmpty()) "오늘 확인된 사용 기록 없음"
            else "오늘 ${view.entries.size}개 앱 · 전면 합계 약 $time"
        ScanStep(USAGE,summary,ScanStatus.COMPLETE)
    }
    else -> ScanStep(USAGE,"사용 기록 조회 불가",ScanStatus.FAILED)
}

private fun mediaStep(totals:IndexedMedia?,access:MediaAccess,limited:Boolean):ScanStep {
    if(totals==null) return ScanStep(MEDIA,"분류 정보 없음",ScanStatus.FAILED)
    val fields=buildList {
        if(access.images || access.partial) add("사진" to totals.images)
        if(access.movies || access.partial) add("영상" to totals.videos)
        if(access.audio) add("오디오" to totals.audio)
    }
    var incomplete=limited
    val summary=fields.joinToString(" · ") { (label,tally) ->
        if(tally.unknown>0) incomplete=true
        val size=when {
            tally.count==0 -> "없음"
            tally.unknown==tally.count -> "미상"
            else -> storageSize(tally.bytes)
        }
        "$label $size"
    }
    return ScanStep(MEDIA,summary,if(incomplete) ScanStatus.PARTIAL else ScanStatus.COMPLETE)
}

private fun fileResult(access:MediaAccess,read:SpaceRead):SectionResult {
    if(!access.any) return SectionResult(ScanStep(FILES,"미디어 접근 필요",ScanStatus.BLOCKED))
    val index=read.index ?: return SectionResult(ScanStep(FILES,"색인 조회 불가",ScanStatus.FAILED))
    val limited=index.partial || !access.fullVisual || !access.audio
    val note=when {
        index.partial -> " · 일부 색인"
        !access.fullVisual || !access.audio -> " · 일부 허용"
        index.ignored>0 -> " · 크기 미상 ${index.ignored}개 제외"
        else -> ""
    }
    val step=ScanStep(FILES,"${index.count}개 · ${storageSize(index.bytes)}$note",
        if(limited || index.ignored>0) ScanStatus.PARTIAL else ScanStatus.COMPLETE)
    return SectionResult(step,spaceSuggestions(emptyList(),index).size,mediaStep(read.media,access,limited))
}

private fun reviewStep(apps:SectionResult,files:SectionResult):ScanStep {
    val sources=listOf(apps,files)
    if(sources.all { it.suggestions==null }) {
        return if(sources.all { it.step.status==ScanStatus.BLOCKED })
            ScanStep(REVIEW,"앱 또는 미디어 접근 필요",ScanStatus.BLOCKED)
        else ScanStep(REVIEW,"검토할 통계를 읽을 수 없음",ScanStatus.FAILED)
    }
    // App and file sizes may overlap. Count suggestion rows, never sum bytes.
    val parts=buildList {
        apps.suggestions?.let { add("앱 $it") }
        files.suggestions?.let { add("파일 $it") }
    }
    val status=if(sources.all { it.step.status==ScanStatus.COMPLETE }) ScanStatus.COMPLETE else ScanStatus.PARTIAL
    return ScanStep(REVIEW,"검토 항목 · "+parts.joinToString(" · ") { "${it}건" },status)
}

// Sequential, bounded queries. The file and media summaries share one
// MediaStore pass. Emit on the caller's dispatcher, outside all query catches.
internal suspend fun scanSections(
    storage:suspend ()->ScanStep,
    apps:suspend ()->AppSpaceView,
    usage:suspend ()->UsageView,
    files:suspend ()->Pair<MediaAccess,SpaceRead>,
    onStep:suspend (ScanStep)->Unit
) {
    suspend fun emit(step:ScanStep) {
        currentCoroutineContext().ensureActive()
        onStep(step)
    }
    emit(probe(STORAGE) { SectionResult(storage()) }.step)
    val appSummary=probe(APPS) { appResult(apps()) }
    emit(appSummary.step)
    emit(probe(USAGE) { SectionResult(usageStep(usage())) }.step)
    val fileSummary=probe(FILES) {
        val (access,read)=files()
        fileResult(access,read)
    }
    emit(fileSummary.step)
    emit(fileSummary.media ?: fileSummary.step.copy(title=MEDIA))
    emit(reviewStep(appSummary,fileSummary))
}

internal suspend fun runFullScan(context:Context,onStep:suspend (ScanStep)->Unit) {
    val ctx=context.applicationContext
    // A complete pass always refreshes its providers. It can join a pending
    // read, but never reuses a result from a previous pass.
    var measured:AppSpaceView.Result?=null
    scanSections(
        storage={ storageStep(ctx) },
        apps={ queryAppSpace(ctx,summaryOnly=true,refresh=true).also { measured=it as? AppSpaceView.Result } },
        usage={
            val result=queryUsage(ctx,days=1,includeLabels=false,refresh=true)
            if(canQueryApps(ctx)) result else UsageView.Denied
        },
        files={
            val access=ctx.mediaAccess()
            val result=if(access.any) cachedSpace(ctx,null,refresh=true) else SpaceRead()
            if(ctx.mediaAccess()!=access) throw SecurityException()
            access to result
        },
        onStep=onStep
    )
    // Do not write a daily sample for cancelled passes. A history failure
    // must not turn six usable on-screen rows into a failed analysis.
    withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        try {
            val rows=measured?.takeIf { canQueryApps(ctx) }
            captureStorageDay(ctx,rows?.rows,rows?.skipped==0)
        } catch(e:CancellationException) {
            throw e
        } catch(_:Exception) {
            ScanReads.gate.failure()
        }
    }
}
