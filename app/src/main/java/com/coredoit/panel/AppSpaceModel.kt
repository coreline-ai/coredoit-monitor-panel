package com.coredoit.panel

internal const val APP_SPACE_DAY = 86_400_000L
internal const val APP_SPACE_WINDOW = 180 * APP_SPACE_DAY

internal data class SpacePackage(
    val uid: Int,
    val id: String,
    val label: String,
    val system: Boolean,
    val installedAt: Long,
    val lastUsed: Long?
)

internal data class AppSpaceOwner(val packages: List<SpacePackage>, val lastUsed: Long?) {
    val uid = packages.first().uid
    val system = packages.any { it.system }
    val shared = packages.size > 1
    val name = packages.first().label + if (shared) " 외 ${packages.size-1}개" else ""
}

// StorageStats already aggregates shared UIDs. Querying once for each package
// and adding the results would inflate the total and misattribute shared data.
internal fun spaceOwners(apps: List<SpacePackage>, now: Long): List<AppSpaceOwner> =
    apps.groupBy { it.uid }.values.map { group ->
        val members = group.distinctBy { it.id }.sortedBy { it.id }
        val last = members.mapNotNull { app ->
            // Monthly buckets can begin before the requested window, and a
            // package name can be reused after an uninstall/reinstall.
            app.lastUsed?.takeIf { it > 0 && it in maxOf(now-APP_SPACE_WINDOW,app.installedAt)..now }
        }.maxOrNull()
        AppSpaceOwner(members,last)
    }

internal data class AppSpaceBytes(val code: Long, val userData: Long, val cache: Long) {
    val total = code + userData + cache

    companion object {
        // Android reports cache as a subset of dataBytes, not an extra amount.
        fun fromStats(code: Long, data: Long, cache: Long): AppSpaceBytes? {
            if (code < 0L || cache < 0L || cache > data || Long.MAX_VALUE - code < data) return null
            return AppSpaceBytes(code,data-cache,cache)
        }
    }
}

internal data class AppSpaceRow(val owner: AppSpaceOwner,val bytes: AppSpaceBytes) {
    val reviewable get() = !owner.system && !owner.shared
}

internal enum class AppSpaceOrder(val title: String) {
    Total("전체 용량순"), Data("데이터순"), Cache("캐시순"), Recent("최근 사용순"),
    Heavy("캐시 100MB+"), Idle("30일 이상")
}

internal fun orderAppSpace(
    rows: List<AppSpaceRow>, order: AppSpaceOrder, now: Long
): List<AppSpaceRow> {
    val selected = when (order) {
        AppSpaceOrder.Heavy -> rows.filter { it.reviewable && it.bytes.cache >= 100_000_000L }
        AppSpaceOrder.Idle -> rows.filter {
            // No event is not evidence of inactivity.
            it.reviewable && it.owner.lastUsed?.let { last -> now-last >= 30*APP_SPACE_DAY } == true
        }
        else -> rows
    }
    return selected.sortedWith(compareByDescending<AppSpaceRow> {
        when (order) {
            AppSpaceOrder.Cache, AppSpaceOrder.Heavy -> it.bytes.cache
            AppSpaceOrder.Data -> it.bytes.userData
            AppSpaceOrder.Recent -> it.owner.lastUsed ?: -1L
            else -> it.bytes.total
        }
    }.thenByDescending { it.bytes.total }.thenBy { it.owner.uid })
}
