package com.coredoit.panel

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Process
import android.os.storage.StorageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal sealed interface AppSpaceView {
    object Pending : AppSpaceView
    object NoAccess : AppSpaceView
    object Failed : AppSpaceView
    data class Result(
        val rows: List<AppSpaceRow>,
        val at: Long,
        val skipped: Int,
        val historyAvailable: Boolean
    ) : AppSpaceView
}

internal fun canQueryApps(context: Context): Boolean {
    val ops = context.getSystemService(AppOpsManager::class.java)
    return ops.checkOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS,Process.myUid(),context.packageName
    ) == AppOpsManager.MODE_ALLOWED
}

private fun recentUse(context: Context, now: Long): Map<String,Long> {
    val usage = context.getSystemService(UsageStatsManager::class.java)
    val entries = usage.queryUsageStats(
        UsageStatsManager.INTERVAL_MONTHLY, now-APP_SPACE_WINDOW,now
    ).orEmpty()
    val last = mutableMapOf<String,Long>()
    for (entry in entries) {
        val at = entry.lastTimeUsed
        if (at in now-APP_SPACE_WINDOW..now && at > (last[entry.packageName] ?: 0L)) {
            last[entry.packageName] = at
        }
    }
    return last
}

// Intentionally query only what Android exposes. Non-launcher packages can
// use substantial storage on P11, so a launcher-only list would be inaccurate.
// This app must not request QUERY_ALL_PACKAGES to bypass package visibility.
@android.annotation.SuppressLint("QueryPermissionsNeeded")
@Suppress("DEPRECATION")
private fun visiblePackages(pm:android.content.pm.PackageManager)=pm.getInstalledPackages(0)

private suspend fun readAppSpace(context: Context,summaryOnly: Boolean): AppSpaceView {
    if (!canQueryApps(context)) return AppSpaceView.NoAccess
    val storage = context.getSystemService(StorageStatsManager::class.java)
    val pm = context.packageManager
    val now = System.currentTimeMillis()
    // Usage history can be unavailable even when StorageStats is readable.
    // The automatic scan needs neither past usage nor package labels.
    val last = if (summaryOnly) emptyMap() else try {
        recentUse(context,now)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyMap()
    }
    // Use only packages exposed by the OS for this user. Some visible packages
    // are not launcher activities; don't silently discard them.
    val apps = visiblePackages(pm).mapNotNull { pkg ->
        currentCoroutineContext().ensureActive()
        val info = pkg.applicationInfo ?: return@mapNotNull null
        val label = if (summaryOnly) "" else try {
            info.loadLabel(pm).toString().trim().ifBlank { pkg.packageName }
        } catch (_: RuntimeException) {
            pkg.packageName
        }
        val system = info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        SpacePackage(info.uid,pkg.packageName,label,system,pkg.firstInstallTime,last[pkg.packageName])
    }
    val owners = spaceOwners(apps,now)
    val rows = owners.mapNotNull { owner ->
        currentCoroutineContext().ensureActive()
        val stats = try {
            storage.queryStatsForUid(StorageManager.UUID_DEFAULT,owner.uid)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // An uninstalled app or an unreadable system UID must not turn
            // into a bogus zero-byte row or prevent reading other apps.
            return@mapNotNull null
        }
        val bytes = AppSpaceBytes.fromStats(stats.appBytes,stats.dataBytes,stats.cacheBytes)
            ?: return@mapNotNull null
        AppSpaceRow(owner,bytes)
    }
    if (!canQueryApps(context)) return AppSpaceView.NoAccess
    if (rows.isEmpty()) return AppSpaceView.Failed
    return AppSpaceView.Result(rows,now,owners.size-rows.size,rows.any { it.owner.lastUsed != null })
}

// Called on Dispatchers.IO only. No files, app content, settings or intents
// are read or written by this scan; results exist only in the current screen.
internal suspend fun queryAppSpace(context: Context,summaryOnly: Boolean=false): AppSpaceView = try {
    readAppSpace(context,summaryOnly)
} catch (e: CancellationException) {
    throw e
} catch (_: SecurityException) {
    AppSpaceView.NoAccess
} catch (_: Exception) {
    AppSpaceView.Failed
}
