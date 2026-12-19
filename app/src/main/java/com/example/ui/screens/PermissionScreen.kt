package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.GraphitePanel
import com.example.ui.theme.LunarCyan
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.OpticalAmber
import com.example.ui.theme.SecondarySilver
import com.example.ui.theme.SlateBorder

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PermissionScreen(
    permanentlyDenied: Boolean,
    noHardware: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF161922), ObsidianBlack),
                    radius = 900f
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.widthIn(max = 420.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(144.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, OpticalAmber.copy(alpha = 0.55f), CircleShape)
                    .padding(6.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.optica_launcher_icon_1797709790313),
                    contentDescription = "Optica Pro camera lens emblem",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(OpticalAmber)
                )
                Text(
                    text = "OPTICA PRO",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = OpticalAmber
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = if (noHardware) "No Camera Detected" else stringResource(R.string.perm_title),
                style = MaterialTheme.typography.headlineMedium,
                color = CrispWhite,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = if (noHardware) {
                    "This device does not report an accessible camera sensor. Try launching Optica Pro on a camera-enabled Android phone or emulator."
                } else if (permanentlyDenied) {
                    stringResource(R.string.perm_camera_denied)
                } else {
                    stringResource(R.string.perm_subtitle)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = SecondarySilver,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FeatureBadge(Icons.Rounded.CameraAlt, stringResource(R.string.perm_camera_feature_lens), OpticalAmber)
                FeatureBadge(Icons.Rounded.ZoomIn, stringResource(R.string.perm_camera_feature_zoom), OpticalAmber)
                FeatureBadge(Icons.Rounded.DarkMode, stringResource(R.string.perm_camera_feature_moon), LunarCyan)
                FeatureBadge(Icons.Rounded.FilterVintage, stringResource(R.string.perm_camera_feature_filters), CrispWhite)
                FeatureBadge(Icons.Rounded.HighQuality, "4K · 120fps · Open Gate", CrispWhite)
            }

            Spacer(modifier = Modifier.height(34.dp))

            if (!noHardware) {
                Button(
                    onClick = if (permanentlyDenied) onOpenSettings else onRequestPermission,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OpticalAmber,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag(if (permanentlyDenied) "open_settings_button" else "enable_camera_button")
                ) {
                    Icon(
                        imageVector = if (permanentlyDenied) Icons.Rounded.Settings else Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (permanentlyDenied) R.string.perm_open_settings
                            else R.string.perm_enable_camera
                        ),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Zero XML configs required · All filters & HDR run on-device",
                style = MaterialTheme.typography.labelSmall,
                color = MutedSteel,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun FeatureBadge(
    icon: ImageVector,
    label: String,
    tint: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(GraphitePanel)
            .border(0.75.dp, SlateBorder, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = CrispWhite
        )
    }
}
