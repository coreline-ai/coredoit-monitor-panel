package com.coredoit.panel

import android.content.*
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.*
import androidx.core.content.edit
import androidx.lifecycle.*
import androidx.room.Room
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class MainActivity: ComponentActivity() {
    private val model by lazy { ViewModelProvider(this)[PanelModel::class.java] }

    val screenLock by lazy { ScreenLock(this) }

    val musicEvent=mutableIntStateOf(0)
    val homeEvent = mutableIntStateOf(0)
    var lastTouch = android.os.SystemClock.elapsedRealtime()
        private set

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastTouch=android.os.SystemClock.elapsedRealtime()
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if(intent.action=="com.coredoit.panel.MUSIC") musicEvent.intValue++
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homeEvent.intValue++
    }
    override fun onResume() {
        super.onResume()
        lastTouch=android.os.SystemClock.elapsedRealtime()
        screenLock.refresh()
        WatchContinuity.refresh(this)
    }
    override fun onPause() {
        invalidateScanCache()
        super.onPause()
    }
    override fun onTrimMemory(level:Int) {
        if(level>=ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) invalidateScanCache()
        super.onTrimMemory(level)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if(savedInstanceState==null && intent.action=="com.coredoit.panel.MUSIC") musicEvent.intValue++
        // Keep the native controls visible. Insets are applied once at the root.
        WindowCompat.getInsetsController(window,window.decorView).show(WindowInsetsCompat.Type.systemBars())
        if (savedInstanceState==null && intent.hasCategory(Intent.CATEGORY_HOME)) homeEvent.intValue++
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) { model.scans.foreground() }
        }
        setContent { Panel(model) }
    }
    // Optional read-only snapshot of the in-memory window, not a monitoring
    // service. Only counts; no file, log or app identifiers are recorded.
    override fun dump(prefix: String, fd: java.io.FileDescriptor?, writer: java.io.PrintWriter, args: Array<out String>?) {
        super.dump(prefix,fd,writer,args)
        writer.println(prefix + model.scans.report.value.diagnostic())
        writer.println(prefix + Sampling.diagnostic())
        val data = model.live.value
        val valid = data.series.filter {
            it.perf.cpuLoad != null && (it.perf.gpuMHz != null || it.perf.gpuLoad != null)
        }
        val battery = valid.filter { it.onBattery }
        val loads = battery.mapNotNull { it.perf.cpuLoad }
        val config = model.options.value
        val effectiveInterval = intervalFor(config?.interval ?: 2,config?.rules?.saver==true,data.now.level,data.now.plugged)
        val longestRun = longestBatteryRunMs(data.series.map {
            it.uptime to (it.onBattery && it.perf.cpuLoad!=null && (it.perf.gpuMHz!=null || it.perf.gpuLoad!=null))
        },effectiveInterval)
        val run=data.unplugged
        writer.println(prefix + "CoredoitUnplugged valid=" + run.valid + " longestMs=" + run.longestMs +
            " gaps=" + run.breaks + " connectedAgain=" + run.connectedAgain +
            " cpuRange=" + run.minCpu + ".." + run.maxCpu)
        val last = data.now.perf
        writer.println(prefix + "CoredoitPanelPerf samples=" + valid.size + " onBattery=" + battery.size +
            " batterySpanMs=" + longestRun + " batteryCpuRange=" + loads.minOrNull() + ".." + loads.maxOrNull() +
            " cpu=" + last.cpuLoad + " cores=" + last.measured.size + " gpuMHz=" + last.gpuMHz)
    }

    fun keepScreen(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    fun brightness(v: Float) {
        window.attributes=window.attributes.apply { screenBrightness=v }
    }
}
class PanelModel(app: android.app.Application): AndroidViewModel(app) {
    private val setup=app.getSharedPreferences("analysis-setup", Context.MODE_PRIVATE)
    val firstSetup get()=!setup.getBoolean("seen",false)
    fun finishSetup() { if(firstSetup) setup.edit { putBoolean("seen",true) } }
    internal val scans=ScanSession(setup.getInt("minutes",0),android.os.SystemClock::elapsedRealtime,
        { app.analysisAccessKey() }) { emit -> runFullScan(app,emit) }
    fun scanInterval(minutes:Int) {
        if(minutes !in scanPeriods) return
        setup.edit { putInt("minutes",minutes) }
        scans.changePeriod(minutes)
    }
    private val db=Room.databaseBuilder(app,LogDB::class.java,"history.db").build()
    val sensors = Sensors(app,db.samples())
    val options=app.preferences().stateIn(viewModelScope,SharingStarted.Eagerly,null)
    @OptIn(ExperimentalCoroutinesApi::class)
    val live=options.filterNotNull().map { Triple(it.interval,it.history,it.rules.saver) }.distinctUntilChanged()
        .flatMapLatest { (interval,history,saver) -> sensors.stream(interval,history,saver) }
        .onStart { Metering.displayed=true }.onCompletion { Metering.displayed=false }
        .stateIn(viewModelScope,SharingStarted.WhileSubscribed(0),Live())
    val history=db.samples().observe().map { list -> list.filter { it.minute >= System.currentTimeMillis()/MINUTE-1439 } }
        .stateIn(viewModelScope,SharingStarted.WhileSubscribed(0),emptyList())
    fun change(o: Options) { viewModelScope.launch { getApplication<android.app.Application>().save(o) } }
    fun clearLog() {
        viewModelScope.launch(Dispatchers.IO) {
            db.samples().clear()
            BatteryJournal.clear(getApplication<android.app.Application>())
            StorageDays.clear(getApplication<android.app.Application>())
        }
    }
    override fun onCleared() { db.close() }
}
fun Context.toast(message: String) = Toast.makeText(this,message,Toast.LENGTH_SHORT).show()
fun Context.openAction(intent: Intent) {
    try { startActivity(intent) } catch (_: Exception) { toast("이 기기에서 열 수 없는 기능입니다.") }
}
