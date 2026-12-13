package com.coredoit.panel

/** All values here describe the same default volume. Never add MediaStore,
 * package size totals or recoverable cache estimates to this partition. */
internal data class SpaceSlice(
    val total: Long, val free: Long, val sharedApps: Long, val sharedFiles: Long,
    val privateAndOther: Long, val reserved: Long
)

internal fun partitionSpace(total:Long,available:Long,free:Long,external:Long,app:Long):SpaceSlice? {
    if (total<=0 || free !in 0..total || available !in 0..free ||
        external !in 0..(total-free) || app !in 0..external) return null
    return SpaceSlice(total,available,app,external-app,total-free-external,free-available)
}

internal enum class ReviewGrade(val title:String) {
    Cache("재생성 가능"), Check("필요 여부 확인"), Backup("백업 우선"), Keep("보존 권장")
}

internal data class ReviewLine(val name:String,val kind:String,val size:Long,val help:String,
                               val grade:ReviewGrade,val packageName:String?=null)

// Distinct review buckets, not a "free this much" calculator. App data may
// contain media, so never sum across the package and file lists.
internal fun spaceSuggestions(rows:List<AppSpaceRow>, index:FileIndex?):List<ReviewLine> = buildList {
    for (line in rows.distinctBy { it.owner.uid }) {
        if (!line.reviewable) continue
        val name=line.owner.name
        val sizes=line.bytes
        val id=line.owner.packages.single().id
        if (sizes.cache>=LARGE_FILE_BYTES)
            add(ReviewLine(name,"캐시",sizes.cache,"재다운로드가 필요할 수 있음",ReviewGrade.Cache,id))
        if (sizes.userData>=1_000_000_000L)
            add(ReviewLine(name,"앱 데이터",sizes.userData,"앱에서 오프라인 콘텐츠·계정 동기화 확인",ReviewGrade.Backup,id))
    }
    if (index!=null) {
        for ((type,files) in index.review.groupBy { it.review }) {
            val grade=when(type) {
                ReviewType.Installer -> ReviewGrade.Check
                ReviewType.Archive -> ReviewGrade.Backup
                ReviewType.Temporary -> ReviewGrade.Keep
                null -> continue
            }
            add(ReviewLine(type.label,"파일 "+files.size+"개",files.sumOf { it.bytes },type.note,grade))
        }
        val public=setOf("DCIM","Download","Movies","Music","Pictures","Podcasts","Documents")
        val large=index.large.filter { it.review==null }.groupBy {
            if(it.topFolder in public) it.topFolder else "기타 폴더"
        }
        for ((folder,files) in large) {
            add(ReviewLine(folder,"대용량 "+files.size+"개",files.sumOf { it.bytes },"100 MB 이상 · 원본과 백업 확인",ReviewGrade.Backup))
        }
    }
}.sortedByDescending { it.size }

// Normalized coordinates; only non-overlapping partitions of one volume enter
// this layout. Indexed files and app totals must never be extra rectangles.
internal data class VolumeCell(val index:Int,val x:Double,val y:Double,val width:Double,val height:Double)

internal fun volumeMap(bytes:List<Long>,aspect:Double):List<VolumeCell> {
    if(!aspect.isFinite() || aspect<=0 || bytes.any { it<0 }) return emptyList()
    val result=mutableListOf<VolumeCell>()
    val ids=bytes.indices.filter { bytes[it]>0L }.sortedByDescending { bytes[it] }
    fun split(start:Int,end:Int,x:Double,y:Double,w:Double,h:Double) {
        if(end-start==1) {
            result.add(VolumeCell(ids[start],x,y,w,h))
            return
        }
        val total=(start until end).sumOf { bytes[ids[it]].toDouble() }
        var left=bytes[ids[start]].toDouble()
        var boundary=start+1
        while(boundary<end-1) {
            val next=left+bytes[ids[boundary]]
            if(kotlin.math.abs(next-total/2)>=kotlin.math.abs(left-total/2)) break
            left=next
            boundary++
        }
        if(w*aspect>=h) {
            val cut=w*(left/total)
            split(start,boundary,x,y,cut,h)
            split(boundary,end,x+cut,y,w-cut,h)
        } else {
            val cut=h*(left/total)
            split(start,boundary,x,y,w,cut)
            split(boundary,end,x,y+cut,w,h-cut)
        }
    }
    if(ids.isNotEmpty()) split(0,ids.size,0.0,0.0,1.0,1.0)
    return result
}
