package app.splayer.mobile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.ColorUtils
import java.io.ByteArrayOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Renders selected lyric lines into a shareable PNG poster.
 * Mirrors desktop SPlayer-Next v1.2.1 (src/utils/lyric/poster.ts).
 */
internal object LyricPoster {
    private const val WIDTH = 1080
    private const val PAD_X = 84
    private const val PAD_TOP = 96
    private const val PAD_BOTTOM = 54
    private const val THUMB = 108
    private const val THUMB_RADIUS = 24f
    private const val THUMB_GAP = 28
    private const val HEADER_GAP = 68
    private const val BLOCK_GAP = 42
    private const val SUB_GAP = 10
    private const val WATERMARK_GAP = 44
    private const val WATERMARK_H = 26
    private const val MAX_HEIGHT = 8400

    private fun extractAccent(cover: Bitmap?): Int {
        if (cover == null || cover.isRecycled) return Color.rgb(34, 28, 38)
        return runCatching {
            val tiny = Bitmap.createScaledBitmap(cover, 12, 12, true)
            var r = 0L; var g = 0L; var b = 0L; var n = 0
            for (y in 0 until tiny.height) for (x in 0 until tiny.width) {
                val p = tiny.getPixel(x, y)
                r += Color.red(p); g += Color.green(p); b += Color.blue(p); n++
            }
            if (tiny !== cover) tiny.recycle()
            val avg = Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
            ColorUtils.blendARGB(avg, Color.rgb(20, 18, 24), 0.45f)
        }.getOrDefault(Color.rgb(34, 28, 38))
    }

    private fun makeLayout(text: String, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.18f)
            .setIncludePad(false)
            .build()

    fun renderPng(
        title: String,
        artist: String,
        cover: Bitmap?,
        lines: List<Lrc.Line>,
        includeTrans: Boolean,
        includeRoma: Boolean,
    ): ByteArray {
        val contentWidth = WIDTH - PAD_X * 2
        val mainPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val transPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(175, 255, 255, 255)
            textSize = 34f
        }
        val romaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(128, 255, 255, 255)
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        }

        data class Block(val main: StaticLayout, val trans: StaticLayout?, val roma: StaticLayout?)
        val blocks = ArrayList<Block>(lines.size)
        var lyricHeight = 0
        for ((i, line) in lines.withIndex()) {
            if (line.text.isBlank()) continue
            val m = makeLayout(line.text, mainPaint, contentWidth)
            val t = if (includeTrans && line.translation.isNotBlank()) makeLayout(line.translation.replace('\n', ' '), transPaint, contentWidth) else null
            val r = if (includeRoma && line.romanization.isNotBlank()) makeLayout(line.romanization, romaPaint, contentWidth) else null
            val h = m.height +
                (if (t != null) SUB_GAP + t.height else 0) +
                (if (r != null) SUB_GAP + r.height else 0) +
                (if (i > 0) BLOCK_GAP else 0)
            if (PAD_TOP + THUMB + HEADER_GAP + lyricHeight + h + WATERMARK_GAP + WATERMARK_H + PAD_BOTTOM > MAX_HEIGHT) {
                break
            }
            blocks.add(Block(m, t, r))
            lyricHeight += h
        }

        val totalHeight = (PAD_TOP + THUMB + HEADER_GAP + lyricHeight + WATERMARK_GAP + WATERMARK_H + PAD_BOTTOM)
            .coerceIn(720, MAX_HEIGHT)

        val bitmap = Bitmap.createBitmap(WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Background: cover-derived gradient + soft blurred cover glow
        val accent = extractAccent(cover)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, totalHeight.toFloat(),
                accent,
                Color.rgb(16, 15, 20),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), totalHeight.toFloat(), bgPaint)

        if (cover != null && !cover.isRecycled) {
            runCatching {
                val blurred = Bitmap.createScaledBitmap(cover, 16, 16, true)
                val dest = Rect(0, 0, WIDTH, min(totalHeight, (WIDTH * 1.15f).roundToInt()))
                val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { alpha = 68 }
                canvas.drawBitmap(blurred, null, dest, p)
                blurred.recycle()
                canvas.drawRect(0f, 0f, WIDTH.toFloat(), totalHeight.toFloat(), Paint().apply { color = Color.argb(120, 0, 0, 0) })
            }
        }

        // Header: rounded cover + title + artist
        var textX = PAD_X.toFloat()
        if (cover != null && !cover.isRecycled) {
            val rect = RectF(PAD_X.toFloat(), PAD_TOP.toFloat(), (PAD_X + THUMB).toFloat(), (PAD_TOP + THUMB).toFloat())
            val clip = Path().apply { addRoundRect(rect, THUMB_RADIUS, THUMB_RADIUS, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(clip)
            val s = min(cover.width, cover.height)
            val sx = (cover.width - s) / 2
            val sy = (cover.height - s) / 2
            canvas.drawBitmap(cover, Rect(sx, sy, sx + s, sy + s), rect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            canvas.restore()
            textX = (PAD_X + THUMB + THUMB_GAP).toFloat()
        }

        val headerWidth = (WIDTH - PAD_X - textX.toInt()).coerceAtLeast(100)
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(185, 255, 255, 255)
            textSize = 30f
        }
        val ellipTitle = android.text.TextUtils.ellipsize(title, titlePaint, headerWidth.toFloat(), android.text.TextUtils.TruncateAt.END).toString()
        val ellipArtist = android.text.TextUtils.ellipsize(artist.ifEmpty { "SPlayer Next" }, artistPaint, headerWidth.toFloat(), android.text.TextUtils.TruncateAt.END).toString()
        canvas.drawText(ellipTitle, textX, PAD_TOP + 44f, titlePaint)
        canvas.drawText(ellipArtist, textX, PAD_TOP + 88f, artistPaint)

        // Lyric blocks
        var y = (PAD_TOP + THUMB + HEADER_GAP).toFloat()
        for ((i, b) in blocks.withIndex()) {
            if (i > 0) y += BLOCK_GAP
            canvas.save()
            canvas.translate(PAD_X.toFloat(), y)
            b.main.draw(canvas)
            canvas.restore()
            y += b.main.height

            if (b.trans != null) {
                y += SUB_GAP
                canvas.save()
                canvas.translate(PAD_X.toFloat(), y)
                b.trans.draw(canvas)
                canvas.restore()
                y += b.trans.height
            }
            if (b.roma != null) {
                y += SUB_GAP
                canvas.save()
                canvas.translate(PAD_X.toFloat(), y)
                b.roma.draw(canvas)
                canvas.restore()
                y += b.roma.height
            }
        }

        // Subtle watermark footer
        val wmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(115, 255, 255, 255)
            textSize = 24f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("Made by SPlayer Next", WIDTH / 2f, (totalHeight - PAD_BOTTOM).toFloat(), wmPaint)

        val out = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "导出图片失败" }
        bitmap.recycle()
        return out.toByteArray()
    }
}
