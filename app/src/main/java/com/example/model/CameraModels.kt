package com.example.model

import android.net.Uri
import android.util.Size

enum class CaptureMode(val label: String) {
    PHOTO("PHOTO"),
    VIDEO("VIDEO"),
    PRO("PRO"),
    NIGHT("NIGHT")
}

enum class HdrMode(val label: String) {
    OFF("OFF"),
    AUTO("AUTO"),
    ON("HDR"),
    VIVID("HDR+")
}

enum class FlashMode(val label: String) {
    OFF("OFF"),
    AUTO("AUTO"),
    ON("ON"),
    TORCH("TORCH")
}

enum class GridMode(val label: String) {
    NONE("Off"),
    RULE_OF_THIRDS("3×3"),
    GOLDEN("Golden"),
    CROSSHAIR("Cross")
}

enum class AspectRatioMode(val label: String, val ratioWidth: Int, val ratioHeight: Int) {
    RATIO_4_3("4:3", 4, 3),
    RATIO_16_9("16:9", 16, 9),
    RATIO_1_1("1:1", 1, 1),
    OPEN_GATE("OPEN", 4, 3)
}

enum class VideoPresetId(
    val shortLabel: String,
    val resolutionLabel: String,
    val targetWidth: Int,
    val targetHeight: Int,
    val targetFps: Int,
    val isOpenGate: Boolean = false
) {
    FHD_30("1080p", "1080p · 30fps", 1920, 1080, 30),
    FHD_60("1080p", "1080p · 60fps", 1920, 1080, 60),
    FHD_120("1080p", "1080p · 120fps", 1920, 1080, 120),
    QHD_30("1440p", "1440p · 30fps", 2560, 1440, 30),
    QHD_60("1440p", "1440p · 60fps", 2560, 1440, 60),
    UHD_30("4K", "4K UHD · 30fps", 3840, 2160, 30),
    UHD_60("4K", "4K UHD · 60fps", 3840, 2160, 60),
    OPEN_GATE_MAX("OPEN", "Open Gate · Max", 0, 0, 60, isOpenGate = true)
}

data class VideoPresetCapability(
    val id: VideoPresetId,
    val actualWidth: Int,
    val actualHeight: Int,
    val actualFps: Int,
    val isExactHardwareMatch: Boolean,
    val isHighSpeedSession: Boolean
) {
    val badgeText: String
        get() = if (id.isOpenGate) {
            "OPEN ${actualWidth}×${actualHeight} @ ${actualFps}fps"
        } else {
            "${id.shortLabel} @ ${actualFps}fps"
        }

    val compactHudLabel: String
        get() = if (id.isOpenGate) "OPEN·${actualFps}" else "${id.shortLabel}·${actualFps}"

    val supportNote: String
        get() = when {
            id.isOpenGate -> "Full sensor ${actualWidth}×${actualHeight} @ ${actualFps}fps"
            isExactHardwareMatch && isHighSpeedSession -> "Native High-Speed ${actualWidth}×${actualHeight}"
            isExactHardwareMatch -> "Native ${actualWidth}×${actualHeight} @ ${actualFps}fps"
            else -> "Best available: ${actualWidth}×${actualHeight} @ ${actualFps}fps"
        }
}

enum class LensRole(val badge: String, val displayName: String, val opticalFactor: Float) {
    ULTRA_WIDE("0.5×", "UW", 0.5f),
    WIDE("1×", "MAIN", 1.0f),
    TELE_2X("2×", "TELE", 2.0f),
    TELE_3X("3×", "TELE", 3.0f),
    TELE_5X("5×", "PERI", 5.0f),
    FRONT("1×", "FRONT", 1.0f)
}

data class LensInfo(
    val cameraId: String,
    val physicalCameraId: String? = null,
    val role: LensRole,
    val isFront: Boolean,
    val focalLengthMm: Float,
    val focalLength35mm: Int,
    val aperture: Float,
    val maxHardwareZoom: Float,
    val sensorOrientation: Int,
    val hasFlash: Boolean,
    val minIso: Int,
    val maxIso: Int,
    val minExposureNs: Long,
    val maxExposureNs: Long,
    val minFocusDistance: Float,
    val exposureCompRangeMin: Int,
    val exposureCompRangeMax: Int,
    val exposureCompStep: Float,
    val supportsManualExposure: Boolean,
    val supportsManualFocus: Boolean,
    val supportsZoomRatioApi: Boolean,
    val maxPhotoSize: Size,
    val videoCapabilities: List<VideoPresetCapability>
)

data class FilterProfile(
    val id: String,
    val name: String,
    val shortName: String,
    val category: String,
    val swatchHex: Long,
    val contrast: Float = 1.0f,         // 0.7..1.5
    val saturation: Float = 1.0f,       // 0.0..1.6
    val brightness: Float = 0.0f,       // -0.2..0.2
    val temperature: Float = 0.0f,      // -1.0 (cool) .. 1.0 (warm)
    val tint: Float = 0.0f,             // -1.0 (green) .. 1.0 (magenta)
    val shadowsLift: Float = 0.0f,      // 0.0..0.22
    val highlightsRoll: Float = 0.0f,   // 0.0..0.35
    val tealOrange: Float = 0.0f,       // 0.0..1.0 split toning strength
    val sharpness: Float = 0.2f,        // 0.0..1.0 CAS sharpening
    val vignette: Float = 0.0f,         // 0.0..0.8
    val grain: Float = 0.0f,            // 0.0..0.4
    val grayscale: Float = 0.0f         // 0.0..1.0
)

data class FilterAdjustments(
    val intensity: Float = 1.0f,        // 0..1 master mix
    val exposureBias: Float = 0.0f,     // -0.5..0.5 visual boost
    val contrastOffset: Float = 0.0f,   // -0.3..0.3
    val saturationOffset: Float = 0.0f, // -0.4..0.4
    val sharpnessOffset: Float = 0.0f,  // 0.0..0.6
    val tempOffset: Float = 0.0f,       // -0.5..0.5
    val vignetteOffset: Float = 0.0f,   // 0.0..0.5
    val grainOffset: Float = 0.0f       // 0.0..0.3
)

enum class ProDialType(val label: String) {
    EV("EV"),
    ISO("ISO"),
    SHUTTER("SS"),
    WB("WB"),
    FOCUS("MF")
}

data class ProControlsState(
    val activeDial: ProDialType = ProDialType.EV,
    val exposureEv: Float = 0f,
    val isoAuto: Boolean = true,
    val isoValue: Int = 100,
    val shutterAuto: Boolean = true,
    val shutterNs: Long = 4_000_000L, // 1/250s default
    val whiteBalanceAuto: Boolean = true,
    val whiteBalanceKelvin: Int = 5500,
    val focusAuto: Boolean = true,
    val focusDistanceNormalized: Float = 0f // 0 = infinity, 1 = macro close
)

data class CameraTelemetry(
    val iso: Int = 100,
    val shutterNs: Long = 8_000_000L,
    val aperture: Float = 1.8f,
    val focalLength35mm: Int = 24,
    val focusLocked: Boolean = false,
    val aeAfLocked: Boolean = false,
    val moonDetected: Boolean = false,
    val moonLockActive: Boolean = false,
    val moonBrightnessPeak: Float = 0f,
    val horizonRollDeg: Float = 0f,
    val isHorizonLevel: Boolean = true,
    val histogram: FloatArray = FloatArray(32) { 0f }
) {
    val shutterLabel: String
        get() {
            if (shutterNs <= 0L) return "--"
            val sec = shutterNs / 1_000_000_000.0
            return if (sec >= 0.45) {
                String.format("%.1fs", sec)
            } else {
                val denom = (1_000_000_000.0 / shutterNs).toInt().coerceAtLeast(1)
                "1/$denom"
            }
        }
}

data class CameraSettingsState(
    val aspectRatio: AspectRatioMode = AspectRatioMode.RATIO_4_3,
    val gridMode: GridMode = GridMode.RULE_OF_THIRDS,
    val showLevel: Boolean = true,
    val showHistogram: Boolean = true,
    val hdrMultiFrameFusion: Boolean = true,
    val superResZoom: Boolean = true,
    val autoMoonDetection: Boolean = true,
    val moonExposureBias: Float = 0f, // -1.5..+1.5 EV fine-tune on auto moon lock
    val hapticsEnabled: Boolean = true,
    val mirrorFrontCamera: Boolean = true,
    val hevcEncoding: Boolean = false,
    val watermarkStamp: Boolean = false,
    val lastFilterId: String = "lmc_vivid"
)

data class CapturedMedia(
    val uri: Uri,
    val displayName: String,
    val isVideo: Boolean,
    val timestampMs: Long,
    val width: Int = 0,
    val height: Int = 0,
    val filterName: String = "",
    val zoomLabel: String = "1×",
    val durationSec: Long = 0L
)

enum class ProcessingStage {
    IDLE,
    CAPTURING,
    FUSING_HDR,
    ENHANCING_ZOOM,
    STACKING_NIGHT
}

data class RecordingState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val elapsedSeconds: Long = 0L,
    val isAudioMuted: Boolean = false
)

sealed interface CameraPermissionState {
    data object Checking : CameraPermissionState
    data object Granted : CameraPermissionState
    data class Denied(val permanentlyDenied: Boolean) : CameraPermissionState
}
