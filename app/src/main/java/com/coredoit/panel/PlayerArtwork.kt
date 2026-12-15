package com.coredoit.panel

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import kotlin.math.*
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope

internal data class Backdrop(val type:Int=0,val blur:Int=64,val light:Int=62,val saturation:Int=115,
    val shade:Int=32,val zoom:Int=120,val color:Int=0x273041,val motion:Boolean=true,
    val fade:Boolean=true,val tint:Boolean=true,val uri:String="")
internal data class Art(val cover:ImageBitmap,val back:ImageBitmap,val accent:Color,val base:Color,val fallback:Boolean=false)

// A small separable box filter keeps the same result on Android 10 and newer.
internal fun boxPass(input:IntArray,width:Int,height:Int,radius:Int):IntArray {
    val out=IntArray(input.size)
    val count=radius*2+1
    for(y in 0 until height) {
        var r=0;var g=0;var b=0
        fun add(i:Int,k:Int) {
            val c=input[y*width+i.coerceIn(0,width-1)]
            r+=((c shr 16) and 255)*k
            g+=((c shr 8) and 255)*k
            b+=(c and 255)*k
        }
        for(i in -radius..radius) add(i,1)
        for(x in 0 until width) {
            out[x*height+y]=0xff000000.toInt() or ((r/count) shl 16) or ((g/count) shl 8) or (b/count)
            add(x-radius,-1);add(x+radius+1,1)
        }
    }
    return out
}

internal fun sleeveTone(px:IntArray):Int {
    if(px.isEmpty()) return 0x596f87
    var r=0L;var g=0L;var b=0L;var n=0L
    for(p in px){
        val x=p shr 16 and 255;val y=p shr 8 and 255;val z=p and 255
        // Prefer colourful midtones over deep shadows and reflected highlights.
        val luma=(54*x+183*y+19*z)/256
        val weight=(1L+maxOf(x,y,z)-minOf(x,y,z)) * (16+minOf(luma,255-luma))
        r+=x*weight;g+=y*weight;b+=z*weight;n+=weight
    }
    return ((r/n).toInt() shl 16) or ((g/n).toInt() shl 8) or (b/n).toInt()
}

internal fun blurRadius(type:Int,blur:Int):Int =
    if (type in 1..3) 0 else (blur.coerceIn(0,100)*0.17f).roundToInt()

internal class ArtCache(private val ctx:Context) {
    private val covers=android.util.LruCache<String,Bitmap>(3)
    private val backgrounds=android.util.LruCache<String,Bitmap>(5)
    private fun cover(song:Song?):Bitmap {
        val key=song?.uri.orEmpty()
        covers.get(key)?.let {return it}
        val embedded=if(key.startsWith("content:")) runCatching {
            android.media.MediaMetadataRetriever().use { reader ->
                reader.setDataSource(ctx,Uri.parse(key))
                reader.embeddedPicture?.let { bytes ->
                    val opts=BitmapFactory.Options().apply {inJustDecodeBounds=true}
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
                    opts.inJustDecodeBounds=false
                    opts.inSampleSize=ceil(max(opts.outWidth,opts.outHeight)/1280.0).toInt().coerceAtLeast(1)
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
                }
            }
        }.getOrNull() else null
        val result=embedded ?: coverResource(key)?.let { decodeCover(ctx,it,960) } ?: ImageBitmap(900,900).also { image->
            CanvasDrawScope().draw(Density(1f),LayoutDirection.Ltr,Canvas(image),Size(900f,900f)){drawSleeve(song)}
        }.asAndroidBitmap()
        covers.put(key,result)
        return result
    }
    private val photos=android.util.LruCache<String,Bitmap>(2)
    private fun external(uri:String):Bitmap? {
        photos.get(uri)?.let{return it}
        return runCatching {
            android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(ctx.contentResolver,Uri.parse(uri))){decoder,info,_->
                decoder.allocator=android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                val scale=min(1f,1600f/max(info.size.width,info.size.height))
                decoder.setTargetSize(max(1,(info.size.width*scale).roundToInt()),max(1,(info.size.height*scale).roundToInt()))
            }.also {photos.put(uri,it)}
        }.getOrNull()
    }
    suspend fun load(song:Song?,prefs:Backdrop):Art=withContext(Dispatchers.IO){
        val image=cover(song)
        val photo=if(prefs.type>=4 && prefs.uri.isNotEmpty()) external(prefs.uri) else null
        val src=photo ?: image
        val sample=Bitmap.createScaledBitmap(image,36,36,true)
        val px=IntArray(1296)
        sample.getPixels(px,0,36,0,0,36,36)
        val base=Color(0xff000000.toInt() or sleeveTone(px))
        val accent=if(prefs.tint) lerp(base,Color.White,.58f) else Color.White
        val radius=blurRadius(prefs.type,prefs.blur)
        val key=if(photo==null) "${song?.uri}:$radius" else "${prefs.uri}:$radius"
        val blurred=if(radius<=0) src else backgrounds.get(key) ?: run {
            val scale=192f/max(src.width,src.height)
            val w=max(1,(src.width*scale).roundToInt()); val h=max(1,(src.height*scale).roundToInt())
            val small=Bitmap.createScaledBitmap(src,w,h,true)
            var data=IntArray(w*h)
            small.getPixels(data,0,w,0,0,w,h)
            repeat(3){data=boxPass(boxPass(data,w,h,radius),h,w,radius)}
            Bitmap.createBitmap(data,w,h,Bitmap.Config.ARGB_8888).also {backgrounds.put(key,it)}
        }
        Art(image.asImageBitmap(),blurred.asImageBitmap(),accent,base,prefs.type>=4 && photo==null)
    }
}

@Composable internal fun PlayerBackground(art:Art?,prefs:Backdrop) {
    val matrix=remember(prefs.light,prefs.saturation){
        val sat=ColorMatrix().apply{setToSaturation(prefs.saturation/100f)}
        val level=prefs.light/100f
        for(i in 0..2) for(j in 0..2) sat[i,j]=sat[i,j]*level
        ColorFilter.colorMatrix(sat)
    }
    val resumed=LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState().value==Lifecycle.State.RESUMED
    val move=remember {Animatable(0f)}
    LaunchedEffect(prefs.motion,resumed) {
        if(prefs.motion && resumed) while(true) {
            move.animateTo(1f,tween(23000,easing=LinearEasing));move.animateTo(0f,tween(23000,easing=LinearEasing))
        } else move.snapTo(0f)
    }
    Box(Modifier.fillMaxSize().clipToBounds().background(Color(0xff121318))){
        Crossfade(art,animationSpec=tween(if(prefs.fade)1200 else 0),label="앨범 배경"){ data->
            if(data!=null && prefs.type in 2..3){
                val c=if(prefs.type==3) Color(prefs.color or 0xff000000.toInt()) else data.base
                val dark=lerp(Color.Black,c,prefs.light/100f)
                val other=if(prefs.type==3) dark else lerp(dark,Color.Black,.8f)
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(dark,other))))
            } else if(data!=null) Image(data.back,null,Modifier.fillMaxSize().graphicsLayer{
                scaleX=prefs.zoom/100f+move.value*.06f;scaleY=scaleX
                translationX=size.width*move.value*.018f
            },contentScale=ContentScale.Crop,colorFilter=matrix)
            if (data!=null && prefs.type==0 && prefs.tint && prefs.blur>0) {
                val glow=lerp(Color.Black,data.base,prefs.light/100f)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
                    glow.copy(alpha=.32f), Color.Transparent, Color.Black.copy(alpha=.25f)
                ))))
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha=prefs.shade/100f))
            .background(Brush.radialGradient(listOf(Color.Transparent,Color.Black.copy(.36f)),radius=LocalConfiguration.current.screenWidthDp*LocalDensity.current.density*.8f)))
    }
}
