package com.example.camera

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.MediaRecorder
import android.os.Build
import android.util.Range
import android.util.Size
import com.example.model.LensInfo
import com.example.model.LensRole
import com.example.model.VideoPresetCapability
import com.example.model.VideoPresetId
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

object CameraCapabilities {

    fun discoverLenses(context: Context): List<LensInfo> {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraIds = runCatching { manager.cameraIdList }.getOrDefault(emptyArray())
        val rawBack = mutableListOf<LensCandidate>()
        val rawFront = mutableListOf<LensCandidate>()

        for (id in cameraIds) {
            val chars = runCatching { manager.getCameraCharacteristics(id) }.getOrNull() ?: continue
            val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
            val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            val focal = focalLengths?.firstOrNull() ?: 4.0f
            val sensorSize = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            val eq35mm = if (sensorSize != null && sensorSize.width > 0f && sensorSize.height > 0f) {
                val diag = hypot(sensorSize.width.toDouble(), sensorSize.height.toDouble())
                ((43.27 / diag) * focal).roundToInt().coerceIn(10, 300)
            } else {
                24
            }

            val candidate = LensCandidate(
                cameraId = id,
                physicalId = null,
                chars = chars,
                focalMm = focal,
                eq35mm = eq35mm,
                facing = facing
            )
            if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                rawBack.add(candidate)
            } else if (facing == CameraCharacteristics.LENS_FACING_FRONT) {
                rawFront.add(candidate)
            }

            // On API 28+, inspect logical multi-camera physical IDs to uncover UW/Tele sensors
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                facing == CameraCharacteristics.LENS_FACING_BACK
            ) {
                val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                val isLogical = caps?.contains(
                    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA
                ) == true
                if (isLogical) {
                    val physicalIds = runCatching { chars.physicalCameraIds }.getOrDefault(emptySet())
                    for (pid in physicalIds) {
                        val pChars = runCatching { manager.getCameraCharacteristics(pid) }.getOrNull()
                            ?: continue
                        val pFocal = pChars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                            ?.firstOrNull() ?: continue
                        val pSensor = pChars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                        val pEq35 = if (pSensor != null && pSensor.width > 0f && pSensor.height > 0f) {
                            val d = hypot(pSensor.width.toDouble(), pSensor.height.toDouble())
                            ((43.27 / d) * pFocal).roundToInt().coerceIn(10, 300)
                        } else eq35mm
                        rawBack.add(
                            LensCandidate(
                                cameraId = id,
                                physicalId = pid,
                                chars = pChars,
                                focalMm = pFocal,
                                eq35mm = pEq35,
                                facing = facing
                            )
                        )
                    }
                }
            }
        }

        val results = mutableListOf<LensInfo>()

        // Pick distinct back lenses sorted from Ultra-Wide -> Wide -> Telephoto
        if (rawBack.isNotEmpty()) {
            val mainCandidate = rawBack.minByOrNull { abs(it.eq35mm - 24) } ?: rawBack.first()
            val selectedBack = mutableListOf<Pair<LensRole, LensCandidate>>()

            // Prefer standalone cameraIds over physical sub-ids when focal lengths match
            val ultraWide = rawBack
                .filter { it.eq35mm < mainCandidate.eq35mm - 4 }
                .minByOrNull { it.eq35mm + if (it.physicalId != null) 2 else 0 }
            if (ultraWide != null) {
                selectedBack.add(LensRole.ULTRA_WIDE to ultraWide)
            }

            selectedBack.add(LensRole.WIDE to mainCandidate)

            val tele = rawBack
                .filter { it.eq35mm > mainCandidate.eq35mm + 12 }
                .sortedBy { it.eq35mm }
                .firstOrNull()
            if (tele != null) {
                val ratio = tele.eq35mm.toFloat() / mainCandidate.eq35mm.toFloat().coerceAtLeast(1f)
                val role = when {
                    ratio >= 4.2f -> LensRole.TELE_5X
                    ratio >= 2.6f -> LensRole.TELE_3X
                    else -> LensRole.TELE_2X
                }
                selectedBack.add(role to tele)
            }

            selectedBack.forEach { (role, cand) ->
                results.add(buildLensInfo(cand, role, isFront = false))
            }
        }

        // Add primary front lens
        val frontCandidate = rawFront.firstOrNull()
        if (frontCandidate != null) {
            results.add(buildLensInfo(frontCandidate, LensRole.FRONT, isFront = true))
        }

        return results
    }

    private fun buildLensInfo(
        cand: LensCandidate,
        role: LensRole,
        isFront: Boolean
    ): LensInfo {
        val chars = cand.chars
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        val supportsManual = caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)

        val isoRange: Range<Int>? = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expRange: Range<Long>? = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val minFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val aperture = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.firstOrNull() ?: 1.8f
        val orientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true

        val compRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE) ?: Range(-6, 6)
        val compStepRational = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)
        val compStep = compStepRational?.toFloat() ?: 0.5f

        val zoomRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
        } else null
        val maxDigital = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4f
        val maxHardwareZoom = (zoomRange?.upper ?: maxDigital).coerceAtLeast(1f)

        val jpegSizes = map?.getOutputSizes(ImageFormat.JPEG).orEmpty()
        val maxPhotoSize = jpegSizes.maxByOrNull { it.width.toLong() * it.height.toLong() }
            ?: Size(1920, 1080)

        val videoCaps = buildVideoCapabilityMatrix(chars, map)

        return LensInfo(
            cameraId = cand.cameraId,
            physicalCameraId = cand.physicalId,
            role = role,
            isFront = isFront,
            focalLengthMm = cand.focalMm,
            focalLength35mm = cand.eq35mm,
            aperture = aperture,
            maxHardwareZoom = maxHardwareZoom,
            sensorOrientation = orientation,
            hasFlash = hasFlash,
            minIso = isoRange?.lower ?: 100,
            maxIso = isoRange?.upper ?: 3200,
            minExposureNs = expRange?.lower ?: 100_000L,      // 1/10000s fallback
            maxExposureNs = expRange?.upper ?: 1_000_000_000L, // 1s fallback
            minFocusDistance = minFocus,
            exposureCompRangeMin = compRange.lower,
            exposureCompRangeMax = compRange.upper,
            exposureCompStep = if (compStep > 0f) compStep else 0.5f,
            supportsManualExposure = supportsManual && isoRange != null && expRange != null,
            supportsManualFocus = minFocus > 0f,
            supportsZoomRatioApi = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && zoomRange != null,
            maxPhotoSize = maxPhotoSize,
            videoCapabilities = videoCaps
        )
    }

    private fun buildVideoCapabilityMatrix(
        chars: CameraCharacteristics,
        map: StreamConfigurationMap?
    ): List<VideoPresetCapability> {
        val recorderSizes = map?.getOutputSizes(MediaRecorder::class.java).orEmpty()
            .sortedByDescending { it.width.toLong() * it.height.toLong() }
        val hsSizes = runCatching { map?.highSpeedVideoSizes.orEmpty() }.getOrDefault(emptyArray())
        val aeFpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES).orEmpty()
        val maxNormalFps = aeFpsRanges.maxOfOrNull { it.upper } ?: 30

        fun maxFpsForSize(size: Size, highSpeed: Boolean): Int {
            if (highSpeed) {
                val hsRanges = runCatching { map?.getHighSpeedVideoFpsRangesFor(size) }.getOrNull()
                return hsRanges?.maxOfOrNull { it.upper } ?: 30
            }
            val minDurationNs = runCatching {
                map?.getOutputMinFrameDuration(MediaRecorder::class.java, size) ?: 0L
            }.getOrDefault(0L)
            val sensorSizeFps = if (minDurationNs > 0L) {
                (1_000_000_000.0 / minDurationNs).roundToInt()
            } else {
                maxNormalFps
            }
            return minOf(maxNormalFps, sensorSizeFps).coerceAtLeast(15)
        }

        fun pickPreset(preset: VideoPresetId): VideoPresetCapability {
            if (preset.isOpenGate) {
                // Open Gate: pick largest available full-sensor aspect video size (4:3 preferred, else largest)
                val fourByThree = recorderSizes.firstOrNull {
                    val aspect = it.width.toFloat() / it.height.toFloat().coerceAtLeast(1f)
                    aspect in 1.25f..1.42f
                }
                val best = fourByThree ?: recorderSizes.firstOrNull() ?: Size(1920, 1080)
                val fps = maxFpsForSize(best, highSpeed = false)
                return VideoPresetCapability(
                    id = preset,
                    actualWidth = best.width,
                    actualHeight = best.height,
                    actualFps = fps,
                    isExactHardwareMatch = true,
                    isHighSpeedSession = false
                )
            }

            // Check high-speed stream table first for 120fps
            if (preset.targetFps >= 100) {
                val exactHs = hsSizes.firstOrNull {
                    it.width == preset.targetWidth && it.height == preset.targetHeight &&
                        maxFpsForSize(it, highSpeed = true) >= 100
                } ?: hsSizes.firstOrNull {
                    it.width >= 1280 && maxFpsForSize(it, highSpeed = true) >= 100
                }
                if (exactHs != null) {
                    val hsFps = maxFpsForSize(exactHs, highSpeed = true).coerceAtMost(preset.targetFps)
                    return VideoPresetCapability(
                        id = preset,
                        actualWidth = exactHs.width,
                        actualHeight = exactHs.height,
                        actualFps = hsFps,
                        isExactHardwareMatch = exactHs.width == preset.targetWidth && exactHs.height == preset.targetHeight && hsFps >= 120,
                        isHighSpeedSession = true
                    )
                }
            }

            // Match exact target resolution or closest fallback
            val exact = recorderSizes.firstOrNull {
                it.width == preset.targetWidth && it.height == preset.targetHeight
            }
            val chosen = exact ?: recorderSizes.minByOrNull {
                abs(it.width * it.height - preset.targetWidth * preset.targetHeight)
            } ?: Size(1280, 720)

            val supportedMaxFps = maxFpsForSize(chosen, highSpeed = false)
            val chosenFps = preset.targetFps.coerceAtMost(supportedMaxFps)
            val isExact = exact != null && chosenFps >= preset.targetFps

            return VideoPresetCapability(
                id = preset,
                actualWidth = chosen.width,
                actualHeight = chosen.height,
                actualFps = chosenFps,
                isExactHardwareMatch = isExact,
                isHighSpeedSession = false
            )
        }

        return VideoPresetId.entries.map { pickPreset(it) }
    }

    private data class LensCandidate(
        val cameraId: String,
        val physicalId: String?,
        val chars: CameraCharacteristics,
        val focalMm: Float,
        val eq35mm: Int,
        val facing: Int
    )
}
