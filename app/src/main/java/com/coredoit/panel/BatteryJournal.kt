package com.coredoit.panel

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.BatteryManager.*
import android.os.Build
import android.os.SystemClock
import android.view.Display
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

internal data class BatteryFacts(
    val design: Int? = null, val reported: Int? = null,
    val cycles: Int? = null, val health: String? = null
)

internal data class BatteryReport(
    val facts: BatteryFacts = BatteryFacts(),
    val book: BatteryBook = BatteryBook(),
    val writeFailed: Boolean = false
)

// Local summaries only: never alter the existing Room schema. A process restart
// closes its last checkpoint rather than charging unobserved time to a session.
internal object BatteryCodec {
    fun encode(book: BatteryBook): String {
        val runs=JSONArray()
        for (r in listOfNotNull(book.active)+book.runs) {
            if (r.ms<1_000) continue
            runs.put(JSONArray(listOf(r.start,r.end,r.source,r.state,r.initial,r.level,r.ms,
                r.maHours,r.validMs,r.wh,r.powerMs,r.firstUah ?: -1L,r.lastUah ?: -1L,r.invalidStep,
                r.on.ms,r.on.drop,r.off.ms,r.off.drop,r.counterSteps)))
        }
        val fits=JSONArray()
        for (f in book.fits) fits.put(JSONArray(listOf(f.at,f.mah)))
        return JSONObject().put("runs",runs).put("fits",fits).toString()
    }
    fun decode(src: String, now: Long): BatteryBook {
        val obj=JSONObject(src)
        val records=obj.getJSONArray("runs")
        val runs=List(records.length()) { i ->
            val a=records.getJSONArray(i)
            BatteryRun(a.getLong(0),a.getLong(1),a.getString(2),a.getString(3),a.getInt(4),
                a.getInt(5),a.getLong(6),a.getDouble(7),a.getLong(8),a.getDouble(9),a.getLong(10),
                a.getLong(11).takeIf { it>=0 },a.getLong(12).takeIf { it>=0 },a.getBoolean(13),
                BatteryDrain(a.getLong(14),a.getInt(15)),BatteryDrain(a.getLong(16),a.getInt(17)),a.optInt(18,0))
        }
        val saved=obj.getJSONArray("fits")
        val fits=List(saved.length()) { i ->
            val a=saved.getJSONArray(i)
            BatteryFit(a.getLong(0),a.getInt(1))
        }
        return BatteryBook(runs=runs,fits=(runs.mapNotNull { it.fit() } + fits).sortedByDescending { it.at })
            .archive(now)
    }
}

object BatteryJournal {
    private val state=MutableStateFlow(BatteryReport())
    internal val reports=state.asStateFlow()
    private const val KEY="runs.v1"
    private var recording=false
    private var lastWrite=-1L
    private var lastProbe=-1L
    // KTX edit(commit=true) returns Unit. A failed disk write must remain visible.
    @android.annotation.SuppressLint("UseKtx")
    private fun commitJournal(app:Context, payload:String?):Boolean {
        val editor=prefs(app).edit()
        if (payload==null) editor.remove(KEY) else editor.putString(KEY,payload)
        return editor.commit()
    }

    private fun prefs(app: Context)=app.getSharedPreferences("battery-insights",Context.MODE_PRIVATE)

    private fun probe(intent: Intent): BatteryFacts {
        fun node(name: String): Long? {
            for (base in listOf("bms","battery")) {
                val value=runCatching {
                    File("/sys/class/power_supply/$base/$name").bufferedReader(bufferSize=128).use {
                        it.readLine()?.trim()?.toLongOrNull()
                    }
                }.getOrNull()
                if (value!=null) return value
            }
            return null
        }
        fun capacity(name: String) = node(name)?.takeIf { it in 300_000L..50_000_000L }
            ?.let { (it/1000.0).roundToInt() }
        val apiCycles=if (Build.VERSION.SDK_INT>=34) intent.getIntExtra(EXTRA_CYCLE_COUNT,-1) else -1
        val cycles=apiCycles.takeIf { it>=0 } ?: node("cycle_count")?.takeIf { it in 0L..100_000L }?.toInt()
        val health=when(intent.getIntExtra(EXTRA_HEALTH,-1)) {
            BATTERY_HEALTH_GOOD -> "정상"
            BATTERY_HEALTH_OVERHEAT -> "과열"
            BATTERY_HEALTH_COLD -> "저온"
            BATTERY_HEALTH_OVER_VOLTAGE -> "과전압"
            BATTERY_HEALTH_DEAD -> "기능 저하"
            BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "오류"
            else -> null
        }
        return BatteryFacts(capacity("charge_full_design"),capacity("charge_full"),cycles,health)
    }

    @Synchronized fun clear(app: Context) {
        recording=false
        lastWrite=-1L
        val removed=runCatching { commitJournal(app,null) }.getOrDefault(false)
        state.value=BatteryReport(facts=state.value.facts,writeFailed=!removed)
    }

    /** Called only from worker threads. No wake lock and no collection service of its own. */
    fun sampleBackground(app: Context,save: Boolean) = update(app,null,save)
    internal fun sampleBackground(app: Context, save: Boolean, reading: Intent) =
        update(app,null,save,reading)
    fun sample(app: Context,next: Reading,save: Boolean) = update(app,next,save)

    @Synchronized private fun update(app: Context,next: Reading?,save: Boolean,reading:Intent?=null) {
        val now=next?.time ?: System.currentTimeMillis()
        val tick=next?.uptime ?: SystemClock.elapsedRealtime()
        var report=state.value
        if (!save) {
            // Do not retain a partial session, write any samples or show hidden records.
            recording=false
            lastWrite=-1L
            report=BatteryReport(facts=report.facts)
            state.value=report
            if (lastProbe>=0 && tick-lastProbe in 0L until MINUTE) return
        }
        val intent=reading ?: runCatching { app.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }
            .getOrNull() ?: return
        if (lastProbe<0 || tick-lastProbe !in 0L until MINUTE) {
            report=report.copy(facts=probe(intent))
            lastProbe=tick
            state.value=report
        }
        if (!save) return
        val scale=intent.getIntExtra(EXTRA_SCALE,-1)
        val level=next?.level ?: intent.getIntExtra(EXTRA_LEVEL,-1).takeIf { it in 0..scale }?.let {
            percent(it.toLong(),scale.toLong())
        } ?: return
        val source=when(intent.getIntExtra(EXTRA_PLUGGED,-1)) {
            -1 -> return
            0 -> "배터리"
            BATTERY_PLUGGED_USB -> "USB"
            BATTERY_PLUGGED_AC -> "AC"
            BATTERY_PLUGGED_WIRELESS -> "무선"
            else -> "외부 전원"
        }
        val phase=when {
            source=="배터리" -> "방전"
            intent.getIntExtra(EXTRA_STATUS,-1)==BATTERY_STATUS_CHARGING -> "충전"
            intent.getIntExtra(EXTRA_STATUS,-1)==BATTERY_STATUS_FULL -> "완충"
            else -> "연결"
        }
        val bm=app.getSystemService(BatteryManager::class.java)
        fun property(id: Int)=runCatching { bm.getIntProperty(id) }.getOrNull()
            ?.takeUnless { it==Int.MIN_VALUE }
        val ma=next?.current ?: property(BATTERY_PROPERTY_CURRENT_NOW)?.let { (it / 1000.0).roundToInt() }
        val voltage=next?.voltage ?: intent.getIntExtra(EXTRA_VOLTAGE,-1)
        val display=runCatching {
            app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.state
        }.getOrNull()
        val screen=when(display) {
            Display.STATE_ON -> true
            Display.STATE_OFF -> false
            else -> null
        }
        val point=BatteryPoint(now,tick,source,phase,level,ma?.takeIf { it in -30_000..30_000 && it!=0 },
            voltage.takeIf { it in 1_000..30_000 },
            property(BATTERY_PROPERTY_CHARGE_COUNTER)?.toLong()?.takeIf { it in 0L..50_000_000L },screen)
        if (!recording) {
            // An unreadable checkpoint must never be replaced with an empty book.
            val book=runCatching {
                prefs(app).getString(KEY,null)?.let { BatteryCodec.decode(it,now) } ?: BatteryBook()
            }.getOrElse {
                state.value=report.copy(writeFailed=true)
                return
            }
            report=report.copy(book=book)
            recording=true
        }
        // A delayed foreground reading can arrive after a service sample.
        // Ignore it rather than splitting the active run or moving it backwards.
        if (tick <= (report.book.previous?.tick ?: -1L)) return
        val book=report.book.withPoint(point)
        if (book===report.book) return
        Metering.accepted(point,fromService=next==null)
        var failed=report.writeFailed
        if (lastWrite<0 || tick-lastWrite>=MINUTE || book.active?.ms==0L) {
            failed=!runCatching { commitJournal(app,BatteryCodec.encode(book)) }
                .getOrDefault(false)
            lastWrite=tick
        }
        state.value=BatteryReport(report.facts,book,failed)
    }
}
