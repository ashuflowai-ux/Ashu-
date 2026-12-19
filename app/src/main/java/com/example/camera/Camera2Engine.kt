package com.example.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraConstrainedHighSpeedCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.RggbChannelVector
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import com.example.model.FlashMode
import com.example.model.HdrMode
import com.example.model.LensInfo
import com.example.model.ProControlsState
import com.example.model.VideoPresetCapability
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.math.pow
import kotlin.math.roundToInt

data class LiveCaptureTelemetry(
    val iso: Int,
    val shutterNs: Long,
    val focusLocked: Boolean
)

class Camera2Engine(
    private val context: Context,
    private val onTelemetry: (LiveCaptureTelemetry) -> Unit,
    private val onError: (String) -> Unit
) {
    private val tag = "Camera2Engine"
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewSurfaceTexture: SurfaceTexture? = null
    private var previewSurface: Surface? = null
    private var imageReader: ImageReader? = null
    private var mediaRecorder: MediaRecorder? = null
    private var recorderSurface: Surface? = null

    private var currentLens: LensInfo? = null
    private var currentPreviewSize: Size = Size(1920, 1080)
    private var activeArrayRect: Rect = Rect(0, 0, 4000, 3000)

    private var isRecordingVideo = false
    private var isHighSpeedVideoSession = false
    private var currentVideoFps = 30

    // Dynamic control state mirrored into CaptureRequests
    private var hardwareZoom = 1.0f
    private var flashMode = FlashMode.OFF
    private var hdrMode = HdrMode.AUTO
    private var aeAfLocked = false
    private var moonManualActive = false
    private var moonShutterNs = 2_000_000L // 1/500s sweet spot for bright lunar surface
    private var moonExposureBias = 0f
    private var proControls = ProControlsState()
    private var isNightMode = false
    private var lastTelemetryEmitMs = 0L

    private var pendingBurstFrames: MutableList<ByteArray>? = null
    private var expectedBurstCount = 0
    private var onBurstComplete: ((List<ByteArray>) -> Unit)? = null

    private val previewCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            val now = System.currentTimeMillis()
            if (now - lastTelemetryEmitMs < 140L) return
            lastTelemetryEmitMs = now

            val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: 100
            val exp = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 8_000_000L
            val afState = result.get(CaptureResult.CONTROL_AF_STATE)
            val locked = afState == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED ||
                afState == CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED
            onTelemetry(LiveCaptureTelemetry(iso = iso, shutterNs = exp, focusLocked = locked))
        }
    }

    fun startThread() {
        if (backgroundThread == null) {
            backgroundThread = HandlerThread("OpticaCameraThread").also { it.start() }
            backgroundHandler = Handler(backgroundThread!!.looper)
        }
    }

    fun stopThread() {
        closeCamera()
        backgroundThread?.quitSafely()
        runCatching { backgroundThread?.join(500) }
        backgroundThread = null
        backgroundHandler = null
    }

    fun attachSurfaceTexture(st: SurfaceTexture) {
        previewSurfaceTexture = st
    }

    @Synchronized
    @SuppressLint("MissingPermission")
    fun openLens(
        lens: LensInfo,
        videoPreset: VideoPresetCapability? = null,
        forVideoMode: Boolean = false
    ) {
        startThread()
        val handler = backgroundHandler ?: return
        val st = previewSurfaceTexture ?: return

        closeCamera()
        currentLens = lens

        val chars = runCatching { cameraManager.getCameraCharacteristics(lens.cameraId) }.getOrNull()
        activeArrayRect = chars?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            ?: Rect(0, 0, lens.maxPhotoSize.width, lens.maxPhotoSize.height)

        currentPreviewSize = choosePreviewSize(chars, forVideoMode, videoPreset)
        runCatching { st.setDefaultBufferSize(currentPreviewSize.width, currentPreviewSize.height) }

        runCatching {
            cameraManager.openCamera(lens.cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    cameraDevice = device
                    startPreviewSession(device, lens, forVideoMode, videoPreset)
                }

                override fun onDisconnected(device: CameraDevice) {
                    device.close()
                    if (cameraDevice === device) cameraDevice = null
                }

                override fun onError(device: CameraDevice, error: Int) {
                    device.close()
                    if (cameraDevice === device) cameraDevice = null
                    onError("Camera unavailable (code $error)")
                }
            }, handler)
        }.onFailure { err ->
            Log.e(tag, "Failed to open camera", err)
            onError("Could not open camera lens")
        }
    }

    @Synchronized
    fun closeCamera() {
        runCatching {
            if (isRecordingVideo) {
                runCatching { mediaRecorder?.stop() }
                isRecordingVideo = false
            }
            mediaRecorder?.reset()
            mediaRecorder?.release()
            mediaRecorder = null
            recorderSurface?.release()
            recorderSurface = null
            captureSession?.close()
            captureSession = null
            cameraDevice?.close()
            cameraDevice = null
            imageReader?.close()
            imageReader = null
            previewSurface?.release()
            previewSurface = null
        }
    }

    fun currentStreamSize(): Size = currentPreviewSize

    fun currentHardwareZoomLimit(): Float = currentLens?.maxHardwareZoom ?: 4f

    private fun startPreviewSession(
        device: CameraDevice,
        lens: LensInfo,
        forVideoMode: Boolean,
        videoPreset: VideoPresetCapability?
    ) {
        val handler = backgroundHandler ?: return
        val st = previewSurfaceTexture ?: return

        previewSurface?.release()
        previewSurface = Surface(st)
        val pSurface = previewSurface ?: return

        imageReader?.close()
        val photoSize = lens.maxPhotoSize
        imageReader = ImageReader.newInstance(
            photoSize.width,
            photoSize.height,
            ImageFormat.JPEG,
            4
        ).also { reader ->
            reader.setOnImageAvailableListener({ r ->
                val img = r.acquireNextImage() ?: return@setOnImageAvailableListener
                val buf = img.planes[0].buffer
                val bytes = ByteArray(buf.remaining())
                buf.get(bytes)
                img.close()
                handleCapturedJpeg(bytes)
            }, handler)
        }
        val jSurface = imageReader!!.surface

        val surfaces = mutableListOf(pSurface, jSurface)
        isHighSpeedVideoSession = false
        currentVideoFps = if (forVideoMode) videoPreset?.actualFps ?: 30 else 30

        val stateCallback = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                captureSession = session
                updateRepeatingPreview()
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                onError("Failed to configure camera session")
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val configs = surfaces.map { surface ->
                OutputConfiguration(surface).apply {
                    if (lens.physicalCameraId != null) {
                        runCatching { setPhysicalCameraId(lens.physicalCameraId) }
                    }
                }
            }
            val executor = Executor { cmd -> handler.post(cmd) }
            val sessionConfig = SessionConfiguration(
                SessionConfiguration.SESSION_REGULAR,
                configs,
                executor,
                stateCallback
            )
            runCatching { device.createCaptureSession(sessionConfig) }
                .onFailure {
                    @Suppress("DEPRECATION")
                    device.createCaptureSession(surfaces, stateCallback, handler)
                }
        } else {
            @Suppress("DEPRECATION")
            device.createCaptureSession(surfaces, stateCallback, handler)
        }
    }

    fun applyLiveControls(
        hardwareZoom: Float,
        flashMode: FlashMode,
        hdrMode: HdrMode,
        aeAfLocked: Boolean,
        moonManualActive: Boolean,
        moonExposureBias: Float,
        moonBrightnessPeak: Float,
        proControls: ProControlsState,
        isNightMode: Boolean
    ) {
        this.hardwareZoom = hardwareZoom.coerceIn(1f, currentLens?.maxHardwareZoom ?: 4f)
        this.flashMode = flashMode
        this.hdrMode = hdrMode
        this.aeAfLocked = aeAfLocked
        this.moonManualActive = moonManualActive
        this.moonExposureBias = moonExposureBias
        this.proControls = proControls
        this.isNightMode = isNightMode

        // Dynamically tune Moon shutter speed from measured lunar peak brightness
        if (moonManualActive) {
            val biasFactor = 2.0.pow(-moonExposureBias.toDouble()).toFloat()
            val baseNs = when {
                moonBrightnessPeak > 0.96f -> 1_000_000L  // 1/1000s (super bright full moon)
                moonBrightnessPeak > 0.88f -> 2_000_000L  // 1/500s
                moonBrightnessPeak > 0.72f -> 3_333_333L  // 1/300s
                else -> 5_000_000L                        // 1/200s (crescent / dimmer moon)
            }
            val lens = currentLens
            moonShutterNs = (baseNs * biasFactor).toLong().coerceIn(
                lens?.minExposureNs ?: 100_000L,
                lens?.maxExposureNs ?: 200_000_000L
            )
        }
        updateRepeatingPreview()
    }

    private fun updateRepeatingPreview() {
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        val pSurface = previewSurface ?: return
        val handler = backgroundHandler ?: return

        val template = if (isRecordingVideo) CameraDevice.TEMPLATE_RECORD else CameraDevice.TEMPLATE_PREVIEW
        val builder = runCatching { device.createCaptureRequest(template) }.getOrNull() ?: return
        builder.addTarget(pSurface)
        if (isRecordingVideo) {
            recorderSurface?.let { builder.addTarget(it) }
        }
        applyCommonRequestParams(builder, isStillCapture = false)

        if (isHighSpeedVideoSession && session is CameraConstrainedHighSpeedCaptureSession) {
            runCatching {
                val burst = session.createHighSpeedRequestList(builder.build())
                session.setRepeatingBurst(burst, previewCallback, handler)
            }
        } else {
            runCatching { session.setRepeatingRequest(builder.build(), previewCallback, handler) }
        }
    }

    private fun applyCommonRequestParams(builder: CaptureRequest.Builder, isStillCapture: Boolean) {
        val lens = currentLens ?: return

        // High-quality edge & denoise modes
        builder.set(
            CaptureRequest.EDGE_MODE,
            if (isStillCapture) CaptureRequest.EDGE_MODE_HIGH_QUALITY else CaptureRequest.EDGE_MODE_FAST
        )
        builder.set(
            CaptureRequest.NOISE_REDUCTION_MODE,
            if (isStillCapture) CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
            else CaptureRequest.NOISE_REDUCTION_MODE_FAST
        )

        // Zoom: prefer Android 11+ CONTROL_ZOOM_RATIO API, fallback to SCALER_CROP_REGION
        val z = hardwareZoom.coerceIn(1f, lens.maxHardwareZoom)
        if (lens.supportsZoomRatioApi && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, z)
        } else if (z > 1.001f) {
            val w = activeArrayRect.width()
            val h = activeArrayRect.height()
            val cropW = (w / z).roundToInt().coerceAtLeast(16)
            val cropH = (h / z).roundToInt().coerceAtLeast(16)
            val left = activeArrayRect.left + (w - cropW) / 2
            val top = activeArrayRect.top + (h - cropH) / 2
            builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(left, top, left + cropW, top + cropH))
        }

        // Flash / Torch
        if (lens.hasFlash) {
            when (flashMode) {
                FlashMode.TORCH -> builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
                FlashMode.ON -> if (isStillCapture) builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_SINGLE)
                else -> builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
            }
        }

        // Priority 1: Moon Auto-Exposure Override (low ISO + crisp fast shutter + infinity focus)
        if (moonManualActive) {
            if (lens.supportsManualExposure) {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                builder.set(CaptureRequest.SENSOR_SENSITIVITY, lens.minIso.coerceIn(50, 160))
                builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, moonShutterNs)
            } else {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                val targetMinEv = ((lens.exposureCompRangeMin + moonExposureBias.roundToInt())
                    .coerceIn(lens.exposureCompRangeMin, lens.exposureCompRangeMax))
                builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, targetMinEv)
            }
            if (lens.supportsManualFocus) {
                builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, 0.0f) // Infinity lock
            }
            return
        }

        // Priority 2: Manual Pro Controls (ISO / Shutter / WB / Focus)
        val wantManualAe = (!proControls.isoAuto || !proControls.shutterAuto) && lens.supportsManualExposure
        if (wantManualAe) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            val iso = proControls.isoValue.coerceIn(lens.minIso, lens.maxIso)
            val exp = proControls.shutterNs.coerceIn(lens.minExposureNs, lens.maxExposureNs)
            builder.set(CaptureRequest.SENSOR_SENSITIVITY, iso)
            builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, exp)
        } else {
            val aeMode = when {
                !lens.hasFlash -> CaptureRequest.CONTROL_AE_MODE_ON
                flashMode == FlashMode.AUTO && isStillCapture -> CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH
                flashMode == FlashMode.ON && isStillCapture -> CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH
                else -> CaptureRequest.CONTROL_AE_MODE_ON
            }
            builder.set(CaptureRequest.CONTROL_AE_MODE, aeMode)
            val evSteps = (proControls.exposureEv / lens.exposureCompStep)
                .roundToInt()
                .coerceIn(lens.exposureCompRangeMin, lens.exposureCompRangeMax)
            builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, evSteps)
        }

        // White Balance Kelvin override
        if (!proControls.whiteBalanceAuto) {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF)
            builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
            builder.set(CaptureRequest.COLOR_CORRECTION_GAINS, kelvinToRggb(proControls.whiteBalanceKelvin))
        } else {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
        }

        // Focus
        if (!proControls.focusAuto && lens.supportsManualFocus) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            val dist = (proControls.focusDistanceNormalized * lens.minFocusDistance)
                .coerceIn(0f, lens.minFocusDistance)
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, dist)
        } else {
            builder.set(
                CaptureRequest.CONTROL_AF_MODE,
                if (isRecordingVideo) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
        }

        // Scene Mode HDR / Night
        if (hdrMode == HdrMode.ON || hdrMode == HdrMode.VIVID) {
            builder.set(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_HDR)
        } else if (isNightMode) {
            builder.set(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_NIGHT)
        } else {
            builder.set(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_DISABLED)
        }

        builder.set(CaptureRequest.CONTROL_AE_LOCK, aeAfLocked)
        builder.set(CaptureRequest.CONTROL_AWB_LOCK, aeAfLocked)
    }

    fun focusAt(normalizedX: Float, normalizedY: Float) {
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        val pSurface = previewSurface ?: return
        val handler = backgroundHandler ?: return

        val x = (normalizedX.coerceIn(0f, 1f) * activeArrayRect.width()).toInt()
        val y = (normalizedY.coerceIn(0f, 1f) * activeArrayRect.height()).toInt()
        val halfW = (activeArrayRect.width() * 0.08f).toInt().coerceAtLeast(32)
        val halfH = (activeArrayRect.height() * 0.08f).toInt().coerceAtLeast(32)
        val rect = Rect(
            (x - halfW).coerceAtLeast(0),
            (y - halfH).coerceAtLeast(0),
            (x + halfW).coerceAtMost(activeArrayRect.width()),
            (y + halfH).coerceAtMost(activeArrayRect.height())
        )
        val metering = arrayOf(MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX - 1))

        val builder = runCatching { device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW) }
            .getOrNull() ?: return
        builder.addTarget(pSurface)
        if (isRecordingVideo) recorderSurface?.let { builder.addTarget(it) }
        applyCommonRequestParams(builder, isStillCapture = false)
        builder.set(CaptureRequest.CONTROL_AF_REGIONS, metering)
        builder.set(CaptureRequest.CONTROL_AE_REGIONS, metering)
        builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)

        runCatching {
            session.capture(builder.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    s: CameraCaptureSession,
                    r: CaptureRequest,
                    res: TotalCaptureResult
                ) {
                    updateRepeatingPreview()
                }
            }, handler)
        }
    }

    suspend fun captureJpegFrames(
        frameCount: Int,
        bracketHdr: Boolean,
        jpegOrientation: Int
    ): List<ByteArray> = suspendCancellableCoroutine { cont ->
        val device = cameraDevice
        val session = captureSession
        val reader = imageReader
        val handler = backgroundHandler
        val lens = currentLens

        if (device == null || session == null || reader == null || handler == null || lens == null) {
            cont.resume(emptyList())
            return@suspendCancellableCoroutine
        }

        val count = frameCount.coerceIn(1, 3)
        pendingBurstFrames = mutableListOf()
        expectedBurstCount = count
        onBurstComplete = { frames ->
            if (cont.isActive) cont.resume(frames)
        }

        val requests = (0 until count).mapNotNull { idx ->
            val builder = runCatching {
                device.createCaptureRequest(
                    if (isRecordingVideo) CameraDevice.TEMPLATE_VIDEO_SNAPSHOT
                    else CameraDevice.TEMPLATE_STILL_CAPTURE
                )
            }.getOrNull() ?: return@mapNotNull null

            builder.addTarget(reader.surface)
            applyCommonRequestParams(builder, isStillCapture = true)
            builder.set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation)
            builder.set(CaptureRequest.JPEG_QUALITY, 98.toByte())

            // HDR exposure bracketing (-1.5 EV, 0 EV, +1.5 EV)
            if (bracketHdr && count == 3 && !moonManualActive) {
                val baseEv = (proControls.exposureEv / lens.exposureCompStep).roundToInt()
                val offsetEv = when (idx) {
                    0 -> (-1.5f / lens.exposureCompStep).roundToInt()
                    1 -> 0
                    else -> (1.5f / lens.exposureCompStep).roundToInt()
                }
                val finalEv = (baseEv + offsetEv).coerceIn(lens.exposureCompRangeMin, lens.exposureCompRangeMax)
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, finalEv)
            }
            builder.build()
        }

        if (requests.isEmpty()) {
            cont.resume(emptyList())
            return@suspendCancellableCoroutine
        }

        runCatching {
            val cb = object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureFailed(
                    s: CameraCaptureSession,
                    r: CaptureRequest,
                    failure: CaptureFailure
                ) {
                    finishBurstIfReady(force = true)
                }
            }
            if (requests.size == 1) {
                session.capture(requests.first(), cb, handler)
            } else {
                session.captureBurst(requests, cb, handler)
            }
        }.onFailure {
            finishBurstIfReady(force = true)
        }
    }

    private fun handleCapturedJpeg(bytes: ByteArray) {
        val list = pendingBurstFrames ?: return
        list.add(bytes)
        if (list.size >= expectedBurstCount) {
            finishBurstIfReady(force = false)
        }
    }

    private fun finishBurstIfReady(force: Boolean) {
        val list = pendingBurstFrames ?: return
        if (force || list.size >= expectedBurstCount) {
            val done = onBurstComplete
            pendingBurstFrames = null
            onBurstComplete = null
            expectedBurstCount = 0
            done?.invoke(list.toList())
        }
    }

    fun startVideoRecording(
        outputFile: File,
        preset: VideoPresetCapability,
        orientationHint: Int,
        hevc: Boolean,
        recordAudio: Boolean,
        onStarted: (Boolean) -> Unit
    ) {
        val device = cameraDevice ?: run { onStarted(false); return }
        val pSurface = previewSurface ?: run { onStarted(false); return }
        val jSurface = imageReader?.surface
        val handler = backgroundHandler ?: run { onStarted(false); return }

        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        val bitrate = when {
            preset.actualWidth >= 3840 && preset.actualFps >= 60 -> 65_000_000
            preset.actualWidth >= 3840 -> 45_000_000
            preset.actualWidth >= 2560 && preset.actualFps >= 60 -> 36_000_000
            preset.actualWidth >= 2560 -> 26_000_000
            preset.actualFps >= 100 -> 42_000_000
            preset.actualFps >= 60 -> 24_000_000
            else -> 16_000_000
        }

        val configured = runCatching {
            if (recordAudio) recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setOutputFile(outputFile.absolutePath)
            recorder.setVideoEncodingBitRate(bitrate)
            recorder.setVideoFrameRate(preset.actualFps.coerceIn(24, 120))
            recorder.setVideoSize(preset.actualWidth, preset.actualHeight)
            recorder.setVideoEncoder(
                if (hevc) MediaRecorder.VideoEncoder.HEVC else MediaRecorder.VideoEncoder.H264
            )
            if (recordAudio) {
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioEncodingBitRate(192_000)
                recorder.setAudioSamplingRate(48_000)
            }
            recorder.setOrientationHint(orientationHint)
            recorder.prepare()
            true
        }.getOrElse { err ->
            Log.e(tag, "MediaRecorder prepare failed", err)
            runCatching { recorder.release() }
            onError("Video mode not supported on this lens")
            false
        }

        if (!configured) {
            onStarted(false)
            return
        }

        mediaRecorder = recorder
        val rSurface = recorder.surface
        recorderSurface = rSurface
        currentVideoFps = preset.actualFps

        val surfaces = buildList {
            add(pSurface)
            add(rSurface)
            if (!preset.isHighSpeedSession && jSurface != null) add(jSurface)
        }

        val callback = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                captureSession = session
                isRecordingVideo = true
                isHighSpeedVideoSession = preset.isHighSpeedSession
                updateRepeatingPreview()
                runCatching {
                    recorder.start()
                    onStarted(true)
                }.onFailure { err ->
                    Log.e(tag, "MediaRecorder start failed", err)
                    isRecordingVideo = false
                    onStarted(false)
                }
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                isRecordingVideo = false
                onStarted(false)
                onError("Video session configuration failed")
            }
        }

        runCatching {
            if (preset.isHighSpeedSession && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                @Suppress("DEPRECATION")
                device.createConstrainedHighSpeedCaptureSession(listOf(pSurface, rSurface), callback, handler)
            } else {
                @Suppress("DEPRECATION")
                device.createCaptureSession(surfaces, callback, handler)
            }
        }.onFailure {
            isRecordingVideo = false
            onStarted(false)
        }
    }

    fun pauseVideoRecording() {
        if (isRecordingVideo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { mediaRecorder?.pause() }
        }
    }

    fun resumeVideoRecording() {
        if (isRecordingVideo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { mediaRecorder?.resume() }
        }
    }

    fun stopVideoRecording(onStopped: () -> Unit) {
        val rec = mediaRecorder
        isRecordingVideo = false
        isHighSpeedVideoSession = false
        runCatching { rec?.stop() }
        runCatching {
            rec?.reset()
            rec?.release()
        }
        mediaRecorder = null
        recorderSurface?.release()
        recorderSurface = null

        val device = cameraDevice
        val lens = currentLens
        if (device != null && lens != null) {
            startPreviewSession(device, lens, forVideoMode = true, videoPreset = null)
        }
        onStopped()
    }

    private fun choosePreviewSize(
        chars: CameraCharacteristics?,
        forVideoMode: Boolean,
        videoPreset: VideoPresetCapability?
    ): Size {
        val map = chars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val previewSizes = map?.getOutputSizes(SurfaceTexture::class.java).orEmpty()
        if (previewSizes.isEmpty()) return Size(1280, 720)

        val targetW = if (forVideoMode && videoPreset != null) minOf(videoPreset.actualWidth, 1920) else 1920
        val targetH = if (forVideoMode && videoPreset != null) minOf(videoPreset.actualHeight, 1440) else 1440
        val targetAspect = if (forVideoMode) 16f / 9f else 4f / 3f

        return previewSizes
            .filter { it.width <= 1920 && it.height <= 1440 }
            .minByOrNull { s ->
                val aspectDiff = kotlin.math.abs((s.width.toFloat() / s.height.toFloat()) - targetAspect)
                val sizeDiff = kotlin.math.abs(s.width - targetW) / 1000f + kotlin.math.abs(s.height - targetH) / 1000f
                aspectDiff * 4f + sizeDiff
            } ?: previewSizes.first()
    }

    private fun kelvinToRggb(kelvin: Int): RggbChannelVector {
        val t = (kelvin.coerceIn(2500, 8000) / 100f)
        val r = if (t <= 66f) 255f else 329.69873f * (t - 60f).pow(-0.13320476f)
        val g = if (t <= 66f) 99.4708f * kotlin.math.ln(t) - 161.11957f
        else 288.12216f * (t - 60f).pow(-0.07551485f)
        val b = when {
            t >= 66f -> 255f
            t <= 19f -> 0f
            else -> 138.51773f * kotlin.math.ln(t - 10f) - 305.0448f
        }
        val rNorm = (r.coerceIn(1f, 255f) / g.coerceIn(1f, 255f)).coerceIn(0.6f, 2.8f)
        val bNorm = (b.coerceIn(1f, 255f) / g.coerceIn(1f, 255f)).coerceIn(0.6f, 2.8f)
        return RggbChannelVector(rNorm, 1.0f, 1.0f, bNorm)
    }
}
