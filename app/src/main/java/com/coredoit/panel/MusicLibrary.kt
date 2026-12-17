package com.coredoit.panel

import androidx.core.net.toUri

import android.content.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import androidx.room.*
import androidx.room.Database
import kotlinx.coroutines.*

@Dao internal interface SongDao {
    @Query("SELECT * FROM Song") suspend fun all():List<Song>
    @Upsert suspend fun save(songs:List<Song>)
    @Query("DELETE FROM Song") suspend fun clear()
    @Transaction suspend fun replace(songs:List<Song>){clear();save(songs)}
}
@Database(entities=[Song::class],version=1,exportSchema=false)
internal abstract class MusicDatabase:RoomDatabase(){ abstract fun songs():SongDao }

internal fun Song.matches(term:String)=listOf(title,artist,album,genre,folder,decodedUri).any{it.contains(term.trim(),true)}
private val Song.decodedUri get()=runCatching{java.net.URLDecoder.decode(uri,"UTF-8")}.getOrDefault(uri)

private fun describe(ctx:Context,t:Track):Song {
    val path=t.uri.toUri().lastPathSegment.orEmpty()
    val folder=path.substringBeforeLast('/',"").substringAfterLast('/').substringAfter(':')
    val base=Song(t.uri,t.title,folder=folder,format=t.title.substringAfterLast('.',"").uppercase())
    return runCatching {
        MediaMetadataRetriever().use { m ->
            m.setDataSource(ctx,t.uri.toUri())
            fun tag(k:Int)=m.extractMetadata(k).orEmpty()
            val extra=buildList {
                add(base.format)
                if(android.os.Build.VERSION.SDK_INT>=31) {
                    tag(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE).takeIf{it.isNotEmpty()}?.let{add("$it bit")}
                    tag(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE).takeIf{it.isNotEmpty()}?.let{add("$it Hz")}
                }
                tag(MediaMetadataRetriever.METADATA_KEY_BITRATE).toIntOrNull()?.let{add("${it/1000} kbps")}
            }
            base.copy(title=tag(7).ifBlank{base.title},artist=tag(2),album=tag(1),genre=tag(6),format=extra.joinToString(" · "))
        }
    }.getOrDefault(base)
}

internal suspend fun indexSongs(ctx:Context,tracks:List<Track>,all:Boolean):List<Song> = withContext(Dispatchers.IO){
    val result=linkedMapOf<String,Song>()
    for(t in tracks){ensureActive();result[t.uri]=describe(ctx,t)}
    if(all) {
        val collection=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val cols=arrayOf("_id","title","artist","album","relative_path","mime_type") + if(android.os.Build.VERSION.SDK_INT>=30) arrayOf("genre") else emptyArray<String>()
        try {
            ctx.contentResolver.query(collection,cols,"is_music!=0",null,"title ASC")?.use { c ->
                while(c.moveToNext()) {
                    ensureActive()
                    val uri=ContentUris.withAppendedId(collection,c.getLong(0)).toString()
                    fun str(i:Int)=c.getString(i).orEmpty().removePrefix("<unknown>")
                    result[uri]=Song(uri,str(1),str(2),str(3),genre=if(c.columnCount>6) str(6) else "",folder=str(4).trimEnd('/').substringAfterLast('/'),format=str(5).substringAfter('/').uppercase())
                }
            }
        } catch(e:SecurityException){ withContext(Dispatchers.Main){ctx.toast("기기 음악 접근 권한을 확인하세요.")} }
    }
    result.values.toList()
}

internal fun Album.star(song:Song) {
    val ids=list("stars")
    save("stars",if(song.uri in ids) ids-song.uri else ids+song.uri)
}
internal fun Song.group(mode:Int)=when(mode){1->album;2->artist;3->genre;4->folder;else->""}.ifBlank{"미분류"}
internal fun orderedSongs(songs:List<Song>,ids:List<String>):List<Song> {
    val index=songs.associateBy { it.uri }
    return ids.mapNotNull { index[it] }
}
