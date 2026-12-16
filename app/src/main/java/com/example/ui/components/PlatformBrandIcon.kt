package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.MusicPlatform

/**
 * Lightweight vector brand marks tailored to each music platform so every
 * platform row displays its unmistakable visual identity without PNG bloat.
 */
@Composable
fun PlatformBrandIcon(
    platform: MusicPlatform,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        when (platform) {
            MusicPlatform.NETEASE -> drawNeteaseLogo()
            MusicPlatform.APPLE_MUSIC -> drawAppleMusicLogo()
            MusicPlatform.QQ_MUSIC -> drawQqMusicLogo()
            MusicPlatform.KUGOU -> drawKugouLogo()
            MusicPlatform.SODA -> drawSodaMusicLogo()
        }
    }
}

private fun DrawScope.drawNeteaseLogo() {
    val w = size.width
    val h = size.height
    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFF2438), Color(0xFFD8001B)),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        ),
    )
    // Iconic NetEase Cloud Music treble/cloud-swirl emblem
    val strokeW = w * 0.088f
    val swirl = Path().apply {
        // Upper hook + downward stem through center
        moveTo(w * 0.56f, h * 0.24f)
        cubicTo(
            w * 0.44f, h * 0.20f,
            w * 0.42f, h * 0.34f,
            w * 0.52f, h * 0.52f,
        )
        // Inner treble loop
        cubicTo(
            w * 0.60f, h * 0.66f,
            w * 0.45f, h * 0.72f,
            w * 0.37f, h * 0.61f,
        )
        cubicTo(
            w * 0.30f, h * 0.50f,
            w * 0.43f, h * 0.37f,
            w * 0.58f, h * 0.42f,
        )
        // Outer enveloping spiral arc
        cubicTo(
            w * 0.75f, h * 0.48f,
            w * 0.76f, h * 0.72f,
            w * 0.57f, h * 0.79f,
        )
        cubicTo(
            w * 0.36f, h * 0.85f,
            w * 0.19f, h * 0.68f,
            w * 0.24f, h * 0.46f,
        )
        cubicTo(
            w * 0.27f, h * 0.35f,
            w * 0.35f, h * 0.28f,
            w * 0.43f, h * 0.26f,
        )
    }
    drawPath(
        path = swirl,
        color = Color.White,
        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawAppleMusicLogo() {
    val w = size.width
    val h = size.height
    val corner = w * 0.26f
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFFB5C74), Color(0xFFFA233B)),
        ),
        cornerRadius = CornerRadius(corner, corner),
    )
    // Iconic Apple Music slanted double-eighth beamed note
    val stemW = w * 0.088f
    val beam = Path().apply {
        moveTo(w * 0.40f, h * 0.28f)
        lineTo(w * 0.74f, h * 0.21f)
        lineTo(w * 0.74f, h * 0.33f)
        lineTo(w * 0.40f, h * 0.40f)
        close()
    }
    drawPath(beam, color = Color.White)

    // Left & right stems
    drawLine(
        color = Color.White,
        start = Offset(w * 0.44f, h * 0.31f),
        end = Offset(w * 0.44f, h * 0.69f),
        strokeWidth = stemW,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = Color.White,
        start = Offset(w * 0.70f, h * 0.25f),
        end = Offset(w * 0.70f, h * 0.63f),
        strokeWidth = stemW,
        cap = StrokeCap.Round,
    )
    // Note heads
    drawOval(
        color = Color.White,
        topLeft = Offset(w * 0.26f, h * 0.62f),
        size = Size(w * 0.22f, h * 0.16f),
    )
    drawOval(
        color = Color.White,
        topLeft = Offset(w * 0.52f, h * 0.56f),
        size = Size(w * 0.22f, h * 0.16f),
    )
}

private fun DrawScope.drawQqMusicLogo() {
    val w = size.width
    val h = size.height
    val corner = w * 0.26f
    // Iconic QQ Music bright warm yellow rounded badge
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFFE135), Color(0xFFFFC900)),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        ),
        cornerRadius = CornerRadius(corner, corner),
    )
    // Signature QQ Music vibrant emerald green curved musical note
    val qqGreen = Color(0xFF14B85A)
    val noteHead = Path().apply {
        addOval(
            androidx.compose.ui.geometry.Rect(
                left = w * 0.24f,
                top = h * 0.54f,
                right = w * 0.56f,
                bottom = h * 0.80f,
            ),
        )
    }
    drawPath(noteHead, color = qqGreen)
    // Inner cutout highlight dot inside note head
    drawCircle(
        color = Color(0xFFFFD91A),
        radius = w * 0.052f,
        center = Offset(w * 0.39f, h * 0.67f),
    )
    // Curved diagonal stem + flowing flag
    val stemFlag = Path().apply {
        moveTo(w * 0.50f, h * 0.66f)
        lineTo(w * 0.50f, h * 0.23f)
        cubicTo(
            w * 0.64f, h * 0.23f,
            w * 0.77f, h * 0.29f,
            w * 0.77f, h * 0.42f,
        )
        cubicTo(
            w * 0.68f, h * 0.37f,
            w * 0.60f, h * 0.37f,
            w * 0.50f, h * 0.40f,
        )
    }
    drawPath(
        path = stemFlag,
        color = qqGreen,
        style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    // Fill flag body cleanly
    val flagFill = Path().apply {
        moveTo(w * 0.48f, h * 0.21f)
        cubicTo(
            w * 0.66f, h * 0.21f,
            w * 0.79f, h * 0.28f,
            w * 0.79f, h * 0.41f,
        )
        cubicTo(
            w * 0.70f, h * 0.36f,
            w * 0.59f, h * 0.35f,
            w * 0.48f, h * 0.38f,
        )
        close()
    }
    drawPath(flagFill, color = qqGreen)
}

private fun DrawScope.drawKugouLogo() {
    val w = size.width
    val h = size.height
    // Iconic Kugou vibrant royal-sky blue circular badge
    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF1CB5FF), Color(0xFF0077FF)),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        ),
    )
    // Crisp bold white geometric "K" mark
    val sw = w * 0.125f
    drawLine(
        color = Color.White,
        start = Offset(w * 0.34f, h * 0.25f),
        end = Offset(w * 0.34f, h * 0.75f),
        strokeWidth = sw,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = Color.White,
        start = Offset(w * 0.68f, h * 0.26f),
        end = Offset(w * 0.37f, h * 0.52f),
        strokeWidth = sw,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = Color.White,
        start = Offset(w * 0.45f, h * 0.48f),
        end = Offset(w * 0.70f, h * 0.75f),
        strokeWidth = sw,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawSodaMusicLogo() {
    val w = size.width
    val h = size.height
    val corner = w * 0.26f
    // Iconic Soda Music (汽水音乐) dark obsidian badge with neon cyan-lime fizzing note
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF151922), Color(0xFF0B0E14)),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        ),
        cornerRadius = CornerRadius(corner, corner),
    )
    val neonBrush = Brush.linearGradient(
        colors = listOf(Color(0xFF00F5B8), Color(0xFF00D4FF)),
        start = Offset(w * 0.2f, h * 0.2f),
        end = Offset(w * 0.8f, h * 0.8f),
    )
    // Neon musical note
    drawCircle(
        brush = neonBrush,
        radius = w * 0.14f,
        center = Offset(w * 0.42f, h * 0.67f),
    )
    val noteStem = Path().apply {
        moveTo(w * 0.52f, h * 0.66f)
        lineTo(w * 0.52f, h * 0.26f)
        cubicTo(
            w * 0.60f, h * 0.27f,
            w * 0.68f, h * 0.32f,
            w * 0.72f, h * 0.40f,
        )
    }
    drawPath(
        path = noteStem,
        brush = neonBrush,
        style = Stroke(width = w * 0.105f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    // Fizzy soda bubbles
    drawCircle(color = Color(0xFF00F5B8), radius = w * 0.055f, center = Offset(w * 0.28f, h * 0.34f))
    drawCircle(color = Color(0xFF00D4FF), radius = w * 0.042f, center = Offset(w * 0.74f, h * 0.62f))
    drawCircle(color = Color(0xFF7CFFB2), radius = w * 0.032f, center = Offset(w * 0.35f, h * 0.22f))
}
