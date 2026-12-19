package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AspectRatioMode
import com.example.model.CameraSettingsState
import com.example.model.GridMode
import com.example.model.VideoPresetCapability
import com.example.model.VideoPresetId
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.GraphitePanel
import com.example.ui.theme.LevelEmerald
import com.example.ui.theme.LunarCyan
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.OpticalAmber
import com.example.ui.theme.SecondarySilver
import com.example.ui.theme.SlateBorder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoResolutionSheet(
    capabilities: List<VideoPresetCapability>,
    selectedId: VideoPresetId,
    onSelect: (VideoPresetId) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CarbonSurface,
        contentColor = CrispWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.HighQuality,
                        contentDescription = null,
                        tint = OpticalAmber,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Video Resolution & FPS",
                        style = MaterialTheme.typography.titleMedium,
                        color = CrispWhite
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = SecondarySilver)
                }
            }
            Text(
                text = "1080p@30/60/120 · 1440p@30/60 · 4K@30/60 · Open Gate Max Sensor FPS",
                style = MaterialTheme.typography.bodySmall,
                color = MutedSteel,
                modifier = Modifier.padding(top = 2.dp, bottom = 14.dp)
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                capabilities.forEach { cap ->
                    val isSelected = cap.id == selectedId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) Color(0xFF21242D) else GraphitePanel)
                            .border(
                                width = if (isSelected) 1.5.dp else 0.75.dp,
                                color = if (isSelected) OpticalAmber else SlateBorder,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelect(cap.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("video_preset_${cap.id.name.lowercase()}")
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = cap.id.resolutionLabel,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (isSelected) OpticalAmber else CrispWhite
                                )
                                val badgeColor = when {
                                    cap.id.isOpenGate -> LunarCyan
                                    cap.isExactHardwareMatch -> LevelEmerald
                                    else -> MutedSteel
                                }
                                Text(
                                    text = when {
                                        cap.id.isOpenGate -> "OPEN GATE"
                                        cap.isHighSpeedSession -> "HS ${cap.actualFps}"
                                        cap.isExactHardwareMatch -> "NATIVE"
                                        else -> "ADAPTED"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = badgeColor,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(badgeColor.copy(alpha = 0.16f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = cap.supportNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = SecondarySilver
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Selected",
                                tint = OpticalAmber,
                                modifier = Modifier.size(22.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                tint = MutedSteel,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraSettingsSheet(
    settings: CameraSettingsState,
    onUpdate: ((CameraSettingsState) -> CameraSettingsState) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CarbonSurface,
        contentColor = CrispWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Optica Pro Settings",
                    style = MaterialTheme.typography.titleMedium,
                    color = CrispWhite
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = SecondarySilver)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            // Aspect Ratio Picker
            Text("Aspect Ratio", style = MaterialTheme.typography.labelLarge, color = SecondarySilver)
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                AspectRatioMode.entries.forEach { ratio ->
                    val sel = ratio == settings.aspectRatio
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) OpticalAmber else GraphitePanel)
                            .border(1.dp, if (sel) OpticalAmber else SlateBorder, RoundedCornerShape(10.dp))
                            .clickable { onUpdate { it.copy(aspectRatio = ratio) } }
                            .padding(vertical = 10.dp)
                    ) {
                        Text(
                            text = ratio.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (sel) Color.Black else CrispWhite
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Grid Picker
            Text("Composition Grid", style = MaterialTheme.typography.labelLarge, color = SecondarySilver)
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GridMode.entries.forEach { mode ->
                    val sel = mode == settings.gridMode
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) OpticalAmber else GraphitePanel)
                            .border(1.dp, if (sel) OpticalAmber else SlateBorder, RoundedCornerShape(10.dp))
                            .clickable { onUpdate { it.copy(gridMode = mode) } }
                            .padding(vertical = 10.dp)
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (sel) Color.Black else CrispWhite
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = SlateBorder)
            Spacer(modifier = Modifier.height(8.dp))

            SettingsSwitchRow(
                title = "HDR Multi-Frame Fusion",
                subtitle = "3-frame exposure bracket (-1.5/0/+1.5 EV) on HDR & HDR+",
                checked = settings.hdrMultiFrameFusion,
                onCheckedChange = { c -> onUpdate { it.copy(hdrMultiFrameFusion = c) } }
            )
            SettingsSwitchRow(
                title = "Super-Res Zoom Enhancement",
                subtitle = "Multi-frame stacking & CAS sharpening at 12×–140× zoom",
                checked = settings.superResZoom,
                onCheckedChange = { c -> onUpdate { it.copy(superResZoom = c) } }
            )
            SettingsSwitchRow(
                title = "Auto Moon ISO / Shutter Lock",
                subtitle = "Automatically cuts ISO & speeds shutter when aiming at the Moon",
                checked = settings.autoMoonDetection,
                onCheckedChange = { c -> onUpdate { it.copy(autoMoonDetection = c) } }
            )

            // Moon Exposure Bias Fine Tune
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Text(
                    text = "Moon Bias",
                    style = MaterialTheme.typography.bodySmall,
                    color = LunarCyan,
                    modifier = Modifier.width(74.dp)
                )
                Slider(
                    value = settings.moonExposureBias,
                    onValueChange = { v -> onUpdate { it.copy(moonExposureBias = v) } },
                    valueRange = -1.5f..1.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = LunarCyan,
                        activeTrackColor = LunarCyan,
                        inactiveTrackColor = SlateBorder
                    ),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = String.format("%+.1f EV", settings.moonExposureBias),
                    style = MaterialTheme.typography.labelSmall,
                    color = CrispWhite,
                    modifier = Modifier.width(52.dp)
                )
            }

            HorizontalDivider(color = SlateBorder, modifier = Modifier.padding(vertical = 6.dp))

            SettingsSwitchRow(
                title = "Horizon Level Line",
                subtitle = "Real-time tilt indicator snaps green when level",
                checked = settings.showLevel,
                onCheckedChange = { c -> onUpdate { it.copy(showLevel = c) } }
            )
            SettingsSwitchRow(
                title = "Live Exposure Histogram",
                subtitle = "Real-time luminance distribution meter in HUD",
                checked = settings.showHistogram,
                onCheckedChange = { c -> onUpdate { it.copy(showHistogram = c) } }
            )
            SettingsSwitchRow(
                title = "Optical Frame Stamp",
                subtitle = "Adds subtle Leica-style focal, ISO, shutter footer bar",
                checked = settings.watermarkStamp,
                onCheckedChange = { c -> onUpdate { it.copy(watermarkStamp = c) } }
            )
            SettingsSwitchRow(
                title = "HEVC (H.265) Video",
                subtitle = "Smaller 4K/1440p files with higher dynamic detail",
                checked = settings.hevcEncoding,
                onCheckedChange = { c -> onUpdate { it.copy(hevcEncoding = c) } }
            )
            SettingsSwitchRow(
                title = "Mirror Front Selfies",
                subtitle = "Saves front camera photos matching the viewfinder",
                checked = settings.mirrorFrontCamera,
                onCheckedChange = { c -> onUpdate { it.copy(mirrorFrontCamera = c) } }
            )
            SettingsSwitchRow(
                title = "Shutter & Dial Haptics",
                subtitle = "Tactile feedback on shutter, presets, and toggles",
                checked = settings.hapticsEnabled,
                onCheckedChange = { c -> onUpdate { it.copy(hapticsEnabled = c) } }
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, color = CrispWhite)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MutedSteel)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = OpticalAmber,
                uncheckedThumbColor = SecondarySilver,
                uncheckedTrackColor = GraphitePanel
            )
        )
    }
}
