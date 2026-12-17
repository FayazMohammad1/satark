package org.satark.satark_mobile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.Image
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

internal class ChatOcr(hindi:Boolean=false) : AutoCloseable {
    private val recognizer = if (hindi) TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        else TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    private fun tint(bitmap:Bitmap, box:Rect):Int {
        // Sample the bubble padding as well as the line interior, in light and dark themes.
        var green=0
        var total=0
        for (i in 0..10) {
            val x=(box.left-bitmap.width/100+(box.width()+bitmap.width/50)*i/10).coerceIn(0,bitmap.width-1)
            for (y in listOf(box.top,box.centerY(),box.bottom)) {
                val pixel=bitmap.getPixel(x,y.coerceIn(0,bitmap.height-1))
                if (Color.green(pixel)-Color.red(pixel)>17 && Color.green(pixel)-Color.blue(pixel)>7) green++
                total++
            }
        }
        return if (green*2>total) 1 else 0
    }

    fun read(bitmap: Bitmap, done: (ChatFrame?) -> Unit) {
        try {
            recognizer.process(InputImage.fromBitmap(bitmap,0)).addOnCompleteListener { task ->
                val frame=runCatching {
                    val lines=task.result.textBlocks.flatMap { block ->
                        block.lines.mapNotNull { line ->
                            line.boundingBox?.let { b -> ChatLine(line.text,b.left,b.top,b.right,b.bottom,tint(bitmap,b)) }
                        }
                    }
                    ChatLayout.parse(lines,bitmap.width,bitmap.height)
                }.getOrNull()
                if (frame==null || frame.number!=null || frame.bubbles.isEmpty()) {
                    bitmap.recycle()
                    done(frame)
                } else retryTitle(bitmap,frame,done)
            }
        } catch (_: Exception) {
            bitmap.recycle()
            done(null)
        }
    }

    // OCR can merge the contact number with a video icon, or split the country code
    // into a separate box. Retry just the title at higher resolution, never infer digits.
    private fun retryTitle(bitmap:Bitmap,frame:ChatFrame,done:(ChatFrame?)->Unit) {
        val title=try {
            val crop=Bitmap.createBitmap(bitmap,bitmap.width*13/100,0,bitmap.width*66/100,
                minOf(bitmap.width*22/100,bitmap.height*13/100))
            try { Bitmap.createScaledBitmap(crop,crop.width*2,crop.height*2,true) }
            finally { crop.recycle() }
        } catch (_: Exception) { done(frame); return }
        finally { bitmap.recycle() }
        try {
            recognizer.process(InputImage.fromBitmap(title,0)).addOnCompleteListener { result ->
                val number=runCatching {
                    val lines=result.result.textBlocks.flatMap { block ->
                        block.lines.mapNotNull { line ->
                            line.boundingBox?.let { b -> ChatLine(line.text,b.left,b.top,b.right,b.bottom) }
                        }
                    }
                    ChatLayout.headerNumber(lines,title.width*2,title.height*9)
                }.getOrNull()
                title.recycle()
                done(frame.copy(number=number))
            }
        } catch (_: Exception) {
            title.recycle()
            done(frame)
        }
    }

    override fun close() = recognizer.close()

    companion object {
        fun sample() = Bitmap.createBitmap(880,1100,Bitmap.Config.ARGB_8888).also {
            val canvas = Canvas(it)
            canvas.drawColor(Color.rgb(241,238,232))
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 42f }
            canvas.drawText("+91 90000 00000",160f,104f,paint)
            fun bubble(x:Float,y:Float,w:Float,text:String,mine:Boolean) {
                paint.color = if (mine) Color.rgb(199,247,183) else Color.WHITE
                canvas.drawRoundRect(x,y,x+w,y+110,22f,22f,paint)
                paint.color = Color.BLACK
                canvas.drawText(text,x+22,y+66,paint)
            }
            bubble(25f,280f,570f,"Can we meet tomorrow?",false)
            bubble(425f,440f,430f,"Yes, after lunch.",true)
            bubble(25f,600f,500f,"See you at the cafe.",false)
        }

        fun frame(image: Image): Bitmap {
            val plane = image.planes.first()
            require(plane.pixelStride==4)
            val padded = Bitmap.createBitmap(plane.rowStride/4,image.height,Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(plane.buffer)
            if (padded.width==image.width) return padded
            return try {
                Bitmap.createBitmap(image.width,image.height,Bitmap.Config.ARGB_8888).also {
                    Canvas(it).drawBitmap(padded,0f,0f,null)
                }
            }
            finally { padded.recycle() }
        }

        // Locate the round green WhatsApp mic/send control in the shared window.
        // Mask from above the composer before fingerprinting or creating any ML Kit input.
        // App sharing gives us no reliable cross-app IME inset. Skip unrecognised layouts.
        fun maskComposer(bitmap:Bitmap):Boolean {
            val w=bitmap.width
            val h=bitmap.height
            if (w<200 || h<w) return false
            val step=maxOf(1,w/200)
            val pixels=IntArray(w)
            var top=-1
            var gap=0
            var widest=0
            for (y in h/4 until h step step) {
                bitmap.getPixels(pixels,0,w,0,y,w,1)
                fun green(x:Int):Boolean {
                    val pixel=pixels[x]
                    val g=Color.green(pixel)
                    return g>=92 && g-Color.red(pixel)>55 && g-Color.blue(pixel)>16
                }
                val band=(w*81/100 until w step step).filter { green(it) }
                val span=if (band.isEmpty()) 0 else band.last()-band.first()+step
                if (span>w*.025 && span<w*.18 && band.size>=4 &&
                    band.first()+band.last() in (w*178/100)..(w*193/100) &&
                    !green(w*79/100)) {
                    if (top<0) top=y
                    gap=0
                    widest=maxOf(widest,span)
                } else if (top>=0 && ++gap>=3) {
                    val height=y-top-2*step
                    if (widest in (w*8/100)..(w*17/100) && height.toDouble() in (widest*.70)..(widest*1.25)) {
                        Canvas(bitmap).drawRect(0f,top-w*.025f,w.toFloat(),h.toFloat(),
                            Paint().apply { color=Color.BLACK })
                        return true
                    }
                    top=-1
                    widest=0
                }
            }
            return false
        }

        fun fingerprint(bitmap: Bitmap): Int {
            val small = Bitmap.createScaledBitmap(bitmap,64,96,true)
            val pixels = IntArray(64*96)
            small.getPixels(pixels,0,64,0,0,64,96)
            if (small !== bitmap) small.recycle()
            return pixels.contentHashCode()
        }
    }
}
