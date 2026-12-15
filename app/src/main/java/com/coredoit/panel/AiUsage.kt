package com.coredoit.panel

import org.json.JSONObject

internal val aiServices=linkedMapOf("claude" to "Claude Code","codex" to "Codex","grok" to "Grok")
internal data class AiLimit(val minutes:Int,val used:Double,val reset:Long) {
    val label get()=when {
        minutes%1440==0 -> (minutes/1440).toString()+"일"
        minutes%60==0 -> (minutes/60).toString()+"시간"
        else -> minutes.toString()+"분"
    }
}
internal data class AiReading(val service:String,val at:Long=0,val limits:List<AiLimit> = emptyList(),
    val tokens:Long?=null,val note:String="",val delayed:Boolean=false)

internal fun withLastReading(current:List<AiReading>,previous:List<AiReading>,raw:JSONObject?,now:Long):List<AiReading> =
    current.map { row ->
        val error=raw?.optBoolean("error")==true || raw?.optJSONObject(row.service)?.optString("state") in listOf("error","timeout")
        val last=previous.firstOrNull{it.service==row.service && it.note.isEmpty() && now-it.at in 0L..360L}
        if(!error || last==null) row else {
            val windows=last.limits.filter{it.reset==0L || it.reset>now}
            if(windows.isEmpty() && last.tokens==null) row else last.copy(limits=windows,delayed=true)
        }
    }

internal fun aiReadings(raw:JSONObject?,now:Long):List<AiReading> {
    if(raw==null) return emptyList()
    return aiServices.keys.map { id->
        val row=raw.optJSONObject(id) ?: return@map AiReading(id,note=if(raw.optBoolean("error"))"Mac 수집기 확인 필요" else "사용량 확인 중")
        val at=row.optLong("at")
        val state=row.optString("state")
        val note=when {
            state=="old" -> "최근 사용 기록 대기"
            state=="missing" -> "Mac에 CLI 설치 필요"
            state=="waiting" -> if(id=="claude") "Claude Code 상태 표시줄 대기" else "최근 세션 없음"
            state=="timeout" -> "조회 시간 초과 · 재시도 대기"
            state=="error" -> "Mac 로그인·CLI 확인 필요"
            at<=0 || at>now+60 || now-at>if(id=="claude")900L else 360L -> "새 표본 대기"
            else -> ""
        }
        if(note.isNotEmpty()) return@map AiReading(id,note=note)
        val array=row.optJSONArray("windows")
        val limits=buildList {
            if(array!=null) repeat(minOf(2,array.length())) {i->
                val item=array.optJSONObject(i) ?: return@repeat
                val span=item.optInt("minutes")
                val used=item.optDouble("used")
                val reset=item.optLong("reset")
                if(span in 1..525600 && used in 0.0..100.0 && (reset==0L || reset>now))
                    add(AiLimit(span,used,reset))
            }
        }.distinctBy{it.minutes}
        val tokens=when(id){
            "claude" -> row.optLong("contextTokens",-1).takeIf{it>0 && limits.isEmpty()}
            "grok" -> row.optLong("tokens",-1).takeIf{it>=0 && limits.isEmpty()}
            else -> null
        }
        AiReading(id,at,limits,tokens,if(limits.isEmpty() && tokens==null)"한도 갱신 대기" else "")
    }
}
internal fun untilReset(seconds:Long):String {
    if(seconds<=0) return "갱신 대기"
    val mins=(seconds+59)/60
    return listOfNotNull((mins/1440).takeIf{it>0}?.let{it.toString()+"일"},
        (mins/60%24).takeIf{it>0}?.let{it.toString()+"시간"},(mins%60).takeIf{it>0}?.let{it.toString()+"분"}).joinToString(" ")
}

internal data class AiPoint(val at:Long,val used:Double,val reset:Long)
internal class AiLog {
    // At most one point per two minutes per window. Never persist account data.
    var series=emptyMap<String,List<AiPoint>>()
        private set
    private var seen=emptyMap<String,AiPoint>()
    private var wasEnabled=false
    private var until=0L
    private var message=""
    fun next(rows:List<AiReading>,now:Long,enabled:Boolean):String {
        val justEnabled=enabled && !wasEnabled
        wasEnabled=enabled
        if(rows.isEmpty()){
            series=emptyMap()
            seen=emptyMap()
            until=0
            return ""
        }
        val next=series.toMutableMap()
        val latest=seen.toMutableMap()
        val events=mutableListOf<String>()
        for(row in rows) for(w in row.limits){
            val key=row.service+"/"+w.minutes
            val point=AiPoint(row.at,w.used,w.reset)
            val old=seen[key]
            if(row.delayed) continue
            if(old!=null && (old.at>point.at || old.at==point.at && !justEnabled)) continue
            latest[key]=point
            val label=aiServices.getValue(row.service)+" "+w.label
            val reset=old!=null && old.reset>0 && old.reset<=row.at && w.reset>old.reset
            if(reset) events.add(label+" 초기화")
            val crossed=listOf(100,90,70).firstOrNull{w.used>=it && (justEnabled || old==null || reset || old.used<it)}
            if(crossed!=null) events.add(label+" "+crossed+"% "+if(justEnabled)"이상 사용 중" else "도달")
            next[key]=next[key].orEmpty().filter{now-it.at<=604800 && it.at/120!=point.at/120}+point
        }
        if(latest!=seen) series=next
        seen=latest
        if(!enabled){until=0;return ""}
        if(events.isNotEmpty()){
            message=events.joinToString(" · ")
            until=now+12
        }
        return if(now<until)message else ""
    }
}
