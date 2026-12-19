package com.example.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import com.example.model.AspectRatioMode
import com.example.model.FilterAdjustments
import com.example.model.FilterProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object ImageProcessingPipeline {

    suspend fun processSingleCapture(
        jpegBytes: ByteArray,
        rotationDegrees: Int,
        mirrorHorizontal: Boolean,
        aspectRatio: AspectRatioMode,
        digitalExtraZoom: Float,
        superResEnabled: Boolean,
        filter: FilterProfile,
        adjustments: FilterAdjustments,
        moonModeActive: Boolean,
        watermarkText: String? = null
    ): Bitmap? = withContext(Dispatchers.Default) {
        val raw = decodeOrientedBitmap(jpegBytes, rotationDegrees, mirrorHorizontal) ?: return@withContext null
        val cropped = cropForAspectAndZoom(raw, aspectRatio, digitalExtraZoom)
        if (cropped !== raw) raw.recycle()

        val zoomed = if (digitalExtraZoom > 1.04f) {
            upscaleSuperRes(cropped, maxDim = 2560, superRes = superResEnabled)
        } else {
            cropped
        }
        if (zoomed !== cropped) cropped.recycle()

        val graded = applyColorGradeAndEnhancement(
            source = zoomed,
            filter = filter,
            adjustments = adjustments,
            moonEnhance = moonModeActive,
            extraSharpen = if (digitalExtraZoom > 2f) 0.45f else 0f
        )
        if (graded !== zoomed) zoomed.recycle()

        if (!watermarkText.isNullOrBlank()) {
            val stamped = addOpticalWatermark(graded, watermarkText)
            graded.recycle()
            stamped
        } else {
            graded
        }
    }

    /**
     * Multi-frame exposure fusion (Mertens-inspired well-exposedness + contrast weighting)
     * Combines underexposed (-1.5 EV), normal (0 EV), and overexposed (+1.5 EV) frames
     * for rich HDR highlight recovery & shadow detail without cloud latency.
     */
    suspend fun processHdrBurst(
        framesJpeg: List<ByteArray>,
        rotationDegrees: Int,
        mirrorHorizontal: Boolean,
        aspectRatio: AspectRatioMode,
        digitalExtraZoom: Float,
        superResEnabled: Boolean,
        filter: FilterProfile,
        adjustments: FilterAdjustments,
        watermarkText: String? = null
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (framesJpeg.isEmpty()) return@withContext null
        if (framesJpeg.size == 1) {
            return@withContext processSingleCapture(
                framesJpeg.first(), rotationDegrees, mirrorHorizontal, aspectRatio,
                digitalExtraZoom, superResEnabled, filter, adjustments,
                moonModeActive = false, watermarkText = watermarkText
            )
        }

        val bitmaps = framesJpeg.mapNotNull { bytes ->
            val decoded = decodeOrientedBitmap(bytes, rotationDegrees, mirrorHorizontal, maxEdge = 2048)
                ?: return@mapNotNull null
            val cropped = cropForAspectAndZoom(decoded, aspectRatio, digitalExtraZoom)
            if (cropped !== decoded) decoded.recycle()
            cropped
        }
        if (bitmaps.isEmpty()) return@withContext null
        val targetW = bitmaps.first().width
        val targetH = bitmaps.first().height
        val aligned = bitmaps.map { bmp ->
            if (bmp.width == targetW && bmp.height == targetH) bmp
            else Bitmap.createScaledBitmap(bmp, targetW, targetH, true).also { bmp.recycle() }
        }

        val count = targetW * targetH
        val outPixels = IntArray(count)
        val sumR = FloatArray(count)
        val sumG = FloatArray(count)
        val sumB = FloatArray(count)
        val sumW = FloatArray(count)
        val rowPixels = IntArray(targetW)

        // Exposure fusion: weight each pixel by how close its luminance is to mid-tone (0.5)
        for (bmp in aligned) {
            for (y in 0 until targetH) {
                bmp.getPixels(rowPixels, 0, targetW, 0, y, targetW, 1)
                val rowOff = y * targetW
                for (x in 0 until targetW) {
                    val p = rowPixels[x]
                    val r = ((p ushr 16) and 0xFF) / 255f
                    val g = ((p ushr 8) and 0xFF) / 255f
                    val b = (p and 0xFF) / 255f
                    val lum = 0.299f * r + 0.587f * g + 0.114f * b
                    val diff = lum - 0.5f
                    // Gaussian well-exposedness + tiny saturation boost
                    val wellExposed = exp(-(diff * diff) / 0.08f)
                    val sat = max(r, max(g, b)) - min(r, min(g, b))
                    val weight = (wellExposed * (0.75f + 0.5f * sat)).coerceAtLeast(0.02f)

                    val idx = rowOff + x
                    sumR[idx] += r * weight
                    sumG[idx] += g * weight
                    sumB[idx] += b * weight
                    sumW[idx] += weight
                }
            }
            bmp.recycle()
        }

        for (i in 0 until count) {
            val inv = 1f / sumW[i]
            val r = (sumR[i] * inv * 255f).roundToInt().coerceIn(0, 255)
            val g = (sumG[i] * inv * 255f).roundToInt().coerceIn(0, 255)
            val b = (sumB[i] * inv * 255f).roundToInt().coerceIn(0, 255)
            outPixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        val fused = Bitmap.createBitmap(outPixels, targetW, targetH, Bitmap.Config.ARGB_8888)
        val zoomed = if (digitalExtraZoom > 1.04f) {
            upscaleSuperRes(fused, maxDim = 2560, superRes = superResEnabled).also {
                if (it !== fused) fused.recycle()
            }
        } else fused

        val graded = applyColorGradeAndEnhancement(
            source = zoomed,
            filter = filter,
            adjustments = adjustments.copy(contrastOffset = adjustments.contrastOffset + 0.05f),
            moonEnhance = false,
            extraSharpen = if (digitalExtraZoom > 2f) 0.45f else 0.12f
        )
        if (graded !== zoomed) zoomed.recycle()

        if (!watermarkText.isNullOrBlank()) {
            val stamped = addOpticalWatermark(graded, watermarkText)
            graded.recycle()
            stamped
        } else graded
    }

    /**
     * Multi-frame temporal averaging for Night Mode & ultra-zoom stability.
     * Drastically reduces ISO grain while preserving crisp edge details.
     */
    suspend fun processMultiFrameStack(
        framesJpeg: List<ByteArray>,
        rotationDegrees: Int,
        mirrorHorizontal: Boolean,
        aspectRatio: AspectRatioMode,
        digitalExtraZoom: Float,
        superResEnabled: Boolean,
        filter: FilterProfile,
        adjustments: FilterAdjustments,
        moonModeActive: Boolean,
        boostNightShadows: Boolean,
        watermarkText: String? = null
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (framesJpeg.isEmpty()) return@withContext null
        if (framesJpeg.size == 1) {
            return@withContext processSingleCapture(
                framesJpeg.first(), rotationDegrees, mirrorHorizontal, aspectRatio,
                digitalExtraZoom, superResEnabled, filter, adjustments, moonModeActive, watermarkText
            )
        }

        val bitmaps = framesJpeg.mapNotNull { bytes ->
            val decoded = decodeOrientedBitmap(bytes, rotationDegrees, mirrorHorizontal, maxEdge = 2200)
                ?: return@mapNotNull null
            val cropped = cropForAspectAndZoom(decoded, aspectRatio, digitalExtraZoom)
            if (cropped !== decoded) decoded.recycle()
            cropped
        }
        if (bitmaps.isEmpty()) return@withContext null

        val targetW = bitmaps.first().width
        val targetH = bitmaps.first().height
        val aligned = bitmaps.map { bmp ->
            if (bmp.width == targetW && bmp.height == targetH) bmp
            else Bitmap.createScaledBitmap(bmp, targetW, targetH, true).also { bmp.recycle() }
        }

        val count = targetW * targetH
        val sumR = IntArray(count)
        val sumG = IntArray(count)
        val sumB = IntArray(count)
        val row = IntArray(targetW)

        for (bmp in aligned) {
            for (y in 0 until targetH) {
                bmp.getPixels(row, 0, targetW, 0, y, targetW, 1)
                val off = y * targetW
                for (x in 0 until targetW) {
                    val p = row[x]
                    sumR[off + x] += (p ushr 16) and 0xFF
                    sumG[off + x] += (p ushr 8) and 0xFF
                    sumB[off + x] += p and 0xFF
                }
            }
            bmp.recycle()
        }

        val n = aligned.size
        val out = IntArray(count)
        for (i in 0 until count) {
            var r = sumR[i] / n
            var g = sumG[i] / n
            var b = sumB[i] / n
            if (boostNightShadows) {
                // Gentle night-shadow lift gamma 0.85
                r = (sqrt(r / 255f) * 255f * 0.55f + r * 0.45f).roundToInt().coerceIn(0, 255)
                g = (sqrt(g / 255f) * 255f * 0.55f + g * 0.45f).roundToInt().coerceIn(0, 255)
                b = (sqrt(b / 255f) * 255f * 0.55f + b * 0.45f).roundToInt().coerceIn(0, 255)
            }
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        val stacked = Bitmap.createBitmap(out, targetW, targetH, Bitmap.Config.ARGB_8888)
        val zoomed = if (digitalExtraZoom > 1.04f) {
            upscaleSuperRes(stacked, maxDim = 2560, superRes = superResEnabled).also {
                if (it !== stacked) stacked.recycle()
            }
        } else stacked

        val graded = applyColorGradeAndEnhancement(
            source = zoomed,
            filter = filter,
            adjustments = adjustments,
            moonEnhance = moonModeActive,
            extraSharpen = if (digitalExtraZoom > 2f) 0.55f else 0.22f
        )
        if (graded !== zoomed) zoomed.recycle()

        if (!watermarkText.isNullOrBlank()) {
            val stamped = addOpticalWatermark(graded, watermarkText)
            graded.recycle()
            stamped
        } else graded
    }

    private fun decodeOrientedBitmap(
        bytes: ByteArray,
        rotationDegrees: Int,
        mirrorHorizontal: Boolean,
        maxEdge: Int = 3840
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sampleSize = 1
        val largest = max(bounds.outWidth, bounds.outHeight)
        while (largest / sampleSize > maxEdge) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        if (rotationDegrees == 0 && !mirrorHorizontal) return decoded

        val matrix = Matrix().apply {
            if (rotationDegrees != 0) postRotate(rotationDegrees.toFloat())
            if (mirrorHorizontal) postScale(-1f, 1f)
        }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    private fun cropForAspectAndZoom(
        src: Bitmap,
        aspect: AspectRatioMode,
        digitalExtraZoom: Float
    ): Bitmap {
        val w = src.width
        val h = src.height
        val targetAspect = if (h >= w) {
            aspect.ratioHeight.toFloat() / aspect.ratioWidth.toFloat()
        } else {
            aspect.ratioWidth.toFloat() / aspect.ratioHeight.toFloat()
        }

        val currentAspect = w.toFloat() / h.toFloat()
        var cropW = w
        var cropH = h
        if (aspect != AspectRatioMode.OPEN_GATE) {
            if (currentAspect > targetAspect) {
                cropW = (h * targetAspect).roundToInt().coerceAtLeast(16)
            } else {
                cropH = (w / targetAspect).roundToInt().coerceAtLeast(16)
            }
        }

        val zoom = digitalExtraZoom.coerceAtLeast(1f)
        if (zoom > 1.01f) {
            cropW = (cropW / zoom).roundToInt().coerceAtLeast(32)
            cropH = (cropH / zoom).roundToInt().coerceAtLeast(32)
        }
        val x = ((w - cropW) / 2).coerceIn(0, w - 1)
        val y = ((h - cropH) / 2).coerceIn(0, h - 1)
        cropW = cropW.coerceAtMost(w - x)
        cropH = cropH.coerceAtMost(h - y)

        if (x == 0 && y == 0 && cropW == w && cropH == h) return src
        return Bitmap.createBitmap(src, x, y, cropW, cropH)
    }

    /**
     * Progressive 2× upsampling avoids muddy single-pass bilinear blur at 30×–140× zoom.
     */
    private fun upscaleSuperRes(src: Bitmap, maxDim: Int, superRes: Boolean): Bitmap {
        val srcMax = max(src.width, src.height)
        if (srcMax >= maxDim || !superRes) return src

        var cur = src
        val targetScale = (maxDim.toFloat() / srcMax.toFloat()).coerceAtMost(10f)
        var targetW = (src.width * targetScale).roundToInt().coerceAtMost(maxDim)
        var targetH = (src.height * targetScale).roundToInt().coerceAtMost(maxDim)
        // Keep aspect clean
        val ratio = src.width.toFloat() / src.height.toFloat()
        if (src.width >= src.height) {
            targetW = min(maxDim, (src.width * targetScale).roundToInt())
            targetH = (targetW / ratio).roundToInt().coerceAtLeast(32)
        } else {
            targetH = min(maxDim, (src.height * targetScale).roundToInt())
            targetW = (targetH * ratio).roundToInt().coerceAtLeast(32)
        }

        while (cur.width * 1.85f < targetW && cur.height * 1.85f < targetH) {
            val nextW = (cur.width * 1.85f).roundToInt()
            val nextH = (cur.height * 1.85f).roundToInt()
            val step = Bitmap.createScaledBitmap(cur, nextW, nextH, true)
            if (cur !== src) cur.recycle()
            cur = step
        }
        val finalBmp = Bitmap.createScaledBitmap(cur, targetW, targetH, true)
        if (cur !== src) cur.recycle()
        return finalBmp
    }

    private fun applyColorGradeAndEnhancement(
        source: Bitmap,
        filter: FilterProfile,
        adjustments: FilterAdjustments,
        moonEnhance: Boolean,
        extraSharpen: Float
    ): Bitmap {
        val w = source.width
        val h = source.height
        val count = w * h
        val pixels = IntArray(count)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val mix = adjustments.intensity.coerceIn(0f, 1f)
        val contrast = 1f + ((filter.contrast - 1f) * mix) + adjustments.contrastOffset +
            if (moonEnhance) 0.24f else 0f
        val sat = (1f + ((filter.saturation - 1f) * mix) + adjustments.saturationOffset)
            .let { if (moonEnhance) it * 0.55f else it }
            .coerceAtLeast(0f)
        val bright = (filter.brightness * mix) + adjustments.exposureBias +
            if (moonEnhance) -0.04f else 0f
        val temp = (filter.temperature * mix) + adjustments.tempOffset
        val tint = filter.tint * mix
        val shadowLift = filter.shadowsLift * mix
        val hiRoll = (filter.highlightsRoll * mix) + if (moonEnhance) 0.28f else 0f
        val tealOrange = filter.tealOrange * mix
        val gray = filter.grayscale * mix
        val vignette = (filter.vignette * mix + adjustments.vignetteOffset).coerceIn(0f, 0.9f)
        val grain = (filter.grain * mix + adjustments.grainOffset).coerceIn(0f, 0.4f)
        val sharpenAmt = (filter.sharpness * mix + adjustments.sharpnessOffset + extraSharpen +
            if (moonEnhance) 0.52f else 0f).coerceIn(0f, 1.35f)

        val halfW = w * 0.5f
        val halfH = h * 0.5f
        val invMaxDist = 1f / sqrt(halfW * halfW + halfH * halfH).coerceAtLeast(1f)

        // Pass 1: Color Grading & Tone Curve
        val graded = IntArray(count)
        var seed = 0x517CC1B7
        for (y in 0 until h) {
            val dy = (y - halfH) * invMaxDist
            val dy2 = dy * dy
            val rowOff = y * w
            for (x in 0 until w) {
                val idx = rowOff + x
                val p = pixels[idx]
                var r = ((p ushr 16) and 0xFF) / 255f
                var g = ((p ushr 8) and 0xFF) / 255f
                var b = (p and 0xFF) / 255f

                // Exposure/brightness offset
                r = (r + bright).coerceIn(0f, 1f)
                g = (g + bright).coerceIn(0f, 1f)
                b = (b + bright).coerceIn(0f, 1f)

                // White balance temperature & tint
                r += temp * 0.11f + tint * 0.04f
                g -= tint * 0.05f
                b -= temp * 0.11f - tint * 0.04f

                // Moon sky crush: remove dim grey haze around lunar disk
                if (moonEnhance) {
                    val l = 0.299f * r + 0.587f * g + 0.114f * b
                    if (l < 0.14f) {
                        val k = (l / 0.14f)
                        val crush = k * k
                        r *= crush
                        g *= crush
                        b *= crush
                    }
                }

                // Highlight roll-off (soft Leica-style shoulder)
                if (hiRoll > 0.001f) {
                    r = r - hiRoll * max(0f, r - 0.65f) * 0.85f
                    g = g - hiRoll * max(0f, g - 0.65f) * 0.85f
                    b = b - hiRoll * max(0f, b - 0.65f) * 0.85f
                }

                // Contrast around mid-gray
                r = (r - 0.5f) * contrast + 0.5f
                g = (g - 0.5f) * contrast + 0.5f
                b = (b - 0.5f) * contrast + 0.5f

                // Shadow lift (filmic matte blacks)
                if (shadowLift > 0.001f) {
                    r += shadowLift * (1f - r) * 0.5f
                    g += shadowLift * (1f - g) * 0.5f
                    b += shadowLift * (1f - b) * 0.5f
                }

                // Teal/Orange split toning
                val lum = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)
                if (tealOrange > 0.001f) {
                    val sAmt = (1f - lum) * tealOrange * 0.10f
                    val hAmt = lum * tealOrange * 0.09f
                    r += hAmt - sAmt * 0.6f
                    g += hAmt * 0.2f + sAmt * 0.2f
                    b += sAmt - hAmt * 0.5f
                }

                // Saturation & B&W mix
                r = lum + (r - lum) * sat
                g = lum + (g - lum) * sat
                b = lum + (b - lum) * sat
                if (gray > 0.001f) {
                    r = r * (1f - gray) + lum * gray
                    g = g * (1f - gray) + lum * gray
                    b = b * (1f - gray) + lum * gray
                }

                // Vignette
                if (vignette > 0.001f) {
                    val dx = (x - halfW) * invMaxDist
                    val dist2 = dx * dx + dy2
                    val vFactor = (1f - vignette * dist2 * 1.15f).coerceIn(0.25f, 1f)
                    r *= vFactor
                    g *= vFactor
                    b *= vFactor
                }

                // Organic film grain (fast xorshift)
                if (grain > 0.001f) {
                    seed = seed xor (seed shl 13)
                    seed = seed xor (seed ushr 17)
                    seed = seed xor (seed shl 5)
                    val n = ((seed and 0xFF) / 255f - 0.5f) * grain * 0.22f
                    r += n
                    g += n
                    b += n
                }

                val ri = (r * 255f).roundToInt().coerceIn(0, 255)
                val gi = (g * 255f).roundToInt().coerceIn(0, 255)
                val bi = (b * 255f).roundToInt().coerceIn(0, 255)
                graded[idx] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
        }

        // Pass 2: Edge-Aware Contrast-Adaptive Sharpening (CAS)
        val outPixels = if (sharpenAmt > 0.05f && w > 4 && h > 4) {
            val strength = sharpenAmt * 0.42f
            val sharp = graded.copyOf()
            for (y in 1 until h - 1) {
                val off = y * w
                for (x in 1 until w - 1) {
                    val i = off + x
                    val c = graded[i]
                    val n = graded[i - w]
                    val s = graded[i + w]
                    val l = graded[i - 1]
                    val ri = graded[i + 1]

                    val cr = (c ushr 16) and 0xFF
                    val cg = (c ushr 8) and 0xFF
                    val cb = c and 0xFF

                    val avgR = (((n ushr 16) and 0xFF) + ((s ushr 16) and 0xFF) + ((l ushr 16) and 0xFF) + ((ri ushr 16) and 0xFF)) * 0.25f
                    val avgG = (((n ushr 8) and 0xFF) + ((s ushr 8) and 0xFF) + ((l ushr 8) and 0xFF) + ((ri ushr 8) and 0xFF)) * 0.25f
                    val avgB = ((n and 0xFF) + (s and 0xFF) + (l and 0xFF) + (ri and 0xFF)) * 0.25f

                    val dR = cr - avgR
                    val dG = cg - avgG
                    val dB = cb - avgB
                    val edgeMag = abs(dR) + abs(dG) + abs(dB)
                    // Threshold suppresses sharpening flat sensor noise while sharpening crisp details & craters
                    if (edgeMag > 9f) {
                        val outR = (cr + dR * strength).roundToInt().coerceIn(0, 255)
                        val outG = (cg + dG * strength).roundToInt().coerceIn(0, 255)
                        val outB = (cb + dB * strength).roundToInt().coerceIn(0, 255)
                        sharp[i] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
                    }
                }
            }
            sharp
        } else {
            graded
        }

        return Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun addOpticalWatermark(src: Bitmap, metadataLine: String): Bitmap {
        val footerHeight = (src.height * 0.068f).roundToInt().coerceIn(72, 220)
        val out = Bitmap.createBitmap(src.width, src.height + footerHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.parseColor("#0B0D10"))
        canvas.drawBitmap(src, 0f, 0f, null)

        val paddingX = src.width * 0.045f
        val centerY = src.height + footerHeight * 0.52f

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = footerHeight * 0.31f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5A623")
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B3B6C0")
            textSize = footerHeight * 0.23f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }

        val dotRadius = footerHeight * 0.085f
        canvas.drawCircle(paddingX + dotRadius, centerY - footerHeight * 0.05f, dotRadius, dotPaint)
        canvas.drawText(
            "OPTICA PRO",
            paddingX + dotRadius * 3.1f,
            centerY + brandPaint.textSize * 0.22f,
            brandPaint
        )
        canvas.drawText(
            metadataLine,
            src.width - paddingX,
            centerY + metaPaint.textSize * 0.22f,
            metaPaint
        )
        return out
    }
}
