package com.example.ui

import android.app.Application
import android.graphics.SurfaceTexture
import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.camera.Camera2Engine
import com.example.camera.CameraCapabilities
import com.example.camera.FrameAnalysisResult
import com.example.camera.ImageProcessingPipeline
import com.example.camera.OrientationSensorHelper
import com.example.camera.PreviewShaderState
import com.example.data.CameraPreferencesRepository
import com.example.data.FilterCatalog
import com.example.data.MediaStoreRepository
import com.example.model.AspectRatioMode
import com.example.model.CameraPermissionState
import com.example.model.CameraSettingsState
import com.example.model.CameraTelemetry
import com.example.model.CaptureMode
import com.example.model.CapturedMedia
import com.example.model.FilterAdjustments
import com.example.model.FilterProfile
import com.example.model.FlashMode
import com.example.model.GridMode
import com.example.model.HdrMode
import com.example.model.LensInfo
import com.example.model.LensRole
import com.example.model.ProControlsState
import com.example.model.ProDialType
import com.example.model.ProcessingStage
import com.example.model.RecordingState
import com.example.model.VideoPresetCapability
import com.example.model.VideoPresetId
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

data class CameraUiState(
    val permissionState: CameraPermissionState = CameraPermissionState.Checking,
    val mode: CaptureMode = CaptureMode.PHOTO,
    val availableLenses: List<LensInfo> = emptyList(),
    val activeLens: LensInfo? = null,
    val isFrontActive: Boolean = false,
    val totalZoom: Float = 1.0f,
    val hardwareZoom: Float = 1.0f,
    val digitalExtraZoom: Float = 1.0f,
    val flashMode: FlashMode = FlashMode.OFF,
    val hdrMode: HdrMode = HdrMode.AUTO,
    val timerSeconds: Int = 0,
    val countdownRemaining: Int = 0,
    val moonManualToggle: Boolean = false,
    val filtersDrawerOpen: Boolean = true,
    val filterTuneOpen: Boolean = false,
    val selectedFilter: FilterProfile = FilterCatalog.byId("lmc_vivid"),
    val filterAdjustments: FilterAdjustments = FilterAdjustments(),
    val proControls: ProControlsState = ProControlsState(),
    val selectedVideoPresetId: VideoPresetId = VideoPresetId.UHD_30,
    val activeVideoCapability: VideoPresetCapability? = null,
    val resolutionSheetOpen: Boolean = false,
    val settingsSheetOpen: Boolean = false,
    val galleryOpen: Boolean = false,
    val galleryStartIndex: Int = 0,
    val captures: List<CapturedMedia> = emptyList(),
    val settings: CameraSettingsState = CameraSettingsState(),
    val telemetry: CameraTelemetry = CameraTelemetry(),
    val processingStage: ProcessingStage = ProcessingStage.IDLE,
    val recording: RecordingState = RecordingState(),
    val shutterFlashTick: Long = 0L,
    val focusReticle: FocusReticleState? = null,
    val toastMessage: String? = null,
    val noCameraHardware: Boolean = false
) {
    val zoomLabel: String
        get() = when {
            totalZoom < 0.98f -> String.format("%.1f×", totalZoom)
            totalZoom < 10f -> if (abs(totalZoom - totalZoom.toInt()) < 0.05f) "${totalZoom.toInt()}×"
            else String.format("%.1f×", totalZoom)
            else -> "${totalZoom.toInt()}×"
        }

    val isMoonLocked: Boolean
        get() = moonManualToggle || (settings.autoMoonDetection && telemetry.moonDetected && totalZoom >= 18f)

    val streamWidth: Int
        get() = activeLens?.maxPhotoSize?.width ?: 1920

    val streamHeight: Int
        get() = activeLens?.maxPhotoSize?.height ?: 1080
}

data class FocusReticleState(
    val normalizedX: Float,
    val normalizedY: Float,
    val isLocked: Boolean,
    val token: Long = System.currentTimeMillis()
)

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = CameraPreferencesRepository(application)
    private val mediaRepo = MediaStoreRepository(application)

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private val cameraEngine = Camera2Engine(
        context = application,
        onTelemetry = { live ->
            _uiState.update { state ->
                state.copy(
                    telemetry = state.telemetry.copy(
                        iso = live.iso,
                        shutterNs = live.shutterNs,
                        focusLocked = live.focusLocked,
                        aperture = state.activeLens?.aperture ?: 1.8f,
                        focalLength35mm = ((state.activeLens?.focalLength35mm ?: 24) * state.totalZoom)
                            .toInt().coerceIn(12, 3500)
                    )
                )
            }
        },
        onError = { msg -> showToast(msg) }
    )

    private val orientationHelper = OrientationSensorHelper(application) { roll, level ->
        _uiState.update { state ->
            state.copy(
                telemetry = state.telemetry.copy(
                    horizonRollDeg = roll,
                    isHorizonLevel = level
                )
            )
        }
    }

    private var timerJob: Job? = null
    private var recordClockJob: Job? = null
    private var toastJob: Job? = null
    private var reticleClearJob: Job? = null
    private var pendingVideoFile: File? = null
    private var moonDetectStreak = 0
    private var moonClearStreak = 0
    private var surfaceAttached = false

    init {
        viewModelScope.launch {
            val saved = prefsRepo.settings.first()
            val filter = FilterCatalog.byId(saved.lastFilterId)
            _uiState.update {
                it.copy(
                    settings = saved,
                    selectedFilter = filter
                )
            }
        }
        discoverLenses()
    }

    private fun discoverLenses() {
        val lenses = CameraCapabilities.discoverLenses(getApplication())
        if (lenses.isEmpty()) {
            _uiState.update { it.copy(noCameraHardware = true, availableLenses = emptyList()) }
            return
        }
        val mainBack = lenses.firstOrNull { it.role == LensRole.WIDE }
            ?: lenses.firstOrNull { !it.isFront }
            ?: lenses.first()
        val videoCap = pickVideoCap(mainBack, _uiState.value.selectedVideoPresetId)
        _uiState.update {
            it.copy(
                noCameraHardware = false,
                availableLenses = lenses,
                activeLens = mainBack,
                isFrontActive = mainBack.isFront,
                activeVideoCapability = videoCap,
                telemetry = it.telemetry.copy(
                    aperture = mainBack.aperture,
                    focalLength35mm = mainBack.focalLength35mm
                )
            )
        }
    }

    fun onPermissionChanged(granted: Boolean, permanentlyDenied: Boolean = false) {
        val wasGranted = _uiState.value.permissionState == CameraPermissionState.Granted
        _uiState.update {
            it.copy(
                permissionState = if (granted) CameraPermissionState.Granted
                else CameraPermissionState.Denied(permanentlyDenied)
            )
        }
        if (granted && !wasGranted && surfaceAttached) {
            openActiveLens()
        }
    }

    fun onGlSurfaceReady(surfaceTexture: SurfaceTexture) {
        surfaceAttached = true
        cameraEngine.attachSurfaceTexture(surfaceTexture)
        if (_uiState.value.permissionState == CameraPermissionState.Granted) {
            openActiveLens()
        }
    }

    fun onResume() {
        orientationHelper.start()
        if (_uiState.value.permissionState == CameraPermissionState.Granted && surfaceAttached) {
            openActiveLens()
        }
    }

    fun onPause() {
        orientationHelper.stop()
        if (_uiState.value.recording.isRecording) {
            stopVideoRecording()
        }
        cameraEngine.closeCamera()
    }

    override fun onCleared() {
        super.onCleared()
        orientationHelper.stop()
        cameraEngine.stopThread()
    }

    private fun openActiveLens() {
        val state = _uiState.value
        val lens = state.activeLens ?: return
        cameraEngine.openLens(
            lens = lens,
            videoPreset = state.activeVideoCapability,
            forVideoMode = state.mode == CaptureMode.VIDEO
        )
        syncEngineControls()
    }

    private fun syncEngineControls() {
        val state = _uiState.value
        val moonActive = state.isMoonLocked
        cameraEngine.applyLiveControls(
            hardwareZoom = state.hardwareZoom,
            flashMode = state.flashMode,
            hdrMode = state.hdrMode,
            aeAfLocked = state.telemetry.aeAfLocked,
            moonManualActive = moonActive,
            moonExposureBias = state.settings.moonExposureBias,
            moonBrightnessPeak = state.telemetry.moonBrightnessPeak,
            proControls = state.proControls,
            isNightMode = state.mode == CaptureMode.NIGHT
        )
    }

    fun currentShaderState(): PreviewShaderState {
        val state = _uiState.value
        val stream = cameraEngine.currentStreamSize()
        return PreviewShaderState(
            filter = state.selectedFilter,
            adjustments = state.filterAdjustments,
            digitalExtraZoom = state.digitalExtraZoom,
            aspectRatio = state.settings.aspectRatio,
            mirrorHorizontal = state.isFrontActive && state.settings.mirrorFrontCamera,
            moonEnhanceActive = state.isMoonLocked,
            streamWidth = stream.width,
            streamHeight = stream.height
        )
    }

    fun onFrameAnalysis(result: FrameAnalysisResult) {
        val state = _uiState.value
        val nowMoon = result.moonLikely && state.totalZoom >= 18f && !state.isFrontActive
        if (nowMoon) {
            moonDetectStreak = (moonDetectStreak + 1).coerceAtMost(6)
            moonClearStreak = 0
        } else {
            moonClearStreak = (moonClearStreak + 1).coerceAtMost(10)
            moonDetectStreak = 0
        }
        val detected = when {
            moonDetectStreak >= 2 -> true
            moonClearStreak >= 6 -> false
            else -> state.telemetry.moonDetected
        }
        val lockChanged = detected != state.telemetry.moonDetected
        _uiState.update {
            it.copy(
                telemetry = it.telemetry.copy(
                    histogram = result.histogram,
                    moonDetected = detected,
                    moonLockActive = it.moonManualToggle || (it.settings.autoMoonDetection && detected && it.totalZoom >= 18f),
                    moonBrightnessPeak = result.peakLuminance
                )
            )
        }
        if (lockChanged || (_uiState.value.isMoonLocked && abs(result.peakLuminance - state.telemetry.moonBrightnessPeak) > 0.08f)) {
            syncEngineControls()
        }
    }

    // ---- Mode & Lens Controls ----

    fun selectMode(mode: CaptureMode) {
        if (_uiState.value.recording.isRecording) return
        val wasVideo = _uiState.value.mode == CaptureMode.VIDEO
        _uiState.update {
            it.copy(
                mode = mode,
                filtersDrawerOpen = mode != CaptureMode.PRO,
                filterTuneOpen = false
            )
        }
        if (wasVideo != (mode == CaptureMode.VIDEO)) {
            openActiveLens()
        } else {
            syncEngineControls()
        }
    }

    fun toggleFrontBackCamera() {
        val state = _uiState.value
        if (state.recording.isRecording) return
        val lenses = state.availableLenses
        val target = if (state.isFrontActive) {
            lenses.firstOrNull { it.role == LensRole.WIDE } ?: lenses.firstOrNull { !it.isFront }
        } else {
            lenses.firstOrNull { it.isFront }
        } ?: return

        val videoCap = pickVideoCap(target, state.selectedVideoPresetId)
        _uiState.update {
            it.copy(
                activeLens = target,
                isFrontActive = target.isFront,
                totalZoom = 1.0f,
                hardwareZoom = 1.0f,
                digitalExtraZoom = 1.0f,
                moonManualToggle = false,
                activeVideoCapability = videoCap,
                telemetry = it.telemetry.copy(aeAfLocked = false, moonDetected = false, moonLockActive = false)
            )
        }
        openActiveLens()
    }

    fun selectLensRole(role: LensRole) {
        val state = _uiState.value
        if (state.recording.isRecording) return
        val target = state.availableLenses.firstOrNull { it.role == role } ?: return
        val desiredZoom = role.opticalFactor.coerceAtLeast(0.5f)
        val videoCap = pickVideoCap(target, state.selectedVideoPresetId)
        _uiState.update {
            it.copy(
                activeLens = target,
                isFrontActive = target.isFront,
                totalZoom = desiredZoom,
                hardwareZoom = 1.0f,
                digitalExtraZoom = 1.0f,
                activeVideoCapability = videoCap
            )
        }
        openActiveLens()
    }

    /**
     * Smooth Hybrid Zoom (0.5x – 140x):
     * Automatically selects UW / Main / Tele optical sensor when available,
     * applies hardware zoom up to maxHardwareZoom, and extends smoothly with
     * GPU CAS + Super-Res pipeline up to 140x.
     */
    fun setZoom(targetZoom: Float) {
        val state = _uiState.value
        val minZoom = if (!state.isFrontActive && state.availableLenses.any { it.role == LensRole.ULTRA_WIDE }) 0.5f else 1.0f
        val maxZoom = if (state.isFrontActive) 8.0f else 140.0f
        val clamped = targetZoom.coerceIn(minZoom, maxZoom)

        var chosenLens = state.activeLens ?: return
        var lensChanged = false

        if (!state.isFrontActive && !state.recording.isRecording) {
            val uw = state.availableLenses.firstOrNull { it.role == LensRole.ULTRA_WIDE }
            val wide = state.availableLenses.firstOrNull { it.role == LensRole.WIDE }
            val tele = state.availableLenses.firstOrNull {
                it.role == LensRole.TELE_5X || it.role == LensRole.TELE_3X || it.role == LensRole.TELE_2X
            }
            val optimal = when {
                clamped < 0.92f && uw != null -> uw
                tele != null && clamped >= tele.role.opticalFactor -> tele
                wide != null -> wide
                else -> chosenLens
            }
            if (optimal.cameraId != chosenLens.cameraId || optimal.physicalCameraId != chosenLens.physicalCameraId) {
                chosenLens = optimal
                lensChanged = true
            }
        }

        val relativeZoom = (clamped / chosenLens.role.opticalFactor.coerceAtLeast(0.5f)).coerceAtLeast(1.0f)
        val hwMax = chosenLens.maxHardwareZoom.coerceAtLeast(1.0f)
        val hwZoom = relativeZoom.coerceAtMost(hwMax)
        val extraDigital = (relativeZoom / hwZoom).coerceIn(1.0f, 35.0f)

        _uiState.update {
            it.copy(
                activeLens = chosenLens,
                totalZoom = clamped,
                hardwareZoom = hwZoom,
                digitalExtraZoom = extraDigital,
                activeVideoCapability = if (lensChanged) pickVideoCap(chosenLens, it.selectedVideoPresetId) else it.activeVideoCapability
            )
        }
        if (lensChanged) {
            openActiveLens()
        } else {
            syncEngineControls()
        }
    }

    fun scaleZoomBy(factor: Float) {
        setZoom(_uiState.value.totalZoom * factor)
    }

    // ---- Top Bar Quick Toggles ----

    fun cycleFlashMode() {
        val next = when (_uiState.value.flashMode) {
            FlashMode.OFF -> FlashMode.AUTO
            FlashMode.AUTO -> FlashMode.ON
            FlashMode.ON -> FlashMode.TORCH
            FlashMode.TORCH -> FlashMode.OFF
        }
        _uiState.update { it.copy(flashMode = next) }
        syncEngineControls()
    }

    fun cycleHdrMode() {
        val next = when (_uiState.value.hdrMode) {
            HdrMode.OFF -> HdrMode.AUTO
            HdrMode.AUTO -> HdrMode.ON
            HdrMode.ON -> HdrMode.VIVID
            HdrMode.VIVID -> HdrMode.OFF
        }
        _uiState.update { it.copy(hdrMode = next) }
        syncEngineControls()
        showToast("HDR: ${next.label}")
    }

    fun toggleMoonMode() {
        val enabling = !_uiState.value.moonManualToggle
        _uiState.update {
            it.copy(
                moonManualToggle = enabling,
                selectedFilter = if (enabling) FilterCatalog.byId("moon_crisp") else it.selectedFilter,
                telemetry = it.telemetry.copy(moonLockActive = enabling || (it.settings.autoMoonDetection && it.telemetry.moonDetected && it.totalZoom >= 18f))
            )
        }
        if (enabling && _uiState.value.totalZoom < 10f && !_uiState.value.isFrontActive) {
            setZoom(20f)
        } else {
            syncEngineControls()
        }
        showToast(if (enabling) "Moon Lock ON · Low ISO & Fast SS" else "Moon Lock OFF")
    }

    fun cycleTimer() {
        val next = when (_uiState.value.timerSeconds) {
            0 -> 3
            3 -> 5
            5 -> 10
            else -> 0
        }
        _uiState.update { it.copy(timerSeconds = next) }
        showToast(if (next == 0) "Timer OFF" else "Timer ${next}s")
    }

    fun toggleFiltersDrawer() {
        _uiState.update { it.copy(filtersDrawerOpen = !it.filtersDrawerOpen, filterTuneOpen = false) }
    }

    fun toggleFilterTune() {
        _uiState.update { it.copy(filterTuneOpen = !it.filterTuneOpen) }
    }

    fun selectFilter(filter: FilterProfile) {
        _uiState.update { it.copy(selectedFilter = filter) }
        viewModelScope.launch {
            prefsRepo.update { it.copy(lastFilterId = filter.id) }
        }
    }

    fun updateFilterAdjustments(transform: (FilterAdjustments) -> FilterAdjustments) {
        _uiState.update { it.copy(filterAdjustments = transform(it.filterAdjustments)) }
    }

    fun resetFilterAdjustments() {
        _uiState.update { it.copy(filterAdjustments = FilterAdjustments()) }
    }

    // ---- Pro Manual Controls ----

    fun selectProDial(dial: ProDialType) {
        _uiState.update { it.copy(proControls = it.proControls.copy(activeDial = dial)) }
    }

    fun updateProControls(transform: (ProControlsState) -> ProControlsState) {
        _uiState.update { it.copy(proControls = transform(it.proControls)) }
        syncEngineControls()
    }

    fun resetProControls() {
        _uiState.update { it.copy(proControls = ProControlsState(activeDial = it.proControls.activeDial)) }
        syncEngineControls()
        showToast("Pro controls reset to Auto")
    }

    // ---- Tap-to-Focus & AE/AF Lock ----

    fun onTapViewfinder(normalizedX: Float, normalizedY: Float, lockAeAf: Boolean = false) {
        cameraEngine.focusAt(normalizedX, normalizedY)
        val token = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                focusReticle = FocusReticleState(normalizedX, normalizedY, lockAeAf, token),
                telemetry = it.telemetry.copy(aeAfLocked = lockAeAf)
            )
        }
        if (lockAeAf) {
            syncEngineControls()
            showToast("AE/AF Locked")
        }
        reticleClearJob?.cancel()
        if (!lockAeAf) {
            reticleClearJob = viewModelScope.launch {
                delay(2400L)
                _uiState.update { state ->
                    if (state.focusReticle?.token == token) state.copy(focusReticle = null) else state
                }
            }
        }
    }

    fun adjustExposureFromReticle(deltaEv: Float) {
        val lens = _uiState.value.activeLens ?: return
        val minEv = lens.exposureCompRangeMin * lens.exposureCompStep
        val maxEv = lens.exposureCompRangeMax * lens.exposureCompStep
        val nextEv = (_uiState.value.proControls.exposureEv + deltaEv).coerceIn(minEv, maxEv)
        _uiState.update {
            it.copy(proControls = it.proControls.copy(exposureEv = nextEv, isoAuto = true, shutterAuto = true))
        }
        syncEngineControls()
    }

    // ---- Video Resolution & Settings Sheets ----

    fun setResolutionSheetOpen(open: Boolean) {
        _uiState.update { it.copy(resolutionSheetOpen = open) }
    }

    fun selectVideoPreset(presetId: VideoPresetId) {
        val lens = _uiState.value.activeLens ?: return
        val cap = pickVideoCap(lens, presetId)
        _uiState.update {
            it.copy(
                selectedVideoPresetId = presetId,
                activeVideoCapability = cap,
                resolutionSheetOpen = false
            )
        }
        if (_uiState.value.mode == CaptureMode.VIDEO) {
            openActiveLens()
        }
        showToast(cap.supportNote)
    }

    fun setSettingsSheetOpen(open: Boolean) {
        _uiState.update { it.copy(settingsSheetOpen = open) }
    }

    fun updateSetting(transform: (CameraSettingsState) -> CameraSettingsState) {
        viewModelScope.launch {
            prefsRepo.update(transform)
            val updated = prefsRepo.settings.first()
            _uiState.update { it.copy(settings = updated) }
            syncEngineControls()
        }
    }

    fun cycleAspectRatio() {
        val next = when (_uiState.value.settings.aspectRatio) {
            AspectRatioMode.RATIO_4_3 -> AspectRatioMode.RATIO_16_9
            AspectRatioMode.RATIO_16_9 -> AspectRatioMode.RATIO_1_1
            AspectRatioMode.RATIO_1_1 -> AspectRatioMode.OPEN_GATE
            AspectRatioMode.OPEN_GATE -> AspectRatioMode.RATIO_4_3
        }
        updateSetting { it.copy(aspectRatio = next) }
        showToast("Ratio: ${next.label}")
    }

    fun cycleGridMode() {
        val next = when (_uiState.value.settings.gridMode) {
            GridMode.NONE -> GridMode.RULE_OF_THIRDS
            GridMode.RULE_OF_THIRDS -> GridMode.GOLDEN
            GridMode.GOLDEN -> GridMode.CROSSHAIR
            GridMode.CROSSHAIR -> GridMode.NONE
        }
        updateSetting { it.copy(gridMode = next) }
    }

    // ---- Shutter & Video Recording ----

    fun onShutterPressed() {
        val state = _uiState.value
        if (state.processingStage != ProcessingStage.IDLE) return

        if (state.mode == CaptureMode.VIDEO) {
            if (state.recording.isRecording) {
                stopVideoRecording()
            } else {
                startVideoRecording()
            }
            return
        }

        if (timerJob?.isActive == true) {
            timerJob?.cancel()
            _uiState.update { it.copy(countdownRemaining = 0) }
            return
        }

        if (state.timerSeconds > 0) {
            timerJob = viewModelScope.launch {
                for (sec in state.timerSeconds downTo 1) {
                    _uiState.update { it.copy(countdownRemaining = sec) }
                    delay(1000L)
                }
                _uiState.update { it.copy(countdownRemaining = 0) }
                executePhotoCapture()
            }
        } else {
            executePhotoCapture()
        }
    }

    fun captureVideoSnapshot() {
        if (!_uiState.value.recording.isRecording) return
        viewModelScope.launch { executePhotoCapture(isVideoSnapshot = true) }
    }

    private fun executePhotoCapture(isVideoSnapshot: Boolean = false) {
        val state = _uiState.value
        val lens = state.activeLens ?: return
        val moonActive = state.isMoonLocked
        val doHdrBurst = !isVideoSnapshot && !moonActive &&
            state.settings.hdrMultiFrameFusion &&
            (state.hdrMode == HdrMode.ON || state.hdrMode == HdrMode.VIVID) &&
            state.mode != CaptureMode.NIGHT
        val doNightStack = !isVideoSnapshot && state.mode == CaptureMode.NIGHT
        val doZoomStack = !isVideoSnapshot && !doHdrBurst && !doNightStack &&
            state.settings.superResZoom && state.totalZoom >= 12f

        val frameCount = when {
            doHdrBurst -> 3
            doNightStack -> 3
            doZoomStack -> 3
            else -> 1
        }
        val stage = when {
            doHdrBurst -> ProcessingStage.FUSING_HDR
            doNightStack -> ProcessingStage.STACKING_NIGHT
            doZoomStack -> ProcessingStage.ENHANCING_ZOOM
            else -> ProcessingStage.CAPTURING
        }

        _uiState.update {
            it.copy(
                processingStage = stage,
                shutterFlashTick = System.currentTimeMillis()
            )
        }

        viewModelScope.launch {
            val frames = cameraEngine.captureJpegFrames(
                frameCount = frameCount,
                bracketHdr = doHdrBurst,
                jpegOrientation = lens.sensorOrientation
            )
            if (frames.isEmpty()) {
                _uiState.update { it.copy(processingStage = ProcessingStage.IDLE) }
                showToast("Capture failed — please try again")
                return@launch
            }

            val watermark = if (state.settings.watermarkStamp) {
                "${state.telemetry.focalLength35mm}mm  f/${state.telemetry.aperture}  ${state.telemetry.shutterLabel}  ISO ${state.telemetry.iso}  · ${state.selectedFilter.shortName}"
            } else null

            val processed = when {
                doHdrBurst -> ImageProcessingPipeline.processHdrBurst(
                    framesJpeg = frames,
                    rotationDegrees = 0, // JPEG_ORIENTATION handled by hardware
                    mirrorHorizontal = state.isFrontActive && state.settings.mirrorFrontCamera,
                    aspectRatio = state.settings.aspectRatio,
                    digitalExtraZoom = state.digitalExtraZoom,
                    superResEnabled = state.settings.superResZoom,
                    filter = state.selectedFilter,
                    adjustments = state.filterAdjustments,
                    watermarkText = watermark
                )
                doNightStack || doZoomStack -> ImageProcessingPipeline.processMultiFrameStack(
                    framesJpeg = frames,
                    rotationDegrees = 0,
                    mirrorHorizontal = state.isFrontActive && state.settings.mirrorFrontCamera,
                    aspectRatio = state.settings.aspectRatio,
                    digitalExtraZoom = state.digitalExtraZoom,
                    superResEnabled = state.settings.superResZoom,
                    filter = state.selectedFilter,
                    adjustments = state.filterAdjustments,
                    moonModeActive = moonActive,
                    boostNightShadows = doNightStack && !moonActive,
                    watermarkText = watermark
                )
                else -> ImageProcessingPipeline.processSingleCapture(
                    jpegBytes = frames.first(),
                    rotationDegrees = 0,
                    mirrorHorizontal = state.isFrontActive && state.settings.mirrorFrontCamera,
                    aspectRatio = state.settings.aspectRatio,
                    digitalExtraZoom = state.digitalExtraZoom,
                    superResEnabled = state.settings.superResZoom,
                    filter = state.selectedFilter,
                    adjustments = state.filterAdjustments,
                    moonModeActive = moonActive,
                    watermarkText = watermark
                )
            }

            if (processed != null) {
                val saved = mediaRepo.saveJpegBitmap(
                    bitmap = processed,
                    filterName = if (moonActive) "MOON" else state.selectedFilter.shortName,
                    zoomLabel = state.zoomLabel
                )
                processed.recycle()
                if (saved != null) {
                    _uiState.update {
                        it.copy(
                            captures = listOf(saved) + it.captures,
                            processingStage = ProcessingStage.IDLE
                        )
                    }
                    showToast(
                        when {
                            doHdrBurst -> "HDR Fused · Saved"
                            doNightStack -> "Night Stacked · Saved"
                            moonActive -> "Moon Shot · Saved"
                            doZoomStack -> "Super-Res ${state.zoomLabel} · Saved"
                            else -> "Saved · ${state.selectedFilter.name}"
                        }
                    )
                } else {
                    _uiState.update { it.copy(processingStage = ProcessingStage.IDLE) }
                    showToast("Failed to save image")
                }
            } else {
                _uiState.update { it.copy(processingStage = ProcessingStage.IDLE) }
            }
        }
    }

    private fun startVideoRecording() {
        val state = _uiState.value
        val lens = state.activeLens ?: return
        val preset = state.activeVideoCapability ?: pickVideoCap(lens, state.selectedVideoPresetId)
        val file = mediaRepo.createTempVideoFile()
        pendingVideoFile = file

        cameraEngine.startVideoRecording(
            outputFile = file,
            preset = preset,
            orientationHint = lens.sensorOrientation,
            hevc = state.settings.hevcEncoding,
            recordAudio = !state.recording.isAudioMuted
        ) { ok ->
            if (ok) {
                _uiState.update {
                    it.copy(recording = it.recording.copy(isRecording = true, isPaused = false, elapsedSeconds = 0L))
                }
                startRecordClock()
            } else {
                file.delete()
                pendingVideoFile = null
            }
        }
    }

    fun togglePauseVideo() {
        val rec = _uiState.value.recording
        if (!rec.isRecording) return
        if (rec.isPaused) {
            cameraEngine.resumeVideoRecording()
            _uiState.update { it.copy(recording = it.recording.copy(isPaused = false)) }
        } else {
            cameraEngine.pauseVideoRecording()
            _uiState.update { it.copy(recording = it.recording.copy(isPaused = true)) }
        }
    }

    fun toggleVideoAudioMute() {
        if (_uiState.value.recording.isRecording) return
        _uiState.update {
            it.copy(recording = it.recording.copy(isAudioMuted = !it.recording.isAudioMuted))
        }
    }

    private fun stopVideoRecording() {
        recordClockJob?.cancel()
        val duration = _uiState.value.recording.elapsedSeconds.coerceAtLeast(1L)
        val file = pendingVideoFile
        pendingVideoFile = null
        val preset = _uiState.value.activeVideoCapability
        val zoomLbl = _uiState.value.zoomLabel

        _uiState.update { it.copy(recording = it.recording.copy(isRecording = false, isPaused = false)) }
        cameraEngine.stopVideoRecording {
            if (file != null) {
                viewModelScope.launch {
                    val saved = mediaRepo.commitVideoFileToGallery(
                        tempFile = file,
                        width = preset?.actualWidth ?: 1920,
                        height = preset?.actualHeight ?: 1080,
                        durationSec = duration,
                        zoomLabel = zoomLbl
                    )
                    if (saved != null) {
                        _uiState.update { it.copy(captures = listOf(saved) + it.captures) }
                        showToast("Video Saved · ${preset?.compactHudLabel ?: "MP4"}")
                    }
                }
            }
        }
    }

    private fun startRecordClock() {
        recordClockJob?.cancel()
        recordClockJob = viewModelScope.launch {
            while (_uiState.value.recording.isRecording) {
                delay(1000L)
                if (!_uiState.value.recording.isPaused) {
                    _uiState.update {
                        it.copy(recording = it.recording.copy(elapsedSeconds = it.recording.elapsedSeconds + 1L))
                    }
                }
            }
        }
    }

    // ---- Gallery Viewer ----

    fun openGallery(startIndex: Int = 0) {
        _uiState.update { it.copy(galleryOpen = true, galleryStartIndex = startIndex) }
    }

    fun closeGallery() {
        _uiState.update { it.copy(galleryOpen = false) }
    }

    fun deleteCapture(uri: Uri) {
        viewModelScope.launch {
            if (mediaRepo.deleteMedia(uri)) {
                _uiState.update { state ->
                    val next = state.captures.filterNot { it.uri == uri }
                    state.copy(captures = next, galleryOpen = next.isNotEmpty())
                }
                showToast("Deleted")
            }
        }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message) }
        toastJob = viewModelScope.launch {
            delay(2200L)
            _uiState.update { if (it.toastMessage == message) it.copy(toastMessage = null) else it }
        }
    }

    private fun pickVideoCap(lens: LensInfo, presetId: VideoPresetId): VideoPresetCapability =
        lens.videoCapabilities.firstOrNull { it.id == presetId }
            ?: lens.videoCapabilities.first()

    companion object {
        val SHUTTER_HAPTIC = HapticFeedbackConstants.KEYBOARD_TAP
    }
}
