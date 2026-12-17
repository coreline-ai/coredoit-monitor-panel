package com.coredoit.panel

import org.json.JSONObject

internal val aiServices=linkedMapOf("claude" to "Claude Code","codex" to "Codex","grok" to "Grok")
internal data class AiLimit(val minutes:Int,val used:Double,val reset:Long,val group:String="",val sampled:Long=0) {
    val label get()=(if(group=="spark") "Spark " else "")+when {
        minutes%1440==0 -> (minutes/1440).toString()+"일"
        minutes%60==0 -> (minutes/60).toString()+"시간"
        else -> minutes.toString()+"분"
    }
}
internal data class AiReading(val service:String,val at:Long=0,val limits:List<AiLimit> = emptyList(),
    val tokens:Long?=null,val note:String="",val delayed:Boolean=false,
    val plan:String="",val credit:String="",val reason:String="")

internal fun withLastReading(current:List<AiReading>,previous:List<AiReading>,raw:JSONObject?,now:Long):List<AiReading> =
    current.map { row ->
        val error=raw?.optBoolean("error")==true || raw?.optJSONObject(row.service)?.optString("state") in listOf("error","timeout")
        val last=previous.firstOrNull{it.service==row.service && it.note.isEmpty() && now-it.at in 0L..360L}
        if(!error || last==null) row else {
            val windows=last.limits.filter{(it.reset==0L || it.reset>now) && (it.sampled==0L || now-it.sampled<=900)}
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
            state=="auth" -> "Mac에서 로그인 필요"
            state=="hook" -> "Mac 상태 표시줄 수집기 연결 필요"
            state=="unsupported" -> "사용량 정보 미제공"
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
            if(array!=null) repeat(minOf(if(id=="codex")4 else 2,array.length())) {i->
                val item=array.optJSONObject(i) ?: return@repeat
                val span=item.optInt("minutes")
                val used=item.optDouble("used")
                val reset=item.optLong("reset")
                val group=item.optString("group")
                if(group.isNotEmpty() && (id!="codex" || group!="spark")) return@repeat
                val stamp=item.optLong("at",at)
                if(stamp<=0 || stamp>at || now-stamp>(if(id=="claude")900L else 360L)) return@repeat
                if(span in 1..525600 && used in 0.0..100.0 && (reset==0L || reset>now))
                    add(AiLimit(span,used,reset,group,stamp))
            }
        }.distinctBy{it.group to it.minutes}
        val tokens=when(id){
            "claude" -> row.optLong("contextTokens",-1).takeIf{it>0 && limits.isEmpty()}
            "grok" -> row.optLong("tokens",-1).takeIf{it>=0 && limits.isEmpty()}
            else -> null
        }
        val plan=if(id=="codex") row.optString("plan").takeIf{it in setOf("plus","pro","team","business","enterprise","free","go","edu")}.orEmpty() else ""
        val credit=if(id!="codex") "" else when(val v=row.optString("credit")){
            "none" -> "크레딧 없음"
            "available" -> "크레딧 보유"
            "unlimited" -> "크레딧 무제한"
            else -> if(v.matches(Regex("[0-9]{1,12}([.][0-9]{1,8})?"))) "잔여 크레딧 $v" else ""
        }
        val reason=when(row.optString("planState")){
            "unsupported" -> "CLI 요금제 조회 미지원"
            "timeout" -> "요금제 조회 시간 초과"
            "error" -> "요금제 조회 실패"
            "format" -> "한도 형식 미지원"
            else -> ""
        }
        AiReading(id,at,limits,tokens,if(limits.isEmpty() && tokens==null)"한도 갱신 대기" else "",
            plan=plan,credit=credit,reason=reason)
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
            val key=listOf(row.service,w.group,w.minutes.toString()).filter{it.isNotEmpty()}.joinToString("/")
            val point=AiPoint(w.sampled.takeIf{it>0} ?: row.at,w.used,w.reset)
            val old=seen[key]
            if(row.delayed) continue
            if(old!=null && (old.at>point.at || old.at==point.at && !justEnabled)) continue
            latest[key]=point
            val label=aiServices.getValue(row.service)+" "+w.label
            val reset=old!=null && old.reset>0 && old.reset<=point.at && w.reset>old.reset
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
