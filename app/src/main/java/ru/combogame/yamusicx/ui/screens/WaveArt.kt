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
import ru.combogame.yamusicx.PERSONAL
import ru.combogame.yamusicx.ui.theme.Green
import ru.combogame.yamusicx.ui.components.Art
import ru.combogame.yamusicx.playback.WaveLevel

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

private val personalColors = listOf(
    Spectrum(Color(0xFF49F5B0),Color(0xFF7374FF),0),
    Spectrum(Color(0xFFFFB25A),Color(0xFFFF427B),1),
    Spectrum(Color(0xFF65E5FF),Color(0xFF6550FF),2),
    Spectrum(Color(0xFFE2A2FF),Color(0xFFFF5189),3),
    Spectrum(Color(0xFFDCFF6B),Color(0xFF00D6CB),4),
    Spectrum(Color(0xFFFF947E),Color(0xFF9C64FF),5)
)

@Composable
internal fun waveColors(key: String, songId: String?, art: Art?): Spectrum {
    val base = if (key == PERSONAL && songId != null) {
        personalColors[Math.floorMod(songId.hashCode(),personalColors.size)]
    } else spectrum(key)
    if (art == null) return base
    // Keep dark or monochrome covers legible on OLED.
    fun Color.vividness() = ((maxOf(red,green,blue)-minOf(red,green,blue))*2.5f).coerceIn(0f,1f)
    val accent = art.secondary ?: art.tint
    val primary = lerp(art.tint, base.a, .92f-.60f*art.tint.vividness())
    val secondary = lerp(accent, base.b, .94f-.50f*accent.vividness())
    return Spectrum(lerp(primary, Color.White, .21f), lerp(secondary, Color.White, .10f), base.shape)
}

private enum class Form { Silk, Orbit, Petals, Aurora, Pulse, Hourglass, Shell, Magnet, Helix, Tide }

// Each point has a centre and a vector across the ribbon. Only these two curves
// need trigonometry, all the individual threads are interpolated between them.
private class Ribbon(val count: Int) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val dx = FloatArray(count)
    val dy = FloatArray(count)
    private val angles = FloatArray(count) { it*TAU/count }
    val cosines = FloatArray(count) { cos(angles[it]) }
    private val sines = FloatArray(count) { sin(angles[it]) }

    fun add(form: Form, weight: Float, w: Float, h: Float, t: Float, k: Float, s: Float, lean: Float, amp: Float) {
        val width = w*weight
        val height = h*weight
        val beat = .014f*amp
        val sway = sin(t+k)
        val turn = cos(t+s)
        for (i in angles.indices) {
            val u = angles[i]
            val c = cosines[i]
            val d = sines[i]
            var px = (.414f+beat)*c
            var py = (.396f+beat)*d
            val vx: Float
            val vy: Float
            when (form) {
                Form.Silk -> {
                    val r = .044f*sin(3*u+t+k)+.024f*cos(5*u-2*t+s)
                    val roll = 3*u-t+s+.63f*sin(2*u+t+k)
                    val spread = .081f+.039f*cos(2*u+t+k)+beat
                    px += r*c+.025f*sin(2*u-t+s)
                    py += r*d+.051f*lean*c+.02f*sin(2*u+.24f*sway)
                    vx = spread*(c*cos(roll)-d*sin(roll)*.65f)
                    vy = spread*(d*cos(roll)+c*sin(roll)*.65f)
                }
                Form.Orbit -> {
                    // Oppositely tilted elliptical orbits, with two moving nodes.
                    px += .069f*d*sway
                    py += .038f*c*turn
                    vx = .132f*d+.051f*c*turn
                    vy = .116f*c-.063f*d*sway
                }
                Form.Petals -> {
                    val petal = cos(6*u-t+k+.45f*sin(3*u+t+s))
                    val r = .054f*petal-.018f
                    px += c*r
                    py += d*r
                    vx = (.081f+beat)*c+.091f*d*petal
                    vy = (.077f+beat)*d-.091f*c*petal
                }
                Form.Aurora -> {
                    // A broad curtain drifting vertically in short, staggered folds.
                    val fold = sin(11*c+2*t+s)
                    px += .033f*sin(6*d+t+k)
                    py += .049f*fold+.043f*c*sway
                    vx = .045f*cos(5*d-t+k)
                    vy = .132f+.051f*cos(8*c+t+k)+beat
                }
                Form.Pulse -> {
                    val crest = .5f+.5f*cos(14*u+2*t+s+sin(5*u-t))
                    val r = (.063f+beat)*crest*crest-.035f+.033f*sin(3*u-t+k)
                    val spread = .041f+.038f*crest+beat
                    px += r*c
                    py += r*d
                    vx = spread*c+.025f*d*sway
                    vy = spread*d-.025f*c*sway
                }
                Form.Hourglass -> {
                    val bend = .086f*sway+.062f*lean
                    px = (.31f+beat)*sin(2*u)+.151f*c+bend*d
                    py += .026f*sin(3*u+t+s)
                    vx = .125f*c-.069f*d*turn
                    vy = .093f*sin(3*u+t+k)
                }
                Form.Shell -> {
                    val spiral = 4*u+t+k+.59f*sin(2*u-t+s)
                    val curl = .072f*sin(spiral)
                    px += curl*d-.03f*c
                    py -= curl*c+.03f*d
                    vx = .114f*cos(spiral)+beat*c
                    vy = .114f*sin(spiral)+beat*d
                }
                Form.Magnet -> {
                    // Square shoulders with field lines pinched at opposing poles.
                    val pole = sin(2*u+t+k)
                    px += .154f*c*d*d+.019f*turn*d
                    py += .142f*d*c*c+.023f*sway*c
                    vx = .119f*pole*c
                    vy = -.107f*pole*d
                }
                Form.Helix -> {
                    val spin = 7*u-2*t+s+.52f*sin(3*u+t+k)
                    val r = .032f*cos(3*u+t+k)
                    px += r*c
                    py += r*d
                    vx = (.095f+beat)*cos(spin)
                    vy = (.095f+beat)*sin(spin)
                }
                Form.Tide -> {
                    val ripple = sin(5*d+t+s)
                    px += .064f*ripple+.037f*d*turn
                    py += .052f*sin(5*c-2*t+k)
                    vx = .124f*cos(4*d-t+k)
                    vy = .069f*ripple+.049f*c*sway
                }
            }
            x[i] += width*(.5f+px)
            y[i] += height*(.51f+py)
            dx[i] += width*vx
            dy[i] += height*vy
        }
    }

    fun clear() {
        x.fill(0f)
        y.fill(0f)
        dx.fill(0f)
        dy.fill(0f)
    }
}

private fun DrawScope.drawCrest(path: Path, brush: Brush, stroke: Stroke, t: Float, k: Float, s: Float, amp: Float) {
    val w = size.width
    val h = size.height
    val lift = .033f*sin(t+k)
    val curl = .062f*cos(t+s)
    val bend = .075f+.017f*amp
    for (j in 0..16) {
        val v = j/8f-1f
        path.reset()
        path.moveTo(-.04f*w, (.116f+lift+v*bend)*h)
        path.cubicTo(.26f*w,(.112f+curl-v*.125f)*h, .70f*w,(.116f-curl+v*.112f)*h,
            1.04f*w,(.116f-lift-v*bend)*h)
        drawPath(path,brush,alpha=.21f+.18f*(1f-abs(v)),style=stroke)
    }
}

// Integrate speed instead of restarting the animation on pause or track changes.
@Composable
internal fun WaveSilk(
    key: String, animated: Boolean, modifier: Modifier, banner: Boolean = false,
    songId: String? = null, playing: Boolean = false, colors: Spectrum = spectrum(key)
) {
    val motion = animated && android.animation.ValueAnimator.areAnimatorsEnabled()
    val duration = if (motion) 850 else 0
    val left = animateColorAsState(colors.a, tween(duration), label="Рассвет")
    val right = animateColorAsState(colors.b, tween(duration), label="Сумерки")
    val seed = remember(songId,key) { kotlin.random.Random((songId ?: key).hashCode()).let {
        Triple(it.nextFloat()*TAU, it.nextFloat()*TAU, it.nextFloat()*2f-1f)
    } }
    val fold = animateFloatAsState(seed.first, tween(duration), label="Изгиб")
    val twist = animateFloatAsState(seed.second, tween(duration), label="Поворот")
    val tilt = animateFloatAsState(seed.third, tween(duration), label="Наклон")
    val ribbon = remember(banner) { Ribbon(if (banner) 80 else 144) }
    val form = remember(songId,key) { Form.entries.random(kotlin.random.Random((songId ?: key).hashCode())) }
    // Keep the intermediate contour even if another song starts mid-transition.
    val weights = if (banner) emptyList() else Form.entries.map {
        animateFloatAsState(if (it == form) 1f else 0f, tween(duration), label="Контур $it")
    }
    val phase = remember { mutableFloatStateOf(.86f) }
    val amplitude = remember { mutableFloatStateOf(0f) }
    val active by rememberUpdatedState(playing)
    val paused by rememberUpdatedState(songId != null && !playing)
    LaunchedEffect(motion) {
        if (!motion) {
            amplitude.floatValue = 0f
            return@LaunchedEffect
        }
        var previous = 0L
        var speed = if (paused) .14f else .65f
        while (true) withInfiniteAnimationFrameNanos { now ->
            if (previous == 0L) previous = now
            val elapsed = now - previous
            if (elapsed < (if (paused) 36_000_000L else 14_000_000L)) return@withInfiniteAnimationFrameNanos
            previous = now
            val dt = (elapsed / 1e9f).coerceAtMost(.06f)
            val level = if (active) WaveLevel.current() else null
            val target = ((level ?: 0f) * 2.8f).coerceAtMost(1f)
            val amp = amplitude.floatValue
            amplitude.floatValue = amp + (target-amp)*dt*(if (target > amp) 14f else 4f)
            speed += ((if (paused) .14f else .65f) - speed)*dt*4f
            phase.floatValue = (phase.floatValue + dt*(speed + amp*.46f)) % TAU
        }
    }

    Box(modifier.clipToBounds().drawWithCache {
        val w = size.width
        val h = size.height
        val path = Path()
        val stroke = Stroke(width=max(1f,w*.00185f),cap=StrokeCap.Round)
        val count = ribbon.count
        val x = ribbon.x
        val y = ribbon.y
        val dx = ribbon.dx
        val dy = ribbon.dy
        val a = left.value
        val b = right.value
        fun light(c:Color,at:Float) = Brush.radialGradient(listOf(c.copy(if(banner) .72f else .55f),
            c.copy(if(banner) .09f else .13f),Color.Transparent),Offset(at*w,h*.5f),w*.52f)
        val glowA = light(a,.14f)
        val glowB = light(b,.86f)
        val fibre = Brush.linearGradient(0f to a,.28f to lerp(a,Color.White,.42f),.5f to lerp(a,b,.54f),
            .76f to lerp(b,Color.White,.48f),1f to b,start=Offset(w*.08f,h*.8f),end=Offset(w*.92f,h*.2f))
        val vignette = Brush.verticalGradient(0f to Color.Black,(if (banner) .14f else .088f) to Color.Transparent,
            .86f to Color.Transparent,1f to Color.Black)
        val center = Offset(w*.5f,h*.535f)
        val shade = Brush.radialGradient(0f to Color.Black, .49f to Color.Black.copy(.86f),
            .72f to Color.Black.copy(.51f),1f to Color.Transparent,center=center,radius=w*.525f)
        val title = Offset(w*.5f,h*.116f)
        val veil = Brush.radialGradient(listOf(Color.Black.copy(.72f),Color.Black.copy(.54f),Color.Transparent),
            center=title,radius=w*.39f)
        val crest = Brush.horizontalGradient(listOf(a,lerp(a,b,.5f),b))
        onDrawBehind {
            val t = phase.floatValue
            val k = fold.value
            val s = twist.value
            val lean = tilt.value
            val amp = amplitude.floatValue
            val levels = if (banner) 24 else 30
            if (banner) {
                drawRect(glowA)
                drawRect(glowB)
                for (i in 0 until count) {
                    val u = i*TAU/count
                    val c = ribbon.cosines[i]
                    val wave = sin(2*u+.24f*sin(t))
                    val roll = 3*u+t+.42f*sin(2*t+u)
                    val thickness = .75f+.23f*cos(roll+u)
                    x[i] = w*(.5f+c*.58f+.028f*sin(2*u+t))
                    y[i] = h*(.5f+wave*.23f-c*.09f+.047f*sin(t*2+u*3))
                    dx[i] = w*(.055f*cos(roll)+.046f*c)*thickness
                    dy[i] = h*(.21f*sin(roll)+.09f*wave)*thickness
                }
            } else {
                val drift = .27f*h*sin(t+k)
                translate(top=drift) { drawRect(glowA) }
                translate(top=-drift) { drawRect(glowB) }
                drawCrest(path,crest,stroke,t,k,s,amp)
                ribbon.clear()
                var sum = 0f
                for (i in weights.indices) sum += weights[i].value
                for (i in weights.indices) {
                    val weight = weights[i].value
                    if (weight > 0f) ribbon.add(Form.entries[i],weight/sum,w,h,t,k,s,lean,amp)
                }
            }
            val shine = .58f*sin(t*2)
            for (j in 0..levels) {
                val v = 2f*j/levels-1
                path.reset()
                path.moveTo(x[0]+v*dx[0],y[0]+v*dy[0])
                for (i in 1 until count) path.lineTo(x[i]+v*dx[i],y[i]+v*dy[i])
                path.close()
                val gloss = (1f-abs(v-shine)).coerceAtLeast(0f)
                drawPath(path,fibre,alpha=(.34f+.52f*gloss.pow(4)+.12f*abs(v))*
                    (if(banner) .47f else 1f),style=stroke)
            }
            if (banner) drawRect(Color.Black.copy(.21f)) else {
                for (i in 1..68) {
                    val u = i*2.39996f+k+t
                    val radius = .40f+.102f*cos(i*7f+s+t)+.026f*amp
                    val c = cos(u)
                    drawCircle(if(c<0) a else b, (.6f+.42f*(1+sin(i*9f+k))+amp*.45f).dp.toPx(),
                        Offset(w*(.5f+radius*c),h*(.5f+radius*sin(u)+.045f*lean*c)),
                        alpha=.46f+.34f*cos(i*4f+t*2+s))
                }
                scale(1f,.88f*h/w,pivot=center) { drawRect(shade) }
                drawCircle(veil,radius=w*.39f,center=title)
            }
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
