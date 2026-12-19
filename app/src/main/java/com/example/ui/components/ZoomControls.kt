package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LensInfo
import com.example.model.LensRole
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.GlassPillDark
import com.example.ui.theme.LunarCyan
import com.example.ui.theme.OpticalAmber
import com.example.ui.theme.SlateBorder
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

@Composable
fun ZoomControlsBar(
    totalZoom: Float,
    availableLenses: List<LensInfo>,
    isFront: Boolean,
    moonActive: Boolean,
    onSelectZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var showRuler by remember { mutableStateOf(false) }
    val hasUw = !isFront && availableLenses.any { it.role == LensRole.ULTRA_WIDE }

    val presets = remember(isFront, hasUw) {
        if (isFront) {
            listOf(1f, 2f, 4f)
        } else {
            buildList {
                if (hasUw) add(0.5f)
                add(1f)
                add(2f)
                add(5f)
                add(10f)
                add(30f)
                add(100f)
                add(140f)
            }
        }
    }

    val minZ = if (hasUw) 0.5f else 1f
    val maxZ = if (isFront) 8f else 140f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth()
    ) {
        // Super-Res / Moon Zoom Badge when zoomed >= 10x
        AnimatedVisibility(
            visible = totalZoom >= 10f && !isFront,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val accent = if (moonActive) LunarCyan else OpticalAmber
            Text(
                text = if (moonActive) "LUNAR ${totalZoom.toInt()}× · AUTO ISO/SS"
                else "SUPER-RES ${totalZoom.toInt()}× · CAS SHARP",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = accent,
                modifier = Modifier
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xCC0A0B0F))
                    .border(0.75.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }

        // Precision Horizontal Logarithmic Zoom Ruler (smooth 0.5x..140x scrubbing)
        AnimatedVisibility(
            visible = showRuler,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            ZoomRulerScrubber(
                zoom = totalZoom,
                minZoom = minZ,
                maxZoom = maxZ,
                moonActive = moonActive,
                onZoomChanged = onSelectZoom,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }

        // Optical + 140x Zoom Preset Pill Strip
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(GlassPillDark)
                .border(0.75.dp, SlateBorder.copy(alpha = 0.75f), RoundedCornerShape(50))
                .padding(horizontal = 4.dp, vertical = 2.dp)
        ) {
            items(presets) { preset ->
                val isSelected = abs(totalZoom - preset) / preset.coerceAtLeast(0.5f) < 0.14f
                val label = when {
                    preset < 1f -> ".5"
                    isSelected && abs(totalZoom - preset) >= 0.15f ->
                        if (totalZoom >= 10f) "${totalZoom.toInt()}×" else String.format("%.1f×", totalZoom)
                    else -> "${preset.toInt()}×"
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(width = if (preset >= 100f) 44.dp else 36.dp, height = 34.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isSelected && moonActive -> LunarCyan
                                isSelected -> OpticalAmber
                                else -> Color.Transparent
                            }
                        )
                        .clickable {
                            if (isSelected) {
                                showRuler = !showRuler
                            } else {
                                onSelectZoom(preset)
                                if (preset >= 10f) showRuler = true
                            }
                        }
                        .testTag("zoom_preset_${preset.toInt()}")
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) Color.Black else CrispWhite
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoomRulerScrubber(
    zoom: Float,
    minZoom: Float,
    maxZoom: Float,
    moonActive: Boolean,
    onZoomChanged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (moonActive) LunarCyan else OpticalAmber
    val logMin = ln(minZoom.toDouble())
    val logMax = ln(maxZoom.toDouble())
    val fraction = ((ln(zoom.coerceIn(minZoom, maxZoom).toDouble()) - logMin) / (logMax - logMin))
        .toFloat().coerceIn(0f, 1f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xC90A0B0F))
            .border(0.75.dp, SlateBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = String.format("%.1f×", minZoom),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f)
            )
            Text(
                text = if (zoom >= 10f) "${zoom.toInt()}×" else String.format("%.1f×", zoom),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = accent
            )
            Text(
                text = "${maxZoom.toInt()}×",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(minZoom, maxZoom) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val curLog = ln(zoom.coerceIn(minZoom, maxZoom).toDouble())
                        val curFrac = (curLog - logMin) / (logMax - logMin)
                        val nextFrac = (curFrac + (dragAmount / w) * 1.15).coerceIn(0.0, 1.0)
                        val nextZoom = Math.E.pow(logMin + nextFrac * (logMax - logMin)).toFloat()
                        onZoomChanged(nextZoom)
                    }
                }
        ) {
            val tickCount = 36
            val step = size.width / (tickCount - 1)
            for (i in 0 until tickCount) {
                val x = i * step
                val isMajor = i % 6 == 0
                val h = if (isMajor) size.height * 0.72f else size.height * 0.4f
                val tFrac = i.toFloat() / (tickCount - 1)
                val color = if (abs(tFrac - fraction) < 0.04f) accent
                else if (isMajor) Color.White.copy(alpha = 0.75f)
                else Color.White.copy(alpha = 0.30f)
                drawLine(
                    color = color,
                    start = Offset(x, size.height - h),
                    end = Offset(x, size.height),
                    strokeWidth = if (isMajor) 1.8.dp.toPx() else 1.dp.toPx()
                )
            }
            // Active needle indicator
            val needleX = size.width * fraction
            drawLine(
                color = accent,
                start = Offset(needleX, 0f),
                end = Offset(needleX, size.height),
                strokeWidth = 2.6.dp.toPx()
            )
            drawCircle(
                color = accent,
                radius = 4.dp.toPx(),
                center = Offset(needleX, 4.dp.toPx())
            )
        }
    }
}
