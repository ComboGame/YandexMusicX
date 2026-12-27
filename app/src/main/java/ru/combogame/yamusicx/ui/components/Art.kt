package ru.combogame.yamusicx.ui.components

import android.graphics.*
import androidx.core.graphics.createBitmap
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.palette.graphics.Palette
import ru.combogame.yamusicx.Sample
import kotlin.math.sin
import kotlin.random.Random

class Art(bitmap: Bitmap, sample: Sample? = null) {
    constructor(sample: Sample) : this(landscape(sample), sample)
    val cover = bitmap.asImageBitmap()
    private val palette = Palette.from(bitmap).maximumColorCount(12).generate()
    val secondary = (palette.lightVibrantSwatch ?: palette.darkVibrantSwatch ?: palette.mutedSwatch)
        ?.let { UiColor(it.rgb) }
    val tint = UiColor(((if (sample == null) palette.vibrantSwatch else if (sample == Sample.Eclipse) palette.darkVibrantSwatch else palette.mutedSwatch) ?: palette.dominantSwatch)?.rgb ?: 0xff303035.toInt())
}

// Deterministic local artwork. Draw once per sample, off the UI thread.
private fun landscape(sample: Sample): Bitmap {
    val red = sample == Sample.Eclipse
    val random = Random(231 + sample.ordinal)
    val image = createBitmap(1024, 1024)
    val canvas = Canvas(image)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val x = if (red) 512f else 682f
    val y = if (red) 443f else 351f
    val sky = if (red) intArrayOf(0xffffb471.toInt(), 0xffbd352e.toInt(), 0xff581922.toInt(), 0xff140f20.toInt())
        else intArrayOf(0xfffffbe9.toInt(), 0xffd4ccc2.toInt(), 0xff86888c.toInt(), 0xff414853.toInt())
    paint.shader = RadialGradient(x, y, 770f, sky, floatArrayOf(0f,.35f,.7f,1f), Shader.TileMode.CLAMP)
    canvas.drawPaint(paint)
    paint.shader = null
    repeat(1900) {
        paint.color = Color.argb(random.nextInt(20, 180), 255, 246, 232)
        canvas.drawCircle(random.nextFloat()*1024, random.nextFloat()*720, random.nextFloat()*1.7f, paint)
    }
    paint.color = 0xffffefd3.toInt()
    canvas.drawCircle(x,y,if (red) 226f else 98f,paint)
    if (red) {
        paint.shader = LinearGradient(x,220f,x,660f,0xff210f1b.toInt(),0xff922825.toInt(),Shader.TileMode.CLAMP)
        canvas.drawCircle(x-4,y+12,223f,paint)
        paint.shader = null
    }
    repeat(9) { layer ->
        val shade = 9 - layer
        paint.color = if (red) Color.rgb(16+shade*16,9+shade*5,18+shade*4)
            else Color.rgb(9+shade*18,16+shade*18,25+shade*17)
        val ridge = Path()
        ridge.moveTo(0f,1024f)
        var noise = 0f
        for (i in 0..1024) {
            noise = noise*.96f + random.nextFloat()*7-3.5f
            val h = (if (red) 600 else 400) + layer*(if (red) 48 else 74)
            ridge.lineTo(i.toFloat(), h + noise + 75*sin(i*.006f+layer*3) + 32*sin(i*.018f+layer))
        }
        ridge.lineTo(1024f,1024f)
        canvas.drawPath(ridge,paint)
    }
    return image
}

