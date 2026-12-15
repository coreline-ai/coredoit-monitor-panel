package com.coredoit.panel

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import org.json.JSONObject

enum class Tile(val title: String, val span: Int) {
    Battery("배터리",4), Memory("메모리",4), Disk("저장공간",4),
    Traffic("네트워크",4), Device("기기 정보",5), Shortcuts("빠른 제어",12),
    Heat("배터리 온도",6), Levels("배터리 추이",6), Favorites("즐겨찾기",12),
    Time("시계",4), Cpu("CPU 모니터",4), Gpu("GPU 모니터",4), Music("뮤직 플레이어",12)
}
data class Slot(val type: Tile, val width: Int = type.span, val color: Int = 0, val cell: Cell?=null)
private val home = listOf(Tile.Battery,Tile.Memory,Tile.Disk,Tile.Cpu,Tile.Gpu,Tile.Traffic,Tile.Shortcuts)
data class Board(val title: String = "홈", val tiles: List<Slot> = home.map { Slot(it) })

// Upgrade only an untouched v1 home. Imports, edited boards and locked layouts
// retain their original widgets, spans, order and colors.
internal fun upgradeHome(layout: Layout, legacy: Boolean): Layout {
    if (!legacy) return layout
    val original = Board(tiles=listOf(Slot(Tile.Battery),Slot(Tile.Memory),Slot(Tile.Disk),
        Slot(Tile.Traffic,7),Slot(Tile.Device),Slot(Tile.Shortcuts)))
    return if (layout.boards == listOf(original)) layout.copy(boards=listOf(Board())) else layout
}
// Append only: theme IDs 0–6 are used by existing exported layouts.
internal const val CORE_THEME = 7
data class Layout(val boards: List<Board> = listOf(Board()), val theme: Int=CORE_THEME, val textScale: Int=100, val bars: Boolean=false) {
    fun export(): JSONObject {
        val b=JSONArray()
        for (board in boards) {
            val tiles=JSONArray()
            for(s in board.tiles) {
                val slot=JSONObject().put("type",s.type.name).put("width",s.width).put("color",s.color)
                s.cell?.let { slot.put("x",it.x).put("y",it.y).put("rows",it.rows) }
                tiles.put(slot)
            }
            b.put(JSONObject().put("title",board.title).put("tiles",tiles))
        }
        return JSONObject().put("coredoitPanel",1).put("theme",theme).put("textScale",textScale).put("bars",bars).put("boards",b)
    }
    companion object {
        fun parse(src: JSONObject): Layout {
            val versionKey = if(src.has("coredoitPanel")) "coredoitPanel" else "droidPanel"
            require(src.getInt(versionKey)==1)
            val boards=src.getJSONArray("boards")
            require(boards.length() in 1..6)
            return Layout(List(boards.length()){ i ->
                val board=boards.getJSONObject(i)
                val slots=board.getJSONArray("tiles")
                val title=board.getString("title").trim()
                require(title.length in 1..18 && slots.length() in 1..Tile.entries.size)
                val tiles=List(slots.length()){ j ->
                    val obj=slots.getJSONObject(j)
                    val w=obj.getInt("width")
                    val c=obj.optInt("color",0)
                    require(w in 4..12 && c in 0..5)
                    val cell=if(obj.has("x") || obj.has("y") || obj.has("rows"))
                        Cell(obj.getInt("x"),obj.getInt("y"),obj.getInt("rows")) else null
                    Slot(Tile.valueOf(obj.getString("type")),w,c,cell)
                }
                require(tiles.distinctBy { it.type }.size==tiles.size)
                require(tiles.validGrid())
                Board(title,tiles)
            },src.optInt("theme",CORE_THEME).coerceIn(0,CORE_THEME),src.optInt("textScale",100).coerceIn(90,120),src.optBoolean("bars"))
        }
    }
}

data class Options(
    val layout: Layout=Layout(),val interval: Int=2,val keep: Boolean=false,
    val history: Boolean=true,val locked: Boolean=false,val alerts: Boolean=false,
    val favorites: Set<String> = emptySet(), val rules: Rules = Rules()
)
private val Context.store by preferencesDataStore("coredoit_panel")
private val optionsKey=stringPreferencesKey("options")
fun Context.preferences()=store.data.map {
    runCatching {
        val o=JSONObject(it[optionsKey] ?: "{}")
        val apps=o.optJSONArray("apps") ?: JSONArray()
        val layout = o.optJSONObject("layout")?.let(Layout::parse) ?: Layout()
        Options(upgradeHome(layout, !o.has("homeVersion") && !o.optBoolean("locked")),
            o.optInt("interval",2).takeIf { n->n in listOf(1,2,5,10) } ?: 2,
            o.optBoolean("keep"),o.optBoolean("history",true),o.optBoolean("locked"),
            o.optBoolean("alerts"),List(apps.length()){ j->apps.getString(j) }.toSet(), Rules.decode(o.optJSONObject("rules")))
    }.getOrDefault(Options())
}.distinctUntilChanged()
suspend fun Context.save(o: Options) {
    store.edit { it[optionsKey]=JSONObject().put("homeVersion",2).put("layout",o.layout.export()).put("interval",o.interval)
        .put("keep",o.keep).put("history",o.history).put("locked",o.locked).put("alerts",o.alerts)
        .put("rules",o.rules.encode()).put("apps",JSONArray(o.favorites.toList())).toString() }
}
