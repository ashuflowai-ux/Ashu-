package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.HdrOn
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.R
import com.example.camera.CameraGlSurfaceView
import com.example.model.CaptureMode
import com.example.model.FlashMode
import com.example.model.HdrMode
import com.example.model.ProcessingStage
import com.example.ui.CameraUiState
import com.example.ui.CameraViewModel
import com.example.ui.components.CameraSettingsSheet
import com.example.ui.components.CompositionGridOverlay
import com.example.ui.components.CountdownOverlay
import com.example.ui.components.FilterFilmstrip
import com.example.ui.components.FocusReticleOverlay
import com.example.ui.components.HorizonLevelOverlay
import com.example.ui.components.LiveHistogramView
import com.example.ui.components.MoonLockBadge
import com.example.ui.components.ProControlsBar
import com.example.ui.components.ShutterFlashOverlay
import com.example.ui.components.VideoResolutionSheet
import com.example.ui.components.ZoomControlsBar
import com.example.ui.components.ZoomRadarPip
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.GlassPillDark
import com.example.ui.theme.LunarCyan
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.OpticalAmber
import com.example.ui.theme.SecondarySilver
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SlateBorder

@Composable
fun CameraScreen(
    state: CameraUiState,
    viewModel: CameraViewModel
) {
    val haptics = LocalHapticFeedback.current
    var glViewRef by remember { mutableStateOf<CameraGlSurfaceView?>(null) }

    fun hapticClick() {
        if (state.settings.hapticsEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    // Push updated shader parameters to the 60fps OpenGL viewfinder whenever UI state changes
    LaunchedEffect(
        state.selectedFilter,
        state.filterAdjustments,
        state.digitalExtraZoom,
        state.isFrontActive,
        state.settings.aspectRatio,
        state.settings.mirrorFrontCamera,
        state.isMoonLocked,
        state.activeLens
    ) {
        glViewRef?.updateShaderState(viewModel.currentShaderState())
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, glViewRef) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> glViewRef?.onResume()
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> glViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        // 1. Live 60fps OpenGL ES 2.0 Camera Viewfinder (supports live LMC filters & 140x CAS sharp zoom)
        AndroidView(
            factory = { ctx ->
                CameraGlSurfaceView(ctx).also { view ->
                    glViewRef = view
                    view.setOnSurfaceReadyListener { st ->
                        viewModel.onGlSurfaceReady(st)
                    }
                    view.setOnFrameAnalysisListener { result ->
                        viewModel.onFrameAnalysis(result)
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        if (zoomChange != 1f) {
                            viewModel.scaleZoomBy(zoomChange)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset ->
                            hapticClick()
                            val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                            viewModel.onTapViewfinder(nx, ny, lockAeAf = false)
                        },
                        onLongPress = { offset ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                            viewModel.onTapViewfinder(nx, ny, lockAeAf = true)
                        }
                    )
                }
                .pointerInput(state.focusReticle != null) {
                    if (state.focusReticle != null) {
                        detectVerticalDragGestures { _, dragAmount ->
                            viewModel.adjustExposureFromReticle(-dragAmount / 180f)
                        }
                    }
                }
        )

        // Subtle edge gradients for clean HUD legibility
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xB8060608), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(290.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xCC060608), Color(0xF5060608))
                    )
                )
        )

        // 2. Viewfinder Overlays (Grid, Horizon Level, Focus Reticle, Countdown, Shutter Flash)
        CompositionGridOverlay(gridMode = state.settings.gridMode)
        if (state.settings.showLevel) {
            HorizonLevelOverlay(
                rollDegrees = state.telemetry.horizonRollDeg,
                isLevel = state.telemetry.isHorizonLevel
            )
        }
        FocusReticleOverlay(
            reticle = state.focusReticle,
            exposureEv = state.proControls.exposureEv
        )
        CountdownOverlay(
            seconds = state.countdownRemaining,
            modifier = Modifier.align(Alignment.Center)
        )
        ShutterFlashOverlay(triggerTick = state.shutterFlashTick)

        // 3. Top Floating HUD Bar + Telemetry Strip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            // Primary Top Action Row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(GlassPillDark)
                    .border(0.75.dp, SlateBorder.copy(alpha = 0.7f), RoundedCornerShape(50))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                // Flash
                IconButton(
                    onClick = { hapticClick(); viewModel.cycleFlashMode() },
                    modifier = Modifier.testTag("top_flash_button")
                ) {
                    val (icon, tint) = when (state.flashMode) {
                        FlashMode.OFF -> Icons.Rounded.FlashOff to SecondarySilver
                        FlashMode.AUTO -> Icons.Rounded.FlashAuto to CrispWhite
                        FlashMode.ON -> Icons.Rounded.FlashOn to OpticalAmber
                        FlashMode.TORCH -> Icons.Rounded.Highlight to OpticalAmber
                    }
                    Icon(icon, contentDescription = stringResource(R.string.cd_toggle_flash), tint = tint, modifier = Modifier.size(21.dp))
                }

                // HDR Toggle Pill
                TopPillToggle(
                    text = state.hdrMode.label,
                    active = state.hdrMode != HdrMode.OFF,
                    accentColor = if (state.hdrMode == HdrMode.VIVID) OpticalAmber else CrispWhite,
                    icon = if (state.hdrMode == HdrMode.VIVID) Icons.Rounded.AutoAwesome else Icons.Rounded.HdrOn,
                    onClick = { hapticClick(); viewModel.cycleHdrMode() },
                    testTag = "top_hdr_button"
                )

                // Dedicated Moon Auto-Exposure Toggle
                TopPillToggle(
                    text = "MOON",
                    active = state.isMoonLocked,
                    accentColor = LunarCyan,
                    icon = Icons.Rounded.DarkMode,
                    onClick = { hapticClick(); viewModel.toggleMoonMode() },
                    testTag = "top_moon_button"
                )

                // Video Resolution & FPS Selector Pill (always reachable!)
                TopPillToggle(
                    text = state.activeVideoCapability?.compactHudLabel ?: "4K·30",
                    active = state.mode == CaptureMode.VIDEO,
                    accentColor = OpticalAmber,
                    icon = null,
                    onClick = { hapticClick(); viewModel.setResolutionSheetOpen(true) },
                    testTag = "top_resolution_button"
                )

                // Timer
                IconButton(
                    onClick = { hapticClick(); viewModel.cycleTimer() },
                    modifier = Modifier.testTag("top_timer_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = stringResource(R.string.cd_toggle_timer),
                            tint = if (state.timerSeconds > 0) OpticalAmber else SecondarySilver,
                            modifier = Modifier.size(20.dp)
                        )
                        if (state.timerSeconds > 0) {
                            Text(
                                text = "${state.timerSeconds}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                                color = OpticalAmber,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .background(Color.Black, CircleShape)
                                    .padding(horizontal = 2.dp)
                            )
                        }
                    }
                }

                // Settings
                IconButton(
                    onClick = { hapticClick(); viewModel.setSettingsSheetOpen(true) },
                    modifier = Modifier.testTag("top_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.cd_toggle_settings),
                        tint = CrispWhite,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Secondary Live Telemetry Strip + Histogram + Zoom Radar PiP
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    // Live Metadata Telemetry Pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x9E090A0D))
                            .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "ISO ${state.telemetry.iso}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.isMoonLocked) LunarCyan else CrispWhite
                        )
                        Text("·", style = MaterialTheme.typography.labelSmall, color = MutedSteel)
                        Text(
                            text = state.telemetry.shutterLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.isMoonLocked) LunarCyan else CrispWhite
                        )
                        Text("·", style = MaterialTheme.typography.labelSmall, color = MutedSteel)
                        Text(
                            text = "f/${state.telemetry.aperture}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SecondarySilver
                        )
                        Text("·", style = MaterialTheme.typography.labelSmall, color = MutedSteel)
                        Text(
                            text = "${state.telemetry.focalLength35mm}mm",
                            style = MaterialTheme.typography.labelSmall,
                            color = OpticalAmber
                        )
                    }

                    // Active Recording Timer Pill OR Moon Lock Badge
                    if (state.recording.isRecording) {
                        RecordingClockBadge(
                            elapsedSec = state.recording.elapsedSeconds,
                            isPaused = state.recording.isPaused,
                            presetLabel = state.activeVideoCapability?.compactHudLabel ?: "VIDEO"
                        )
                    } else if (state.isMoonLocked) {
                        MoonLockBadge(
                            iso = state.telemetry.iso,
                            shutterLabel = state.telemetry.shutterLabel,
                            isAutoDetected = !state.moonManualToggle
                        )
                    } else if (state.processingStage != ProcessingStage.IDLE) {
                        ProcessingBadge(stage = state.processingStage)
                    }
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (state.settings.showHistogram) {
                        LiveHistogramView(bins = state.telemetry.histogram)
                    }
                    if (state.totalZoom >= 15f && !state.isFrontActive) {
                        ZoomRadarPip(
                            zoomRatio = state.totalZoom,
                            moonActive = state.isMoonLocked
                        )
                    }
                }
            }
        }

        // 4. Floating Feedback Toast Pill
        AnimatedVisibility(
            visible = state.toastMessage != null,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(220)),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = 120.dp)
        ) {
            state.toastMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = CrispWhite,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xD9101218))
                        .border(0.75.dp, OpticalAmber.copy(alpha = 0.65f), RoundedCornerShape(50))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // 5. Bottom Control Deck (Zoom, Filters / Pro Dials, Mode Switcher, Shutter Row)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            // Zoom Preset Strip + Logarithmic Ruler (0.5x – 140x)
            ZoomControlsBar(
                totalZoom = state.totalZoom,
                availableLenses = state.availableLenses,
                isFront = state.isFrontActive,
                moonActive = state.isMoonLocked,
                onSelectZoom = { z -> hapticClick(); viewModel.setZoom(z) }
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Mode-adaptive bar: PRO Manual Dials OR LMC Live Color Filter Filmstrip
            if (state.mode == CaptureMode.PRO) {
                ProControlsBar(
                    pro = state.proControls,
                    lens = state.activeLens,
                    onSelectDial = { d -> hapticClick(); viewModel.selectProDial(d) },
                    onUpdatePro = viewModel::updateProControls,
                    onResetPro = { hapticClick(); viewModel.resetProControls() }
                )
            } else {
                AnimatedVisibility(visible = state.filtersDrawerOpen) {
                    FilterFilmstrip(
                        selectedFilter = state.selectedFilter,
                        adjustments = state.filterAdjustments,
                        tuneOpen = state.filterTuneOpen,
                        onSelectFilter = { f -> hapticClick(); viewModel.selectFilter(f) },
                        onToggleTune = { hapticClick(); viewModel.toggleFilterTune() },
                        onUpdateAdjustments = viewModel::updateFilterAdjustments,
                        onResetAdjustments = { hapticClick(); viewModel.resetFilterAdjustments() }
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Mode Switcher Row (PHOTO | VIDEO | PRO | NIGHT)
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                CaptureMode.entries.forEach { m ->
                    val selected = m == state.mode
                    Text(
                        text = m.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = 1.1.sp
                        ),
                        color = when {
                            selected && m == CaptureMode.VIDEO -> SignalRed
                            selected -> OpticalAmber
                            else -> SecondarySilver
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(enabled = !state.recording.isRecording) {
                                hapticClick()
                                viewModel.selectMode(m)
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("mode_${m.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Primary Shutter Deck
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                // Left Control: Gallery Thumbnail OR Pause Video Button
                if (state.recording.isRecording) {
                    IconButton(
                        onClick = { hapticClick(); viewModel.togglePauseVideo() },
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(GlassPillDark)
                            .border(1.dp, SlateBorder, CircleShape)
                            .testTag("video_pause_button")
                    ) {
                        Icon(
                            imageVector = if (state.recording.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = stringResource(
                                if (state.recording.isPaused) R.string.cd_resume_video else R.string.cd_pause_video
                            ),
                            tint = CrispWhite
                        )
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(GlassPillDark)
                            .border(1.2.dp, SlateBorder, RoundedCornerShape(14.dp))
                            .clickable { hapticClick(); viewModel.openGallery(0) }
                            .testTag("gallery_thumbnail_button")
                    ) {
                        val latest = state.captures.firstOrNull()
                        if (latest != null) {
                            AsyncImage(
                                model = latest.uri,
                                contentDescription = stringResource(R.string.cd_open_gallery),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = stringResource(R.string.cd_open_gallery),
                                tint = SecondarySilver,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Mic Toggle (in Video idle) OR Filter Drawer Toggle
                if (state.mode == CaptureMode.VIDEO && !state.recording.isRecording) {
                    IconButton(
                        onClick = { hapticClick(); viewModel.toggleVideoAudioMute() },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(GlassPillDark)
                            .border(0.75.dp, SlateBorder, CircleShape)
                            .testTag("video_mic_button")
                    ) {
                        Icon(
                            imageVector = if (state.recording.isAudioMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = stringResource(R.string.cd_toggle_audio),
                            tint = if (state.recording.isAudioMuted) SignalRed else CrispWhite,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else if (state.mode != CaptureMode.PRO && !state.recording.isRecording) {
                    IconButton(
                        onClick = { hapticClick(); viewModel.toggleFiltersDrawer() },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (state.filtersDrawerOpen) OpticalAmber.copy(alpha = 0.22f) else GlassPillDark)
                            .border(
                                0.75.dp,
                                if (state.filtersDrawerOpen) OpticalAmber else SlateBorder,
                                CircleShape
                            )
                            .testTag("toggle_filters_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FilterVintage,
                            contentDescription = stringResource(R.string.cd_toggle_filters),
                            tint = if (state.filtersDrawerOpen) OpticalAmber else CrispWhite,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Center Flagship Shutter / Video Record Trigger
                ShutterButton(
                    isVideoMode = state.mode == CaptureMode.VIDEO,
                    isRecording = state.recording.isRecording,
                    isProcessing = state.processingStage != ProcessingStage.IDLE,
                    moonLocked = state.isMoonLocked,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.onShutterPressed()
                    }
                )

                // Ratio quick toggle OR Live Video Snapshot while recording
                if (state.recording.isRecording) {
                    IconButton(
                        onClick = { hapticClick(); viewModel.captureVideoSnapshot() },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(GlassPillDark)
                            .border(0.75.dp, OpticalAmber, CircleShape)
                            .testTag("video_snapshot_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = stringResource(R.string.cd_video_snapshot),
                            tint = OpticalAmber,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(GlassPillDark)
                            .border(0.75.dp, SlateBorder, CircleShape)
                            .clickable { hapticClick(); viewModel.cycleAspectRatio() }
                            .testTag("aspect_ratio_button")
                    ) {
                        Text(
                            text = state.settings.aspectRatio.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = CrispWhite
                        )
                    }
                }

                // Right Control: Front / Back Lens Flip
                IconButton(
                    onClick = { hapticClick(); viewModel.toggleFrontBackCamera() },
                    enabled = !state.recording.isRecording,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(GlassPillDark)
                        .border(1.dp, SlateBorder, CircleShape)
                        .testTag("switch_camera_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FlipCameraAndroid,
                        contentDescription = stringResource(R.string.cd_switch_camera),
                        tint = if (state.recording.isRecording) MutedSteel else CrispWhite,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        // Modal Sheets
        if (state.resolutionSheetOpen) {
            VideoResolutionSheet(
                capabilities = state.activeLens?.videoCapabilities.orEmpty(),
                selectedId = state.selectedVideoPresetId,
                onSelect = viewModel::selectVideoPreset,
                onDismiss = { viewModel.setResolutionSheetOpen(false) }
            )
        }
        if (state.settingsSheetOpen) {
            CameraSettingsSheet(
                settings = state.settings,
                onUpdate = viewModel::updateSetting,
                onDismiss = { viewModel.setSettingsSheetOpen(false) }
            )
        }

        // Render gallery as an overlay so GLSurfaceView EGL context stays warm and avoids recreation churn
        if (state.galleryOpen) {
            GalleryViewerScreen(
                captures = state.captures,
                startIndex = state.galleryStartIndex,
                onDelete = viewModel::deleteCapture,
                onClose = viewModel::closeGallery
            )
        }
    }
}

@Composable
private fun TopPillToggle(
    text: String,
    active: Boolean,
    accentColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(if (active) accentColor.copy(alpha = 0.22f) else Color.Transparent)
            .border(
                width = if (active) 0.9.dp else 0.dp,
                color = if (active) accentColor.copy(alpha = 0.8f) else Color.Transparent,
                shape = RoundedCornerShape(50)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .testTag(testTag)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) accentColor else SecondarySilver,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (active) accentColor else CrispWhite
        )
    }
}

@Composable
private fun ShutterButton(
    isVideoMode: Boolean,
    isRecording: Boolean,
    isProcessing: Boolean,
    moonLocked: Boolean,
    onClick: () -> Unit
) {
    val innerSize by animateDpAsState(
        targetValue = when {
            isRecording -> 28.dp
            else -> 60.dp
        },
        animationSpec = tween(180),
        label = "shutter_inner_size"
    )
    val innerCorner by animateDpAsState(
        targetValue = if (isRecording) 8.dp else 30.dp,
        animationSpec = tween(180),
        label = "shutter_inner_corner"
    )
    val ringColor = when {
        isVideoMode -> SignalRed
        moonLocked -> LunarCyan
        else -> CrispWhite
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(78.dp)
            .clip(CircleShape)
            .border(3.5.dp, ringColor, CircleShape)
            .clickable(enabled = !isProcessing, onClick = onClick)
            .testTag("shutter_button")
    ) {
        if (isProcessing) {
            CircularProgressIndicator(
                color = OpticalAmber,
                strokeWidth = 3.dp,
                modifier = Modifier.size(44.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(innerSize)
                    .clip(RoundedCornerShape(innerCorner))
                    .background(
                        when {
                            isVideoMode -> SignalRed
                            moonLocked -> LunarCyan
                            else -> CrispWhite
                        }
                    )
            )
        }
    }
}

@Composable
private fun RecordingClockBadge(
    elapsedSec: Long,
    isPaused: Boolean,
    presetLabel: String
) {
    val pulse = rememberInfiniteTransition(label = "rec_pulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "rec_dot"
    )
    val mm = elapsedSec / 60
    val ss = elapsedSec % 60
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xD91A0909))
            .border(1.dp, SignalRed.copy(alpha = 0.85f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .alpha(if (isPaused) 0.4f else dotAlpha)
                .clip(CircleShape)
                .background(SignalRed)
        )
        Text(
            text = String.format("%02d:%02d", mm, ss) + if (isPaused) " PAUSED" else " · $presetLabel",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = CrispWhite
        )
    }
}

@Composable
private fun ProcessingBadge(stage: ProcessingStage) {
    val text = when (stage) {
        ProcessingStage.FUSING_HDR -> stringResource(R.string.badge_processing_hdr)
        ProcessingStage.ENHANCING_ZOOM -> stringResource(R.string.badge_processing_zoom)
        ProcessingStage.STACKING_NIGHT -> stringResource(R.string.badge_processing_night)
        ProcessingStage.CAPTURING -> "Capturing…"
        ProcessingStage.IDLE -> ""
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xD914161D))
            .border(1.dp, OpticalAmber.copy(alpha = 0.8f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        CircularProgressIndicator(color = OpticalAmber, strokeWidth = 2.dp, modifier = Modifier.size(12.dp))
        Text(text = text, style = MaterialTheme.typography.labelSmall, color = OpticalAmber)
    }
}
