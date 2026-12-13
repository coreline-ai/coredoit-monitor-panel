package com.coredoit.panel

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.SystemClock

/** Only collects the selected metrics; no app details, network payloads, disk log, or wakelock. */
internal class OverlaySampler(private val app: Context) {
    private val hardware by lazy { PerformanceReader() }
    private var previous: Reading? = null

    fun sample(fields: Set<OverlayField>): Reading {
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - (previous?.uptime ?: now)
        val ram = ActivityManager.MemoryInfo()
        if (OverlayField.Ram in fields) {
            app.getSystemService(ActivityManager::class.java)?.getMemoryInfo(ram)
        }
        val power = if (OverlayField.Level in fields || OverlayField.Temp in fields)
            app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) else null
        val charge = power?.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)?.takeIf { it>=0 }
        val full = power?.getIntExtra(BatteryManager.EXTRA_SCALE,0) ?: 0
        val temperature = power?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Int.MIN_VALUE)
            ?.takeIf { it in -400..1000 }?.div(10.0)
        val rx = if (OverlayField.Down in fields) TrafficStats.getTotalRxBytes() else -1L
        val tx = if (OverlayField.Up in fields) TrafficStats.getTotalTxBytes() else -1L
        val p = if (OverlayField.Cpu in fields || OverlayField.Gpu in fields) hardware.read() else Performance()
        return Reading(uptime=now,available=ram.availMem,total=ram.totalMem,perf=p,
            level=charge?.let { percent(it.toLong(),full.toLong()) },temp=temperature,
            rx=rx,tx=tx,down=rate(rx,previous?.rx ?: -1,elapsed),
            up=rate(tx,previous?.tx ?: -1,elapsed)).also { previous=it }
    }
}
