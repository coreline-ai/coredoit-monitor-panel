package com.coredoit.panel

/** A bounded aggregate, not an accumulating list or a log. Only real CPU and
 * GPU observations count. Keep the most recent result across a reconnect. */
data class UnpluggedSession(
    val valid:Long=0,
    val runningMs:Long=0,
    val longestMs:Long=0,
    val breaks:Long=0,
    val connectedAgain:Boolean=false,
    val minCpu:Int?=null,
    val maxCpu:Int?=null,
    internal val lastValid:Long?=null,
    internal val lastGapLimit:Long=0,
    internal val started:Boolean=false
) {
    internal fun next(sample:Reading, interval:Int, resumed:Boolean): UnpluggedSession {
        if (!sample.onBattery) {
            if (!started) return this
            return copy(lastValid=null, runningMs=0, connectedAgain=connectedAgain || sample.plugged)
        }
        val cpu=sample.perf.cpuLoad
        val gpu=sample.perf.gpuMHz ?: sample.perf.gpuLoad
        val previous=if (connectedAgain) UnpluggedSession() else this
        if (cpu==null || gpu==null) {
            return previous.copy(started=true,lastValid=null,runningMs=0)
        }
        val elapsed=previous.lastValid?.let { sample.uptime-it }
        val contiguous= !resumed && elapsed!=null && elapsed in 1..previous.lastGapLimit
        val span=if(contiguous)previous.runningMs+requireNotNull(elapsed) else 0L
        return UnpluggedSession(
            valid=previous.valid+1, runningMs=span,
            longestMs=maxOf(previous.longestMs,span),
            breaks=previous.breaks+if(previous.valid>0 && !contiguous)1L else 0L,
            minCpu=minOf(previous.minCpu ?: cpu,cpu), maxCpu=maxOf(previous.maxCpu ?: cpu,cpu),
            lastValid=sample.uptime, lastGapLimit=interval.coerceIn(1,10)*1500L+500,
            started=true
        )
    }
}

internal fun runTime(ms:Long):String {
    val seconds=ms.coerceAtLeast(0)/1000
    val minutes=seconds/60
    return if(minutes>0)"${minutes}분 ${seconds%60}초" else "${seconds}초"
}
