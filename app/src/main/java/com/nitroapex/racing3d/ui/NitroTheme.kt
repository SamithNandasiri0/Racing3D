package com.nitroapex.racing3d.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nitroapex.racing3d.core.CarClass
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object NitroColors {
    val NeonCyan = Color(0xFF00F0FF)
    val NitroAmber = Color(0xFFFFA800)
    val ShockwaveViolet = Color(0xFFE100FF)
    val RaceRed = Color(0xFFFF244C)
    val Emerald = Color(0xFF00E676)
    val CarbonGlass = Color(0xCC0B1020)
    val CarbonGlassDeep = Color(0xE8060A16)
    val CarbonGlassSoft = Color(0x99121B30)
    val GlassStroke = Color(0x598CEBFF)
    val GlassStrokeMuted = Color(0x2EFFFFFF)
    val DeepVoid = Color(0xFF060812)
    val PureWhite = Color(0xFFF5F8FF)
    val MutedSilver = Color(0xFF8FA2C2)
    val GoldStar = Color(0xFFFFD000)
    val ElectricBlue = Color(0xFF2962FF)
}

val NeonCyan: Color = NitroColors.NeonCyan
val NitroAmber: Color = NitroColors.NitroAmber
val ShockwaveViolet: Color = NitroColors.ShockwaveViolet
val RaceRed: Color = NitroColors.RaceRed
val Emerald: Color = NitroColors.Emerald
val CarbonGlass: Color = NitroColors.CarbonGlass
val GlassStroke: Color = NitroColors.GlassStroke

object NitroTypography {
    val SpeedHero = TextStyle(
        fontSize = 36.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = (-1).sp,
        fontFeatureSettings = "tnum",
        color = NitroColors.PureWhite
    )

    val NumericLarge = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.Black,
        fontFeatureSettings = "tnum",
        color = NitroColors.PureWhite
    )

    val NumericMedium = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.ExtraBold,
        fontFeatureSettings = "tnum",
        color = NitroColors.PureWhite
    )

    val CompactCode = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        fontFeatureSettings = "tnum",
        color = NitroColors.PureWhite
    )

    val MicroBadge = TextStyle(
        fontSize = 10.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.6.sp,
        fontFeatureSettings = "tnum",
        color = NitroColors.PureWhite
    )
}

class AngledCutShape(
    private val cutTopLeft: Dp = 10.dp,
    private val cutBottomRight: Dp = 10.dp,
    private val cutTopRight: Dp = 3.dp,
    private val cutBottomLeft: Dp = 3.dp
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val tl = with(density) { cutTopLeft.toPx() }.coerceAtMost(size.minDimension * 0.45f)
        val br = with(density) { cutBottomRight.toPx() }.coerceAtMost(size.minDimension * 0.45f)
        val tr = with(density) { cutTopRight.toPx() }.coerceAtMost(size.minDimension * 0.45f)
        val bl = with(density) { cutBottomLeft.toPx() }.coerceAtMost(size.minDimension * 0.45f)
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(tl, 0f)
            lineTo(w - tr, 0f)
            lineTo(w, tr)
            lineTo(w, h - br)
            lineTo(w - br, h)
            lineTo(bl, h)
            lineTo(0f, h - bl)
            lineTo(0f, tl)
            close()
        }
        return Outline.Generic(path)
    }
}

val NitroCutShapeSmall = AngledCutShape(8.dp, 8.dp, 2.dp, 2.dp)
val NitroCutShapeMedium = AngledCutShape(12.dp, 12.dp, 4.dp, 4.dp)
val NitroCutShapeLarge = AngledCutShape(16.dp, 16.dp, 5.dp, 5.dp)

private val NitroDarkScheme = darkColorScheme(
    primary = NitroColors.NeonCyan,
    secondary = NitroColors.NitroAmber,
    tertiary = NitroColors.ShockwaveViolet,
    background = NitroColors.DeepVoid,
    surface = NitroColors.CarbonGlass,
    error = NitroColors.RaceRed,
    onPrimary = NitroColors.DeepVoid,
    onBackground = NitroColors.PureWhite,
    onSurface = NitroColors.PureWhite
)

@Composable
fun NitroTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NitroDarkScheme,
        content = content
    )
}

fun Modifier.nitroGlassPanel(
    shape: Shape = NitroCutShapeMedium,
    glowColor: Color = NitroColors.NeonCyan,
    strokeWidth: Dp = 1.2.dp,
    fillAlpha: Float = 0.84f,
    highlightAccent: Boolean = false
): Modifier {
    val topColor = if (highlightAccent) {
        glowColor.copy(alpha = 0.24f)
    } else {
        Color(0xFF141E36).copy(alpha = fillAlpha)
    }
    val bottomColor = NitroColors.CarbonGlassDeep.copy(alpha = (fillAlpha + 0.08f).coerceAtMost(0.96f))
    val borderColor = if (highlightAccent) {
        glowColor.copy(alpha = 0.85f)
    } else {
        glowColor.copy(alpha = 0.38f)
    }
    return this
        .clip(shape)
        .background(
            brush = Brush.verticalGradient(listOf(topColor, bottomColor)),
            shape = shape
        )
        .border(width = strokeWidth, color = borderColor, shape = shape)
}

fun Modifier.neonGlowBorder(
    shape: Shape = NitroCutShapeMedium,
    glowColor: Color,
    pulseAlpha: Float = 1f,
    strokeWidth: Dp = 1.5.dp
): Modifier = this.border(
    width = strokeWidth,
    brush = Brush.linearGradient(
        listOf(
            glowColor.copy(alpha = (0.95f * pulseAlpha).coerceIn(0f, 1f)),
            glowColor.copy(alpha = (0.35f * pulseAlpha).coerceIn(0f, 1f)),
            glowColor.copy(alpha = (0.90f * pulseAlpha).coerceIn(0f, 1f))
        )
    ),
    shape = shape
)

@Composable
fun rememberPulseAlpha(
    minAlpha: Float = 0.45f,
    maxAlpha: Float = 1f,
    durationMs: Int = 1100
): Float {
    val transition = rememberInfiniteTransition(label = "nitroPulseAlpha")
    val value by transition.animateFloat(
        initialValue = minAlpha,
        targetValue = maxAlpha,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alphaValue"
    )
    return value
}

@Composable
fun rememberPulseScale(
    minScale: Float = 0.96f,
    maxScale: Float = 1.05f,
    durationMs: Int = 900
): Float {
    val transition = rememberInfiniteTransition(label = "nitroPulseScale")
    val value by transition.animateFloat(
        initialValue = minScale,
        targetValue = maxScale,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scaleValue"
    )
    return value
}

@Composable
fun rememberSweepPhase(durationMs: Int = 1800): Float {
    val transition = rememberInfiniteTransition(label = "nitroSweep")
    val value by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweepPhase"
    )
    return value
}

fun formatRaceTime(ms: Long): String {
    if (ms <= 0L) return "--:--.-"
    val clamped = ms.coerceAtLeast(0L)
    val totalTenths = clamped / 100L
    val tenths = (totalTenths % 10L).toInt()
    val totalSec = totalTenths / 10L
    val secs = (totalSec % 60L).toInt()
    val mins = (totalSec / 60L).toInt()
    val mStr = if (mins < 10) "0$mins" else "$mins"
    val sStr = if (secs < 10) "0$secs" else "$secs"
    return "$mStr:$sStr.$tenths"
}

fun formatIntegerGrouped(value: Int): String {
    val neg = value < 0
    val digits = kotlin.math.abs(value).toString()
    if (digits.length <= 3) return if (neg) "-$digits" else digits
    val sb = StringBuilder()
    var count = 0
    for (i in digits.length - 1 downTo 0) {
        sb.append(digits[i])
        count++
        if (count == 3 && i != 0) {
            sb.append(',')
            count = 0
        }
    }
    if (neg) sb.append('-')
    return sb.reverse().toString()
}

fun defaultUpgradeCost(carClass: CarClass, currentLevel: Int): Int {
    val classBase = when (carClass) {
        CarClass.D -> 600
        CarClass.C -> 1000
        CarClass.B -> 1600
        CarClass.A -> 2400
        CarClass.S -> 3500
    }
    return classBase * (currentLevel + 1)
}

@Composable
fun NitroIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    enabled: Boolean = true,
    glowColor: Color = NitroColors.NeonCyan,
    highlighted: Boolean = false,
    shape: Shape = NitroCutShapeSmall,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.91f else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "btnScale"
    )
    Box(
        modifier = modifier
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                }
            )
            .scale(pressScale)
            .nitroGlassPanel(
                shape = shape,
                glowColor = if (enabled) glowColor else NitroColors.MutedSilver,
                highlightAccent = highlighted && enabled,
                fillAlpha = if (enabled) 0.86f else 0.45f
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
fun CoinBadge(
    credits: Int,
    modifier: Modifier = Modifier,
    prefixPlus: Boolean = false
) {
    Row(
        modifier = modifier
            .nitroGlassPanel(
                shape = NitroCutShapeSmall,
                glowColor = NitroColors.NitroAmber,
                fillAlpha = 0.85f
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CoinIcon(modifier = Modifier.size(16.dp), tint = NitroColors.NitroAmber)
        Text(
            text = (if (prefixPlus) "+" else "") + formatIntegerGrouped(credits),
            style = NitroTypography.NumericMedium.copy(color = NitroColors.NitroAmber)
        )
    }
}

@Composable
fun CarClassHexagon(
    carClass: CarClass,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    val accent = Color(carClass.accentArgb)
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = this.size.width * 0.5f
            val cy = this.size.height * 0.5f
            val r = this.size.minDimension * 0.46f
            val path = Path()
            for (i in 0 until 6) {
                val angle = (PI / 3.0 * i - PI / 2.0)
                val px = cx + (r * cos(angle)).toFloat()
                val py = cy + (r * sin(angle)).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            drawPath(
                path = path,
                brush = Brush.verticalGradient(
                    listOf(accent.copy(alpha = 0.38f), accent.copy(alpha = 0.14f))
                )
            )
            drawPath(
                path = path,
                color = accent,
                style = Stroke(width = this.size.minDimension * 0.08f)
            )
        }
        Text(
            text = carClass.badge,
            style = NitroTypography.CompactCode.copy(
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.Black,
                color = NitroColors.PureWhite
            )
        )
    }
}

@Composable
fun StatPipBar(
    normalizedValue: Float,
    accent: Color,
    modifier: Modifier = Modifier,
    segments: Int = 10
) {
    val clamped = normalizedValue.coerceIn(0f, 1f)
    val litSegments = (clamped * segments + 0.05f).toInt().coerceIn(0, segments)
    Row(
        modifier = modifier.height(7.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until segments) {
            val active = i < litSegments
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(if (active) 7.dp else 4.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(
                        if (active) {
                            Brush.verticalGradient(
                                listOf(accent, accent.copy(alpha = 0.7f))
                            )
                        } else {
                            Brush.verticalGradient(
                                listOf(Color(0x33FFFFFF), Color(0x18FFFFFF))
                            )
                        }
                    )
            )
        }
    }
}

@Composable
fun UpgradePips(
    level: Int,
    maxLevel: Int = 5,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until maxLevel) {
            val active = i < level
            Box(
                modifier = Modifier
                    .width(10.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (active) accent else Color(0x30FFFFFF))
            )
        }
    }
}

@Composable
fun StatusLedDot(
    color: Color,
    pulse: Boolean = false,
    size: Dp = 8.dp
) {
    val pulsedAlpha = rememberPulseAlpha(0.4f, 1f, 800)
    val alpha = if (pulse) pulsedAlpha else 1f
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha))
    )
}
