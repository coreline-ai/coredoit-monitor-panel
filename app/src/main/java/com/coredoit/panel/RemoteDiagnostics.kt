package com.coredoit.panel

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

internal data class RemoteStats(
    val uptimeMs: Long,
    val usb: Boolean,
    val disconnects: Int,
    val reconnects: Int,
    val sent: Int,
    val accepted: Int,
    val rejected: Int,
    val unanswered: Int,
    val pending: Int,
    val failed: Int,
    val probes: Int,
    val probeReplies: Int,
    val moves: Int,
    val clicks: Int,
    val scrolls: Int,
    val keys: Int,
    val texts: Int,
    val drags: Int,
    val samples: List<Int>,
    val average: Int?,
    val median: Int?,
    val p95: Int?,
    val maximum: Int?,
    val processingUs: Int?
) {
    // Explicitly allowlist fields. Neither the wire packet nor a key value is retained.
    fun toJson() = JSONObject()
        .put("usb", usb).put("uptimeMs", uptimeMs)
        .put("disconnects", disconnects).put("reconnects", reconnects)
        .put("sent", sent).put("accepted", accepted).put("rejected", rejected)
        .put("unanswered", unanswered).put("pending", pending).put("failed", failed)
        .put("probes", probes).put("probeReplies", probeReplies)
        .put("moves", moves).put("clicks", clicks).put("scrolls", scrolls)
        .put("keys", keys).put("texts", texts).put("drags", drags)
        .put("samplesMs", JSONArray(samples))
        .put("averageMs", average ?: JSONObject.NULL).put("medianMs", median ?: JSONObject.NULL)
        .put("p95Ms", p95 ?: JSONObject.NULL).put("maximumMs", maximum ?: JSONObject.NULL)
        .put("processingUs", processingUs ?: JSONObject.NULL)
}

// Mutated and sampled on the same thread as RemoteStream. Accepted means the
// agent acknowledged the frame, not that a particular application handled it.
internal class RemoteDiagnostics(private val clock: () -> Long) {
    private data class Timing(val ms: Int, val processingUs: Int?)
    private class Counters {
        var sent = 0
        var rejected = 0
        var unanswered = 0
        var pending = 0
        var failed = 0
        var probes = 0
        var probeReplies = 0
        var moves = 0
        var clicks = 0
        var scrolls = 0
        var keys = 0
        var texts = 0
        var drags = 0
        val timings = ArrayDeque<Timing>(100)
    }

    private val wired = Counters()
    private val wireless = Counters()
    private var current = wired
    val wirelessActive get() = started != null && current === wireless
    private var started: Long? = null
    private var disconnects = 0
    private var reconnects = 0

    fun connected(live: Boolean, usb: Boolean) {
        val next = if (usb) wired else wireless
        if (started != null) {
            if (live && current === next) return
            abandon()
            started = null
            disconnects++
        }
        if (live) {
            if (disconnects > 0) reconnects++
            current = next
            started = clock()
        }
    }

    fun abandon() {
        current.unanswered += current.pending
        current.pending = 0
    }

    // Called only for user input and measurement frames, never keep/release/stop.
    fun recordSend(probe: Boolean, delivered: Boolean) {
        when {
            probe -> if (delivered) current.probes++
            !delivered -> current.failed++
            else -> {
                current.sent++
                current.pending++
            }
        }
    }

    fun reply(op: String, ok: Boolean, elapsed: Long, processingUs: Long) {
        if (op == "measure") {
            if (ok) current.probeReplies++
        } else {
            if (current.pending == 0) return
            current.pending--
            if (!ok) current.rejected++
        }
        if (!ok) return
        when (op) {
            "move" -> current.moves++
            "click" -> current.clicks++
            "scroll" -> current.scrolls++
            "key" -> current.keys++
            "text" -> current.texts++
            "drag" -> current.drags++
        }
        val timings = current.timings
        if (timings.size == 100) timings.removeFirst()
        timings.addLast(Timing(
            elapsed.coerceIn(0, Int.MAX_VALUE.toLong()).toInt(),
            processingUs.takeIf { it in 0..Int.MAX_VALUE.toLong() }?.toInt()
        ))
    }

    fun snapshot(): RemoteStats = snapshot(current)

    private fun snapshot(c: Counters): RemoteStats {
        val elapsed = if (current === c) started?.let { clock() - it } ?: 0L else 0L
        val samples = c.timings.map { it.ms }
        val sorted = samples.sorted()
        val processing = c.timings.mapNotNull { it.processingUs }
        return RemoteStats(
            elapsed, c === wired, disconnects, reconnects,
            c.sent, c.sent - c.rejected - c.unanswered - c.pending,
            c.rejected, c.unanswered, c.pending, c.failed,
            c.probes, c.probeReplies, c.moves, c.clicks, c.scrolls, c.keys, c.texts, c.drags,
            samples, samples.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            sorted.getOrNull((sorted.size - 1) / 2),
            sorted.getOrNull((sorted.size * 95 + 99) / 100 - 1),
            sorted.lastOrNull(), processing.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        )
    }

    fun json(): String = JSONObject()
        .put("schema", 1)
        .put("connected", started != null)
        .put("transport", if (current === wired) "usb" else "wifi")
        .put("usb", snapshot(wired).toJson())
        .put("wifi", snapshot(wireless).toJson())
        .toString(2)
}
