package app.splayer.mobile.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.random.Random

// Deterministic scenery: resizing the FM panel changes the framing, never the playback state.
internal fun Modifier.radioLandscape(): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val u = minOf(h / 158f, w / 310f)
    val sun = Offset(.758f * w, .444f * h)
    val water = .697f * h
    val random = Random(73)
    val sky = Brush.verticalGradient(
        0f to Color(0xFF4B528E), .30f to Color(0xFF9484BB),
        .54f to Color(0xFFFF9E92), .72f to Color(0xFFFFCF97), 1f to Color(0xFF45457D),
    )
    val light = Brush.radialGradient(
        listOf(Color(0xFFFFF3AE), Color(0x99FFB47E), Color.Transparent), sun, u * 87f,
    )
    val lake = Brush.verticalGradient(
        listOf(Color(0xFFF5AAA0),Color(0xFFB086AD),Color(0xFF645B99),Color(0xFF333964)),water,h,
    )
    val shade = Brush.horizontalGradient(
        0f to Color(0xEA20244E), .29f to Color(0xB12A2C60),
        .60f to Color(0x1326234C), .75f to Color.Transparent,
    )
    fun ridge(vararg points: Pair<Float, Float>): Path = Path().apply {
        moveTo(0f, h)
        var last = points.first()
        lineTo(last.first * w, last.second * h)
        for ((x, y) in points.drop(1)) {
            for (i in 1..12) {
                val t = i / 12f
                val offset = if (i == 12) 0f else (random.nextFloat() - .5f) * 2.6f * u
                lineTo((last.first * (1 - t) + x * t) * w, (last.second * (1 - t) + y * t) * h + offset)
            }
            last = x to y
        }
        lineTo(w, h)
        close()
    }
    val far = ridge(0f to .35f, .27f to .48f, .43f to .33f, .56f to .53f, .63f to .46f,
        .70f to .55f, .77f to .59f, .86f to .48f, .89f to .50f, 1f to .30f)
    val middle = ridge(0f to .48f, .15f to .32f, .28f to .50f, .38f to .42f, .54f to .58f,
        .61f to .54f, .74f to .69f, .82f to .61f, .85f to .62f, .94f to .45f, 1f to .50f)
    val near = ridge(0f to .44f, .21f to .62f, .36f to .49f, .47f to .58f, .53f to .59f,
        .60f to .68f, .70f to .72f, .77f to .77f, .86f to .68f, .92f to .64f, 1f to .53f)
    val shore = ridge(0f to .52f, .28f to .68f, .43f to .67f, .56f to .8f,
        .69f to .85f, .83f to .98f, .92f to .85f, 1f to .76f)
    val trees = Path()
    fun pine(x: Float, y: Float, height: Float) {
        for (i in 1..6) {
            val b = height * i / 6f
            val r = .15f * b
            trees.moveTo(x, y - height + b - height * .38f)
            trees.lineTo(x - r, y - height + b)
            trees.lineTo(x + r, y - height + b)
            trees.close()
        }
    }
    repeat(95) {
        val t = random.nextFloat()
        pine(w * (.835f + t * .18f), h * (.995f - t * .23f),
            u * (5f + random.nextFloat() * (5f + 28f * t)))
    }
    repeat(84) {
        val t = random.nextFloat()
        pine(w * (.27f + t * .41f), h * (.68f + t * .22f),
            u * (5f + random.nextFloat() * (1 - t) * 26f))
    }
    val birds = Path()
    for ((x,y,r) in listOf(Triple(.555f,.307f,4f),Triple(.597f,.231f,5f),Triple(.64f,.266f,3f))) {
        birds.moveTo(x*w-r*u,y*h-r*u*.42f)
        birds.quadraticTo(x*w-r*u*.22f,y*h-r*u*.54f,x*w,y*h)
        birds.quadraticTo(x*w+r*u*.28f,y*h-r*u*.62f,x*w+r*u,y*h-r*u*.7f)
    }
    val stars = List(44) { Offset(random.nextFloat()*w,random.nextFloat() * .32f*h) }
    val reflections = List(80) {
        val t = random.nextFloat()
        val start = sun.x + u * ((random.nextFloat() - .5f) * (22 + t*38) - 4)
        val y = water + t * (h - water)
        Offset(start, y) to Offset(start + u*(1 + 9*random.nextFloat()),y)
    }
    onDrawBehind {
        drawRect(sky)
        drawRect(light)
        stars.forEachIndexed { i, dot ->
            drawCircle(Color.White.copy(alpha = .46f), if (i%6==0) u*.85f else u*.44f, dot)
        }
        drawCircle(Color(0xFFFFE8B1),u*23f,sun)
        drawPath(birds, Color(0xFF43416B), style = Stroke(width = u*1.1f, cap = StrokeCap.Round))
        drawPath(far, Color(0xFFB87694))
        drawPath(middle, Color(0xFF765E95))
        drawPath(near, Color(0xFF4B497E))
        drawRect(lake,Offset(0f,water),Size(w,h-water))
        reflections.forEachIndexed { i, (a,b) ->
            drawLine(Color(0xFFFFE5A5).copy(alpha = .24f + (i%4) * .13f),a,b,.9f*u,StrokeCap.Round)
        }
        drawPath(shore, Color(0xFF252D55))
        drawPath(trees, Color(0xFF252D55))
        drawRect(shade)
    }
}
