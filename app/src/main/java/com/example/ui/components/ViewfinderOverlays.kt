package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.GridMode
import com.example.ui.FocusReticleState
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.GlassPillDark
import com.example.ui.theme.LevelEmerald
import com.example.ui.theme.LunarCyan
import com.example.ui.theme.OpticalAmber
import kotlin.math.roundToInt

@Composable
fun CompositionGridOverlay(
    gridMode: GridMode,
    modifier: Modifier = Modifier
) {
    if (gridMode == GridMode.NONE) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val lineColor = Color.White.copy(alpha = 0.28f)
        val stroke = 1.dp.toPx()
        when (gridMode) {
            GridMode.RULE_OF_THIRDS -> {
                val x1 = size.width / 3f
                val x2 = size.width * 2f / 3f
                val y1 = size.height / 3f
                val y2 = size.height * 2f / 3f
                drawLine(lineColor, Offset(x1, 0f), Offset(x1, size.height), stroke)
                drawLine(lineColor, Offset(x2, 0f), Offset(x2, size.height), stroke)
                drawLine(lineColor, Offset(0f, y1), Offset(size.width, y1), stroke)
                drawLine(lineColor, Offset(0f, y2), Offset(size.width, y2), stroke)
            }
            GridMode.GOLDEN -> {
                val phi1 = 0.382f
                val phi2 = 0.618f
                drawLine(lineColor, Offset(size.width * phi1, 0f), Offset(size.width * phi1, size.height), stroke)
                drawLine(lineColor, Offset(size.width * phi2, 0f), Offset(size.width * phi2, size.height), stroke)
                drawLine(lineColor, Offset(0f, size.height * phi1), Offset(size.width, size.height * phi1), stroke)
                drawLine(lineColor, Offset(0f, size.height * phi2), Offset(size.width, size.height * phi2), stroke)
            }
            GridMode.CROSSHAIR -> {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val r = 26.dp.toPx()
                drawLine(lineColor, Offset(cx - r, cy), Offset(cx + r, cy), stroke * 1.4f)
                drawLine(lineColor, Offset(cx, cy - r), Offset(cx, cy + r), stroke * 1.4f)
                drawCircle(lineColor, radius = 8.dp.toPx(), center = Offset(cx, cy), style = Stroke(stroke))
            }
            GridMode.NONE -> Unit
        }
    }
}

@Composable
fun HorizonLevelOverlay(
    rollDegrees: Float,
    isLevel: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val refWidth = 104.dp.toPx()
        val gap = 28.dp.toPx()
        val activeColor = if (isLevel) LevelEmerald else Color.White.copy(alpha = 0.55f)
        val stroke = if (isLevel) 2.2.dp.toPx() else 1.2.dp.toPx()

        // Fixed horizontal ticks on left & right
        drawLine(
            color = Color.White.copy(alpha = 0.35f),
            start = Offset(cx - refWidth, cy),
            end = Offset(cx - gap, cy),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = Color.White.copy(alpha = 0.35f),
            start = Offset(cx + gap, cy),
            end = Offset(cx + refWidth, cy),
            strokeWidth = 1.dp.toPx()
        )

        // Rotating horizon indicator bar
        rotate(degrees = -rollDegrees, pivot = Offset(cx, cy)) {
            drawLine(
                color = activeColor,
                start = Offset(cx - gap + 4.dp.toPx(), cy),
                end = Offset(cx + gap - 4.dp.toPx(), cy),
                strokeWidth = stroke
            )
            drawCircle(
                color = activeColor,
                radius = if (isLevel) 3.dp.toPx() else 2.dp.toPx(),
                center = Offset(cx, cy)
            )
        }
    }
}

@Composable
fun FocusReticleOverlay(
    reticle: FocusReticleState?,
    exposureEv: Float,
    modifier: Modifier = Modifier
) {
    if (reticle == null) return
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val sizePx = with(androidx.compose.ui.platform.LocalDensity.current) { 74.dp.toPx() }
        val px = (reticle.normalizedX * constraints.maxWidth - sizePx / 2f)
            .roundToInt()
            .coerceIn(0, (constraints.maxWidth - sizePx.roundToInt()).coerceAtLeast(0))
        val py = (reticle.normalizedY * constraints.maxHeight - sizePx / 2f)
            .roundToInt()
            .coerceIn(0, (constraints.maxHeight - sizePx.roundToInt()).coerceAtLeast(0))
        val accent = if (reticle.isLocked) OpticalAmber else CrispWhite

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.offset { IntOffset(px, py) }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .border(1.5.dp, accent, RoundedCornerShape(10.dp))
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val c = size.width / 2f
                        val tick = 7.dp.toPx()
                        drawLine(accent, Offset(c, 0f), Offset(c, tick), 1.5.dp.toPx())
                        drawLine(accent, Offset(c, size.height), Offset(c, size.height - tick), 1.5.dp.toPx())
                        drawLine(accent, Offset(0f, c), Offset(tick, c), 1.5.dp.toPx())
                        drawLine(accent, Offset(size.width, c), Offset(size.width - tick, c), 1.5.dp.toPx())
                    }
                    if (reticle.isLocked) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "AE/AF Locked",
                            tint = OpticalAmber,
                            modifier = Modifier
                                .size(14.dp)
                                .align(Alignment.TopEnd)
                                .padding(3.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.WbSunny,
                        contentDescription = null,
                        tint = OpticalAmber,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = String.format("%+.1f", exposureEv),
                        style = MaterialTheme.typography.labelSmall,
                        color = OpticalAmber
                    )
                }
            }
            if (reticle.isLocked) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "AE/AF LOCK",
                    style = MaterialTheme.typography.labelSmall,
                    color = OpticalAmber,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(GlassPillDark)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
fun LiveHistogramView(
    bins: FloatArray,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .width(88.dp)
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x990A0B0E))
            .border(0.75.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
            .padding(horizontal = 4.dp, vertical = 3.dp)
    ) {
        if (bins.isEmpty()) return@Canvas
        val path = Path().apply {
            moveTo(0f, size.height)
            val step = size.width / (bins.size - 1).coerceAtLeast(1)
            for (i in bins.indices) {
                val x = i * step
                val y = size.height * (1f - bins[i].coerceIn(0f, 1f))
                lineTo(x, y)
            }
            lineTo(size.width, size.height)
            close()
        }
        drawPath(path, color = Color.White.copy(alpha = 0.34f))
        drawPath(path, color = OpticalAmber.copy(alpha = 0.85f), style = Stroke(1.dp.toPx()))
    }
}

@Composable
fun ZoomRadarPip(
    zoomRatio: Float,
    moonActive: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = if (moonActive) LunarCyan else OpticalAmber
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xB80A0B0E))
            .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
            .padding(6.dp)
    ) {
        Canvas(modifier = Modifier.size(width = 58.dp, height = 42.dp)) {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(4.dp.toPx()),
                style = Stroke(1.dp.toPx())
            )
            // Subtle crosshair
            drawLine(
                Color.White.copy(alpha = 0.16f),
                Offset(size.width / 2f, 0f),
                Offset(size.width / 2f, size.height),
                0.7.dp.toPx()
            )
            drawLine(
                Color.White.copy(alpha = 0.16f),
                Offset(0f, size.height / 2f),
                Offset(size.width, size.height / 2f),
                0.7.dp.toPx()
            )
            // Inner active crop box representing zoom field of view
            val fraction = (1f / zoomRatio.coerceAtLeast(1f) * 3.5f).coerceIn(0.10f, 0.75f)
            val bw = size.width * fraction
            val bh = size.height * fraction
            drawRect(
                color = accent,
                topLeft = Offset((size.width - bw) / 2f, (size.height - bh) / 2f),
                size = Size(bw, bh),
                style = Stroke(1.6.dp.toPx())
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "${zoomRatio.toInt()}× AIM",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = accent,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun MoonLockBadge(
    iso: Int,
    shutterLabel: String,
    isAutoDetected: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xD90A141E))
            .border(1.dp, LunarCyan.copy(alpha = 0.8f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.DarkMode,
            contentDescription = null,
            tint = LunarCyan,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = if (isAutoDetected) "MOON AUTO" else "MOON LOCK",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = LunarCyan
        )
        Text(
            text = "· ISO $iso · ${if (shutterLabel.endsWith("s")) shutterLabel else "${shutterLabel}s"}",
            style = MaterialTheme.typography.labelSmall,
            color = CrispWhite
        )
    }
}

@Composable
fun CountdownOverlay(seconds: Int, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = seconds > 0,
        enter = fadeIn(tween(150)) + scaleIn(initialScale = 1.4f, animationSpec = tween(220)),
        exit = fadeOut(tween(150)),
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(Color(0xAA08090C))
                .border(2.dp, OpticalAmber, CircleShape)
        ) {
            Text(
                text = seconds.toString(),
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 62.sp),
                color = OpticalAmber
            )
        }
    }
}

@Composable
fun ShutterFlashOverlay(triggerTick: Long, modifier: Modifier = Modifier) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(triggerTick) {
        if (triggerTick > 0L) {
            alpha.snapTo(0.85f)
            alpha.animateTo(0f, animationSpec = tween(190, easing = FastOutSlowInEasing))
        }
    }
    if (alpha.value > 0.01f) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = alpha.value))
        )
    }
}
