package com.coredoit.panel

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The only requested admin policy is force-lock. No background listener,
// accessibility service or global touch recording.
class ScreenLockAdmin : DeviceAdminReceiver()

class ScreenLock(private val activity: MainActivity) {
    private val policy = activity.getSystemService(DevicePolicyManager::class.java)
    private val component = ComponentName(activity,ScreenLockAdmin::class.java)
    var active by mutableStateOf(false)
        private set
    private var removing = false

    // Android, not an app preference or a layout import, owns this switch.
    fun refresh() {
        active = runCatching { policy?.isAdminActive(component) == true }.getOrDefault(false)
    }

    fun setEnabled(enable: Boolean) {
        if (removing) return
        refresh()
        if (active == enable) return
        if (policy == null) {
            activity.toast("이 기기는 화면 잠금 권한을 지원하지 않습니다.")
            return
        }
        if (enable) {
            activity.openAction(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    activity.getString(R.string.lock_admin_description)))
            return
        }
        // Deactivation can take a moment. Do not claim success until Android confirms.
        if (runCatching { policy.removeActiveAdmin(component) }.isFailure) {
            activity.toast(activity.getString(R.string.lock_disable,activity.getString(R.string.app_name)))
            return
        }
        removing = true
        activity.lifecycleScope.launch {
            try {
                repeat(15) {
                    delay(200)
                    refresh()
                    if (!active) return@launch
                }
                activity.toast("Android 설정에서 화면 잠금 권한을 확인하세요.")
            } finally {
                removing = false
            }
        }
    }

    fun onHeaderDoubleTap() {
        if (removing || !activity.hasWindowFocus()) return
        refresh()
        if (!active) return
        try {
            policy?.lockNow()
        } catch (_: SecurityException) {
            refresh()
            activity.toast("화면 잠금 권한을 확인하세요.")
        }
    }
}
