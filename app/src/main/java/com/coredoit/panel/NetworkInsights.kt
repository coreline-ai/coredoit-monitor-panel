package com.coredoit.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal const val PROBE_BYTES = 3_000_000

internal fun wifiBars(signal: String?): Int? {
    val dbm = signal?.removeSuffix(" dBm")?.trim()?.toIntOrNull() ?: return null
    return when {
        dbm !in -126..-1 -> null
        dbm >= -55 -> 5
        dbm >= -65 -> 4
        dbm >= -72 -> 3
        dbm >= -80 -> 2
        else -> 1
    }
}

internal fun downloadMbps(bytes: Int, elapsedNs: Long): Double? =
    if (bytes != PROBE_BYTES || elapsedNs <= 0L) null else bytes * 8000.0 / elapsedNs

private data class ProbeResult(val latency: Double, val rate: Double, val measuredAt: Long)

// No probe outside the explicit button handler. Keep platform TLS and hostname
// verification, never follow redirects, never retain payloads or reuse HTTP cache.
private suspend fun probeRequest(size: Int): Long {
    require(size == 0 || size == PROBE_BYTES)
    val request = URL("https://speed.cloudflare.com/__down?bytes=$size")
        .openConnection() as HttpsURLConnection
    try {
        request.instanceFollowRedirects = false
        request.useCaches = false
        request.connectTimeout = 3500
        request.readTimeout = 3500
        request.setRequestProperty("Accept-Encoding","identity")
        request.setRequestProperty("Cache-Control","no-store")
        currentCoroutineContext().ensureActive()
        val start = System.nanoTime()
        if (request.responseCode != 200) throw IOException("HTTP status")
        val headersAt = System.nanoTime()
        val declared = request.contentLengthLong
        if ((declared >= 0 && declared != size.toLong()) ||
            request.contentType?.startsWith("text/html",true) == true) throw IOException("Unexpected response")
        request.inputStream.use { input ->
            if (size == 0) return headersAt - start
            val block = ByteArray(32 * 1024)
            var remaining = size
            while (remaining > 0) {
                currentCoroutineContext().ensureActive()
                val n = input.read(block,0,minOf(block.size,remaining))
                if (n <= 0) throw IOException("Incomplete transfer")
                remaining -= n
            }
            return System.nanoTime() - start
        }
    } finally {
        request.disconnect()
    }
}

private suspend fun measureConnection(): ProbeResult = withContext(Dispatchers.IO) {
    withTimeout(15_000L) {
        val latency = List(3) { probeRequest(0) }.sorted()[1] / 1_000_000.0
        val rate = downloadMbps(PROBE_BYTES,probeRequest(PROBE_BYTES)) ?: throw IOException()
        ProbeResult(latency,rate,System.currentTimeMillis())
    }
}

@Composable fun NetworkInsights(s: BoardState) {
    val data = s.data
    PairRow({ m ->
        Section("Wi-Fi 신호 품질",Icons.Rounded.Wifi,m) {
            val bars = wifiBars(data.wifi)
            val color = when (bars) {
                1,2 -> tint(orange)
                null -> p.muted
                else -> tint(mint)
            }
            Row(verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(5.dp),
                modifier=Modifier.padding(top=6.dp,bottom=12.dp)) {
                for (i in 1..5) {
                    Box(Modifier.width(10.dp).height((i*6+4).dp)
                        .background(if (i <= (bars ?: 0)) color else p.line,RoundedCornerShape(3.dp)))
                }
                Spacer(Modifier.width(6.dp))
                Txt(when (bars) {
                    5 -> "매우 좋음"
                    4 -> "좋음"
                    3 -> "보통"
                    2 -> "약함"
                    1 -> "매우 약함"
                    else -> if(data.network == "Wi-Fi") "신호 정보 없음" else data.network
                },20,color,weight=FontWeight.SemiBold)
            }
            Info("수신 신호",data.wifi ?: "—")
            Info("링크 속도",data.link?.let { "$it Mbps" } ?: "—")
            Txt("기기와 공유기 사이의 신호 세기 기준입니다. 실제 인터넷 속도와 다를 수 있습니다.",13,p.muted,lines=3)
        }
    },{ m -> ProbePanel(m) })
}

@Composable private fun ProbePanel(modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val owner = LocalLifecycleOwner.current
    var running by remember { mutableStateOf<Job?>(null) }
    var result by remember { mutableStateOf<ProbeResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _,event ->
            if (event == Lifecycle.Event.ON_STOP) running?.cancel()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); running?.cancel() }
    }
    Section("인터넷 속도 테스트",Icons.Rounded.Speed,modifier) {
        val reading = result
        Info("HTTPS 지연",reading?.let { decimal(it.latency)+" ms" } ?: "—")
        Info("다운로드",reading?.let { decimal(it.rate)+" Mbps" } ?: "—",color=p.accent)
        Txt("버튼을 누르면 Cloudflare에 IP가 전달되고 약 3 MB를 받습니다. 모바일 데이터 요금이 발생할 수 있습니다.",13,p.muted,lines=4)
        Spacer(Modifier.height(10.dp))
        Choice(if (running != null) "측정 중 · 취소" else "3 MB 테스트 시작",on=running == null) {
            val pending = running
            if (pending != null) {
                pending.cancel()
            } else {
                result = null
                error = null
                running = scope.launch {
                    try {
                        result = measureConnection()
                    } catch (_: TimeoutCancellationException) {
                        error = "측정 시간이 초과됐습니다."
                    } catch (e: CancellationException) {
                        error = "측정을 중단했습니다."
                        throw e
                    } catch (_: Exception) {
                        error = "서버에 연결할 수 없거나 응답이 올바르지 않습니다."
                    } finally {
                        running = null
                    }
                }
            }
        }
        error?.let { Txt(it,13,tint(orange),modifier=Modifier.padding(top=8.dp),lines=3) }
        reading?.let {
            Txt(date(it.measuredAt,"HH:mm:ss")+" · 응답 지연 3회 중앙값, 다운로드는 연결 시간 포함",13,p.muted,
                modifier=Modifier.padding(top=8.dp),lines=3)
        }
    }
}
