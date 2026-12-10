package ru.attendance.tracker.ui.login

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MOCKUP_WIDTH = 863f
private const val LOGO_WIDTH = 230f
private const val LOGO_HEIGHT = 226f

/** Логотип: синий квадрат со скруглёнными углами и шапочкой выпускника. */
@Composable
fun AppLogo(dark: Boolean, modifier: Modifier = Modifier) {
    val painter = remember(dark) { ArtPainter(LogoShapes, if (dark) LogoDark else LogoLight) }
    Canvas(modifier = modifier) {
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            nc.save()
            nc.scale(size.width / LOGO_WIDTH, size.height / LOGO_HEIGHT)
            painter.draw(nc)
            nc.restore()
        }
    }
}

/**
 * Фон экрана: пятно в левом верхнем углу и волны внизу.
 * Один раз растеризуется в кэшированный Bitmap при смене размера/темы — на каждый кадр
 * выполняется ровно один GPU-блит вместо перерисовки векторных путей.
 */
@Composable
fun LoginBackground(dark: Boolean, modifier: Modifier = Modifier) {
    val palette = if (dark) WavesDark else WavesLight
    val top = remember(dark) { ArtPainter(WaveTop, palette) }
    val bottom = remember(dark) { ArtPainter(WaveBottom, palette) }
    val bgColor = Color(palette[0])

    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width.roundToInt()
            val h = size.height.roundToInt()
            if (w <= 0 || h <= 0) {
                return@drawWithCache onDrawBehind { drawRect(bgColor) }
            }
            // Половинное разрешение для мягких фоновых волн экономит 4x GPU-памяти и времени заливки
            val bw = max(1, w / 2)
            val bh = max(1, h / 2)
            val bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            canvas.drawColor(palette[0])

            val byWidth = bw / MOCKUP_WIDTH
            val topScale = min(byWidth, bh * 0.45f / WAVE_TOP_HEIGHT)
            canvas.save()
            canvas.scale(topScale, topScale)
            top.draw(canvas)
            canvas.restore()

            val bottomScaleY = min(byWidth, bh * 0.3f / WAVE_BOTTOM_HEIGHT)
            canvas.save()
            canvas.translate(0f, bh - WAVE_BOTTOM_HEIGHT * bottomScaleY)
            canvas.scale(byWidth, bottomScaleY)
            bottom.draw(canvas)
            canvas.restore()

            val image = bitmap.asImageBitmap()
            val dstSize = IntSize(w, h)
            onDrawBehind {
                drawImage(image = image, dstSize = dstSize, filterQuality = FilterQuality.Low)
            }
        },
    )
}
