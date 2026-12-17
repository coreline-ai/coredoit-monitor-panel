package com.coredoit.panel

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.*
import org.json.JSONObject

@Composable private fun Gauge(label:String,value:Int,color:Color) {
    Box(Modifier.size(104.dp),contentAlignment=Alignment.Center){
        Canvas(Modifier.fillMaxSize().padding(6.dp)){
            val stroke=Stroke(8.dp.toPx(),cap=StrokeCap.Round)
            drawArc(color.copy(.14f),135f,270f,false,style=stroke)
            if(value in 1..100) drawArc(Brush.sweepGradient(listOf(color,color.copy(.6f),color)),135f,value*2.7f,false,style=stroke)
        }
        Column(horizontalAlignment=Alignment.CenterHorizontally){
            Txt(label,13,color,weight=FontWeight.Bold)
            Txt(if(value in 0..100)"$value%" else "—",22,p.ink,weight=FontWeight.Bold)
        }
    }
}

@Composable internal fun MacMetrics(m:JSONObject,link:MacSession,d:Reading,player:()->Unit){
    val cpu=tint(mint)
    val ram=tint(purple)
    val net=tint(blue)
    val now=link.history.lastOrNull()?.first ?: 0L
    val a=link.settings
    val rows=macRows(a.list("cards"),a.list("hideCards"),a.list("wideCards"))
    for(row in rows){
        if(row.size==1) MetricCard(row[0],Modifier.fillMaxWidth(),m,link,d,now,cpu,ram,net)
        else PairRow({MetricCard(row[0],it,m,link,d,now,cpu,ram,net)},
            {MetricCard(row[1],it,m,link,d,now,cpu,ram,net)})
    }
    MacExtras(m,link,player,cpu,ram)
}

@Composable private fun MetricCard(id:String,modifier:Modifier,m:JSONObject,link:MacSession,d:Reading,now:Long,
    cpu:Color,ram:Color,net:Color){
    when(id){
        "cpu" -> Plate(modifier,cpu){
            Title(Icons.Rounded.Memory,"프로세서",cpu){Txt("열 상태  "+m.stat("thermal"),14,p.muted)}
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(18.dp)){
                Gauge("CPU",m.optInt("cpu",-1),cpu)
                Column(Modifier.weight(1f)){
                    Txt(if(m.has("performance"))"성능 "+m.stat("performance")+"  ·  효율 "+m.stat("efficiency")
                        else (m.optJSONArray("cores")?.length()?.toString() ?: "—")+" 코어",14,p.ink)
                    Graph(listOf(Trace(link.history,cpu)),now,60000,Modifier.fillMaxWidth().height(52.dp),gap=8000,limit=100.0)
                    m.optJSONArray("cores")?.let { cores->
                        Row(Modifier.fillMaxWidth().height(24.dp),horizontalArrangement=Arrangement.spacedBy(3.dp)){
                            repeat(cores.length().coerceAtMost(64)){i->
                                Box(Modifier.weight(1f).fillMaxHeight().background(cpu.copy(.12f)),contentAlignment=Alignment.BottomCenter){
                                    Box(Modifier.fillMaxWidth().fillMaxHeight((cores.optInt(i)/100f).coerceIn(0f,1f)).background(cpu))
                                }
                            }
                        }
                    }
                }
            }
            Txt(if(m.has("gpu")) "GPU   "+m.stat("gpu")+"   "+m.stat("gpuLoad","%") else "CPU  ·  최근 60초",14,p.muted)
        }
        "ram" -> Plate(modifier,ram){
            Title(Icons.Rounded.Storage,"메모리",ram){Txt(m.stat("memoryGB"," GB"),14,p.muted)}
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(18.dp)){
                Gauge("RAM",m.optInt("ram",-1),ram)
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    Txt("메모리 압력",14,p.muted)
                    Txt(m.stat("pressure"),21,if(m.optString("pressure")=="정상")cpu else p.accent,weight=FontWeight.Bold)
                    Txt("스왑   "+if(m.has("swap"))ramGB(m.optLong("swap"))+" GB" else "—",14,p.ink)
                }
            }
            Txt("태블릿    CPU "+(d.perf.cpuLoad?.let{"$it%"} ?: "—")+"    RAM "+(d.ramPercent?.let{"$it%"} ?: "—"),14,p.muted,lines=2)
        }
        "net" -> Plate(modifier,net){
            Title(Icons.Rounded.Wifi,"네트워크",net){Txt("최근 60초",14,p.muted)}
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Txt("↓ "+speed(m.optLong("down",-1)),17,net,Modifier.weight(1f),FontWeight.Bold,lines=2)
                Txt("↑ "+speed(m.optLong("up",-1)),17,cpu,Modifier.weight(1f),FontWeight.Bold,lines=2)
            }
            Spacer(Modifier.height(8.dp))
            Graph(listOf(Trace(link.traffic.map{it.first to it.second},net),Trace(link.traffic.map{it.first to it.third},cpu)),
                now,60000,Modifier.fillMaxWidth().height(92.dp),gap=8000)
        }
        "disk" -> Plate(modifier,p.accent){
            Title(Icons.Rounded.Save,"저장 공간")
            val disks=m.optJSONArray("volumes")
            if(disks==null || disks.length()==0) Txt("읽을 수 있는 디스크 없음",14,p.muted)
            else repeat(disks.length().coerceAtMost(24)){ i->
                disks.optJSONObject(i)?.let { disk->
                    val total=disk.optLong("total")
                    val free=disk.optLong("free")
                    val ext=disk.optBoolean("external")
                    val color=if(ext)net else p.accent
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Glyph(if(ext)Icons.Rounded.Usb else Icons.Rounded.Storage,color,18)
                        Txt((if(ext)"외장 " else "내장 ")+disk.optString("disk",""),14,p.ink)
                        Txt(bytesGB(free)+" / "+bytesGB(total)+" GB 여유",14,p.muted,Modifier.weight(1f),lines=2)
                    }
                    LinearProgressIndicator(progress={((total-free).toFloat()/total.coerceAtLeast(1)).coerceIn(0f,1f)},
                        modifier=Modifier.fillMaxWidth().padding(vertical=7.dp),color=color,trackColor=color.copy(.14f))
                    if(disk.has("read")) Txt("읽기 "+speed(disk.optLong("read"))+"    쓰기 "+speed(disk.optLong("write")),13,p.muted,lines=2)
                }
            }
        }
    }
}

@Composable private fun MacExtras(m:JSONObject,link:MacSession,player:()->Unit,cpu:Color,ram:Color){
    if(m.has("battery")) Txt("배터리 "+m.stat("battery","%")+(if(m.optBoolean("charging"))" 충전 중" else "")+"  ·  사이클 "+m.stat("cycles"),14,p.ink)
    if(m.has("title")) Plate(Modifier.fillMaxWidth(),ram,player){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            link.art?.let{Image(it.asImageBitmap(),null,Modifier.size(52.dp).clip(MaterialTheme.shapes.medium))}
            Column(Modifier.weight(1f)){
                Txt("Music  ·  "+m.optString("artist","Mac"),13,ram)
                Txt(m.optString("title"),18,p.ink,weight=FontWeight.Bold)
            }
            Glyph(Icons.Rounded.ChevronRight)
        }
    }
    if(m.has("apps")) PairRow({AppRanking(it,m,link,"apps","메모리",ram)},{AppRanking(it,m,link,"appCPU","CPU · 코어당 100%",cpu)})
}

@Composable private fun AppRanking(modifier:Modifier,m:JSONObject,link:MacSession,key:String,label:String,color:Color){
    val rows=macRanks(m,key)
    Section("상위 앱  ·  "+label,Icons.Rounded.Apps,modifier){
        if(rows.isEmpty()) Txt("표본 수집 중 또는 접근 불가",14,p.muted)
        rows.forEach { row->
            Row(Modifier.padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                link.icons[row.name]?.let{ Image(it.asImageBitmap(),null,Modifier.size(26.dp)) }
                Txt(row.name,14,p.ink,Modifier.weight(1f))
                val old=link.previous[key to row.name]
                Txt((if(old==null || old==row.value) "" else if(old<row.value) "↑ " else "↓ ")+row.text,14,color)
            }
            LinearProgressIndicator(progress={row.value.toFloat()/(rows.first().value.coerceAtLeast(1))},modifier=Modifier.fillMaxWidth(),color=color)
        }
    }
}

@Composable internal fun MacFocus(s:BoardState,link:MacSession,m:JSONObject){
    val activity=LocalContext.current as MainActivity
    val options=link.settings
    val original=remember{activity.window.attributes.screenBrightness}
    LaunchedEffect(link.interval){
        activity.brightness(if(link.interval>1) minOf(if(original<0) .18f else original,.18f) else original)
    }
    BackHandler {link.focus=false}
    DisposableEffect(activity){
        val bars=WindowCompat.getInsetsController(activity.window,activity.window.decorView)
        val old=bars.systemBarsBehavior
        bars.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            activity.brightness(original)
            bars.systemBarsBehavior=old
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    Box(Modifier.fillMaxSize().background(p.bg)){
        if(options.flag("photo")){
            val photo=samplePhotos.values.elementAt(options.number("scene",2).coerceIn(0,samplePhotos.size-1))
            val image by produceState<ImageBitmap?>(null,photo){value=readPhoto(activity.contentResolver,photo,960)}
            image?.let{ Image(it,null,Modifier.fillMaxSize().blur(options.number("blur",12).dp).alpha(options.number("opacity",50)/100f),contentScale=ContentScale.Crop) }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Glyph(if(link.host=="127.0.0.1")Icons.Rounded.Usb else Icons.Rounded.Wifi,tint(mint))
                Txt(m.optString("chip","Mac")+"   ·   "+if(link.stale)"수신 지연" else link.latency?.let{"$it ms"} ?: "연결됨",20,p.ink,Modifier.weight(1f),FontWeight.Bold)
                Choice("원격 입력"){link.remoteOpen=true}
                Choice(if(link.padFocus)"Mac" else "컨트롤 패드"){link.padFocus=!link.padFocus;link.aiFocus=false}
                Choice(if(link.aiFocus)"Mac" else "AI 사용량"){link.aiFocus=!link.aiFocus;link.padFocus=false}
                Choice("축소",icon=Icons.Rounded.FullscreenExit){link.focus=false}
            }
            LaunchedEffect(link.aiNotice){
                if(!link.padFocus && link.aiNotice.isNotEmpty() && options.flag("aiAuto"))link.aiFocus=true
            }
            if(link.alert.isNotEmpty()) Txt(link.alert,16,p.accent,lines=3)
            if(link.padFocus) MacControls(link,m,false) else if(link.aiFocus) AiDashboard(link,m) else MacMetrics(m,link,s.data){link.openMusic=true;link.focus=false}
            Row(Modifier.fillMaxWidth().background(p.surface.copy(alpha=.85f),MaterialTheme.shapes.large).padding(16.dp),
                horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
                Glyph(Icons.Rounded.Computer,p.accent)
                Txt(m.stat("model")+"   ·   "+m.stat("os"),15,p.ink,Modifier.weight(1f),lines=2)
                Txt(if(link.seconds==0)"방금 수신" else link.seconds.toString()+"초 전 수신",14,p.muted)
            }
        }
    }
}

@Composable internal fun CardEditor(a:Album){
    val order=macOrder(a.list("cards"))
    val hidden=a.list("hideCards").filter{it in macCards}.distinct()
    val wide=a.list("wideCards")
    Section("Mac 카드 편집",Icons.Rounded.Tune){
        order.forEachIndexed {index,id->
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical=4.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Txt(macCards.getValue(id),15,p.ink,Modifier.width(92.dp))
                fun move(to:Int){
                    a.save("cards",order.toMutableList().apply{removeAt(index);add(to,id)})
                }
                Key(Icons.Rounded.KeyboardArrowUp,"위로",index>0){move(index-1)}
                Key(Icons.Rounded.KeyboardArrowDown,"아래로",index<order.lastIndex){move(index+1)}
                Choice(if(id in hidden)"숨김" else "표시",on=id !in hidden){
                    if(id in hidden)a.save("hideCards",hidden-id)
                    else if(hidden.size<order.size-1)a.save("hideCards",hidden+id)
                }
                Choice("넓게",on=id in wide){a.save("wideCards",if(id in wide)wide-id else wide+id)}
            }
        }
        Txt("최소 한 장은 표시합니다. 좁은 화면에서는 한 열로 정렬합니다.",13,p.muted,lines=2)
        Choice("기본 배치 복원"){listOf("cards","hideCards","wideCards").forEach{a.save(it,emptyList())}}
    }
}
