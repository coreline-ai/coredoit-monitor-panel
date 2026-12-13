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
internal const val INDEX_METADATA_LIMIT = 12L * 1024 * 1024
internal const val FILE_DAY_MS=86_400_000L

internal enum class FileThreshold(val label:String,val bytes:Long) {
    Medium("100 MB",LARGE_FILE_BYTES), Half("500 MB",500_000_000L),
    One("1 GB",1_000_000_000L), Five("5 GB",5_000_000_000L)
}

// MediaStore dates are seconds; DocumentsProvider dates are milliseconds.
// Neither is an access time or a creation date. Reject missing and future metadata.
internal fun modifiedTime(raw:Long?,seconds:Boolean,now:Long):Long? {
    if(raw==null || raw<=0) return null
    val factor=if(seconds) 1000L else 1L
    return if(raw<=now/factor) raw*factor else null
}

// Budget for retained metadata, not an exact heap reading. Stop the provider
// walk before storing excessive rows; do not truncate identifiers or names.
internal fun metadataCost(uri:String,name:String,folder:String)=
    400L+2L*(uri.length.toLong()+name.length+folder.length)

internal class IndexBudget(private var remaining:Long=INDEX_METADATA_LIMIT) {
    var limited=false
        private set
    fun reserve(uri:String,name:String,folder:String):Boolean {
        val cost=metadataCost(uri,name,folder)
        if (limited || cost>remaining || uri.length>8192 || name.length>1024 || folder.length>4096) {
            limited=true
            return false
        }
        remaining-=cost
        return true
    }
}

internal enum class ReviewType(val label:String, val note:String) {
    Installer("설치 파일", "재설치에 필요한지 확인"),
    Archive("압축·디스크 이미지", "원본과 별도 백업 확인"),
    Temporary("임시 확장자", "미완료 촬영·다운로드일 수 있어 보존 권장")
}

internal data class SpaceEntry(val uri:String, val name:String, val folder:String, val bytes:Long,
                               val modifiedAt:Long?=null) {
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
                         fileLimit:Int=COMPARE_FILES):MatchPlan =
    matchSorted(entries.distinctBy { it.uri }.sortedByDescending { it.bytes },byteLimit,fileLimit)

// Scan the descending index once. No map or array per distinct byte count.
private fun matchSorted(files:List<SpaceEntry>,byteLimit:Long,fileLimit:Int):MatchPlan {
    val queue=mutableListOf<SpaceEntry>()
    var remaining=byteLimit.coerceAtLeast(0)
    var first=0
    var candidates=0
    while(first<files.size) {
        val size=files[first].bytes
        if(size<=0) break
        var end=first+1
        while(end<files.size && files[end].bytes==size) end++
        if(end-first>=2) {
            candidates+=end-first
            val count=minOf((end-first).toLong(),fileLimit.toLong()-queue.size,remaining/size).toInt()
            if(count>=2) {
                for(i in first until first+count) queue.add(files[i])
                remaining-=size*count
            }
        }
        first=end
    }
    return MatchPlan(candidates,queue)
}

internal class FileIndex(input:List<SpaceEntry>, partial:Boolean=false,val memoryLimited:Boolean=false) {
    val partial=partial || memoryLimited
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
    val estimatedBytes=files.sumOf { metadataCost(it.uri,it.name,it.folder) }
    val folders by lazy {
        val counts=mutableMapOf<String,LongArray>()
        files.forEach { file ->
            val bucket=counts.getOrPut(file.topFolder) { LongArray(2) }
            bucket[0]++
            bucket[1]+=file.bytes
        }
        counts.map { (name,sum) -> SpaceFolder(name,sum[0].toInt(),sum[1]) }.sortedByDescending { it.bytes }
    }
    val large=files.filter { it.bytes>=LARGE_FILE_BYTES }
    val review=files.filter { it.review!=null && it.bytes>0 }
    val plan by lazy { matchSorted(files,COMPARE_BYTES,COMPARE_FILES) }
    fun atLeast(threshold:FileThreshold) = large.takeWhile { it.bytes>=threshold.bytes }
    fun unchanged(days:Int,now:Long):List<SpaceEntry> {
        if(days<=0 || now<days*FILE_DAY_MS) return emptyList()
        val cutoff=now-days*FILE_DAY_MS
        return files.filter { file -> file.modifiedAt?.let { it in 1L..cutoff }==true }
    }
    fun unknownDates(now:Long)=files.count { file -> file.modifiedAt?.let { it in 1L..now }!=true }
}

internal data class FileMatch(val members:List<SpaceEntry>) {
    val extraBytes=(members.size-1)*members.first().bytes
    // An older modification timestamp is just a hint, not proof of origin.
    // Missing metadata or a tie must never silently favor the first item.
    fun earliestCandidate(now:Long):SpaceEntry? {
        if(members.size<2 || members.any { item -> item.modifiedAt?.let { it in 1L..now }!=true }) return null
        val first=members.minOf { requireNotNull(it.modifiedAt) }
        return members.singleOrNull { it.modifiedAt==first }
    }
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
