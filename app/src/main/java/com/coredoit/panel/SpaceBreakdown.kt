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

internal data class ReviewLine(val name:String,val kind:String,val size:Long,val help:String)

// Distinct review buckets, not a "free this much" calculator. App data may
// contain media, so never sum across the package and file lists.
internal fun spaceSuggestions(rows:List<AppSpaceRow>, index:FileIndex?):List<ReviewLine> = buildList {
    for (line in rows.distinctBy { it.owner.uid }) {
        if (!line.reviewable) continue
        val name=line.owner.name
        val sizes=line.bytes
        if (sizes.cache>=LARGE_FILE_BYTES)
            add(ReviewLine(name,"캐시",sizes.cache,"다시 만들어질 수 있음"))
        if (sizes.userData>=1_000_000_000L)
            add(ReviewLine(name,"앱 데이터",sizes.userData,"앱에서 오프라인 콘텐츠·백업 확인"))
    }
    if (index!=null) {
        for ((type,files) in index.review.groupBy { it.review }) {
            if (type!=null) add(ReviewLine(type.label,"파일 "+files.size+"개",files.sumOf { it.bytes },type.note))
        }
        val public=setOf("DCIM","Download","Movies","Music","Pictures","Podcasts","Documents")
        val large=index.large.filter { it.review==null }.groupBy {
            if(it.topFolder in public) it.topFolder else "기타 폴더"
        }
        for ((folder,files) in large) {
            add(ReviewLine(folder,"대용량 "+files.size+"개",files.sumOf { it.bytes },"100 MB 이상 · 원본과 백업 확인"))
        }
    }
}.sortedByDescending { it.size }
