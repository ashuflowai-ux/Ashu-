package com.example.camera

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import com.example.data.FilterCatalog
import com.example.model.AspectRatioMode
import com.example.model.FilterAdjustments
import com.example.model.FilterProfile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs

data class FrameAnalysisResult(
    val histogram: FloatArray,
    val moonLikely: Boolean,
    val peakLuminance: Float
)

data class PreviewShaderState(
    val filter: FilterProfile = FilterCatalog.byId("lmc_vivid"),
    val adjustments: FilterAdjustments = FilterAdjustments(),
    val digitalExtraZoom: Float = 1f,
    val aspectRatio: AspectRatioMode = AspectRatioMode.RATIO_4_3,
    val mirrorHorizontal: Boolean = false,
    val moonEnhanceActive: Boolean = false,
    val streamWidth: Int = 1920,
    val streamHeight: Int = 1080
)

class CameraGlSurfaceView(context: Context) : GLSurfaceView(context) {

    val renderer = CameraFilterRenderer()
    private val isViewAttached = AtomicBoolean(false)

    init {
        setEGLContextClientVersion(2)
        // Explicit lean RGBA8888 config with no unneeded depth/stencil buffers or protected attributes
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        setEGLContextFactory(SafeEs2ContextFactory())
        holder.setFormat(PixelFormat.RGBA_8888)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isViewAttached.set(true)
    }

    override fun onDetachedFromWindow() {
        isViewAttached.set(false)
        renderer.releaseResources()
        super.onDetachedFromWindow()
    }

    fun setOnSurfaceReadyListener(listener: (SurfaceTexture) -> Unit) {
        renderer.onSurfaceTextureReady = { texture ->
            texture.setOnFrameAvailableListener {
                if (isViewAttached.get()) {
                    renderer.markFrameAvailable()
                    requestRender()
                }
            }
            listener(texture)
        }
    }

    fun setOnFrameAnalysisListener(listener: (FrameAnalysisResult) -> Unit) {
        renderer.onFrameAnalysis = listener
    }

    fun updateShaderState(state: PreviewShaderState) {
        renderer.shaderState = state
        if (isViewAttached.get()) {
            requestRender()
        }
    }

    /**
     * Minimal, emulator-safe ES 2.0 context factory requesting only EGL_CONTEXT_CLIENT_VERSION = 2.
     */
    private class SafeEs2ContextFactory : EGLContextFactory {
        override fun createContext(
            egl: EGL10,
            display: EGLDisplay,
            eglConfig: EGLConfig
        ): EGLContext {
            val attribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL10.EGL_NONE
            )
            return egl.eglCreateContext(display, eglConfig, EGL10.EGL_NO_CONTEXT, attribs)
        }

        override fun destroyContext(
            egl: EGL10,
            display: EGLDisplay,
            context: EGLContext
        ) {
            egl.eglDestroyContext(display, context)
        }
    }
}

class CameraFilterRenderer : GLSurfaceView.Renderer {

    private val tag = "CameraFilterRenderer"

    @Volatile
    var shaderState: PreviewShaderState = PreviewShaderState()

    var onSurfaceTextureReady: ((SurfaceTexture) -> Unit)? = null
    var onFrameAnalysis: ((FrameAnalysisResult) -> Unit)? = null

    private var programId = 0
    private var oesTextureId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private var viewWidth = 1
    private var viewHeight = 1
    private val frameAvailable = AtomicBoolean(false)
    private var hasRenderedFirstFrame = false

    private val stMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private var lastAnalysisMs = 0L
    private var frameCounter = 0f

    // Reusable 32x32 RGBA readback buffer for ultra-cheap histogram & moon detection
    private val sampleSize = 32
    private val pixelBuffer: ByteBuffer = ByteBuffer.allocateDirect(sampleSize * sampleSize * 4)
        .order(ByteOrder.nativeOrder())

    private val vertexData = floatArrayOf(
        // X,    Y,   U,   V
        -1f, -1f, 0f, 0f,
         1f, -1f, 1f, 0f,
        -1f,  1f, 0f, 1f,
         1f,  1f, 1f, 1f
    )
    private val vertexBuffer: FloatBuffer = ByteBuffer.allocateDirect(vertexData.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(vertexData)
        .apply { position(0) }

    // Uniform locations
    private var uMvpHandle = 0
    private var uStMatrixHandle = 0
    private var uTexHandle = 0
    private var uTexelSizeHandle = 0
    private var uExtraZoomHandle = 0
    private var uMirrorHandle = 0
    private var uContrastHandle = 0
    private var uSaturationHandle = 0
    private var uBrightnessHandle = 0
    private var uTempTintHandle = 0
    private var uShadowsHiHandle = 0
    private var uTealOrangeHandle = 0
    private var uSharpnessHandle = 0
    private var uVignetteGrainHandle = 0
    private var uGrayscaleHandle = 0
    private var uMoonEnhanceHandle = 0
    private var uTimeHandle = 0
    private var aPosHandle = 0
    private var aTexHandle = 0

    fun markFrameAvailable() {
        frameAvailable.set(true)
    }

    fun releaseResources() {
        runCatching {
            surfaceTexture?.setOnFrameAvailableListener(null)
            surfaceTexture?.release()
            surfaceTexture = null
        }
        hasRenderedFirstFrame = false
        frameAvailable.set(false)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.024f, 0.024f, 0.031f, 1f)
        hasRenderedFirstFrame = false
        frameAvailable.set(false)

        programId = buildShaderProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        if (programId == 0) {
            Log.e(tag, "Failed to build camera shader program")
            return
        }

        aPosHandle = GLES20.glGetAttribLocation(programId, "aPosition")
        aTexHandle = GLES20.glGetAttribLocation(programId, "aTexCoord")
        uMvpHandle = GLES20.glGetUniformLocation(programId, "uMvpMatrix")
        uStMatrixHandle = GLES20.glGetUniformLocation(programId, "uStMatrix")
        uTexHandle = GLES20.glGetUniformLocation(programId, "sTexture")
        uTexelSizeHandle = GLES20.glGetUniformLocation(programId, "uTexelSize")
        uExtraZoomHandle = GLES20.glGetUniformLocation(programId, "uExtraZoom")
        uMirrorHandle = GLES20.glGetUniformLocation(programId, "uMirror")
        uContrastHandle = GLES20.glGetUniformLocation(programId, "uContrast")
        uSaturationHandle = GLES20.glGetUniformLocation(programId, "uSaturation")
        uBrightnessHandle = GLES20.glGetUniformLocation(programId, "uBrightness")
        uTempTintHandle = GLES20.glGetUniformLocation(programId, "uTempTint")
        uShadowsHiHandle = GLES20.glGetUniformLocation(programId, "uShadowsHi")
        uTealOrangeHandle = GLES20.glGetUniformLocation(programId, "uTealOrange")
        uSharpnessHandle = GLES20.glGetUniformLocation(programId, "uSharpness")
        uVignetteGrainHandle = GLES20.glGetUniformLocation(programId, "uVignetteGrain")
        uGrayscaleHandle = GLES20.glGetUniformLocation(programId, "uGrayscale")
        uMoonEnhanceHandle = GLES20.glGetUniformLocation(programId, "uMoonEnhance")
        uTimeHandle = GLES20.glGetUniformLocation(programId, "uTime")

        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        oesTextureId = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        Matrix.setIdentityM(stMatrix, 0)
        Matrix.setIdentityM(mvpMatrix, 0)

        releaseResources()
        val st = SurfaceTexture(oesTextureId)
        surfaceTexture = st
        onSurfaceTextureReady?.invoke(st)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewWidth, viewHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        if (programId == 0) return
        val st = surfaceTexture ?: return

        if (frameAvailable.compareAndSet(true, false)) {
            runCatching {
                st.updateTexImage()
                st.getTransformMatrix(stMatrix)
                hasRenderedFirstFrame = true
            }.onFailure {
                return
            }
        }
        if (!hasRenderedFirstFrame) return

        val state = shaderState
        frameCounter += 0.13f

        // Compute clean aspect-preserving fill matrix
        val streamAspect = (state.streamHeight.toFloat() / state.streamWidth.toFloat().coerceAtLeast(1f))
            .let { raw -> if (viewWidth > viewHeight) 1f / raw else raw }
        val viewAspect = viewWidth.toFloat() / viewHeight.toFloat()

        Matrix.setIdentityM(mvpMatrix, 0)
        if (viewAspect > streamAspect) {
            val scaleY = viewAspect / streamAspect
            Matrix.scaleM(mvpMatrix, 0, 1f, scaleY, 1f)
        } else {
            val scaleX = streamAspect / viewAspect
            Matrix.scaleM(mvpMatrix, 0, scaleX, 1f, 1f)
        }

        val mix = state.adjustments.intensity.coerceIn(0f, 1f)
        val filter = state.filter
        val adj = state.adjustments

        val contrast = 1f + ((filter.contrast - 1f) * mix) + adj.contrastOffset +
            if (state.moonEnhanceActive) 0.24f else 0f
        val sat = (1f + ((filter.saturation - 1f) * mix) + adj.saturationOffset)
            .let { if (state.moonEnhanceActive) it * 0.55f else it }
            .coerceAtLeast(0f)
        val bright = (filter.brightness * mix) + adj.exposureBias +
            if (state.moonEnhanceActive) -0.05f else 0f
        val temp = (filter.temperature * mix) + adj.tempOffset
        val tint = filter.tint * mix
        val shLift = filter.shadowsLift * mix
        val hiRoll = (filter.highlightsRoll * mix) + if (state.moonEnhanceActive) 0.28f else 0f
        val tealOrange = filter.tealOrange * mix
        val zoomSharpBoost = ((state.digitalExtraZoom - 1f) * 0.18f).coerceIn(0f, 0.55f)
        val sharp = (filter.sharpness * mix + adj.sharpnessOffset + zoomSharpBoost +
            if (state.moonEnhanceActive) 0.45f else 0f).coerceIn(0f, 1.35f)
        val vignette = (filter.vignette * mix + adj.vignetteOffset).coerceIn(0f, 0.9f)
        val grain = (filter.grain * mix + adj.grainOffset).coerceIn(0f, 0.35f)
        val gray = filter.grayscale * mix

        GLES20.glUseProgram(programId)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glUniform1i(uTexHandle, 0)

        GLES20.glUniformMatrix4fv(uMvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uStMatrixHandle, 1, false, stMatrix, 0)
        GLES20.glUniform2f(uTexelSizeHandle, 1f / viewWidth.toFloat(), 1f / viewHeight.toFloat())
        GLES20.glUniform1f(uExtraZoomHandle, state.digitalExtraZoom.coerceIn(1f, 35f))
        GLES20.glUniform1f(uMirrorHandle, if (state.mirrorHorizontal) 1f else 0f)
        GLES20.glUniform1f(uContrastHandle, contrast)
        GLES20.glUniform1f(uSaturationHandle, sat)
        GLES20.glUniform1f(uBrightnessHandle, bright)
        GLES20.glUniform2f(uTempTintHandle, temp, tint)
        GLES20.glUniform2f(uShadowsHiHandle, shLift, hiRoll)
        GLES20.glUniform1f(uTealOrangeHandle, tealOrange)
        GLES20.glUniform1f(uSharpnessHandle, sharp)
        GLES20.glUniform2f(uVignetteGrainHandle, vignette, grain)
        GLES20.glUniform1f(uGrayscaleHandle, gray)
        GLES20.glUniform1f(uMoonEnhanceHandle, if (state.moonEnhanceActive) 1f else 0f)
        GLES20.glUniform1f(uTimeHandle, frameCounter)

        vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPosHandle)
        GLES20.glVertexAttribPointer(aPosHandle, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)

        vertexBuffer.position(2)
        GLES20.glEnableVertexAttribArray(aTexHandle)
        GLES20.glVertexAttribPointer(aTexHandle, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPosHandle)
        GLES20.glDisableVertexAttribArray(aTexHandle)

        // Lightweight luminance analysis (~4 Hz) after first valid camera frame
        val now = System.currentTimeMillis()
        if (onFrameAnalysis != null && viewWidth >= sampleSize && viewHeight >= sampleSize && now - lastAnalysisMs > 250L) {
            lastAnalysisMs = now
            analyzeCenterFrame()
        }
    }

    private fun analyzeCenterFrame() {
        val x0 = ((viewWidth - sampleSize) / 2).coerceAtLeast(0)
        val y0 = ((viewHeight - sampleSize) / 2).coerceAtLeast(0)
        pixelBuffer.rewind()
        GLES20.glReadPixels(x0, y0, sampleSize, sampleSize, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixelBuffer)
        if (GLES20.glGetError() != GLES20.GL_NO_ERROR) return
        pixelBuffer.rewind()

        val hist = FloatArray(32)
        var darkCount = 0
        var brightCount = 0
        var peakLum = 0f
        var centerBrightSum = 0f
        var centerCount = 0
        val total = sampleSize * sampleSize

        for (y in 0 until sampleSize) {
            for (x in 0 until sampleSize) {
                val r = (pixelBuffer.get().toInt() and 0xFF) / 255f
                val g = (pixelBuffer.get().toInt() and 0xFF) / 255f
                val b = (pixelBuffer.get().toInt() and 0xFF) / 255f
                pixelBuffer.get() // alpha
                val lum = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)
                val bin = (lum * 31f).toInt().coerceIn(0, 31)
                hist[bin] += 1f
                if (lum > peakLum) peakLum = lum
                if (lum < 0.16f) darkCount++
                if (lum > 0.72f) brightCount++

                val dx = abs(x - sampleSize / 2)
                val dy = abs(y - sampleSize / 2)
                if (dx <= 7 && dy <= 7) {
                    centerBrightSum += lum
                    centerCount++
                }
            }
        }

        val maxBin = hist.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        for (i in hist.indices) hist[i] = (hist[i] / maxBin).coerceIn(0f, 1f)

        val darkRatio = darkCount.toFloat() / total
        val brightRatio = brightCount.toFloat() / total
        val centerAvg = if (centerCount > 0) centerBrightSum / centerCount else 0f

        val moonLikely = darkRatio > 0.42f && brightRatio in 0.03f..0.48f &&
            peakLum > 0.80f && centerAvg > 0.34f

        onFrameAnalysis?.invoke(
            FrameAnalysisResult(
                histogram = hist,
                moonLikely = moonLikely,
                peakLuminance = peakLum
            )
        )
    }

    private fun buildShaderProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        if (vShader == 0 || fShader == 0) return 0

        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vShader)
        GLES20.glAttachShader(prog, fShader)
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            Log.e(tag, "Program link failed: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(tag, "Shader compile failed: ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            uniform mat4 uMvpMatrix;
            uniform mat4 uStMatrix;
            uniform float uExtraZoom;
            uniform float uMirror;
            varying vec2 vTexCoord;
            varying vec2 vScreenUv;
            void main() {
                gl_Position = uMvpMatrix * aPosition;
                vec2 uv = aTexCoord;
                if (uMirror > 0.5) {
                    uv.x = 1.0 - uv.x;
                }
                vScreenUv = aTexCoord;
                vec2 zoomed = (uv - vec2(0.5)) / uExtraZoom + vec2(0.5);
                vTexCoord = (uStMatrix * vec4(zoomed, 0.0, 1.0)).xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            varying vec2 vScreenUv;
            uniform samplerExternalOES sTexture;
            uniform vec2 uTexelSize;
            uniform highp float uExtraZoom;
            uniform float uContrast;
            uniform float uSaturation;
            uniform float uBrightness;
            uniform vec2 uTempTint;
            uniform vec2 uShadowsHi;
            uniform float uTealOrange;
            uniform float uSharpness;
            uniform vec2 uVignetteGrain;
            uniform float uGrayscale;
            uniform float uMoonEnhance;
            uniform float uTime;

            float rand(vec2 co) {
                return fract(sin(dot(co.xy + uTime, vec2(12.9898, 78.233))) * 43758.5453);
            }

            void main() {
                vec3 col = texture2D(sTexture, vTexCoord).rgb;

                if (uSharpness > 0.03) {
                    vec2 off = uTexelSize * (uExtraZoom > 2.0 ? 0.9 : 1.0);
                    vec3 n = texture2D(sTexture, vTexCoord + vec2(0.0, off.y)).rgb;
                    vec3 s = texture2D(sTexture, vTexCoord - vec2(0.0, off.y)).rgb;
                    vec3 e = texture2D(sTexture, vTexCoord + vec2(off.x, 0.0)).rgb;
                    vec3 w = texture2D(sTexture, vTexCoord - vec2(off.x, 0.0)).rgb;
                    vec3 avg = (n + s + e + w) * 0.25;
                    vec3 detail = col - avg;
                    float edge = abs(detail.r) + abs(detail.g) + abs(detail.b);
                    float gate = smoothstep(0.015, 0.08, edge);
                    col = clamp(col + detail * (uSharpness * 0.72 * gate), 0.0, 1.0);
                }

                col = clamp(col + vec3(uBrightness), 0.0, 1.0);

                col.r += uTempTint.x * 0.11 + uTempTint.y * 0.04;
                col.g -= uTempTint.y * 0.05;
                col.b -= uTempTint.x * 0.11 - uTempTint.y * 0.04;

                if (uMoonEnhance > 0.5) {
                    float mLum = dot(col, vec3(0.299, 0.587, 0.114));
                    if (mLum < 0.14) {
                        float k = mLum / 0.14;
                        col *= (k * k);
                    }
                }

                if (uShadowsHi.y > 0.001) {
                    vec3 hi = max(vec3(0.0), col - vec3(0.65));
                    col -= hi * (uShadowsHi.y * 0.85);
                }

                col = (col - vec3(0.5)) * uContrast + vec3(0.5);

                if (uShadowsHi.x > 0.001) {
                    col += uShadowsHi.x * (vec3(1.0) - clamp(col, 0.0, 1.0)) * 0.5;
                }

                float lum = dot(clamp(col, 0.0, 1.0), vec3(0.299, 0.587, 0.114));

                if (uTealOrange > 0.001) {
                    float sAmt = (1.0 - lum) * uTealOrange * 0.10;
                    float hAmt = lum * uTealOrange * 0.09;
                    col.r += hAmt - sAmt * 0.6;
                    col.g += hAmt * 0.2 + sAmt * 0.2;
                    col.b += sAmt - hAmt * 0.5;
                }

                col = mix(vec3(lum), col, uSaturation);
                col = mix(col, vec3(lum), uGrayscale);

                if (uVignetteGrain.x > 0.001) {
                    vec2 d = vScreenUv - vec2(0.5);
                    float dist2 = dot(d, d) * 2.1;
                    float vig = clamp(1.0 - uVignetteGrain.x * dist2, 0.25, 1.0);
                    col *= vig;
                }

                if (uVignetteGrain.y > 0.001) {
                    float g = (rand(vScreenUv) - 0.5) * uVignetteGrain.y * 0.18;
                    col += vec3(g);
                }

                gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
            }
        """
    }
}
