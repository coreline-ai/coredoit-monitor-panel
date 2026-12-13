package com.coredoit.panel

import android.content.Context
import androidx.core.content.edit
import android.content.SharedPreferences
import kotlin.math.roundToInt

internal enum class OverlayField(val label: String) {
    Cpu("CPU"), Gpu("GPU"), Ram("RAM"), Level("배터리"), Temp("배터리 온도"), Down("다운로드"), Up("업로드")
}

internal data class OverlayConfig(
    val fields: Set<OverlayField> = OverlayField.entries.toSet() - OverlayField.Up,
    val opacity: Int = 90,
    val font: Int = 14,
    val interval: Int = 2
) {
    fun toggle(field: OverlayField): OverlayConfig = when {
        field !in fields -> copy(fields = fields + field)
        fields.size == 1 -> this
        else -> copy(fields = fields - field)
    }

    // A locked (non-touchable) overlay must not block touches to the app below.
    fun alpha(locked: Boolean, maxTouchOpacity: Float): Float {
        val selected = opacity.coerceIn(40,100) / 100f
        return if (locked) selected.coerceAtMost(maxTouchOpacity.coerceIn(0f,.78f)) else selected
    }

    fun save(prefs: SharedPreferences) {
        prefs.edit {
            putStringSet("fields",fields.map { it.name }.toSet())
            .putInt("opacity",opacity).putInt("font",font).putInt("interval",interval)
        }
    }
    companion object {
        fun load(prefs: SharedPreferences): OverlayConfig {
            val names = prefs.getStringSet("fields",null)
            val selected = OverlayField.entries.filter { it.name in names.orEmpty() }.toSet()
            return OverlayConfig(
                selected.ifEmpty { OverlayConfig().fields },
                prefs.getInt("opacity",90).coerceIn(40,100),
                prefs.getInt("font",14).coerceIn(12,18),
                prefs.getInt("interval",2).takeIf { it in setOf(1,2,5,10) } ?: 2
            )
        }
    }
}

internal fun Context.overlayPrefs(): SharedPreferences =
    getSharedPreferences("floating_display", Context.MODE_PRIVATE)

internal data class OverlayPosition(val horizontal: Float = .95f, val vertical: Float = .16f) {
    fun x(room: Int) = (room.coerceAtLeast(0) * horizontal.coerceIn(0f,1f)).roundToInt()
    fun y(room: Int) = (room.coerceAtLeast(0) * vertical.coerceIn(0f,1f)).roundToInt()
    companion object {
        fun from(x: Int, y: Int, roomX: Int, roomY: Int) = OverlayPosition(
            x.coerceIn(0,roomX.coerceAtLeast(0)).toFloat() / roomX.coerceAtLeast(1),
            y.coerceIn(0,roomY.coerceAtLeast(0)).toFloat() / roomY.coerceAtLeast(1)
        )
    }
}

internal fun overlayValue(field: OverlayField, data: Reading): String {
    val perf = data.perf
    fun pct(n: Int?) = n?.let { "$it%" } ?: "—"
    fun hz(n: Int?) = n?.let { "$it MHz" } ?: "—"
    return when (field) {
        OverlayField.Cpu -> if (perf.idleSupported) perf.cpuLoad?.let { "≈$it%" } ?: "—" else hz(perf.cpuMHz)
        OverlayField.Gpu -> if (perf.gpuLoadSupported) pct(perf.gpuLoad) else hz(perf.gpuMHz)
        OverlayField.Ram -> pct(data.ramPercent)
        OverlayField.Level -> pct(data.level)
        OverlayField.Temp -> data.temp?.let { decimal(it)+"°C" } ?: "—"
        OverlayField.Down -> speed(data.down)
        OverlayField.Up -> speed(data.up)
    }
}
