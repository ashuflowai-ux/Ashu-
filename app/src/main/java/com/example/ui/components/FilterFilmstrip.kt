package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FilterCatalog
import com.example.model.FilterAdjustments
import com.example.model.FilterProfile
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.GlassPillDark
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.OpticalAmber
import com.example.ui.theme.SecondarySilver
import com.example.ui.theme.SlateBorder

@Composable
fun FilterFilmstrip(
    selectedFilter: FilterProfile,
    adjustments: FilterAdjustments,
    tuneOpen: Boolean,
    onSelectFilter: (FilterProfile) -> Unit,
    onToggleTune: () -> Unit,
    onUpdateAdjustments: ((FilterAdjustments) -> FilterAdjustments) -> Unit,
    onResetAdjustments: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        // Expandable Fine-Tune Grading Panel (Intensity, Contrast, Sat, Sharp, Temp, Vignette, Grain)
        AnimatedVisibility(
            visible = tuneOpen,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xDC0C0D11))
                    .border(0.75.dp, SlateBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${selectedFilter.name.uppercase()} · FINE TUNE",
                        style = MaterialTheme.typography.labelMedium,
                        color = OpticalAmber
                    )
                    IconButton(
                        onClick = onResetAdjustments,
                        modifier = Modifier.testTag("filter_tune_reset")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reset filter adjustments",
                            tint = SecondarySilver,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                TuneSliderRow(
                    label = "MIX",
                    value = adjustments.intensity,
                    range = 0f..1f,
                    valueText = "${(adjustments.intensity * 100).toInt()}%",
                    onChange = { v -> onUpdateAdjustments { it.copy(intensity = v) } }
                )
                TuneSliderRow(
                    label = "CTR",
                    value = adjustments.contrastOffset,
                    range = -0.3f..0.3f,
                    valueText = String.format("%+.2f", adjustments.contrastOffset),
                    onChange = { v -> onUpdateAdjustments { it.copy(contrastOffset = v) } }
                )
                TuneSliderRow(
                    label = "SAT",
                    value = adjustments.saturationOffset,
                    range = -0.4f..0.4f,
                    valueText = String.format("%+.2f", adjustments.saturationOffset),
                    onChange = { v -> onUpdateAdjustments { it.copy(saturationOffset = v) } }
                )
                TuneSliderRow(
                    label = "SHP",
                    value = adjustments.sharpnessOffset,
                    range = 0f..0.6f,
                    valueText = "${(adjustments.sharpnessOffset * 100).toInt()}%",
                    onChange = { v -> onUpdateAdjustments { it.copy(sharpnessOffset = v) } }
                )
                TuneSliderRow(
                    label = "TMP",
                    value = adjustments.tempOffset,
                    range = -0.5f..0.5f,
                    valueText = String.format("%+.2f", adjustments.tempOffset),
                    onChange = { v -> onUpdateAdjustments { it.copy(tempOffset = v) } }
                )
                TuneSliderRow(
                    label = "VIG",
                    value = adjustments.vignetteOffset,
                    range = 0f..0.5f,
                    valueText = "${(adjustments.vignetteOffset * 100).toInt()}%",
                    onChange = { v -> onUpdateAdjustments { it.copy(vignetteOffset = v) } }
                )
            }
        }

        // LMC Filmstrip Carousel + Quick Tune Trigger
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            LazyRow(
                contentPadding = PaddingValues(start = 12.dp, end = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(FilterCatalog.all, key = { it.id }) { filter ->
                    val isSelected = filter.id == selectedFilter.id
                    FilterChipItem(
                        filter = filter,
                        selected = isSelected,
                        onClick = { onSelectFilter(filter) }
                    )
                }
            }

            IconButton(
                onClick = onToggleTune,
                modifier = Modifier
                    .padding(end = 6.dp)
                    .testTag("filter_tune_button")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (tuneOpen) OpticalAmber else GlassPillDark)
                        .border(1.dp, if (tuneOpen) OpticalAmber else SlateBorder, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Fine tune filter",
                        tint = if (tuneOpen) Color.Black else CrispWhite,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterChipItem(
    filter: FilterProfile,
    selected: Boolean,
    onClick: () -> Unit
) {
    val swatch = Color(filter.swatchHex)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color(0xE61F222A) else GlassPillDark)
            .border(
                width = if (selected) 1.5.dp else 0.75.dp,
                color = if (selected) OpticalAmber else SlateBorder.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("filter_chip_${filter.id}")
    ) {
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 18.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            swatch.copy(alpha = 0.95f),
                            swatch.copy(alpha = 0.35f),
                            Color(0xFF14161B)
                        )
                    )
                )
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = filter.shortName,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 10.sp
            ),
            color = if (selected) OpticalAmber else CrispWhite
        )
        Text(
            text = filter.category,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
            color = MutedSteel
        )
    }
}

@Composable
private fun TuneSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = SecondarySilver,
            modifier = Modifier.width(34.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = OpticalAmber,
                activeTrackColor = OpticalAmber,
                inactiveTrackColor = SlateBorder
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelSmall,
            color = CrispWhite,
            modifier = Modifier.width(42.dp)
        )
    }
}
