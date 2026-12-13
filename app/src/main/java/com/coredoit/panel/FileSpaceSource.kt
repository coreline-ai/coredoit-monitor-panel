package com.coredoit.panel

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.CancellationSignal
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.ArrayDeque
import kotlin.coroutines.resume

private const val ROW_LIMIT = 50_000
private const val FOLDER_LIMIT = 1200
internal data class SpaceRead(val index:FileIndex?=null, val note:String="", val media:IndexedMedia?=null)

// Count the media subset during the existing bounded Files query. No extra
// provider scans, file contents or additional access are needed.
internal class IndexedMedia {
    val images=SizeTally()
    val videos=SizeTally()
    val audio=SizeTally()

    fun include(mime:String,size:Long) {
        when(mime.substringBefore('/')) {
            "image" -> images.include(size)
            "video" -> videos.include(size)
            "audio" -> audio.include(size)
        }
    }
}

// Run on Dispatchers.IO. A cancelled screen cancels the provider query too.
private suspend fun ContentResolver.walkRows(uri:Uri, columns:Array<String>,
                                           visit:(Cursor)->Boolean):Boolean =
    suspendCancellableCoroutine { cont ->
        val signal=CancellationSignal()
        cont.invokeOnCancellation { signal.cancel() }
        val complete=try {
            // Some document providers reject an optional modification date.
            // Retry only before any rows are visited; no second accumulation.
            val cursor=try {
                query(uri,columns,null,null,null,signal)
            } catch(e:IllegalArgumentException) {
                if(!cont.isActive || (columns.last()!=DocumentsContract.Document.COLUMN_LAST_MODIFIED &&
                    columns.last()!=MediaStore.MediaColumns.DATE_MODIFIED)) throw e
                query(uri,columns.dropLast(1).toTypedArray(),null,null,null,signal)
            }
            cursor?.use { result ->
                while(cont.isActive && result.moveToNext()) {
                    if(!visit(result)) return@use false
                }
                !result.extras.getBoolean(DocumentsContract.EXTRA_LOADING,false)
            } ?: false
        } catch(_:Exception) { false }
        if(cont.isActive) cont.resume(complete)
    }

private fun Cursor.sizeOrUnknown(column:Int):Long = if(isNull(column)) -1L else getLong(column)

private fun Cursor.modified(column:Int,seconds:Boolean,now:Long):Long? {
    if(column>=columnCount || getType(column)!=Cursor.FIELD_TYPE_INTEGER) return null
    return modifiedTime(getLong(column),seconds,now)
}

// A single Files collection prevents Download and image/video rows being summed twice.
private suspend fun readMedia(ctx:Context):SpaceRead {
    if(!ctx.mediaAccess().any) return SpaceRead(note="미디어 접근 권한이 없습니다. 초기 설정에서 허용하거나 폴더를 지정하세요.")
    val files=mutableListOf<SpaceEntry>()
    val now=System.currentTimeMillis()
    val budget=IndexBudget()
    val media=IndexedMedia()
    val source=MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val fields=arrayOf(MediaStore.MediaColumns._ID,MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.RELATIVE_PATH,MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.MIME_TYPE,MediaStore.MediaColumns.IS_PENDING,MediaStore.MediaColumns.DATE_MODIFIED)
    val complete=ctx.contentResolver.walkRows(source,fields) { row ->
        if(row.position>=ROW_LIMIT) return@walkRows false
        // Directories have no media MIME type. Never inspect a file still being written.
        if(!row.isNull(0) && !row.isNull(4) && row.getInt(5)==0) {
            val uri=ContentUris.withAppendedId(source,row.getLong(0)).toString()
            val folder=row.getString(2)?.trim('/').orEmpty()
            val name=row.getString(1).orEmpty()
            if(!budget.reserve(uri,name,folder)) return@walkRows false
            val size=row.sizeOrUnknown(3)
            files.add(SpaceEntry(uri,name,folder,size,row.modified(6,true,now)))
            media.include(row.getString(4).orEmpty(),size)
        }
        true
    }
    currentCoroutineContext().ensureActive()
    if(!complete && files.isEmpty()) return SpaceRead(note=if(budget.limited)"메타데이터 한도 도달 · 더 작은 폴더를 지정하세요."
        else "미디어 목록을 읽지 못했습니다. 권한 또는 선택 폴더를 확인하세요.")
    return SpaceRead(FileIndex(files,!complete,budget.limited),media=media)
}

// Use one scope at a time. A selected tree is never added to the MediaStore totals.
private suspend fun readFolder(ctx:Context,tree:Uri):SpaceRead {
    if(tree.scheme!=ContentResolver.SCHEME_CONTENT || !DocumentsContract.isTreeUri(tree))
        return SpaceRead(note="올바른 로컬 폴더를 선택하세요.")
    val dirs=ArrayDeque<Pair<String,String>>()
    val seen=hashSetOf<String>()
    val root=DocumentsContract.getTreeDocumentId(tree)
    val files=mutableListOf<SpaceEntry>()
    val now=System.currentTimeMillis()
    val budget=IndexBudget()
    seen.add(root)
    dirs.add(root to "")
    var folders=1
    var scanned=0
    var partial=false
    val fields=arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_FLAGS,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED)
    while(dirs.isNotEmpty() && scanned<ROW_LIMIT && !budget.limited) {
        currentCoroutineContext().ensureActive()
        val (id,branch)=dirs.removeFirst()
        val children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id)
        val complete=ctx.contentResolver.walkRows(children,fields) { row ->
            if(++scanned>ROW_LIMIT) return@walkRows false
            val child=row.getString(0)
            if(child.isNullOrBlank()) {
                partial=true
            } else if(child !in seen) {
                val name=row.getString(1).orEmpty()
                if(!budget.reserve(child,name,branch)) return@walkRows false
                seen.add(child)
                if(row.getString(3)==DocumentsContract.Document.MIME_TYPE_DIR) {
                    if(folders>=FOLDER_LIMIT) partial=true
                    else {
                        val path=if(branch.isEmpty()) name else "$branch/$name"
                        if(path.length>512) partial=true
                        else {
                            dirs.add(child to path)
                            folders++
                        }
                    }
                } else if(row.getInt(4) and DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT!=0) {
                    partial=true
                } else {
                    val document=DocumentsContract.buildDocumentUriUsingTree(tree,child).toString()
                    if(!budget.reserve(document,name,branch)) return@walkRows false
                    files.add(SpaceEntry(document,name,branch,row.sizeOrUnknown(2),row.modified(5,false,now)))
                }
            }
            true
        }
        if(!complete) partial=true
    }
    currentCoroutineContext().ensureActive()
    if(partial && files.isEmpty()) return SpaceRead(note=if(budget.limited)"메타데이터 한도 도달 · 더 작은 폴더를 지정하세요."
        else "선택한 폴더에 접근할 수 없습니다. 다른 로컬 폴더를 선택하세요.")
    return SpaceRead(FileIndex(files,partial || dirs.isNotEmpty(),budget.limited))
}

internal suspend fun readSpace(ctx:Context,tree:Uri?):SpaceRead = try {
    withTimeoutOrNull(30_000L) {
        withContext(Dispatchers.IO) {
            if(tree==null) readMedia(ctx) else readFolder(ctx,tree)
        }
    } ?: SpaceRead(note="30초 제한에 도달했습니다. 작은 하위 폴더를 선택하세요.")
} catch(e:CancellationException) {
    throw e
} catch(_:Exception) {
    SpaceRead(note="분석할 수 없습니다. 권한과 선택한 폴더를 확인하세요.")
}
