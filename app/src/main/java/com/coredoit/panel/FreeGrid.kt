package com.coredoit.panel

data class Cell(val x:Int,val y:Int,val rows:Int)
internal const val FREE_ROWS=96
val Tile.minRows:Int get()=when(this){
    Tile.Shortcuts, Tile.Favorites -> 2
    else -> 4
}
val Board.free get()=tiles.firstOrNull()?.cell!=null
internal fun List<Slot>.byPosition()=sortedWith(compareBy({it.cell?.y},{it.cell?.x}))
private fun Slot.intersects(other:Slot): Boolean {
    val a=cell ?: return false
    val b=other.cell ?: return false
    return a.x < b.x+other.width && b.x < a.x+width && a.y < b.y+b.rows && b.y < a.y+a.rows
}

internal fun List<Slot>.validGrid():Boolean {
    if(none {it.cell!=null}) return true
    return all { slot->
        val box=slot.cell ?: return@all false
        slot.width in 4..12 && box.rows in slot.type.minRows..10 &&
            box.x in 0..(12-slot.width) && box.y in 0..(FREE_ROWS-box.rows) &&
            none {it.type!=slot.type && slot.intersects(it)}
    }
}

internal fun Board.withPositions():Board {
    var row=0
    var x=0
    var extent=0
    return copy(tiles=tiles.map { item->
        if(x+item.width>12) { row+=extent; x=0; extent=0 }
        val result=item.copy(cell=Cell(x,row,item.type.minRows))
        extent=maxOf(extent,item.type.minRows)
        x+=item.width
        result
    })
}
internal fun Board.flowLayout()=copy(tiles=tiles.byPosition().map {it.copy(cell=null)})

// When a move collides, keep unaffected cells fixed. Swap into the old space
// if possible, then find the closest available rectangle. Never lose a tile.
internal fun Board.position(type:Tile,x:Int,y:Int,width:Int,rows:Int):Board {
    val original=tiles.firstOrNull {it.type==type}
    val w=width.coerceIn(4,12)
    val h=rows.coerceIn(type.minRows,10)
    val moved=(original ?: Slot(type)).copy(width=w,cell=Cell(x.coerceIn(0,12-w),y.coerceIn(0,FREE_ROWS-h),h))
    val others=tiles.filter {it.type!=type}
    val fixed=others.filterNot { it.intersects(moved) }.toMutableList()
    fixed.add(moved)
    for (slot in others.filter {it.intersects(moved)}){
        val c=slot.cell ?: return this
        val occupied=original?.cell
        fun fits(r:Cell)=r.x+slot.width<=12 && r.y+r.rows<=FREE_ROWS &&
            fixed.none {it.intersects(slot.copy(cell=r))}
        val swap=occupied?.let {Cell(it.x,it.y,c.rows)}?.takeIf(::fits)
        val target=swap ?: (0..FREE_ROWS-c.rows).asSequence().flatMap { iy ->
            (0..12-slot.width).asSequence().map {ix-> Cell(ix,iy,c.rows)}
        }.filter(::fits).minByOrNull {kotlin.math.abs(it.y-c.y)*2+kotlin.math.abs(it.x-c.x)}
            ?: return this
        fixed.add(slot.copy(cell=target))
    }
    return copy(tiles=fixed.byPosition())
}

