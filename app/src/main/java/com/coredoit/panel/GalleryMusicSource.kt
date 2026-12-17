package com.coredoit.panel

import androidx.core.net.toUri

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.provider.DocumentsContract.Document as Doc
import kotlinx.coroutines.*

internal val moods=listOf("재즈","피아노","자연 소리","빗소리")
internal val sleepMinutes=listOf(0,15,30,60,90,120)
internal data class MusicSource(val type:Int,val mood:Int,val files:List<String>,val folders:List<String>)
internal fun Album.musicSource()=MusicSource(number("musicType"),number("mood",1),list("songs"),list("musicTrees"))
internal fun Album.grants()=list("photos")+list("trees")+list("songs")+list("musicTrees")

internal fun musicGain(percent:Int,dim:Boolean,hour:Int,from:Int,until:Int):Float {
    val night=dim && GallerySlot("",from,until).contains(hour)
    return percent.coerceIn(0,100)/100f * if(night) .35f else 1f
}

internal fun sleepDeadline(start:Long,minutes:Int):Long? =
    if(minutes<=0) null else start+minutes*60000L

internal data class Track(val title:String,val uri:String="",val resource:Int=0)
internal data class Playlist(val tracks:List<Track>,val unavailable:Int=0)
internal suspend fun musicTracks(cr:ContentResolver,source:MusicSource):Playlist=withContext(Dispatchers.IO) {
    if(source.type==0) {
        val sounds=builtInCovers.keys.toList()
        return@withContext Playlist(listOf(Track(moods[source.mood],resource=sounds[source.mood])))
    }
    val items=mutableListOf<Track>()
    val folders=source.type==2
    var failed=0
    for(raw in if(folders) source.folders else source.files) {
        ensureActive()
        try {
            val root=raw.toUri()
            val query=if(folders) Docs.buildChildDocumentsUriUsingTree(root,Docs.getTreeDocumentId(root)) else root
            val cols=if(folders) arrayOf(Doc.COLUMN_DISPLAY_NAME,Doc.COLUMN_DOCUMENT_ID,Doc.COLUMN_MIME_TYPE)
                else arrayOf(Doc.COLUMN_DISPLAY_NAME)
            val before=items.size
            cr.query(query,cols,null,null,null)?.use { cursor ->
                while(cursor.moveToNext()) {
                    ensureActive()
                    if(folders && cursor.getString(2)?.startsWith("audio/")!=true) continue
                    val uri=if(folders) Docs.buildDocumentUriUsingTree(root,cursor.getString(1)).toString() else raw
                    items+=Track(cursor.getString(0) ?: "음악",uri)
                }
            }
            if(items.size==before) failed++
        } catch(e:Exception) { ensureActive(); failed++ }
    }
    Playlist((if(folders) items.sortedBy { it.title.lowercase() } else items).distinctBy {it.uri},failed)
}
