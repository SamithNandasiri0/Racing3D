package com.nitroapex.racing3d.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nitroapex.racing3d.core.MathUtil
import com.nitroapex.racing3d.core.MinimapDot
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.SceneryTheme
import com.nitroapex.racing3d.core.TrackId
import com.nitroapex.racing3d.core.TrackWaypoint
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Custom Vector Symbols (Canvas-drawn crisp Asphalt Nitro icons)
// ---------------------------------------------------------------------------

@Composable
fun SinglePlayerIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.085f
        // Racing helmet silhouette
        drawCircle(
            color = tint,
            radius = w * 0.19f,
            center = Offset(w * 0.42f, h * 0.30f),
            style = Stroke(width = stroke)
        )
        // Visor slit
        drawLine(
            color = tint,
            start = Offset(w * 0.36f, h * 0.29f),
            end = Offset(w * 0.57f, h * 0.29f),
            strokeWidth = stroke * 0.9f,
            cap = StrokeCap.Round
        )
        // Shoulders
        val shoulders = Path().apply {
            moveTo(w * 0.14f, h * 0.84f)
            quadraticTo(w * 0.16f, h * 0.56f, w * 0.42f, h * 0.56f)
            quadraticTo(w * 0.68f, h * 0.56f, w * 0.70f, h * 0.84f)
        }
        drawPath(shoulders, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round))
        // Mini checkered racing pennant on right
        drawLine(
            color = NitroColors.NeonCyan,
            start = Offset(w * 0.78f, h * 0.20f),
            end = Offset(w * 0.78f, h * 0.68f),
            strokeWidth = stroke * 0.8f,
            cap = StrokeCap.Round
        )
        val flag = Path().apply {
            moveTo(w * 0.78f, h * 0.20f)
            lineTo(w * 0.95f, h * 0.28f)
            lineTo(w * 0.78f, h * 0.39f)
            close()
        }
        drawPath(flag, color = NitroColors.NeonCyan)
    }
}

@Composable
fun MultiplayerIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.08f
        // Left pod driver
        drawCircle(tint.copy(alpha = 0.8f), radius = w * 0.14f, center = Offset(w * 0.30f, h * 0.35f), style = Stroke(stroke))
        val p1 = Path().apply {
            moveTo(w * 0.10f, h * 0.82f)
            quadraticTo(w * 0.12f, h * 0.58f, w * 0.30f, h * 0.58f)
            quadraticTo(w * 0.44f, h * 0.58f, w * 0.47f, h * 0.78f)
        }
        drawPath(p1, color = tint.copy(alpha = 0.8f), style = Stroke(stroke, cap = StrokeCap.Round))
        // Right lead driver
        drawCircle(tint, radius = w * 0.16f, center = Offset(w * 0.66f, h * 0.30f), style = Stroke(stroke))
        val p2 = Path().apply {
            moveTo(w * 0.42f, h * 0.84f)
            quadraticTo(w * 0.44f, h * 0.55f, w * 0.66f, h * 0.55f)
            quadraticTo(w * 0.88f, h * 0.55f, w * 0.90f, h * 0.84f)
        }
        drawPath(p2, color = tint, style = Stroke(stroke, cap = StrokeCap.Round))
        // Top link arc
        drawArc(
            color = NitroColors.NeonCyan,
            startAngle = 215f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(w * 0.30f, h * 0.06f),
            size = Size(w * 0.38f, h * 0.22f),
            style = Stroke(stroke * 0.75f, cap = StrokeCap.Round)
        )
    }
}

@Composable
fun OnlineGlobeIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.NeonCyan) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val r = min(w, h) * 0.40f
        val c = Offset(w * 0.5f, h * 0.5f)
        val stroke = w * 0.075f
        drawCircle(tint, radius = r, center = c, style = Stroke(stroke))
        drawOval(
            color = tint,
            topLeft = Offset(c.x - r * 0.52f, c.y - r),
            size = Size(r * 1.04f, r * 2f),
            style = Stroke(stroke * 0.8f)
        )
        drawLine(tint, Offset(c.x - r, c.y), Offset(c.x + r, c.y), strokeWidth = stroke * 0.8f)
        drawLine(tint, Offset(c.x - r * 0.86f, c.y - r * 0.45f), Offset(c.x + r * 0.86f, c.y - r * 0.45f), strokeWidth = stroke * 0.7f)
        drawLine(tint, Offset(c.x - r * 0.86f, c.y + r * 0.45f), Offset(c.x + r * 0.86f, c.y + r * 0.45f), strokeWidth = stroke * 0.7f)
        drawCircle(NitroColors.Emerald, radius = w * 0.09f, center = Offset(c.x + r * 0.76f, c.y - r * 0.72f))
    }
}

@Composable
fun OfflinePlaneIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.NitroAmber) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val plane = Path().apply {
            moveTo(w * 0.50f, h * 0.10f)
            lineTo(w * 0.60f, h * 0.38f)
            lineTo(w * 0.90f, h * 0.55f)
            lineTo(w * 0.90f, h * 0.66f)
            lineTo(w * 0.58f, h * 0.58f)
            lineTo(w * 0.58f, h * 0.80f)
            lineTo(w * 0.72f, h * 0.88f)
            lineTo(w * 0.72f, h * 0.94f)
            lineTo(w * 0.50f, h * 0.88f)
            lineTo(w * 0.28f, h * 0.94f)
            lineTo(w * 0.28f, h * 0.88f)
            lineTo(w * 0.42f, h * 0.80f)
            lineTo(w * 0.42f, h * 0.58f)
            lineTo(w * 0.10f, h * 0.66f)
            lineTo(w * 0.10f, h * 0.55f)
            lineTo(w * 0.40f, h * 0.38f)
            close()
        }
        drawPath(plane, color = tint, style = Stroke(width = w * 0.065f, join = StrokeJoin.Round))
        drawPath(plane, color = tint.copy(alpha = 0.28f))
    }
}

@Composable
fun GaragePaletteIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.NitroAmber) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.08f
        // Painter palette / custom rim hybrid
        val body = Path().apply {
            moveTo(w * 0.50f, h * 0.14f)
            cubicTo(w * 0.82f, h * 0.14f, w * 0.90f, h * 0.44f, w * 0.80f, h * 0.64f)
            cubicTo(w * 0.74f, h * 0.74f, w * 0.60f, h * 0.68f, w * 0.57f, h * 0.76f)
            cubicTo(w * 0.54f, h * 0.86f, w * 0.40f, h * 0.90f, w * 0.26f, h * 0.82f)
            cubicTo(w * 0.10f, h * 0.72f, w * 0.10f, h * 0.40f, w * 0.25f, h * 0.24f)
            cubicTo(w * 0.34f, h * 0.15f, w * 0.42f, h * 0.14f, w * 0.50f, h * 0.14f)
            close()
        }
        drawPath(body, color = tint.copy(alpha = 0.16f))
        drawPath(body, color = tint, style = Stroke(width = stroke, join = StrokeJoin.Round))
        // 3 paint orbs inside
        drawCircle(NitroColors.NeonCyan, radius = w * 0.075f, center = Offset(w * 0.34f, h * 0.42f))
        drawCircle(NitroColors.RaceRed, radius = w * 0.075f, center = Offset(w * 0.54f, h * 0.33f))
        drawCircle(NitroColors.ShockwaveViolet, radius = w * 0.075f, center = Offset(w * 0.69f, h * 0.48f))
        drawCircle(NitroColors.DeepVoid, radius = w * 0.08f, center = Offset(w * 0.36f, h * 0.66f))
        drawCircle(tint, radius = w * 0.08f, center = Offset(w * 0.36f, h * 0.66f), style = Stroke(stroke * 0.65f))
    }
}

@Composable
fun TrackMapIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.NeonCyan) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.095f
        // Winding circuit loop
        val loop = Path().apply {
            moveTo(w * 0.20f, h * 0.72f)
            cubicTo(w * 0.08f, h * 0.45f, w * 0.34f, h * 0.16f, w * 0.56f, h * 0.24f)
            cubicTo(w * 0.78f, h * 0.32f, w * 0.90f, h * 0.50f, w * 0.78f, h * 0.72f)
            cubicTo(w * 0.65f, h * 0.88f, w * 0.35f, h * 0.88f, w * 0.20f, h * 0.72f)
            close()
        }
        drawPath(loop, color = tint.copy(alpha = 0.30f), style = Stroke(width = stroke * 1.9f))
        drawPath(loop, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round))
        // Waypoint pin
        drawCircle(NitroColors.NitroAmber, radius = w * 0.12f, center = Offset(w * 0.54f, h * 0.25f))
        drawCircle(NitroColors.DeepVoid, radius = w * 0.045f, center = Offset(w * 0.54f, h * 0.25f))
    }
}

@Composable
fun TrophyIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.GoldStar) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.08f
        val cup = Path().apply {
            moveTo(w * 0.26f, h * 0.16f)
            lineTo(w * 0.74f, h * 0.16f)
            lineTo(w * 0.68f, h * 0.48f)
            quadraticTo(w * 0.50f, h * 0.64f, w * 0.32f, h * 0.48f)
            close()
        }
        drawPath(cup, color = tint.copy(alpha = 0.28f))
        drawPath(cup, color = tint, style = Stroke(stroke, join = StrokeJoin.Round))
        // Handles
        drawArc(tint, 90f, 180f, false, Offset(w * 0.14f, h * 0.20f), Size(w * 0.16f, h * 0.22f), style = Stroke(stroke * 0.8f))
        drawArc(tint, -90f, 180f, false, Offset(w * 0.70f, h * 0.20f), Size(w * 0.16f, h * 0.22f), style = Stroke(stroke * 0.8f))
        // Stem + Base
        drawLine(tint, Offset(w * 0.50f, h * 0.56f), Offset(w * 0.50f, h * 0.78f), strokeWidth = stroke)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.30f, h * 0.78f),
            size = Size(w * 0.40f, h * 0.10f),
            cornerRadius = CornerRadius(w * 0.04f)
        )
    }
}

@Composable
fun StarIcon(
    filled: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = NitroColors.GoldStar
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.52f
        val outerR = min(w, h) * 0.44f
        val innerR = outerR * 0.44f
        val path = Path()
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) outerR else innerR
            val angle = -PI / 2.0 + i * PI / 5.0
            val px = cx + (r * cos(angle)).toFloat()
            val py = cy + (r * sin(angle)).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        if (filled) {
            drawPath(
                path,
                brush = Brush.verticalGradient(listOf(Color(0xFFFFF08A), tint))
            )
        } else {
            drawPath(path, color = Color(0x33FFFFFF), style = Fill)
            drawPath(path, color = NitroColors.MutedSilver.copy(alpha = 0.55f), style = Stroke(w * 0.07f, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun SpeedBoltIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.NeonCyan) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val bolt = Path().apply {
            moveTo(w * 0.58f, h * 0.08f)
            lineTo(w * 0.24f, h * 0.54f)
            lineTo(w * 0.48f, h * 0.54f)
            lineTo(w * 0.40f, h * 0.92f)
            lineTo(w * 0.78f, h * 0.44f)
            lineTo(w * 0.53f, h * 0.44f)
            close()
        }
        drawPath(bolt, color = tint)
    }
}

@Composable
fun AccelRocketIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.Emerald) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // Angled supersonic rocket
        val hull = Path().apply {
            moveTo(w * 0.84f, h * 0.16f)
            cubicTo(w * 0.78f, h * 0.44f, w * 0.60f, h * 0.62f, w * 0.40f, h * 0.70f)
            lineTo(w * 0.30f, h * 0.60f)
            cubicTo(w * 0.38f, h * 0.40f, w * 0.56f, h * 0.22f, w * 0.84f, h * 0.16f)
            close()
        }
        drawPath(hull, color = tint)
        // Side fins
        val fin1 = Path().apply {
            moveTo(w * 0.42f, h * 0.38f)
            lineTo(w * 0.22f, h * 0.42f)
            lineTo(w * 0.33f, h * 0.54f)
            close()
        }
        val fin2 = Path().apply {
            moveTo(w * 0.62f, h * 0.58f)
            lineTo(w * 0.58f, h * 0.78f)
            lineTo(w * 0.46f, h * 0.67f)
            close()
        }
        drawPath(fin1, color = tint.copy(alpha = 0.8f))
        drawPath(fin2, color = tint.copy(alpha = 0.8f))
        // Flame tail
        val flame = Path().apply {
            moveTo(w * 0.30f, h * 0.62f)
            lineTo(w * 0.12f, h * 0.88f)
            lineTo(w * 0.38f, h * 0.70f)
            close()
        }
        drawPath(flame, color = NitroColors.NitroAmber)
    }
}

@Composable
fun HandlingWheelIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val c = Offset(w * 0.5f, h * 0.5f)
        val r = min(w, h) * 0.38f
        val stroke = w * 0.11f
        drawCircle(tint, radius = r, center = c, style = Stroke(stroke))
        // Top 12-o'clock racing marker
        drawLine(NitroColors.RaceRed, Offset(c.x, c.y - r - stroke * 0.2f), Offset(c.x, c.y - r + stroke * 0.3f), strokeWidth = stroke * 0.8f)
        // Spokes
        drawLine(tint, Offset(c.x - r * 0.88f, c.y), Offset(c.x + r * 0.88f, c.y), strokeWidth = stroke * 0.75f)
        drawLine(tint, c, Offset(c.x, c.y + r * 0.88f), strokeWidth = stroke * 0.75f)
        drawCircle(NitroColors.DeepVoid, radius = w * 0.09f, center = c)
        drawCircle(tint, radius = w * 0.09f, center = c, style = Stroke(stroke * 0.45f))
    }
}

@Composable
fun NitroFlameIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.NitroAmber) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val outer = Path().apply {
            moveTo(w * 0.52f, h * 0.08f)
            cubicTo(w * 0.74f, h * 0.32f, w * 0.85f, h * 0.56f, w * 0.74f, h * 0.78f)
            cubicTo(w * 0.66f, h * 0.90f, w * 0.34f, h * 0.90f, w * 0.25f, h * 0.76f)
            cubicTo(w * 0.16f, h * 0.58f, w * 0.28f, h * 0.38f, w * 0.38f, h * 0.28f)
            cubicTo(w * 0.36f, h * 0.40f, w * 0.44f, h * 0.44f, w * 0.44f, h * 0.30f)
            cubicTo(w * 0.44f, h * 0.18f, w * 0.49f, h * 0.11f, w * 0.52f, h * 0.08f)
            close()
        }
        drawPath(outer, color = tint)
        val inner = Path().apply {
            moveTo(w * 0.52f, h * 0.40f)
            cubicTo(w * 0.64f, h * 0.54f, w * 0.64f, h * 0.76f, w * 0.50f, h * 0.82f)
            cubicTo(w * 0.36f, h * 0.76f, w * 0.38f, h * 0.54f, w * 0.52f, h * 0.40f)
            close()
        }
        drawPath(inner, color = Color(0xFFFFF3B0))
    }
}

@Composable
fun ShockwaveBurstIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.ShockwaveViolet) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val spikes = 8
        val outerR = min(w, h) * 0.45f
        val innerR = outerR * 0.48f
        val path = Path()
        for (i in 0 until spikes * 2) {
            val r = if (i % 2 == 0) outerR else innerR
            val ang = i * PI / spikes - PI / 2.0
            val x = cx + (r * cos(ang)).toFloat()
            val y = cy + (r * sin(ang)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, color = tint.copy(alpha = 0.32f))
        drawPath(path, color = tint, style = Stroke(w * 0.07f, join = StrokeJoin.Round))
        drawCircle(NitroColors.PureWhite, radius = outerR * 0.24f, center = Offset(cx, cy))
    }
}

@Composable
fun DriftTireIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.NitroAmber) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.09f
        // Skid waves on left
        drawArc(tint.copy(alpha = 0.6f), 140f, 80f, false, Offset(w * 0.06f, h * 0.34f), Size(w * 0.35f, h * 0.48f), style = Stroke(stroke * 0.65f, cap = StrokeCap.Round))
        drawArc(tint.copy(alpha = 0.9f), 145f, 85f, false, Offset(w * 0.14f, h * 0.24f), Size(w * 0.35f, h * 0.58f), style = Stroke(stroke * 0.7f, cap = StrokeCap.Round))
        // Tilted wheel
        rotate(-18f, pivot = Offset(w * 0.63f, h * 0.50f)) {
            drawOval(
                color = tint,
                topLeft = Offset(w * 0.44f, h * 0.16f),
                size = Size(w * 0.38f, h * 0.68f),
                style = Stroke(stroke * 1.15f)
            )
            drawOval(
                color = NitroColors.PureWhite.copy(alpha = 0.85f),
                topLeft = Offset(w * 0.53f, h * 0.30f),
                size = Size(w * 0.20f, h * 0.40f),
                style = Stroke(stroke * 0.55f)
            )
        }
    }
}

@Composable
fun TakedownSkullIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.RaceRed) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.075f
        // Geometric skull helmet
        val cranium = Path().apply {
            moveTo(w * 0.22f, h * 0.46f)
            cubicTo(w * 0.20f, h * 0.16f, w * 0.80f, h * 0.16f, w * 0.78f, h * 0.46f)
            lineTo(w * 0.72f, h * 0.64f)
            lineTo(w * 0.64f, h * 0.82f)
            lineTo(w * 0.36f, h * 0.82f)
            lineTo(w * 0.28f, h * 0.64f)
            close()
        }
        drawPath(cranium, color = tint.copy(alpha = 0.26f))
        drawPath(cranium, color = tint, style = Stroke(stroke, join = StrokeJoin.Round))
        // Sharp visor eyes
        val leftEye = Path().apply {
            moveTo(w * 0.31f, h * 0.45f)
            lineTo(w * 0.45f, h * 0.50f)
            lineTo(w * 0.35f, h * 0.57f)
            close()
        }
        val rightEye = Path().apply {
            moveTo(w * 0.69f, h * 0.45f)
            lineTo(w * 0.55f, h * 0.50f)
            lineTo(w * 0.65f, h * 0.57f)
            close()
        }
        drawPath(leftEye, color = NitroColors.PureWhite)
        drawPath(rightEye, color = NitroColors.PureWhite)
        // Teeth ticks
        drawLine(tint, Offset(w * 0.44f, h * 0.72f), Offset(w * 0.44f, h * 0.82f), strokeWidth = stroke * 0.7f)
        drawLine(tint, Offset(w * 0.56f, h * 0.72f), Offset(w * 0.56f, h * 0.82f), strokeWidth = stroke * 0.7f)
    }
}

@Composable
fun Spin360Icon(modifier: Modifier = Modifier, tint: Color = NitroColors.NeonCyan) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.085f
        drawArc(
            color = tint,
            startAngle = 35f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = Offset(w * 0.14f, h * 0.20f),
            size = Size(w * 0.72f, h * 0.60f),
            style = Stroke(stroke, cap = StrokeCap.Round)
        )
        // Arrow head
        val arrow = Path().apply {
            moveTo(w * 0.78f, h * 0.68f)
            lineTo(w * 0.90f, h * 0.50f)
            lineTo(w * 0.68f, h * 0.52f)
            close()
        }
        drawPath(arrow, color = tint)
        drawCircle(NitroColors.NitroAmber, radius = w * 0.09f, center = Offset(w * 0.50f, h * 0.50f))
    }
}

@Composable
fun CameraIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.08f
        val body = Path().apply {
            moveTo(w * 0.14f, h * 0.34f)
            lineTo(w * 0.32f, h * 0.34f)
            lineTo(w * 0.39f, h * 0.22f)
            lineTo(w * 0.61f, h * 0.22f)
            lineTo(w * 0.68f, h * 0.34f)
            lineTo(w * 0.86f, h * 0.34f)
            lineTo(w * 0.86f, h * 0.78f)
            lineTo(w * 0.14f, h * 0.78f)
            close()
        }
        drawPath(body, color = tint, style = Stroke(stroke, join = StrokeJoin.Round))
        drawCircle(NitroColors.NeonCyan, radius = w * 0.14f, center = Offset(w * 0.50f, h * 0.56f), style = Stroke(stroke * 0.85f))
    }
}

@Composable
fun PauseIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.25f, h * 0.20f),
            size = Size(w * 0.18f, h * 0.60f),
            cornerRadius = CornerRadius(w * 0.04f)
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.57f, h * 0.20f),
            size = Size(w * 0.18f, h * 0.60f),
            cornerRadius = CornerRadius(w * 0.04f)
        )
    }
}

@Composable
fun PlayIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val tri = Path().apply {
            moveTo(w * 0.26f, h * 0.16f)
            lineTo(w * 0.84f, h * 0.50f)
            lineTo(w * 0.26f, h * 0.84f)
            close()
        }
        drawPath(tri, color = tint)
    }
}

@Composable
fun RestartIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.095f
        drawArc(
            color = tint,
            startAngle = -55f,
            sweepAngle = 275f,
            useCenter = false,
            topLeft = Offset(w * 0.18f, h * 0.18f),
            size = Size(w * 0.64f, h * 0.64f),
            style = Stroke(stroke, cap = StrokeCap.Round)
        )
        val tip = Path().apply {
            moveTo(w * 0.68f, h * 0.10f)
            lineTo(w * 0.86f, h * 0.30f)
            lineTo(w * 0.62f, h * 0.34f)
            close()
        }
        drawPath(tip, color = tint)
    }
}

@Composable
fun HomeIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.085f
        val roof = Path().apply {
            moveTo(w * 0.14f, h * 0.48f)
            lineTo(w * 0.50f, h * 0.16f)
            lineTo(w * 0.86f, h * 0.48f)
        }
        drawPath(roof, color = tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val walls = Path().apply {
            moveTo(w * 0.24f, h * 0.44f)
            lineTo(w * 0.24f, h * 0.84f)
            lineTo(w * 0.76f, h * 0.84f)
            lineTo(w * 0.76f, h * 0.44f)
        }
        drawPath(walls, color = tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawRect(
            color = NitroColors.NeonCyan,
            topLeft = Offset(w * 0.43f, h * 0.58f),
            size = Size(w * 0.14f, h * 0.26f)
        )
    }
}

@Composable
fun SoundIcon(enabled: Boolean, modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.08f
        val speaker = Path().apply {
            moveTo(w * 0.16f, h * 0.38f)
            lineTo(w * 0.32f, h * 0.38f)
            lineTo(w * 0.54f, h * 0.18f)
            lineTo(w * 0.54f, h * 0.82f)
            lineTo(w * 0.32f, h * 0.62f)
            lineTo(w * 0.16f, h * 0.62f)
            close()
        }
        drawPath(speaker, color = if (enabled) tint else tint.copy(alpha = 0.55f))
        if (enabled) {
            drawArc(
                color = NitroColors.NeonCyan,
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(w * 0.52f, h * 0.32f),
                size = Size(w * 0.24f, h * 0.36f),
                style = Stroke(stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = NitroColors.NeonCyan.copy(alpha = 0.75f),
                startAngle = -52f,
                sweepAngle = 104f,
                useCenter = false,
                topLeft = Offset(w * 0.56f, h * 0.20f),
                size = Size(w * 0.34f, h * 0.60f),
                style = Stroke(stroke * 0.85f, cap = StrokeCap.Round)
            )
        } else {
            drawLine(NitroColors.RaceRed, Offset(w * 0.62f, h * 0.34f), Offset(w * 0.88f, h * 0.66f), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(NitroColors.RaceRed, Offset(w * 0.88f, h * 0.34f), Offset(w * 0.62f, h * 0.66f), strokeWidth = stroke, cap = StrokeCap.Round)
        }
    }
}

@Composable
fun TouchSteerIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.09f
        // Left chevron
        val left = Path().apply {
            moveTo(w * 0.38f, h * 0.24f)
            lineTo(w * 0.14f, h * 0.50f)
            lineTo(w * 0.38f, h * 0.76f)
        }
        // Right chevron
        val right = Path().apply {
            moveTo(w * 0.62f, h * 0.24f)
            lineTo(w * 0.86f, h * 0.50f)
            lineTo(w * 0.62f, h * 0.76f)
        }
        drawPath(left, color = tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(right, color = tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(NitroColors.NeonCyan, radius = w * 0.06f, center = Offset(w * 0.50f, h * 0.50f))
    }
}

@Composable
fun TiltGyroIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.075f
        rotate(-20f, pivot = Offset(w * 0.5f, h * 0.5f)) {
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.18f, h * 0.32f),
                size = Size(w * 0.64f, h * 0.36f),
                cornerRadius = CornerRadius(w * 0.07f),
                style = Stroke(stroke)
            )
            drawCircle(NitroColors.NeonCyan, radius = w * 0.045f, center = Offset(w * 0.74f, h * 0.50f))
        }
        drawArc(
            color = NitroColors.NitroAmber,
            startAngle = -140f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = Offset(w * 0.14f, h * 0.12f),
            size = Size(w * 0.72f, h * 0.72f),
            style = Stroke(stroke * 0.75f, cap = StrokeCap.Round)
        )
    }
}

@Composable
fun VirtualWheelIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val c = Offset(w * 0.5f, h * 0.5f)
        val r = min(w, h) * 0.39f
        val stroke = w * 0.11f
        drawCircle(tint, radius = r, center = c, style = Stroke(stroke))
        drawLine(tint, Offset(c.x - r * 0.9f, c.y + r * 0.08f), Offset(c.x + r * 0.9f, c.y + r * 0.08f), strokeWidth = stroke * 0.8f)
        drawLine(tint, c, Offset(c.x, c.y + r * 0.9f), strokeWidth = stroke * 0.8f)
        drawCircle(NitroColors.NeonCyan, radius = w * 0.09f, center = c)
    }
}

@Composable
fun AutoAccelIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.Emerald) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.085f
        // Pedal + lightning thrust
        val pedal = Path().apply {
            moveTo(w * 0.24f, h * 0.78f)
            lineTo(w * 0.44f, h * 0.20f)
            lineTo(w * 0.64f, h * 0.20f)
            lineTo(w * 0.48f, h * 0.78f)
            close()
        }
        drawPath(pedal, color = tint.copy(alpha = 0.28f))
        drawPath(pedal, color = tint, style = Stroke(stroke, join = StrokeJoin.Round))
        // Double forward chevrons
        val chev = Path().apply {
            moveTo(w * 0.68f, h * 0.32f)
            lineTo(w * 0.86f, h * 0.50f)
            lineTo(w * 0.68f, h * 0.68f)
        }
        drawPath(chev, color = NitroColors.NeonCyan, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun LockIcon(
    unlocked: Boolean = false,
    modifier: Modifier = Modifier,
    tint: Color = NitroColors.NitroAmber
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.09f
        val shackleTop = if (unlocked) h * 0.08f else h * 0.14f
        drawArc(
            color = tint,
            startAngle = 180f,
            sweepAngle = if (unlocked) 140f else 180f,
            useCenter = false,
            topLeft = Offset(w * 0.28f, shackleTop),
            size = Size(w * 0.44f, h * 0.42f),
            style = Stroke(stroke, cap = StrokeCap.Round)
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.22f, h * 0.44f),
            size = Size(w * 0.56f, h * 0.42f),
            cornerRadius = CornerRadius(w * 0.08f)
        )
        drawCircle(NitroColors.DeepVoid, radius = w * 0.06f, center = Offset(w * 0.50f, h * 0.63f))
    }
}

@Composable
fun CoinIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.NitroAmber) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val c = Offset(w * 0.5f, h * 0.5f)
        val r = min(w, h) * 0.44f
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0xFFFFF2A6), tint), center = c, radius = r),
            radius = r,
            center = c
        )
        drawCircle(Color(0x997A4200), radius = r * 0.68f, center = c, style = Stroke(w * 0.07f))
        // Inner diamond cut
        val diamond = Path().apply {
            moveTo(c.x, c.y - r * 0.40f)
            lineTo(c.x + r * 0.30f, c.y)
            lineTo(c.x, c.y + r * 0.40f)
            lineTo(c.x - r * 0.30f, c.y)
            close()
        }
        drawPath(diamond, color = Color(0xCCFFF8DC))
    }
}

@Composable
fun WifiSignalIcon(
    bars: Int = 3,
    modifier: Modifier = Modifier,
    tint: Color = NitroColors.NeonCyan
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.09f
        val dotC = Offset(w * 0.5f, h * 0.78f)
        drawCircle(tint, radius = w * 0.075f, center = dotC)
        if (bars >= 1) {
            drawArc(tint, -135f, 90f, false, Offset(w * 0.32f, h * 0.50f), Size(w * 0.36f, h * 0.36f), style = Stroke(stroke, cap = StrokeCap.Round))
        }
        if (bars >= 2) {
            drawArc(tint, -135f, 90f, false, Offset(w * 0.20f, h * 0.34f), Size(w * 0.60f, h * 0.60f), style = Stroke(stroke, cap = StrokeCap.Round))
        }
        if (bars >= 3) {
            drawArc(tint, -135f, 90f, false, Offset(w * 0.08f, h * 0.18f), Size(w * 0.84f, h * 0.84f), style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}

@Composable
fun BotAiIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.NeonCyan) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.08f
        drawLine(tint, Offset(w * 0.50f, h * 0.12f), Offset(w * 0.50f, h * 0.28f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(NitroColors.NitroAmber, radius = w * 0.065f, center = Offset(w * 0.50f, h * 0.12f))
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.18f, h * 0.28f),
            size = Size(w * 0.64f, h * 0.52f),
            cornerRadius = CornerRadius(w * 0.12f),
            style = Stroke(stroke)
        )
        drawCircle(tint, radius = w * 0.07f, center = Offset(w * 0.37f, h * 0.50f))
        drawCircle(tint, radius = w * 0.07f, center = Offset(w * 0.63f, h * 0.50f))
        drawLine(tint, Offset(w * 0.36f, h * 0.66f), Offset(w * 0.64f, h * 0.66f), strokeWidth = stroke * 0.7f, cap = StrokeCap.Round)
    }
}

@Composable
fun CheckIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.Emerald) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.18f, h * 0.52f)
            lineTo(w * 0.41f, h * 0.75f)
            lineTo(w * 0.84f, h * 0.26f)
        }
        drawPath(p, color = tint, style = Stroke(w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun PlusIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.12f
        drawLine(tint, Offset(w * 0.50f, h * 0.20f), Offset(w * 0.50f, h * 0.80f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.20f, h * 0.50f), Offset(w * 0.80f, h * 0.50f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
fun CloseIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.RaceRed) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.12f
        drawLine(tint, Offset(w * 0.24f, h * 0.24f), Offset(w * 0.76f, h * 0.76f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.76f, h * 0.24f), Offset(w * 0.24f, h * 0.76f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
fun ChevronLeftIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.65f, h * 0.18f)
            lineTo(w * 0.32f, h * 0.50f)
            lineTo(w * 0.65f, h * 0.82f)
        }
        drawPath(p, color = tint, style = Stroke(w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun ChevronRightIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.35f, h * 0.18f)
            lineTo(w * 0.68f, h * 0.50f)
            lineTo(w * 0.35f, h * 0.82f)
        }
        drawPath(p, color = tint, style = Stroke(w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun SettingsGearIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val outerR = min(w, h) * 0.42f
        val innerR = outerR * 0.72f
        val teeth = 8
        val path = Path()
        for (i in 0 until teeth) {
            val a0 = i * (2.0 * PI / teeth)
            val step = (2.0 * PI / teeth)
            val p1 = a0 - step * 0.16
            val p2 = a0 + step * 0.16
            val p3 = a0 + step * 0.34
            val p4 = a0 + step * 0.66
            val x1 = cx + (outerR * cos(p1)).toFloat()
            val y1 = cy + (outerR * sin(p1)).toFloat()
            val x2 = cx + (outerR * cos(p2)).toFloat()
            val y2 = cy + (outerR * sin(p2)).toFloat()
            val x3 = cx + (innerR * cos(p3)).toFloat()
            val y3 = cy + (innerR * sin(p3)).toFloat()
            val x4 = cx + (innerR * cos(p4)).toFloat()
            val y4 = cy + (innerR * sin(p4)).toFloat()
            if (i == 0) path.moveTo(x1, y1) else path.lineTo(x1, y1)
            path.lineTo(x2, y2)
            path.lineTo(x3, y3)
            path.lineTo(x4, y4)
        }
        path.close()
        drawPath(path, color = tint, style = Stroke(w * 0.08f, join = StrokeJoin.Round))
        drawCircle(NitroColors.NeonCyan, radius = outerR * 0.34f, center = Offset(cx, cy), style = Stroke(w * 0.08f))
    }
}

@Composable
fun EditIpIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.NeonCyan) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.085f
        // Network node frame + edit pencil stroke
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.14f, h * 0.22f),
            size = Size(w * 0.56f, h * 0.56f),
            cornerRadius = CornerRadius(w * 0.09f),
            style = Stroke(stroke)
        )
        drawCircle(tint, radius = w * 0.06f, center = Offset(w * 0.32f, h * 0.50f))
        drawCircle(tint, radius = w * 0.06f, center = Offset(w * 0.50f, h * 0.50f))
        // Diagonal stylus
        drawLine(NitroColors.NitroAmber, Offset(w * 0.54f, h * 0.72f), Offset(w * 0.86f, h * 0.22f), strokeWidth = stroke * 1.15f, cap = StrokeCap.Round)
    }
}

@Composable
fun FlagCheckeredIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.PureWhite) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.09f
        drawLine(tint, Offset(w * 0.22f, h * 0.18f), Offset(w * 0.22f, h * 0.86f), strokeWidth = stroke, cap = StrokeCap.Round)
        val cellW = w * 0.14f
        val cellH = h * 0.13f
        for (r in 0 until 3) {
            for (c in 0 until 4) {
                if ((r + c) % 2 == 0) {
                    drawRect(
                        color = tint,
                        topLeft = Offset(w * 0.26f + c * cellW, h * 0.18f + r * cellH),
                        size = Size(cellW, cellH)
                    )
                } else {
                    drawRect(
                        color = NitroColors.NeonCyan.copy(alpha = 0.28f),
                        topLeft = Offset(w * 0.26f + c * cellW, h * 0.18f + r * cellH),
                        size = Size(cellW, cellH)
                    )
                }
            }
        }
    }
}

@Composable
fun StopwatchIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.NeonCyan) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val c = Offset(w * 0.5f, h * 0.56f)
        val r = min(w, h) * 0.34f
        val stroke = w * 0.085f
        drawLine(tint, Offset(w * 0.38f, h * 0.14f), Offset(w * 0.62f, h * 0.14f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.50f, h * 0.14f), Offset(w * 0.50f, h * 0.22f), strokeWidth = stroke)
        drawCircle(tint, radius = r, center = c, style = Stroke(stroke))
        drawLine(NitroColors.NitroAmber, c, Offset(c.x + r * 0.45f, c.y - r * 0.45f), strokeWidth = stroke * 0.9f, cap = StrokeCap.Round)
    }
}

@Composable
fun EliminationIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.RaceRed) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val c = Offset(w * 0.5f, h * 0.5f)
        val r = min(w, h) * 0.34f
        val stroke = w * 0.085f
        drawCircle(tint, radius = r, center = c, style = Stroke(stroke))
        drawLine(tint, Offset(c.x, h * 0.08f), Offset(c.x, h * 0.24f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(c.x, h * 0.76f), Offset(c.x, h * 0.92f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.08f, c.y), Offset(w * 0.24f, c.y), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.76f, c.y), Offset(w * 0.92f, c.y), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(NitroColors.NitroAmber, radius = w * 0.09f, center = c)
    }
}

@Composable
fun KeyIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.NitroAmber) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.09f
        drawCircle(tint, radius = w * 0.18f, center = Offset(w * 0.30f, h * 0.50f), style = Stroke(stroke))
        drawLine(tint, Offset(w * 0.48f, h * 0.50f), Offset(w * 0.86f, h * 0.50f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.72f, h * 0.50f), Offset(w * 0.72f, h * 0.68f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.86f, h * 0.50f), Offset(w * 0.86f, h * 0.66f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
fun LeaveExitIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.RaceRed) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.09f
        val frame = Path().apply {
            moveTo(w * 0.52f, h * 0.18f)
            lineTo(w * 0.20f, h * 0.18f)
            lineTo(w * 0.20f, h * 0.82f)
            lineTo(w * 0.52f, h * 0.82f)
        }
        drawPath(frame, color = tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(tint, Offset(w * 0.44f, h * 0.50f), Offset(w * 0.86f, h * 0.50f), strokeWidth = stroke, cap = StrokeCap.Round)
        val arrow = Path().apply {
            moveTo(w * 0.70f, h * 0.34f)
            lineTo(w * 0.88f, h * 0.50f)
            lineTo(w * 0.70f, h * 0.66f)
        }
        drawPath(arrow, color = tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun GraphicsChipIcon(isUltra: Boolean, modifier: Modifier = Modifier, tint: Color = NitroColors.NeonCyan) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.08f
        val diamond = Path().apply {
            moveTo(w * 0.50f, h * 0.12f)
            lineTo(w * 0.88f, h * 0.38f)
            lineTo(w * 0.50f, h * 0.88f)
            lineTo(w * 0.12f, h * 0.38f)
            close()
        }
        val activeColor = if (isUltra) NitroColors.ShockwaveViolet else tint
        drawPath(diamond, color = activeColor.copy(alpha = if (isUltra) 0.35f else 0.18f))
        drawPath(diamond, color = activeColor, style = Stroke(stroke, join = StrokeJoin.Round))
        drawLine(activeColor, Offset(w * 0.14f, h * 0.38f), Offset(w * 0.86f, h * 0.38f), strokeWidth = stroke * 0.7f)
        if (isUltra) {
            drawCircle(NitroColors.PureWhite, radius = w * 0.07f, center = Offset(w * 0.50f, h * 0.56f))
        }
    }
}

@Composable
fun WarningArrowIcon(modifier: Modifier = Modifier, tint: Color = NitroColors.RaceRed) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.09f
        // U-turn / Warning triangle
        val tri = Path().apply {
            moveTo(w * 0.50f, h * 0.12f)
            lineTo(w * 0.90f, h * 0.84f)
            lineTo(w * 0.10f, h * 0.84f)
            close()
        }
        drawPath(tri, color = tint.copy(alpha = 0.28f))
        drawPath(tri, color = tint, style = Stroke(stroke, join = StrokeJoin.Round))
        drawLine(NitroColors.PureWhite, Offset(w * 0.50f, h * 0.38f), Offset(w * 0.50f, h * 0.60f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(NitroColors.PureWhite, radius = w * 0.05f, center = Offset(w * 0.50f, h * 0.72f))
    }
}

// ---------------------------------------------------------------------------
// Custom Biome Vector Emblems (All 6 Tracks)
// ---------------------------------------------------------------------------

@Composable
fun TrackBiomeEmblem(
    trackId: TrackId,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val theme = when (trackId) {
        TrackId.TOKYO_NEON -> SceneryTheme.TOKYO_CYBER
        TrackId.NEVADA_CANYON -> SceneryTheme.NEVADA_MESA
        TrackId.ALPINE_SUMMIT -> SceneryTheme.ALPINE_PEAKS
        TrackId.MIAMI_COAST -> SceneryTheme.MIAMI_PALMS
        TrackId.ICELAND_VOLCANO -> SceneryTheme.ICELAND_LAVA
        TrackId.MONACO_HARBOR -> SceneryTheme.MONACO_MARINA
    }
    TrackBiomeEmblem(sceneryTheme = theme, accentColor = accentColor, modifier = modifier)
}

@Composable
fun TrackBiomeEmblem(
    sceneryTheme: SceneryTheme,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.075f
        when (sceneryTheme) {
            SceneryTheme.TOKYO_CYBER -> {
                // Tokyo Neon Tower
                drawLine(accentColor, Offset(w * 0.50f, h * 0.08f), Offset(w * 0.50f, h * 0.24f), strokeWidth = stroke * 0.8f, cap = StrokeCap.Round)
                val spire = Path().apply {
                    moveTo(w * 0.50f, h * 0.22f)
                    lineTo(w * 0.68f, h * 0.86f)
                    lineTo(w * 0.56f, h * 0.86f)
                    lineTo(w * 0.50f, h * 0.72f)
                    lineTo(w * 0.44f, h * 0.86f)
                    lineTo(w * 0.32f, h * 0.86f)
                    close()
                }
                drawPath(spire, color = accentColor.copy(alpha = 0.26f))
                drawPath(spire, color = accentColor, style = Stroke(stroke, join = StrokeJoin.Round))
                // Observation deck neon ring
                drawLine(NitroColors.PureWhite, Offset(w * 0.34f, h * 0.48f), Offset(w * 0.66f, h * 0.48f), strokeWidth = stroke * 0.9f, cap = StrokeCap.Round)
                drawLine(NitroColors.NitroAmber, Offset(w * 0.14f, h * 0.86f), Offset(w * 0.86f, h * 0.86f), strokeWidth = stroke * 0.7f, cap = StrokeCap.Round)
            }
            SceneryTheme.NEVADA_MESA -> {
                // Desert sun + sandstone arch
                drawCircle(NitroColors.NitroAmber.copy(alpha = 0.40f), radius = w * 0.18f, center = Offset(w * 0.72f, h * 0.26f))
                val arch = Path().apply {
                    moveTo(w * 0.14f, h * 0.84f)
                    lineTo(w * 0.20f, h * 0.40f)
                    quadraticTo(w * 0.50f, h * 0.16f, w * 0.80f, h * 0.42f)
                    lineTo(w * 0.86f, h * 0.84f)
                    lineTo(w * 0.68f, h * 0.84f)
                    quadraticTo(w * 0.64f, h * 0.50f, w * 0.50f, h * 0.50f)
                    quadraticTo(w * 0.36f, h * 0.50f, w * 0.32f, h * 0.84f)
                    close()
                }
                drawPath(arch, color = accentColor.copy(alpha = 0.32f))
                drawPath(arch, color = accentColor, style = Stroke(stroke, join = StrokeJoin.Round))
            }
            SceneryTheme.ALPINE_PEAKS -> {
                // Twin jagged peaks + snow cap gleam
                val backPeak = Path().apply {
                    moveTo(w * 0.10f, h * 0.84f)
                    lineTo(w * 0.38f, h * 0.28f)
                    lineTo(w * 0.62f, h * 0.84f)
                    close()
                }
                val mainPeak = Path().apply {
                    moveTo(w * 0.34f, h * 0.84f)
                    lineTo(w * 0.64f, h * 0.18f)
                    lineTo(w * 0.90f, h * 0.84f)
                    close()
                }
                drawPath(backPeak, color = accentColor.copy(alpha = 0.25f))
                drawPath(backPeak, color = accentColor, style = Stroke(stroke * 0.85f, join = StrokeJoin.Round))
                drawPath(mainPeak, color = NitroColors.CarbonGlassDeep)
                drawPath(mainPeak, color = NitroColors.PureWhite, style = Stroke(stroke, join = StrokeJoin.Round))
                val snowCap = Path().apply {
                    moveTo(w * 0.64f, h * 0.18f)
                    lineTo(w * 0.74f, h * 0.43f)
                    lineTo(w * 0.64f, h * 0.38f)
                    lineTo(w * 0.54f, h * 0.44f)
                    close()
                }
                drawPath(snowCap, color = NitroColors.PureWhite)
            }
            SceneryTheme.MIAMI_PALMS -> {
                // Sunset horizon lines + curved palm silhouette
                drawArc(NitroColors.NitroAmber.copy(alpha = 0.55f), 180f, 180f, true, Offset(w * 0.40f, h * 0.30f), Size(w * 0.46f, h * 0.46f))
                drawLine(accentColor, Offset(w * 0.12f, h * 0.84f), Offset(w * 0.88f, h * 0.84f), strokeWidth = stroke * 0.8f, cap = StrokeCap.Round)
                // Trunk
                val trunk = Path().apply {
                    moveTo(w * 0.34f, h * 0.84f)
                    quadraticTo(w * 0.44f, h * 0.56f, w * 0.42f, h * 0.34f)
                }
                drawPath(trunk, color = accentColor, style = Stroke(stroke * 1.15f, cap = StrokeCap.Round))
                // Fronds
                val top = Offset(w * 0.42f, h * 0.34f)
                drawLine(accentColor, top, Offset(w * 0.16f, h * 0.26f), strokeWidth = stroke * 0.8f, cap = StrokeCap.Round)
                drawLine(accentColor, top, Offset(w * 0.22f, h * 0.48f), strokeWidth = stroke * 0.8f, cap = StrokeCap.Round)
                drawLine(accentColor, top, Offset(w * 0.68f, h * 0.24f), strokeWidth = stroke * 0.8f, cap = StrokeCap.Round)
                drawLine(accentColor, top, Offset(w * 0.66f, h * 0.44f), strokeWidth = stroke * 0.8f, cap = StrokeCap.Round)
            }
            SceneryTheme.ICELAND_LAVA -> {
                // Volcano caldera + glowing lava fissure
                val cone = Path().apply {
                    moveTo(w * 0.12f, h * 0.86f)
                    lineTo(w * 0.36f, h * 0.32f)
                    lineTo(w * 0.46f, h * 0.38f)
                    lineTo(w * 0.54f, h * 0.38f)
                    lineTo(w * 0.64f, h * 0.32f)
                    lineTo(w * 0.88f, h * 0.86f)
                    close()
                }
                drawPath(cone, color = accentColor.copy(alpha = 0.24f))
                drawPath(cone, color = accentColor, style = Stroke(stroke, join = StrokeJoin.Round))
                // Magma core + erupting spark
                val lava = Path().apply {
                    moveTo(w * 0.48f, h * 0.38f)
                    lineTo(w * 0.42f, h * 0.58f)
                    lineTo(w * 0.56f, h * 0.64f)
                    lineTo(w * 0.46f, h * 0.82f)
                }
                drawPath(lava, color = NitroColors.NitroAmber, style = Stroke(stroke * 0.9f, cap = StrokeCap.Round))
                drawCircle(NitroColors.NitroAmber, radius = w * 0.06f, center = Offset(w * 0.44f, h * 0.18f))
                drawCircle(accentColor, radius = w * 0.045f, center = Offset(w * 0.58f, h * 0.14f))
            }
            SceneryTheme.MONACO_MARINA -> {
                // Royal harbor crown + anchor ring
                val crown = Path().apply {
                    moveTo(w * 0.16f, h * 0.52f)
                    lineTo(w * 0.24f, h * 0.22f)
                    lineTo(w * 0.40f, h * 0.38f)
                    lineTo(w * 0.50f, h * 0.16f)
                    lineTo(w * 0.60f, h * 0.38f)
                    lineTo(w * 0.76f, h * 0.22f)
                    lineTo(w * 0.84f, h * 0.52f)
                    close()
                }
                drawPath(crown, color = accentColor.copy(alpha = 0.30f))
                drawPath(crown, color = accentColor, style = Stroke(stroke, join = StrokeJoin.Round))
                // Harbor anchor below
                drawLine(NitroColors.NeonCyan, Offset(w * 0.50f, h * 0.56f), Offset(w * 0.50f, h * 0.86f), strokeWidth = stroke * 0.85f, cap = StrokeCap.Round)
                drawArc(NitroColors.NeonCyan, 15f, 150f, false, Offset(w * 0.28f, h * 0.56f), Size(w * 0.44f, h * 0.30f), style = Stroke(stroke * 0.85f, cap = StrokeCap.Round))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Track Spline Mini Preview (Catmull-Rom closed loop from TrackSpec.waypoints)
// ---------------------------------------------------------------------------

@Composable
fun TrackSplineMiniPreview(
    waypoints: List<TrackWaypoint>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val normPoints = remember(waypoints) {
        if (waypoints.size < 3) {
            emptyList()
        } else {
            val sub = 8
            val n = waypoints.size
            val pts = ArrayList<Pair<Float, Float>>(n * sub)
            var minX = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var minZ = Float.POSITIVE_INFINITY
            var maxZ = Float.NEGATIVE_INFINITY
            for (i in 0 until n) {
                val p0 = waypoints[(i - 1 + n) % n].pos
                val p1 = waypoints[i].pos
                val p2 = waypoints[(i + 1) % n].pos
                val p3 = waypoints[(i + 2) % n].pos
                for (s in 0 until sub) {
                    val pt = MathUtil.catmullRom(p0, p1, p2, p3, s / sub.toFloat())
                    pts.add(pt.x to pt.z)
                    if (pt.x < minX) minX = pt.x
                    if (pt.x > maxX) maxX = pt.x
                    if (pt.z < minZ) minZ = pt.z
                    if (pt.z > maxZ) maxZ = pt.z
                }
            }
            val spanX = max(1f, maxX - minX)
            val spanZ = max(1f, maxZ - minZ)
            val span = max(spanX, spanZ)
            val padX = (span - spanX) * 0.5f
            val padZ = (span - spanZ) * 0.5f
            pts.map { (x, z) ->
                ((x - minX + padX) / span) to ((z - minZ + padZ) / span)
            }
        }
    }

    Canvas(modifier = modifier) {
        if (normPoints.size < 3) return@Canvas
        val pad = size.minDimension * 0.14f
        val drawW = size.width - pad * 2f
        val drawH = size.height - pad * 2f
        val path = Path()
        normPoints.forEachIndexed { index, (nx, ny) ->
            val sx = pad + nx * drawW
            val sy = pad + ny * drawH
            if (index == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
        }
        path.close()
        // Outer neon aura
        drawPath(path, color = accentColor.copy(alpha = 0.25f), style = Stroke(width = 6.dp.toPx(), join = StrokeJoin.Round))
        // Crisp ribbon
        drawPath(path, color = accentColor, style = Stroke(width = 2.4.dp.toPx(), join = StrokeJoin.Round))
        // Start/Finish tick at index 0
        val p0 = normPoints[0]
        val p1 = normPoints[1]
        val dx = (p1.first - p0.first) * drawW
        val dy = (p1.second - p0.second) * drawH
        val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1e-4f)
        val nx = -dy / len
        val ny = dx / len
        val cx = pad + p0.first * drawW
        val cy = pad + p0.second * drawH
        val tick = 4.dp.toPx()
        drawLine(
            color = NitroColors.PureWhite,
            start = Offset(cx - nx * tick, cy - ny * tick),
            end = Offset(cx + nx * tick, cy + ny * tick),
            strokeWidth = 2.2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

// ---------------------------------------------------------------------------
// Live Track Minimap (polyline + finish tick + glowing player triangle + rivals)
// ---------------------------------------------------------------------------

@Composable
fun LiveTrackMinimap(
    minimapPath: List<Pair<Float, Float>>,
    minimapDots: List<MinimapDot>,
    modifier: Modifier = Modifier,
    accentColor: Color = NitroColors.NeonCyan
) {
    val pulse = rememberPulseAlpha(0.55f, 1f, 750)
    Box(
        modifier = modifier
            .nitroGlassPanel(
                shape = NitroCutShapeSmall,
                glowColor = accentColor,
                fillAlpha = 0.72f
            )
            .padding(6.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pad = size.minDimension * 0.12f
            val drawW = (size.width - pad * 2f).coerceAtLeast(1f)
            val drawH = (size.height - pad * 2f).coerceAtLeast(1f)

            if (minimapPath.size >= 3) {
                val path = Path()
                minimapPath.forEachIndexed { idx, (nx, ny) ->
                    val px = pad + nx.coerceIn(0f, 1f) * drawW
                    val py = pad + ny.coerceIn(0f, 1f) * drawH
                    if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                drawPath(path, color = accentColor.copy(alpha = 0.20f), style = Stroke(5.dp.toPx(), join = StrokeJoin.Round))
                drawPath(path, color = accentColor.copy(alpha = 0.85f), style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))

                // Finish line tick at point 0
                val p0 = minimapPath[0]
                val p1 = minimapPath[1]
                val dx = (p1.first - p0.first) * drawW
                val dy = (p1.second - p0.second) * drawH
                val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1e-4f)
                val nx = -dy / len
                val ny = dx / len
                val fx = pad + p0.first * drawW
                val fy = pad + p0.second * drawH
                val t = 4.dp.toPx()
                drawLine(
                    color = NitroColors.PureWhite,
                    start = Offset(fx - nx * t, fy - ny * t),
                    end = Offset(fx + nx * t, fy + ny * t),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Draw AI / remote rivals first so player triangle is always on top
            for (dot in minimapDots) {
                if (dot.isPlayer) continue
                val dx = pad + dot.x.coerceIn(0f, 1f) * drawW
                val dy = pad + dot.y.coerceIn(0f, 1f) * drawH
                val dotColor = when {
                    dot.isEliminated -> NitroColors.MutedSilver.copy(alpha = 0.4f)
                    dot.isRemoteHuman -> NitroColors.NitroAmber
                    else -> NitroColors.RaceRed
                }
                drawCircle(
                    color = dotColor,
                    radius = if (dot.isEliminated) 2.2.dp.toPx() else 3.2.dp.toPx(),
                    center = Offset(dx, dy)
                )
            }

            // Draw glowing player triangle
            val playerDot = minimapDots.firstOrNull { it.isPlayer }
            if (playerDot != null) {
                val px = pad + playerDot.x.coerceIn(0f, 1f) * drawW
                val py = pad + playerDot.y.coerceIn(0f, 1f) * drawH
                // Find local path tangent for directional triangle orientation
                val angleDeg = estimatePathAngleDegrees(minimapPath, playerDot.x, playerDot.y)
                drawCircle(
                    color = NitroColors.NeonCyan.copy(alpha = 0.35f * pulse),
                    radius = 8.dp.toPx(),
                    center = Offset(px, py)
                )
                rotate(degrees = angleDeg, pivot = Offset(px, py)) {
                    val r = 5.2.dp.toPx()
                    val tri = Path().apply {
                        moveTo(px + r * 1.25f, py)
                        lineTo(px - r * 0.85f, py - r * 0.80f)
                        lineTo(px - r * 0.45f, py)
                        lineTo(px - r * 0.85f, py + r * 0.80f)
                        close()
                    }
                    drawPath(tri, color = NitroColors.PureWhite)
                    drawPath(tri, color = NitroColors.NeonCyan, style = Stroke(1.3.dp.toPx(), join = StrokeJoin.Round))
                }
            }
        }
    }
}

private fun estimatePathAngleDegrees(
    path: List<Pair<Float, Float>>,
    x: Float,
    y: Float
): Float {
    if (path.size < 2) return -90f
    var bestIdx = 0
    var bestDist = Float.POSITIVE_INFINITY
    for (i in path.indices) {
        val dx = path[i].first - x
        val dy = path[i].second - y
        val d = dx * dx + dy * dy
        if (d < bestDist) {
            bestDist = d
            bestIdx = i
        }
    }
    val nextIdx = (bestIdx + 1) % path.size
    val vx = path[nextIdx].first - path[bestIdx].first
    val vy = path[nextIdx].second - path[bestIdx].second
    if (vx * vx + vy * vy < 1e-8f) return -90f
    return (atan2(vy.toDouble(), vx.toDouble()) * 180.0 / PI).toFloat()
}

// ---------------------------------------------------------------------------
// Radial Speedometer (semi-circular animated RPM arc + numeric speed + G6 pill)
// ---------------------------------------------------------------------------

@Composable
fun RadialSpeedometer(
    speedKmh: Int,
    gear: Int,
    rpmNormalized: Float,
    nitroStage: NitroStage,
    modifier: Modifier = Modifier
) {
    val animRpm by animateFloatAsState(
        targetValue = rpmNormalized.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 80),
        label = "rpmSweep"
    )
    val stageColor = when (nitroStage) {
        NitroStage.SHOCKWAVE -> NitroColors.ShockwaveViolet
        NitroStage.PERFECT -> NitroColors.NeonCyan
        NitroStage.NORMAL -> NitroColors.NitroAmber
        NitroStage.NONE -> if (animRpm > 0.86f) NitroColors.RaceRed else NitroColors.NeonCyan
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.BottomCenter
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val arcSize = min(w * 0.92f, h * 1.72f)
            val topLeft = Offset((w - arcSize) * 0.5f, h * 0.14f)
            val arcRectSize = Size(arcSize, arcSize)
            val strokeW = arcSize * 0.085f

            // Subtle dark dial backdrop
            drawArc(
                color = NitroColors.CarbonGlassDeep.copy(alpha = 0.72f),
                startAngle = 175f,
                sweepAngle = 190f,
                useCenter = true,
                topLeft = topLeft,
                size = arcRectSize
            )

            // Track background arc
            drawArc(
                color = Color(0x35FFFFFF),
                startAngle = 185f,
                sweepAngle = 170f,
                useCenter = false,
                topLeft = topLeft,
                size = arcRectSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            // Tick notches along arc
            val cx = w * 0.5f
            val cy = topLeft.y + arcSize * 0.5f
            val rOuter = arcSize * 0.5f + strokeW * 0.7f
            val rInner = arcSize * 0.5f - strokeW * 0.7f
            for (i in 0..8) {
                val frac = i / 8f
                val deg = 185f + frac * 170f
                val rad = Math.toRadians(deg.toDouble())
                val tickColor = if (frac >= 0.85f) NitroColors.RaceRed.copy(alpha = 0.8f) else Color(0x55FFFFFF)
                drawLine(
                    color = tickColor,
                    start = Offset(cx + (rInner * cos(rad)).toFloat(), cy + (rInner * sin(rad)).toFloat()),
                    end = Offset(cx + (rOuter * cos(rad)).toFloat(), cy + (rOuter * sin(rad)).toFloat()),
                    strokeWidth = 1.6.dp.toPx()
                )
            }

            // Glowing active RPM sweep
            if (animRpm > 0.01f) {
                val sweep = 170f * animRpm
                drawArc(
                    color = stageColor.copy(alpha = 0.28f),
                    startAngle = 185f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcRectSize,
                    style = Stroke(width = strokeW * 1.9f, cap = StrokeCap.Round)
                )
                drawArc(
                    brush = Brush.sweepGradient(
                        0.45f to NitroColors.NeonCyan,
                        0.75f to NitroColors.NitroAmber,
                        0.95f to stageColor,
                        center = Offset(cx, cy)
                    ),
                    startAngle = 185f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcRectSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(bottom = 4.dp)
        ) {
            Text(
                text = speedKmh.coerceAtLeast(0).toString(),
                style = NitroTypography.SpeedHero.copy(
                    fontSize = 30.sp,
                    color = if (nitroStage == NitroStage.SHOCKWAVE) NitroColors.ShockwaveViolet else NitroColors.PureWhite
                )
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(stageColor.copy(alpha = 0.22f))
                    .border(1.dp, stageColor.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 7.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "G${gear.coerceAtLeast(1)}",
                    style = NitroTypography.MicroBadge.copy(color = stageColor)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Nitro Tri-Stage Bar (Perfect Nitro sweet-spot + Shockwave 100% violet aura)
// ---------------------------------------------------------------------------

@Composable
fun NitroTriStageBar(
    nitroLevel: Float,
    nitroStage: NitroStage,
    inPerfectNitroZone: Boolean,
    modifier: Modifier = Modifier
) {
    val level = nitroLevel.coerceIn(0f, 1f)
    val shockwaveReady = level >= 0.95f || nitroStage == NitroStage.SHOCKWAVE
    val pulseAlpha = rememberPulseAlpha(0.45f, 1f, 450)
    val sweep = rememberSweepPhase(950)

    val borderColor = when {
        nitroStage == NitroStage.SHOCKWAVE || shockwaveReady -> NitroColors.ShockwaveViolet.copy(alpha = pulseAlpha)
        inPerfectNitroZone -> NitroColors.RaceRed
        nitroStage == NitroStage.PERFECT -> NitroColors.NeonCyan
        nitroStage == NitroStage.NORMAL -> NitroColors.NitroAmber
        else -> NitroColors.GlassStroke
    }

    val fillBrush = when (nitroStage) {
        NitroStage.SHOCKWAVE -> Brush.horizontalGradient(
            listOf(NitroColors.ShockwaveViolet, NitroColors.NeonCyan, NitroColors.ShockwaveViolet)
        )
        NitroStage.PERFECT -> Brush.horizontalGradient(
            listOf(NitroColors.NeonCyan, Color(0xFF80F8FF))
        )
        NitroStage.NORMAL -> Brush.horizontalGradient(
            listOf(NitroColors.NitroAmber, Color(0xFFFFD15C))
        )
        NitroStage.NONE -> if (shockwaveReady) {
            Brush.horizontalGradient(listOf(NitroColors.NitroAmber, NitroColors.ShockwaveViolet))
        } else {
            Brush.horizontalGradient(listOf(Color(0xFF00B8D4), NitroColors.NeonCyan))
        }
    }

    Row(
        modifier = modifier
            .nitroGlassPanel(
                shape = NitroCutShapeSmall,
                glowColor = borderColor,
                highlightAccent = shockwaveReady || nitroStage != NitroStage.NONE,
                strokeWidth = if (shockwaveReady) 2.dp else 1.2.dp
            )
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (shockwaveReady) {
            ShockwaveBurstIcon(
                modifier = Modifier.size(16.dp),
                tint = NitroColors.ShockwaveViolet.copy(alpha = pulseAlpha)
            )
        } else {
            NitroFlameIcon(
                modifier = Modifier.size(15.dp),
                tint = if (nitroStage == NitroStage.PERFECT) NitroColors.NeonCyan else NitroColors.NitroAmber
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(12.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0x45000000))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Shockwave violet pulse aura behind full bar
                if (shockwaveReady) {
                    drawRect(
                        color = NitroColors.ShockwaveViolet.copy(alpha = 0.25f * pulseAlpha),
                        size = size
                    )
                }

                // Active nitro fill
                if (level > 0.005f) {
                    drawRect(
                        brush = fillBrush,
                        topLeft = Offset.Zero,
                        size = Size(w * level, h)
                    )
                }

                // 3-stage segment dividers at 33% & 66%
                drawLine(NitroColors.DeepVoid, Offset(w * 0.333f, 0f), Offset(w * 0.333f, h), strokeWidth = 2.dp.toPx())
                drawLine(NitroColors.DeepVoid, Offset(w * 0.666f, 0f), Offset(w * 0.666f, h), strokeWidth = 2.dp.toPx())

                // Perfect Nitro hit-zone red/cyan marker when boosting in Stage 1 or inside zone
                if (nitroStage == NitroStage.NORMAL || inPerfectNitroZone) {
                    val zoneStart = w * 0.56f
                    val zoneWidth = w * 0.16f
                    val zoneColor = if (inPerfectNitroZone) NitroColors.NeonCyan else NitroColors.RaceRed
                    drawRect(
                        color = zoneColor.copy(alpha = if (inPerfectNitroZone) 0.85f else 0.55f),
                        topLeft = Offset(zoneStart, 0f),
                        size = Size(zoneWidth, h)
                    )
                    // Sweeping timing marker inside perfect window
                    val markerX = zoneStart + zoneWidth * (0.15f + 0.7f * kotlin.math.abs(sweep * 2f - 1f))
                    drawLine(
                        color = NitroColors.PureWhite,
                        start = Offset(markerX, 0f),
                        end = Offset(markerX, h),
                        strokeWidth = 2.5.dp.toPx()
                    )
                    drawRect(
                        color = zoneColor,
                        topLeft = Offset(zoneStart, 0f),
                        size = Size(zoneWidth, h),
                        style = Stroke(1.6.dp.toPx())
                    )
                }
            }
        }
    }
}

@Composable
fun SecurityShieldIcon(
    modifier: Modifier = Modifier,
    tint: Color = NitroColors.Emerald
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.085f
        val shield = Path().apply {
            moveTo(w * 0.50f, h * 0.10f)
            lineTo(w * 0.84f, h * 0.24f)
            lineTo(w * 0.82f, h * 0.56f)
            quadraticTo(w * 0.72f, h * 0.80f, w * 0.50f, h * 0.90f)
            quadraticTo(w * 0.28f, h * 0.80f, w * 0.18f, h * 0.56f)
            lineTo(w * 0.16f, h * 0.24f)
            close()
        }
        drawPath(shield, color = tint.copy(alpha = 0.20f))
        drawPath(shield, color = tint, style = Stroke(stroke, join = StrokeJoin.Round))
        val check = Path().apply {
            moveTo(w * 0.34f, h * 0.52f)
            lineTo(w * 0.46f, h * 0.64f)
            lineTo(w * 0.68f, h * 0.38f)
        }
        drawPath(check, color = NitroColors.PureWhite, style = Stroke(stroke * 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun AdPlayIcon(
    modifier: Modifier = Modifier,
    tint: Color = NitroColors.NitroAmber
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.08f
        drawRoundRect(
            color = tint.copy(alpha = 0.20f),
            topLeft = Offset(w * 0.10f, h * 0.20f),
            size = Size(w * 0.80f, h * 0.60f),
            cornerRadius = CornerRadius(w * 0.12f)
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.10f, h * 0.20f),
            size = Size(w * 0.80f, h * 0.60f),
            cornerRadius = CornerRadius(w * 0.12f),
            style = Stroke(stroke)
        )
        val playTri = Path().apply {
            moveTo(w * 0.40f, h * 0.34f)
            lineTo(w * 0.68f, h * 0.50f)
            lineTo(w * 0.40f, h * 0.66f)
            close()
        }
        drawPath(playTri, color = NitroColors.PureWhite)
    }
}

@Composable
fun SkipForwardIcon(
    modifier: Modifier = Modifier,
    tint: Color = NitroColors.Emerald
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val tri1 = Path().apply {
            moveTo(w * 0.14f, h * 0.22f)
            lineTo(w * 0.48f, h * 0.50f)
            lineTo(w * 0.14f, h * 0.78f)
            close()
        }
        val tri2 = Path().apply {
            moveTo(w * 0.44f, h * 0.22f)
            lineTo(w * 0.74f, h * 0.50f)
            lineTo(w * 0.44f, h * 0.78f)
            close()
        }
        drawPath(tri1, color = tint)
        drawPath(tri2, color = tint)
        drawRoundRect(
            color = NitroColors.PureWhite,
            topLeft = Offset(w * 0.77f, h * 0.22f),
            size = Size(w * 0.11f, h * 0.56f),
            cornerRadius = CornerRadius(w * 0.04f)
        )
    }
}

@Composable
fun WheelRimIcon(
    modifier: Modifier = Modifier,
    tint: Color = NitroColors.NeonCyan
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val c = Offset(w * 0.5f, h * 0.5f)
        val outerR = min(w, h) * 0.42f
        val innerR = outerR * 0.66f
        val stroke = w * 0.09f
        drawCircle(tint.copy(alpha = 0.22f), radius = outerR, center = c)
        drawCircle(tint, radius = outerR, center = c, style = Stroke(stroke))
        drawCircle(NitroColors.PureWhite, radius = innerR, center = c, style = Stroke(stroke * 0.6f))
        for (i in 0 until 5) {
            val a = -PI / 2.0 + i * (2.0 * PI / 5.0)
            drawLine(
                color = tint,
                start = c,
                end = Offset(c.x + (innerR * cos(a)).toFloat(), c.y + (innerR * sin(a)).toFloat()),
                strokeWidth = stroke * 0.72f,
                cap = StrokeCap.Round
            )
        }
        drawCircle(NitroColors.DeepVoid, radius = outerR * 0.20f, center = c)
        drawCircle(NitroColors.NitroAmber, radius = outerR * 0.11f, center = c)
    }
}

@Composable
fun AeroDiffuserIcon(
    modifier: Modifier = Modifier,
    tint: Color = NitroColors.ShockwaveViolet
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.085f
        // Lower rear diffuser tray + 4 vertical aero fins
        drawLine(
            color = tint,
            start = Offset(w * 0.12f, h * 0.74f),
            end = Offset(w * 0.88f, h * 0.74f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        for (i in 0 until 4) {
            val x = w * (0.24f + i * 0.175f)
            drawLine(
                color = if (i == 1 || i == 2) NitroColors.PureWhite else tint,
                start = Offset(x, h * 0.44f),
                end = Offset(x, h * 0.74f),
                strokeWidth = stroke * 0.85f,
                cap = StrokeCap.Round
            )
        }
        // Top speed airflow sweep arc
        val topArc = Path().apply {
            moveTo(w * 0.16f, h * 0.34f)
            quadraticTo(w * 0.50f, h * 0.18f, w * 0.86f, h * 0.28f)
        }
        drawPath(topArc, color = NitroColors.NeonCyan, style = Stroke(stroke * 0.75f, cap = StrokeCap.Round))
    }
}

@Composable
fun HeadlightBeamIcon(
    modifier: Modifier = Modifier,
    tint: Color = NitroColors.NeonCyan
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.08f
        val lens = Path().apply {
            moveTo(w * 0.46f, h * 0.22f)
            cubicTo(w * 0.16f, h * 0.24f, w * 0.14f, h * 0.76f, w * 0.46f, h * 0.78f)
            close()
        }
        drawPath(lens, color = tint.copy(alpha = 0.28f))
        drawPath(lens, color = tint, style = Stroke(stroke, join = StrokeJoin.Round))
        // 3 laser rays
        drawLine(NitroColors.PureWhite, Offset(w * 0.56f, h * 0.32f), Offset(w * 0.88f, h * 0.26f), strokeWidth = stroke * 0.8f, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.56f, h * 0.50f), Offset(w * 0.92f, h * 0.50f), strokeWidth = stroke * 0.85f, cap = StrokeCap.Round)
        drawLine(NitroColors.PureWhite, Offset(w * 0.56f, h * 0.68f), Offset(w * 0.88f, h * 0.74f), strokeWidth = stroke * 0.8f, cap = StrokeCap.Round)
    }
}
