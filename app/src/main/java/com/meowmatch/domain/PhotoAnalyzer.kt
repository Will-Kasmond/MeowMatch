package com.meowmatch.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import com.meowmatch.data.GarmentColor
import com.meowmatch.data.Undertone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

data class GarmentColorReport(
    val primaryColor: GarmentColor,
    val candidateColors: List<GarmentColor>,
    val foregroundBounds: RectF,
    val colorConfidence: Float,
)

/**
 * On-device image utilities for garment photo import, EXIF-aware downsampled loading,
 * illumination-compensated perceptual CIELAB garment colour segmentation, bounding-box cropping,
 * and skin undertone estimation.
 */
object PhotoAnalyzer {

    private data class LabColor(val l: Double, val a: Double, val b: Double) {
        val chroma: Double get() = hypot(a, b)
        val hueDeg: Double
            get() {
                val deg = Math.toDegrees(atan2(b, a))
                return if (deg < 0.0) deg + 360.0 else deg
            }
    }

    private val paletteLab: Map<GarmentColor, LabColor> by lazy {
        GarmentColor.entries.associateWith { gc ->
            val r = ((gc.argb shr 16) and 0xFF).toInt()
            val g = ((gc.argb shr 8) and 0xFF).toInt()
            val b = (gc.argb and 0xFF).toInt()
            rgbToLab(r, g, b)
        }
    }

    suspend fun copyUriToFile(context: Context, uri: Uri, dest: File): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } != null && dest.length() > 0L
            }.getOrDefault(false)
        }

    suspend fun loadDownsampledBitmap(path: String, maxDimension: Int = 720): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (!file.exists()) return@runCatching null

                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / sample > maxDimension) {
                    sample *= 2
                }

                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val raw = BitmapFactory.decodeFile(path, decodeOpts) ?: return@runCatching null
                applyExifRotation(path, raw)
            }.getOrNull()
        }

    private fun applyExifRotation(path: String, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                .also { if (it !== bitmap) bitmap.recycle() }
        }.getOrDefault(bitmap)
    }

    /**
     * Crops [bitmap] to a normalized [0f..1f] bounding box with soft padding so downstream
     * ML Kit classifiers and Gemini vision focus strictly on the scanned garment rather than
     * surrounding room/bed/desk clutter. Returns a newly allocated bitmap (caller owns lifecycle).
     */
    fun cropToNormalizedBounds(
        bitmap: Bitmap,
        normBounds: RectF,
        paddingFraction: Float = 0.06f,
    ): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val padX = (normBounds.width() * paddingFraction).coerceAtLeast(0.02f)
        val padY = (normBounds.height() * paddingFraction).coerceAtLeast(0.02f)
        val left = ((normBounds.left - padX).coerceIn(0f, 0.92f) * w).toInt()
        val top = ((normBounds.top - padY).coerceIn(0f, 0.92f) * h).toInt()
        val right = ((normBounds.right + padX).coerceIn(0.08f, 1f) * w).toInt()
        val bottom = ((normBounds.bottom + padY).coerceIn(0.08f, 1f) * h).toInt()
        val cropW = (right - left).coerceIn(1, w - left)
        val cropH = (bottom - top).coerceIn(1, h - top)
        return runCatching {
            Bitmap.createBitmap(bitmap, left, top, cropW, cropH)
        }.getOrElse {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
    }

    /**
     * Identifies the dominant [GarmentColor] from a saved image path.
     */
    suspend fun detectGarmentColor(path: String): GarmentColor =
        analyzeGarmentColorsFromPath(path, null).primaryColor

    suspend fun analyzeGarmentColorsFromPath(
        path: String,
        objectBoundsNormalized: RectF? = null,
    ): GarmentColorReport = withContext(Dispatchers.IO) {
        val bmp = loadDownsampledBitmap(path, maxDimension = 320)
            ?: return@withContext GarmentColorReport(
                primaryColor = GarmentColor.OAT,
                candidateColors = listOf(GarmentColor.OAT, GarmentColor.CREAM),
                foregroundBounds = RectF(0.18f, 0.16f, 0.82f, 0.84f),
                colorConfidence = 0.5f,
            )
        try {
            analyzeGarmentColors(bmp, objectBoundsNormalized)
        } finally {
            bmp.recycle()
        }
    }

    /**
     * Performs illumination white-balance correction, background border modelling in CIELAB space,
     * foreground garment pixel isolation (constrained to [objectBoundsNormalized] when available),
     * and perceptual ΔE ranking across the 17 wardrobe colours.
     */
    fun analyzeGarmentColors(
        bmp: Bitmap,
        objectBoundsNormalized: RectF? = null,
    ): GarmentColorReport {
        val w = bmp.width
        val h = bmp.height
        val defaultRect = RectF(0.16f, 0.14f, 0.84f, 0.86f)
        if (w < 12 || h < 12) {
            return GarmentColorReport(
                primaryColor = GarmentColor.OAT,
                candidateColors = listOf(GarmentColor.OAT),
                foregroundBounds = objectBoundsNormalized ?: defaultRect,
                colorConfidence = 0.5f,
            )
        }

        val stepX = (w / 44).coerceAtLeast(1)
        val stepY = (h / 44).coerceAtLeast(1)

        // 1. Sample outer perimeter ring to model background & ambient light cast
        val bgLabSamples = ArrayList<LabColor>(160)
        var wbR = 0.0
        var wbG = 0.0
        var wbB = 0.0
        var wbCount = 0

        for (y in 0 until h step stepY) {
            for (x in 0 until w step stepX) {
                val fx = x.toFloat() / w
                val fy = y.toFloat() / h
                val isOuterRing = fx < 0.09f || fx > 0.91f || fy < 0.09f || fy > 0.91f
                val isOutsideBox = objectBoundsNormalized != null &&
                    (fx < objectBoundsNormalized.left - 0.03f ||
                        fx > objectBoundsNormalized.right + 0.03f ||
                        fy < objectBoundsNormalized.top - 0.03f ||
                        fy > objectBoundsNormalized.bottom + 0.03f)

                if (isOuterRing || isOutsideBox) {
                    val px = bmp.getPixel(x, y)
                    val r = Color.red(px)
                    val g = Color.green(px)
                    val b = Color.blue(px)
                    if (isOuterRing) {
                        bgLabSamples += rgbToLab(r, g, b)
                    }
                    // Low-saturation mid-to-bright pixels give reliable ambient illuminant cues
                    val maxC = max(r, max(g, b))
                    val minC = min(r, min(g, b))
                    if (maxC in 95..248 && (maxC - minC) < 42) {
                        wbR += r
                        wbG += g
                        wbB += b
                        wbCount++
                    }
                }
            }
        }

        // Mild von-Kries white-balance gains (clamped so saturated garments stay true)
        var gainR = 1.0
        var gainG = 1.0
        var gainB = 1.0
        if (wbCount >= 10) {
            val avgR = wbR / wbCount
            val avgG = wbG / wbCount
            val avgB = wbB / wbCount
            val lum = (avgR + avgG + avgB) / 3.0
            if (lum > 40.0) {
                // Blend 55% towards neutral illuminant to remove indoor warm yellow / cool LED cast
                gainR = (1.0 + 0.55 * ((lum / avgR.coerceAtLeast(1.0)) - 1.0)).coerceIn(0.84, 1.18)
                gainG = (1.0 + 0.55 * ((lum / avgG.coerceAtLeast(1.0)) - 1.0)).coerceIn(0.88, 1.14)
                gainB = (1.0 + 0.55 * ((lum / avgB.coerceAtLeast(1.0)) - 1.0)).coerceIn(0.84, 1.22)
            }
        }

        // Re-compute representative background Lab anchors with white-balance applied
        val bgCentroids = buildBackgroundCentroids(bmp, stepX * 2, stepY * 2, gainR, gainG, gainB)

        // 2. Scan inside target region (ML Kit object box if detected, else central framing area)
        val roi = objectBoundsNormalized?.let { box ->
            RectF(
                box.left.coerceIn(0.03f, 0.85f),
                box.top.coerceIn(0.03f, 0.85f),
                box.right.coerceIn(0.15f, 0.97f),
                box.bottom.coerceIn(0.15f, 0.97f),
            )
        } ?: defaultRect

        val xStart = (roi.left * w).toInt().coerceIn(0, w - 2)
        val xEnd = (roi.right * w).toInt().coerceIn(xStart + 1, w)
        val yStart = (roi.top * h).toInt().coerceIn(0, h - 2)
        val yEnd = (roi.bottom * h).toInt().coerceIn(yStart + 1, h)
        val roiCx = (xStart + xEnd) * 0.5f
        val roiCy = (yStart + yEnd) * 0.5f
        val roiHalfW = ((xEnd - xStart) * 0.5f).coerceAtLeast(1f)
        val roiHalfH = ((yEnd - yStart) * 0.5f).coerceAtLeast(1f)

        val votes = DoubleArray(GarmentColor.entries.size)
        var fgMinX = w
        var fgMaxX = 0
        var fgMinY = h
        var fgMaxY = 0
        var fgPixelCount = 0

        for (y in yStart until yEnd step stepY) {
            for (x in xStart until xEnd step stepX) {
                val px = bmp.getPixel(x, y)
                val r = (Color.red(px) * gainR).toInt().coerceIn(0, 255)
                val g = (Color.green(px) * gainG).toInt().coerceIn(0, 255)
                val b = (Color.blue(px) * gainB).toInt().coerceIn(0, 255)
                val lab = rgbToLab(r, g, b)

                val minBgDist = bgCentroids.minOfOrNull { deltaE(lab, it) } ?: 30.0

                // Spatial center Gaussian prior: garment core sits near center of ROI
                val nx = (x - roiCx) / roiHalfW
                val ny = (y - roiCy) / roiHalfH
                val radial2 = nx * nx + ny * ny
                val centerPrior = (1.25 - 0.55 * radial2).coerceIn(0.30, 1.25)

                val isLikelyForeground = minBgDist > 13.5 || (radial2 < 0.32f && minBgDist > 8.5)
                if (isLikelyForeground) {
                    if (x < fgMinX) fgMinX = x
                    if (x > fgMaxX) fgMaxX = x
                    if (y < fgMinY) fgMinY = y
                    if (y > fgMaxY) fgMaxY = y
                    fgPixelCount++
                }

                // Discount background-bleed pixels (wall/bed visible around sleeves or legs)
                val bgWeight = when {
                    minBgDist > 24.0 -> 3.0
                    minBgDist > 14.0 -> 2.1
                    minBgDist > 8.5 -> 0.65
                    else -> 0.12
                }

                // Softly down-weight blown specular reflection spikes & deep fold shadows
                val exposureWeight = when {
                    lab.l > 97.5 && lab.chroma < 3.0 -> 0.55
                    lab.l < 6.0 -> 0.65
                    else -> 1.0
                }

                val weight = bgWeight * centerPrior * exposureWeight
                val matched = nearestPerceptualGarmentColor(lab)
                votes[matched.ordinal] += weight
            }
        }

        val totalVote = votes.sum().coerceAtLeast(1e-6)
        val rankedIndices = votes.indices.sortedByDescending { votes[it] }
        val primary = GarmentColor.entries[rankedIndices[0]]
        val candidates = rankedIndices
            .filter { idx -> idx == rankedIndices[0] || (votes[idx] / totalVote) >= 0.13 }
            .take(3)
            .map { GarmentColor.entries[it] }

        val detectedBounds = if (fgPixelCount >= 18 && fgMaxX > fgMinX + 8 && fgMaxY > fgMinY + 8) {
            RectF(
                (fgMinX.toFloat() / w).coerceIn(0f, 0.9f),
                (fgMinY.toFloat() / h).coerceIn(0f, 0.9f),
                (fgMaxX.toFloat() / w).coerceIn(0.1f, 1f),
                (fgMaxY.toFloat() / h).coerceIn(0.1f, 1f),
            )
        } else {
            roi
        }

        val topShare = (votes[rankedIndices[0]] / totalVote).toFloat()
        val secondShare = if (rankedIndices.size > 1) (votes[rankedIndices[1]] / totalVote).toFloat() else 0f
        val conf = (0.52f + (topShare - secondShare * 0.35f) * 0.62f).coerceIn(0.45f, 0.97f)

        return GarmentColorReport(
            primaryColor = primary,
            candidateColors = candidates,
            foregroundBounds = detectedBounds,
            colorConfidence = conf,
        )
    }

    private fun buildBackgroundCentroids(
        bmp: Bitmap,
        stepX: Int,
        stepY: Int,
        gainR: Double,
        gainG: Double,
        gainB: Double,
    ): List<LabColor> {
        val w = bmp.width
        val h = bmp.height
        val sx = stepX.coerceAtLeast(1)
        val sy = stepY.coerceAtLeast(1)
        // Collect 4 edge-quadrant averages so two-tone backgrounds (e.g. table + wall) are both modelled
        val sums = Array(4) { DoubleArray(4) } // [L, a, b, count]
        for (y in 0 until h step sy) {
            for (x in 0 until w step sx) {
                val onBorder = x < w * 0.09 || x > w * 0.91 || y < h * 0.09 || y > h * 0.91
                if (!onBorder) continue
                val px = bmp.getPixel(x, y)
                val r = (Color.red(px) * gainR).toInt().coerceIn(0, 255)
                val g = (Color.green(px) * gainG).toInt().coerceIn(0, 255)
                val b = (Color.blue(px) * gainB).toInt().coerceIn(0, 255)
                val lab = rgbToLab(r, g, b)
                val q = (if (y < h / 2) 0 else 2) + (if (x < w / 2) 0 else 1)
                sums[q][0] += lab.l
                sums[q][1] += lab.a
                sums[q][2] += lab.b
                sums[q][3] += 1.0
            }
        }
        return sums.mapNotNull { q ->
            if (q[3] > 0.0) LabColor(q[0] / q[3], q[1] / q[3], q[2] / q[3]) else null
        }
    }

    private fun nearestPerceptualGarmentColor(pixelLab: LabColor): GarmentColor {
        // Disambiguate true white / grey / black neutrals vs warm creams & dark navies/browns
        if (pixelLab.chroma < 5.5) {
            return when {
                pixelLab.l >= 84.0 -> GarmentColor.WHITE
                pixelLab.l >= 50.0 -> GarmentColor.GREY
                pixelLab.l >= 25.0 -> GarmentColor.CHARCOAL
                else -> GarmentColor.BLACK
            }
        }
        if (pixelLab.l >= 86.0 && pixelLab.chroma < 12.5 && pixelLab.b > 3.5) {
            return GarmentColor.CREAM
        }

        return GarmentColor.entries.minBy { gc ->
            val ref = paletteLab.getValue(gc)
            val dl = (pixelLab.l - ref.l) * 0.88 // Slight lightness tolerance for fabric folds/shadows
            val da = pixelLab.a - ref.a
            val db = pixelLab.b - ref.b
            var dist = sqrt(dl * dl + da * da + db * db)

            // Prevent chromatic fabrics (denim blue, olive, pink, navy) from collapsing into grey/charcoal
            if (gc in listOf(GarmentColor.WHITE, GarmentColor.GREY, GarmentColor.CHARCOAL, GarmentColor.BLACK) &&
                pixelLab.chroma > 11.5
            ) {
                dist += (pixelLab.chroma - 10.0) * 0.65
            }
            dist
        }
    }

    private fun deltaE(c1: LabColor, c2: LabColor): Double {
        val dl = c1.l - c2.l
        val da = c1.a - c2.a
        val db = c1.b - c2.b
        return sqrt(dl * dl + da * da + db * db)
    }

    private fun rgbToLab(r: Int, g: Int, b: Int): LabColor {
        fun pivotRgb(c: Int): Double {
            val v = c / 255.0
            return if (v > 0.04045) ((v + 0.055) / 1.055).pow(2.4) else v / 12.92
        }
        val rl = pivotRgb(r)
        val gl = pivotRgb(g)
        val bl = pivotRgb(b)

        // sRGB D65 -> XYZ normalized by D65 white point
        val x = (rl * 0.4124564 + gl * 0.3575761 + bl * 0.1804375) / 0.95047
        val y = (rl * 0.2126729 + gl * 0.7151522 + bl * 0.0721750) / 1.00000
        val z = (rl * 0.0193339 + gl * 0.1191920 + bl * 0.9503041) / 1.08883

        fun pivotXyz(t: Double): Double =
            if (t > 0.008856) cbrt(t) else (7.787 * t) + (16.0 / 116.0)

        val fx = pivotXyz(x)
        val fy = pivotXyz(y)
        val fz = pivotXyz(z)

        return LabColor(
            l = (116.0 * fy - 16.0).coerceIn(0.0, 100.0),
            a = 500.0 * (fx - fy),
            b = 200.0 * (fy - fz),
        )
    }

    /**
     * Estimates skin [Undertone] from a wrist/forearm/face photo in natural light.
     */
    suspend fun detectSkinUndertone(context: Context, uri: Uri): Undertone =
        withContext(Dispatchers.IO) {
            val tmp = File(context.cacheDir, "undertone_probe.jpg")
            if (!copyUriToFile(context, uri, tmp)) return@withContext Undertone.NEUTRAL
            val bmp = loadDownsampledBitmap(tmp.absolutePath, maxDimension = 200)
            tmp.delete()
            if (bmp == null) return@withContext Undertone.NEUTRAL
            try {
                val w = bmp.width
                val h = bmp.height
                var rSum = 0.0
                var gSum = 0.0
                var bSum = 0.0
                var count = 0
                val step = (max(w, h) / 18).coerceAtLeast(1)
                for (y in (h / 4) until (h * 3 / 4) step step) {
                    for (x in (w / 4) until (w * 3 / 4) step step) {
                        val px = bmp.getPixel(x, y)
                        val r = Color.red(px)
                        val g = Color.green(px)
                        val b = Color.blue(px)
                        if (r in 45..245 && g in 30..235 && b in 20..230) {
                            rSum += r
                            gSum += g
                            bSum += b
                            count++
                        }
                    }
                }
                if (count == 0) return@withContext Undertone.NEUTRAL
                val rAvg = rSum / count
                val gAvg = gSum / count
                val bAvg = bSum / count
                val yellowBias = (gAvg - bAvg) - (rAvg - gAvg) * 0.35
                when {
                    yellowBias > 12.0 -> Undertone.WARM
                    yellowBias < 2.0 || abs(rAvg - bAvg) < 22.0 -> Undertone.COOL
                    else -> Undertone.NEUTRAL
                }
            } finally {
                bmp.recycle()
            }
        }
}
