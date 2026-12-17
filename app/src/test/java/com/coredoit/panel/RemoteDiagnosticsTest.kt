package com.coredoit.panel

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RemoteDiagnosticsTest {
    private var now = 0L
    private var deliver = true
    private val frames = mutableListOf<JSONObject>()
    private val remote = RemoteStream({ now }) { deliver && frames.add(it) }
    private val metrics = remote.diagnostics

    private fun connect(usb: Boolean = true, epoch: String = "privateEpoch") {
        metrics.connected(true, usb)
        remote.supported = true
        remote.update(JSONObject().put("epoch", epoch).put("trusted", true)
            .put("pointer", true).put("keyboard", true))
    }

    @Test fun acknowledgesOnceWithoutExportingInput() {
        connect()
        remote.key("privateKey")
        remote.text("privateText")
        remote.delta("move", 3456f, 3245f)
        remote.click(1)
        remote.delta("scroll", 100f, 12f)
        remote.drag(true)
        now = 410L
        remote.tick() // heartbeat
        remote.release()
        assertEquals(6, metrics.snapshot().pending)
        frames.reversed().forEach {
            remote.ack(it.put("ok", true))
            remote.ack(it.put("ok", false))
        }
        remote.key("A")
        remote.ack(frames.last().put("ok", false))
        val s = metrics.snapshot()
        assertEquals(7, s.sent)
        assertEquals(6, s.accepted)
        assertEquals(1, s.rejected)
        assertEquals(0, s.pending)
        assertEquals(listOf(1, 1, 1, 1, 1, 1),
            listOf(s.moves, s.clicks, s.scrolls, s.keys, s.texts, s.drags))
        assertNull(s.processingUs)
        val json = metrics.json()
        for (secret in listOf("privateEpoch", "privateKey", "privateText", "3456", "3245")) {
            assertFalse(json.contains(secret))
        }
        assertEquals(6, JSONObject(json).getJSONObject("usb").getInt("accepted"))
    }

    @Test fun timeoutDisconnectAndDeliveryFailureAreDistinct() {
        connect()
        remote.key("A")
        now = 1501L
        remote.tick()
        connect(epoch = "next")
        remote.click(0)
        remote.ack(frames.first().put("ok", true))
        assertEquals(1, metrics.snapshot().pending)
        metrics.connected(false, true)
        remote.update(null)
        metrics.connected(false, true)
        now += 200
        connect(false, "third")
        deliver = false
        assertFalse(remote.key("B"))
        now += 50
        metrics.connected(true, false)
        val s = metrics.snapshot()
        assertEquals(1, s.failed)
        assertEquals(0, s.sent)
        assertEquals(0, s.unanswered)
        assertEquals(1, s.disconnects)
        assertEquals(1, s.reconnects)
        assertEquals(50L, s.uptimeMs)
        assertEquals(2, JSONObject(metrics.json()).getJSONObject("usb").getInt("unanswered"))
    }

    @Test fun boundedLatencyWindowAndProbeProgress() {
        connect()
        remote.click(0)
        now += 1000
        remote.ack(frames.last().put("ok", true))
        remote.measure()
        repeat(100) {
            remote.tick()
            now += it + 1L
            remote.ack(frames.last().put("ok", true).put("processingUs", 2 * it))
            assertEquals(it + 1, remote.progress)
        }
        val s = metrics.snapshot()
        assertEquals(1, s.sent)
        assertEquals(100, s.probes)
        assertEquals(100, s.probeReplies)
        assertEquals((1..100).toList(), s.samples)
        assertEquals(51, s.average)
        assertEquals(50, s.median)
        assertEquals(95, s.p95)
        assertEquals(100, s.maximum)
        assertEquals(99, s.processingUs)
        remote.measure()
        assertEquals(0, remote.progress)
        remote.tick()
        remote.cancelMeasure()
        remote.ack(frames.last().put("ok", true))
        assertEquals(100, metrics.snapshot().probeReplies)
        assertEquals(0, metrics.snapshot().unanswered)
    }
}
