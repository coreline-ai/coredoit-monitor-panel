package com.coredoit.panel

import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val LARGE_FILE_BYTES = 100_000_000L
internal const val COMPARE_BYTES = 1_000_000_000L
internal const val COMPARE_FILES = 1500

internal enum class ReviewType(val label:String, val note:String) {
    Installer("설치 파일", "재설치에 필요한지 확인"),
    Archive("압축·디스크 이미지", "원본과 별도 백업 확인"),
    Temporary("임시 확장자", "미완료 촬영·다운로드일 수 있어 보존 권장")
}

internal data class SpaceEntry(val uri:String, val name:String, val folder:String, val bytes:Long) {
    val topFolder = folder.substringBefore('/')
    val review = when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "apk","xapk","apks","aab","apkm","deb","msi","dmg" -> ReviewType.Installer
        "zip","7z","rar","iso","tar","gz","tgz","bz2","xz" -> ReviewType.Archive
        "tmp","temp","part","crdownload","download" -> ReviewType.Temporary
        else -> null
    }
}

internal data class SpaceFolder(val name:String, val count:Int, val bytes:Long)
internal data class MatchPlan(val candidates:Int, val entries:List<SpaceEntry>) {
    val bytes = entries.sumOf { it.bytes }
}

// Include at least two members of each selected size. Never spend the entire
// budget on one large unmatched file; a smaller group may still fit.
internal fun planMatches(entries:List<SpaceEntry>, byteLimit:Long=COMPARE_BYTES,
                         fileLimit:Int=COMPARE_FILES):MatchPlan {
    val bySize=entries.distinctBy { it.uri }.filter { it.bytes>0 }.groupBy { it.bytes }
    val candidates=bySize.values.filter { it.size>=2 }.sortedByDescending { it.first().bytes }
    val queue=mutableListOf<SpaceEntry>()
    var remaining=byteLimit.coerceAtLeast(0)
    for(group in candidates) {
        if(queue.size+2>fileLimit) break
        val size=group.first().bytes
        val count=minOf(group.size.toLong(), (fileLimit-queue.size).toLong(), remaining/size).toInt()
        if(count<2) continue
        queue.addAll(group.take(count))
        remaining-=size*count
    }
    return MatchPlan(candidates.sumOf { it.size },queue)
}

internal class FileIndex(input:List<SpaceEntry>, val partial:Boolean=false) {
    private val files:List<SpaceEntry>
    val ignored:Int
    val bytes:Long
    init {
        val unique=input.distinctBy { it.uri }
        var sum=0L
        files=unique.filter {
            if(it.bytes<0 || it.bytes>Long.MAX_VALUE-sum) false
            else { sum+=it.bytes; true }
        }.sortedByDescending { it.bytes }
        ignored=unique.size-files.size
        bytes=sum
    }
    val count=files.size
    val folders=files.groupBy { it.topFolder }.map { (name,group) ->
        SpaceFolder(name,group.size,group.sumOf { it.bytes })
    }.sortedByDescending { it.bytes }
    val large=files.filter { it.bytes>=LARGE_FILE_BYTES }
    val review=files.filter { it.review!=null && it.bytes>0 }
    val plan=planMatches(files)
}

internal data class FileMatch(val members:List<SpaceEntry>) {
    val extraBytes=(members.size-1)*members.first().bytes
}
internal data class MatchResult(val groups:List<FileMatch>, val failed:Int) {
    val redundant=groups.sumOf { it.extraBytes }
}

// Unknown, changed or truncated streams cannot be evidence of duplication.
// Each digest is computed in RAM only. No hashes, URIs or names are persisted.
private fun digest(stream:InputStream, size:Long, buffer:ByteArray, onRead:(Int)->Unit):String? {
    val hash=MessageDigest.getInstance("SHA-256")
    var left=size
    while(left>0) {
        val n=stream.read(buffer,0,minOf(buffer.size.toLong(),left).toInt())
        if(n<=0) return null
        hash.update(buffer,0,n)
        left-=n
        onRead(n)
    }
    if(stream.read()!=-1) return null
    return hash.digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2,'0') }
}

internal suspend fun matchFiles(
    plan:MatchPlan,
    open:(SpaceEntry)->InputStream?,
    progress:(Int,Long)->Unit={ _,_-> }
):MatchResult {
    val context=currentCoroutineContext()
    val hashes=mutableMapOf<Pair<Long,String>,MutableList<SpaceEntry>>()
    val block=ByteArray(64*1024)
    var failed=0
    var read=0L
    for((i,file) in plan.entries.withIndex()) {
        context.ensureActive()
        val result=try {
            open(file)?.use { stream ->
                digest(stream,file.bytes,block) {
                    context.ensureActive()
                    read+=it
                    progress(i,read)
                }
            }
        } catch(e:CancellationException) {
            throw e
        } catch(_:Exception) {
            null
        }
        context.ensureActive()
        if(result==null) failed++ else hashes.getOrPut(file.bytes to result) { mutableListOf() }.add(file)
        progress(i+1,read)
    }
    val groups=hashes.values.filter { it.size>=2 }.map { FileMatch(it) }
        .sortedByDescending { it.extraBytes }
    return MatchResult(groups,failed)
}
