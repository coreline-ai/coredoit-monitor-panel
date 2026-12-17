package com.coredoit.panel

import androidx.core.content.edit

import androidx.core.net.toUri

import android.content.*
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.provider.DocumentsContract.Document as Doc
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.*
import org.json.JSONArray
import kotlin.math.max

internal class Album(private val prefs:SharedPreferences,val id:String) {
    var running by mutableStateOf(false)
    private var revision by mutableIntStateOf(0)
    fun get(key:String,default:String=""):String {
        revision
        return prefs.getString(profileKey(id,key),default) ?: default
    }
    fun set(key:String,value:Any) {
        prefs.edit { putString(profileKey(id,key),value.toString()) }
        revision++
    }
    fun flag(key:String,default:Boolean=false)=get(key).toBooleanStrictOrNull() ?: default
    fun number(key:String,default:Int=0)=get(key).toIntOrNull() ?: default
    fun list(key:String):List<String> {
        val raw=get(key,"[]")
        return rememberList(raw)
    }
    private val cache=mutableMapOf<String,List<String>>()
    private fun rememberList(raw:String):List<String> {
        if(cache.size>24) cache.clear()
        return cache.getOrPut(raw) {
            val a=JSONArray(raw)
            List(a.length()){a.getString(it)}
        }
    }
    fun save(key:String,items:List<String>)=set(key,JSONArray(items.distinct()))
    val source get()=if(number("foldersIndex")==1) "trees" else "photos"
    val excluded get()=source+"Excluded"
    fun selection()=Selection(source=="trees",list(source),list("disabled"),flag("deep"),
        flag("hidden",true),flag("screens"),listOf(0,720,1080,1440)[number("minimum")],number("shape"),flag("dedup"))
}
internal data class Photo(val uri:String,val name:String,val date:Long=0,val width:Int=0,val height:Int=0,val bytes:Long=0)
// Store resource names so saved albums survive resource ID changes.
internal val samplePhotos = mapOf(
    "sample_kitten" to "잠든 고양이",
    "sample_puppy" to "꽃밭의 강아지",
    "sample_lake" to "산속 호수",
    "sample_beach" to "파도와 모래사장",
    "sample_blossom" to "벚꽃길",
    "sample_forest" to "안개 숲",
    "sample_stars" to "별빛 캠핑"
).map { (file, name) -> Photo("android.resource://com.coredoit.panel/raw/$file", name, width=1920, height=1200) }
    .associateBy { it.uri }

internal data class Selection(val folders:Boolean,val items:List<String>,val disabled:List<String> = emptyList(),
    val deep:Boolean=false,val hidden:Boolean=true,val screens:Boolean=false,val edge:Int=0,val shape:Int=0,val dedup:Boolean=false) {
    fun accept(p:Photo):Boolean = !folders || (
        (!hidden || !p.name.startsWith(".")) &&
        (!screens || !Regex("screenshot|스크린샷|화면 캡처",RegexOption.IGNORE_CASE).containsMatchIn(p.name)) &&
        minOf(p.width,p.height)>=edge &&
        (shape==0 || if(shape==1) p.width>=p.height else p.width<p.height))
}
internal data class Library(val photos:List<Photo>,val failures:Int=0)

internal suspend fun scanGallery(cr:ContentResolver,s:Selection):Library=withContext(Dispatchers.IO) {
    val photos=linkedMapOf<String,Photo>()
    val visited=hashSetOf<String>()
    var errors=0
    val cols=arrayOf(Doc.COLUMN_DOCUMENT_ID,Doc.COLUMN_DISPLAY_NAME,Doc.COLUMN_MIME_TYPE,Doc.COLUMN_LAST_MODIFIED,Doc.COLUMN_SIZE)
    for(raw in s.items) {
        if(s.folders && raw in s.disabled) continue
        val sample = samplePhotos[raw]
        if (!s.folders && sample != null) {
            photos[raw] = sample
            continue
        }
        val root=raw.toUri()
        val queue=ArrayDeque<Uri>()
        queue.add(root)
        while(queue.isNotEmpty()) {
            ensureActive()
            val entry=queue.removeFirst()
            try {
                val q=if(s.folders) {
                    val id=if(entry==root) Docs.getTreeDocumentId(root) else Docs.getDocumentId(entry)
                    if(!visited.add(entry.authority+"/"+id)) continue
                    Docs.buildChildDocumentsUriUsingTree(root,id)
                } else entry
                cr.query(q,if(s.folders) cols else null,null,null,null)?.use { c ->
                    fun field(name:String)=c.getColumnIndex(name).takeIf{it>=0}?.let{c.getString(it)}
                    if(!s.folders && c.count==0) errors++
                    while(c.moveToNext()) {
                        ensureActive()
                        val name=field(Doc.COLUMN_DISPLAY_NAME) ?: "사진"
                        val uri=if(s.folders) Docs.buildDocumentUriUsingTree(root,c.getString(0)) else entry
                        if(s.folders) {
                            if(s.hidden && name.startsWith(".")) continue
                            if(c.getString(2)==Doc.MIME_TYPE_DIR) {
                                if(s.deep && !(s.screens && name.contains("screenshots",true))) queue.add(uri)
                                continue
                            }
                            if(c.getString(2)?.startsWith("image/")!=true) continue
                        }
                        val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
                        if(s.folders && (s.edge>0 || s.shape!=0)) {
                            runCatching { cr.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it,null,bounds) } }
                        }
                        val photo=Photo(uri.toString(),name,field(Doc.COLUMN_LAST_MODIFIED)?.toLongOrNull() ?: 0,bounds.outWidth,bounds.outHeight,field(Doc.COLUMN_SIZE)?.toLongOrNull() ?: 0)
                        if(s.accept(photo)) photos[photo.uri]=photo
                    }
                } ?: errors++
            } catch(e:Exception) { ensureActive(); errors++ }
        }
    }
    val items=photos.values.toList()
    val unique=if(!s.dedup) items else distinctImages(items) { photo ->
        val job=currentCoroutineContext()
        try {
            cr.openInputStream(photo.uri.toUri())?.use { stream ->
                val hash=java.security.MessageDigest.getInstance("SHA-256")
                val block=ByteArray(65536)
                while(true) {
                    job.ensureActive()
                    val n=stream.read(block)
                    if(n<0) break
                    hash.update(block,0,n)
                }
                java.util.Base64.getEncoder().encodeToString(hash.digest())
            }
        } catch(e:Exception) { job.ensureActive(); null }
    }
    Library(unique,errors)
}

internal suspend fun readPhoto(cr:ContentResolver,photo:Photo,size:Int)=withContext(Dispatchers.IO) {
    runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr,photo.uri.toUri())) { decoder,info,_ ->
            val scale=size.toFloat()/max(info.size.width,info.size.height)
            if(scale<1f) decoder.setTargetSize(max(1,(info.size.width*scale).toInt()),max(1,(info.size.height*scale).toInt()))
        }.asImageBitmap()
    }.getOrNull()
}

// Only read bytes for files that could have a matching copy.
internal suspend fun distinctImages(items:List<Photo>,digest:suspend (Photo)->String?):List<Photo> {
    val sizes=items.groupingBy { it.bytes }.eachCount()
    val seen=hashSetOf<String>()
    return items.filter { item ->
        item.uri in samplePhotos || sizes[item.bytes]==1 || digest(item)?.let { seen.add(it) } != false
    }
}
