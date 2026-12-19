package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.LensInfo
import com.example.model.ProControlsState
import com.example.model.ProDialType
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.OpticalAmber
import com.example.ui.theme.SecondarySilver
import com.example.ui.theme.SlateBorder
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
fun ProControlsBar(
    pro: ProControlsState,
    lens: LensInfo?,
    onSelectDial: (ProDialType) -> Unit,
    onUpdatePro: ((ProControlsState) -> ProControlsState) -> Unit,
    onResetPro: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xD40A0B0F))
            .border(0.75.dp, SlateBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        // Active dial slider
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            val (minVal, maxVal, curVal, valueLabel) = when (pro.activeDial) {
                ProDialType.EV -> Quad(-3f, 3f, pro.exposureEv, String.format("%+.1f EV", pro.exposureEv))
                ProDialType.ISO -> {
                    val minIso = (lens?.minIso ?: 50).toFloat()
                    val maxIso = (lens?.maxIso ?: 3200).toFloat()
                    Quad(minIso, maxIso, pro.isoValue.toFloat(), if (pro.isoAuto) "AUTO" else "ISO ${pro.isoValue}")
                }
                ProDialType.SHUTTER -> {
                    // Logarithmic index 0..100 mapping 1/4000s -> 2s
                    val idx = ((kotlin.math.ln(pro.shutterNs.toDouble() / 250_000.0) /
                        kotlin.math.ln(8000.0)) * 100.0).toFloat().coerceIn(0f, 100f)
                    val lbl = if (pro.shutterAuto) "AUTO" else formatShutter(pro.shutterNs)
                    Quad(0f, 100f, idx, lbl)
                }
                ProDialType.WB -> Quad(
                    2500f,
                    8000f,
                    pro.whiteBalanceKelvin.toFloat(),
                    if (pro.whiteBalanceAuto) "AUTO" else "${pro.whiteBalanceKelvin}K"
                )
                ProDialType.FOCUS -> Quad(
                    0f,
                    1f,
                    pro.focusDistanceNormalized,
                    if (pro.focusAuto) "AF" else if (pro.focusDistanceNormalized < 0.05f) "∞ INF"
                    else String.format("MF %.0f%%", pro.focusDistanceNormalized * 100f)
                )
            }

            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = OpticalAmber,
                modifier = Modifier.width(68.dp)
            )
            Slider(
                value = curVal.coerceIn(minVal, maxVal),
                onValueChange = { v ->
                    when (pro.activeDial) {
                        ProDialType.EV -> onUpdatePro { it.copy(exposureEv = v, isoAuto = true, shutterAuto = true) }
                        ProDialType.ISO -> onUpdatePro { it.copy(isoAuto = false, isoValue = v.roundToInt()) }
                        ProDialType.SHUTTER -> {
                            val ns = (250_000.0 * 8000.0.pow((v / 100.0).toDouble())).toLong()
                            onUpdatePro { it.copy(shutterAuto = false, shutterNs = ns) }
                        }
                        ProDialType.WB -> onUpdatePro { it.copy(whiteBalanceAuto = false, whiteBalanceKelvin = (v / 100).roundToInt() * 100) }
                        ProDialType.FOCUS -> onUpdatePro { it.copy(focusAuto = false, focusDistanceNormalized = v) }
                    }
                },
                valueRange = minVal..maxVal,
                colors = SliderDefaults.colors(
                    thumbColor = OpticalAmber,
                    activeTrackColor = OpticalAmber,
                    inactiveTrackColor = SlateBorder
                ),
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onResetPro,
                modifier = Modifier.testTag("pro_reset_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Reset manual controls to auto",
                    tint = SecondarySilver,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        // Dial Selector Pills
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            ProDialType.entries.forEach { dial ->
                val selected = dial == pro.activeDial
                val isManual = when (dial) {
                    ProDialType.EV -> kotlin.math.abs(pro.exposureEv) > 0.05f
                    ProDialType.ISO -> !pro.isoAuto
                    ProDialType.SHUTTER -> !pro.shutterAuto
                    ProDialType.WB -> !pro.whiteBalanceAuto
                    ProDialType.FOCUS -> !pro.focusAuto
                }
                val readout = when (dial) {
                    ProDialType.EV -> String.format("%+.1f", pro.exposureEv)
                    ProDialType.ISO -> if (pro.isoAuto) "AUTO" else "${pro.isoValue}"
                    ProDialType.SHUTTER -> if (pro.shutterAuto) "AUTO" else formatShutter(pro.shutterNs)
                    ProDialType.WB -> if (pro.whiteBalanceAuto) "AWB" else "${pro.whiteBalanceKelvin}K"
                    ProDialType.FOCUS -> if (pro.focusAuto) "AF" else if (pro.focusDistanceNormalized < 0.05f) "∞" else "MF"
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color(0xFF23262F) else Color.Transparent)
                        .border(
                            width = if (selected) 1.dp else 0.5.dp,
                            color = if (selected) OpticalAmber else if (isManual) OpticalAmber.copy(alpha = 0.5f) else SlateBorder.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectDial(dial) }
                        .padding(vertical = 6.dp)
                        .testTag("pro_dial_${dial.name.lowercase()}")
                ) {
                    Text(
                        text = dial.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) OpticalAmber else SecondarySilver
                    )
                    Text(
                        text = readout,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isManual || selected) CrispWhite else SecondarySilver
                    )
                }
            }
        }
    }
}

private data class Quad(val min: Float, val max: Float, val current: Float, val label: String)

private fun formatShutter(ns: Long): String {
    val sec = ns / 1_000_000_000.0
    return if (sec >= 0.45) String.format("%.1fs", sec)
    else "1/${(1_000_000_000.0 / ns.coerceAtLeast(1L)).roundToInt()}"
}
