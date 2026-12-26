package ru.combogame.yamusicx.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*
import ru.combogame.yamusicx.ui.theme.Green

private const val TAU = 6.2831855f
internal data class Spectrum(val a:Color,val b:Color,val shape:Int)

@Composable
internal fun spectrum(key:String):Spectrum = when(key) {
    "mood:energetic", "activity:workout", "genre:rock" -> Spectrum(Color(0xFFFFC45C),Color(0xFFFF396D),0)
    "mood:calm", "activity:fall-asleep", "genre:electronics" -> Spectrum(Color(0xFF67F6FF),Color(0xFF9861FF),1)
    "mood:happy", "activity:driving", "genre:pop" -> Spectrum(Color(0xFFFFFF87),Color(0xFFFF8B33),2)
    "mood:sad", "activity:study-background", "genre:rap" -> Spectrum(Color(0xFF91BCFF),Color(0xFF5C64FA),3)
    else -> Spectrum(lerp(Green,Color(0xFF50FFD2),.53f),Color(0xFF7674FF),4)
}

// All lanes share the same moving centre line. The twisting cross-section
// narrows at the fold and spreads at the two ends of the loop.
@Composable
internal fun WaveSilk(key:String, animated:Boolean, modifier:Modifier, banner:Boolean=false) {
    val ink = spectrum(key)
    val motion = if(animated) rememberInfiniteTransition(label="Волна").animateFloat(
        0f,TAU,infiniteRepeatable(tween(11800,easing=LinearEasing)),label="Виток") else null
    val change=tween<Color>(if(animated) 640 else 0)
    val left=animateColorAsState(ink.a,change,label="Рассвет")
    val right=animateColorAsState(ink.b,change,label="Сумерки")
    val energy=animateFloatAsState(when(ink.shape) {0->1f; 1,3->.15f; else->.58f},
        tween(if(animated) 680 else 0),label="Амплитуда")
    Box(modifier.clipToBounds().drawWithCache {
        val w=size.width
        val h=size.height
        val path=Path()
        val stroke=Stroke(width=max(1f,w*.00165f),cap=StrokeCap.Round)
        val count=96
        val x=FloatArray(count+1)
        val y=FloatArray(count+1)
        val dx=FloatArray(count+1)
        val dy=FloatArray(count+1)
        val a=left.value
        val b=right.value
        val mid=lerp(a,b,.54f)
        fun light(c:Color,at:Float)=Brush.radialGradient(listOf(c.copy(if(banner) .72f else .39f),
            c.copy(.12f),Color.Transparent),Offset(at*w,h*.5f),w*.52f)
        val glowA=light(a,.19f)
        val glowB=light(b,.81f)
        val fibre=Brush.linearGradient(0f to a,.28f to lerp(a,Color.White,.42f),.5f to mid,
            .76f to lerp(b,Color.White,.48f),1f to b,start=Offset(w*.08f,h*.8f),end=Offset(w*.92f,h*.2f))
        val vignette=Brush.verticalGradient(0f to Color.Black,.23f to Color.Transparent,.78f to Color.Transparent,1f to Color.Black)
        onDrawBehind {
            val t=motion?.value ?: .86f
            val power=energy.value
            drawRect(glowA)
            drawRect(glowB)
            val levels=if(banner) 30 else 52
            for(i in 0..count) {
                val u=i*TAU/count
                val fold=2*u+.22f*sin(t)
                val wave=sin(fold)
                val twist=3*u+t+.42f*sin(2*t+u)
                val thickness=.75f+.23f*cos(twist+u)
                x[i]=w*(.5f+cos(u)*(if(banner) .58f else .354f)+.028f*sin(fold+t))
                y[i]=h*(.5f+wave*(.193f+.064f*power)-cos(u)*.09f+.047f*sin(t*2+u*3))
                dx[i]=w*(.055f*cos(twist)+.046f*cos(u))*thickness
                dy[i]=h*(.21f*sin(twist)+.09f*wave)*thickness
            }
            for(j in 0..levels) {
                val v=2f*j/levels-1
                path.reset()
                path.moveTo(x[0]+v*dx[0],y[0]+v*dy[0])
                for(i in 1..count) path.lineTo(x[i]+v*dx[i],y[i]+v*dy[i])
                val gloss=(1f-abs(v-.47f*sin(t*2))).coerceIn(0f,1f)
                drawPath(path,fibre,alpha=(.43f+.48f*gloss.pow(4)+.09f*abs(v))*
                    (if(banner) .47f else 1f),style=stroke)
            }
            if(!banner) {
                for(i in 1..62) {
                    val u=i*2.39996f
                    val radius=.49f+.06f*cos(u*5+t)
                    drawCircle(if(cos(u)<0) a else b, (.46f+.47f*(1+sin(u*9))).dp.toPx(),
                        Offset(w*(.5f+radius*cos(u)),h*(.5f+.81f*radius*sin(u)-.1f*cos(u))),
                        alpha=.35f+.28f*cos(u*4+t*2))
                }
            } else drawRect(Color.Black.copy(.21f))
            drawRect(vignette)
        }
    })
}

// Compact, static line sculptures for the four station families.
internal fun Modifier.stationArt(ink:Spectrum) = drawWithCache {
    val r=size.minDimension*.42f
    val path=Path()
    val light=Brush.linearGradient(listOf(ink.a,lerp(ink.a,Color.White,.46f),ink.b))
    val line=Stroke(max(1f,r*.022f))
    for(j in 0..21) {
        val v=j/21f
        for(i in 0..80) {
            val u=i*TAU/80
            val theta=u+v*.93f
            val radius=when(ink.shape) {
                0 -> .75f+.29f*cos(5*theta+v*1.6f)
                1 -> .83f+.15f*sin(3*theta)
                2 -> .79f+.21f*sin(9*theta+v)
                else -> .76f+.24f*cos(4*theta)
            }
            val x=size.width*.5f+r*radius*(if(ink.shape==1) .73f else 1f)*cos(u)
            val y=size.height*.5f+r*radius*(sin(u)*(.44f+.57f*v)-.41f*cos(u)+.35f-v*.7f)
            if(i==0) path.moveTo(x,y) else path.lineTo(x,y)
        }
    }
    onDrawBehind { drawPath(path,light,.8f,style=line) }
}
