package com.meowmatch.domain

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.util.Size
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.mlkit.vision.MlKitAnalyzer
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabel
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.objects.DetectedObject
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.google.mlkit.vision.objects.defaults.PredefinedCategory
import com.meowmatch.data.Category
import com.meowmatch.data.GarmentColor
import com.meowmatch.data.Occasion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.Closeable
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.math.roundToInt

@Serializable
data class GarmentSuggestion(
    val name: String,
    val category: Category,
    val occasions: Set<Occasion>,
    val confidence: Int,
)

data class LiveScanTelemetry(
    val detectedName: String? = null,
    val category: Category? = null,
    val confidence: Int = 0,
    val boundingBoxNormalized: RectF? = null,
    val needsMoveCloser: Boolean = false,
)

data class LocalVisionResult(
    val primaryName: String,
    val primaryCategory: Category,
    val colorReport: GarmentColorReport,
    val occasions: Set<Occasion>,
    val confidence: Int,
    val rawLabels: List<String>,
    val alternatives: List<GarmentSuggestion>,
    val stylingNote: String,
    val croppedBitmap: Bitmap?,
)

/**
 * Bundled on-device ML Kit Fashion Vision pipeline combining:
 * 1. **Object Detection** (`PredefinedCategory.FASHION_GOOD` + tight object bounding box isolation)
 * 2. **Two-Pass Image Labeling** (full frame + cropped garment region across 90+ fashion & fabric labels)
 * 3. **Real-time CameraX `MlKitAnalyzer` Streaming Session** for live viewfinder garment lock-on.
 *
 * Works 100% offline with zero cloud setup and also grounds Gemini cloud prompts with verified
 * pixel-level bounding boxes, detected garment labels, and CIELAB colour telemetry.
 */
object GarmentVisionAnalyzer {

    private data class GarmentArchetype(
        val keywords: List<String>,
        val category: Category,
        val displayNoun: String,
        val occasions: Set<Occasion>,
        val weightBoost: Float = 1.0f,
    )

    private val fashionArchetypes: List<GarmentArchetype> = listOf(
        // --- SHOES ---
        GarmentArchetype(listOf("sneaker", "running shoe", "tennis shoe", "athletic shoe", "trainer", "walking shoe", "skate shoe"), Category.SHOES, "Low-Top Sneakers", setOf(Occasion.CASUAL, Occasion.SPORT), 1.35f),
        GarmentArchetype(listOf("boot", "combat boot", "chelsea boot", "ankle boot", "snow boot"), Category.SHOES, "Leather Ankle Boots", setOf(Occasion.CASUAL, Occasion.WORK), 1.35f),
        GarmentArchetype(listOf("high heels", "stiletto", "court shoe", "pump", "bridal shoe"), Category.SHOES, "Sculpted Heel Pumps", setOf(Occasion.EVENT, Occasion.WORK), 1.35f),
        GarmentArchetype(listOf("sandal", "flip-flops", "slide", "espadrille", "wedge"), Category.SHOES, "Strappy Sandals", setOf(Occasion.CASUAL, Occasion.EVENT), 1.30f),
        GarmentArchetype(listOf("loafer", "oxford shoe", "dress shoe", "brogue", "moccasin", "flat shoe"), Category.SHOES, "Polished Loafers", setOf(Occasion.WORK, Occasion.EVENT), 1.35f),
        GarmentArchetype(listOf("shoe", "footwear", "slipper", "outdoor shoe"), Category.SHOES, "Everyday Footwear", setOf(Occasion.CASUAL, Occasion.WORK), 1.10f),

        // --- LAYERS / OUTERWEAR ---
        GarmentArchetype(listOf("blazer", "suit jacket", "sport coat", "tuxedo", "suit"), Category.LAYERS, "Tailored Blazer", setOf(Occasion.WORK, Occasion.EVENT), 1.35f),
        GarmentArchetype(listOf("trench coat", "overcoat", "peacoat", "raincoat", "coat", "parka"), Category.LAYERS, "Structured Long Coat", setOf(Occasion.WORK, Occasion.CASUAL), 1.32f),
        GarmentArchetype(listOf("leather jacket", "biker", "bomber"), Category.LAYERS, "Moto Jacket", setOf(Occasion.CASUAL, Occasion.EVENT), 1.35f),
        GarmentArchetype(listOf("denim jacket", "jean jacket"), Category.LAYERS, "Classic Denim Jacket", setOf(Occasion.CASUAL), 1.38f),
        GarmentArchetype(listOf("cardigan"), Category.LAYERS, "Soft Knit Cardigan", setOf(Occasion.WORK, Occasion.CASUAL), 1.35f),
        GarmentArchetype(listOf("hoodie", "hood"), Category.LAYERS, "Relaxed Fleece Hoodie", setOf(Occasion.CASUAL, Occasion.SPORT), 1.28f),
        GarmentArchetype(listOf("windbreaker", "track jacket", "fleece"), Category.LAYERS, "Lightweight Zip Jacket", setOf(Occasion.SPORT, Occasion.CASUAL), 1.28f),
        GarmentArchetype(listOf("jacket", "outerwear", "waistcoat", "vest", "gilet"), Category.LAYERS, "Utility Overshirt Jacket", setOf(Occasion.CASUAL, Occasion.WORK), 1.18f),

        // --- DRESSES ---
        GarmentArchetype(listOf("gown", "evening dress", "cocktail dress", "bridal", "formal wear"), Category.DRESSES, "Draped Evening Dress", setOf(Occasion.EVENT), 1.38f),
        GarmentArchetype(listOf("sundress", "day dress", "shift dress", "wrap dress", "slip dress"), Category.DRESSES, "Breezy Midi Dress", setOf(Occasion.CASUAL, Occasion.EVENT), 1.35f),
        GarmentArchetype(listOf("dress", "one-piece garment", "jumpsuit", "romper"), Category.DRESSES, "Tailored Midi Dress", setOf(Occasion.CASUAL, Occasion.EVENT), 1.24f),

        // --- BOTTOMS ---
        GarmentArchetype(listOf("jeans", "denim"), Category.BOTTOMS, "Straight Denim Jeans", setOf(Occasion.CASUAL), 1.35f),
        GarmentArchetype(listOf("miniskirt", "pleated skirt", "pencil skirt", "a-line skirt", "skirt"), Category.BOTTOMS, "Pleated Midi Skirt", setOf(Occasion.CASUAL, Occasion.WORK, Occasion.EVENT), 1.36f),
        GarmentArchetype(listOf("shorts", "trunks", "active shorts", "bermuda", "board short"), Category.BOTTOMS, "Relaxed Tailored Shorts", setOf(Occasion.CASUAL, Occasion.SPORT), 1.34f),
        GarmentArchetype(listOf("sweatpants", "leggings", "tights", "active pants", "joggers", "track pants"), Category.BOTTOMS, "Tapered Lounge Joggers", setOf(Occasion.SPORT, Occasion.CASUAL), 1.32f),
        GarmentArchetype(listOf("trousers", "pants", "chinos", "slacks", "cargo pants", "khakis"), Category.BOTTOMS, "Tailored Wide Trousers", setOf(Occasion.WORK, Occasion.CASUAL), 1.26f),

        // --- TOPS ---
        GarmentArchetype(listOf("t-shirt", "tee", "undershirt", "sleeveless shirt", "tank top", "camisole", "crop top"), Category.TOPS, "Crisp Cotton Tee", setOf(Occasion.CASUAL), 1.30f),
        GarmentArchetype(listOf("jersey", "sportswear", "active shirt", "activewear"), Category.TOPS, "Breathable Sport Top", setOf(Occasion.SPORT, Occasion.CASUAL), 1.26f),
        GarmentArchetype(listOf("polo shirt", "polo"), Category.TOPS, "Knit Collar Polo", setOf(Occasion.CASUAL, Occasion.WORK), 1.34f),
        GarmentArchetype(listOf("dress shirt", "button-down", "oxford", "collared shirt", "collar"), Category.TOPS, "Crisp Button-Down Shirt", setOf(Occasion.WORK, Occasion.CASUAL), 1.28f),
        GarmentArchetype(listOf("blouse", "silk", "chiffon", "tunic"), Category.TOPS, "Draped Poplin Blouse", setOf(Occasion.WORK, Occasion.EVENT), 1.30f),
        GarmentArchetype(listOf("sweater", "pullover", "knitwear", "turtleneck", "sweatshirt", "jumper", "wool"), Category.TOPS, "Textured Crewneck Knit", setOf(Occasion.CASUAL, Occasion.WORK), 1.28f),
        GarmentArchetype(listOf("shirt", "top", "sleeve", "long-sleeved"), Category.TOPS, "Relaxed Everyday Top", setOf(Occasion.CASUAL, Occasion.WORK), 1.08f),
    )

    private val fabricTextureModifiers: List<Pair<String, String>> = listOf(
        "linen" to "Linen",
        "silk" to "Silk",
        "satin" to "Satin",
        "velvet" to "Velvet",
        "leather" to "Leather",
        "denim" to "Denim",
        "wool" to "Wool",
        "knit" to "Knit",
        "plaid" to "Plaid",
        "tartan" to "Plaid",
        "striped" to "Striped",
        "floral" to "Floral",
    )

    private val nonSpecificLabels = setOf(
        "clothing", "apparel", "fashion", "textile", "fabric", "garment", "product",
        "pattern", "design", "material", "pocket", "button", "zipper", "neck", "waist",
    )

    /**
     * Live CameraX session wrapper around [MlKitAnalyzer] that provides real-time object lock-on
     * bounding boxes and live garment classification on the viewfinder.
     */
    class LiveCameraAnalyzerSession(
        executor: Executor,
        private val isFrontCameraProvider: () -> Boolean,
        private val categoryHintProvider: () -> Category?,
        private val onTelemetry: (LiveScanTelemetry) -> Unit,
    ) : ImageAnalysis.Analyzer, Closeable {

        private val objectDetector: ObjectDetector = ObjectDetection.getClient(
            ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
                .enableClassification()
                .build()
        )

        private val imageLabeler: ImageLabeler = ImageLabeling.getClient(
            ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.38f)
                .build()
        )

        private val rotatedWidth = AtomicInteger(480)
        private val rotatedHeight = AtomicInteger(640)

        private val delegate = MlKitAnalyzer(
            listOf(objectDetector, imageLabeler),
            ImageAnalysis.COORDINATE_SYSTEM_ORIGINAL,
            executor,
        ) { result ->
            val objects = result.getValue(objectDetector).orEmpty()
            val labels = result.getValue(imageLabeler).orEmpty()
            val frameW = rotatedWidth.get().coerceAtLeast(1)
            val frameH = rotatedHeight.get().coerceAtLeast(1)
            val mirrored = isFrontCameraProvider()
            val hint = categoryHintProvider()

            val primaryBox = selectBestObjectRect(objects, frameW, frameH)?.let { rect ->
                val leftNorm = (rect.left.toFloat() / frameW).coerceIn(0f, 1f)
                val rightNorm = (rect.right.toFloat() / frameW).coerceIn(0f, 1f)
                val topNorm = (rect.top.toFloat() / frameH).coerceIn(0f, 1f)
                val bottomNorm = (rect.bottom.toFloat() / frameH).coerceIn(0f, 1f)
                if (mirrored) {
                    RectF(1f - rightNorm, topNorm, 1f - leftNorm, bottomNorm)
                } else {
                    RectF(leftNorm, topNorm, rightNorm, bottomNorm)
                }
            }

            val boxArea = primaryBox?.let { it.width() * it.height() } ?: 0f
            val boxRatio = primaryBox?.let {
                if (it.width() > 0.04f) it.height() / it.width() else null
            }

            val ranked = rankGarmentCandidates(
                fullLabels = labels,
                cropLabels = emptyList(),
                boxAspectRatio = boxRatio,
                categoryHint = hint,
            )
            val best = ranked.firstOrNull()
            val hasFashionObject = objects.any { obj ->
                obj.labels.any { it.text == PredefinedCategory.FASHION_GOOD }
            }

            if (best != null && (best.second >= 0.40f || hasFashionObject)) {
                val confPct = (best.second * 100f).roundToInt().coerceIn(52, 98)
                onTelemetry(
                    LiveScanTelemetry(
                        detectedName = best.first.displayNoun,
                        category = hint ?: best.first.category,
                        confidence = confPct,
                        boundingBoxNormalized = primaryBox,
                        needsMoveCloser = primaryBox != null && boxArea < 0.14f,
                    )
                )
            } else {
                onTelemetry(
                    LiveScanTelemetry(
                        detectedName = null,
                        category = hint,
                        confidence = 0,
                        boundingBoxNormalized = primaryBox,
                        needsMoveCloser = primaryBox != null && boxArea < 0.14f,
                    )
                )
            }
        }

        override fun analyze(image: ImageProxy) {
            val rot = image.imageInfo.rotationDegrees
            if (rot == 90 || rot == 270) {
                rotatedWidth.set(image.height)
                rotatedHeight.set(image.width)
            } else {
                rotatedWidth.set(image.width)
                rotatedHeight.set(image.height)
            }
            delegate.analyze(image)
        }

        override fun getDefaultTargetResolution(): Size = delegate.defaultTargetResolution

        override fun getTargetCoordinateSystem(): Int = delegate.targetCoordinateSystem

        override fun updateTransform(matrix: Matrix?) {
            delegate.updateTransform(matrix)
        }

        override fun close() {
            runCatching { objectDetector.close() }
            runCatching { imageLabeler.close() }
        }
    }

    /**
     * Runs high-accuracy two-pass still image analysis on a captured or imported garment photo:
     * 1. Locates the garment bounding box via ML Kit `SINGLE_IMAGE_MODE` Object Detection.
     * 2. Isolates the garment colour palette & foreground mask in CIELAB space via [PhotoAnalyzer].
     * 3. Crops tightly around the garment and runs ML Kit Image Labeling on both full & cropped images.
     * 4. Fuses label evidence, texture cues, aspect ratio, and optional [categoryHint] into a
     *    ranked identification with 1-tap alternative matches.
     *
     * Note: If [LocalVisionResult.croppedBitmap] is non-null, the caller is responsible for recycling it.
     */
    suspend fun analyzeStillPhoto(
        photoPath: String,
        categoryHint: Category? = null,
    ): LocalVisionResult = withContext(Dispatchers.IO) {
        val bitmap = PhotoAnalyzer.loadDownsampledBitmap(photoPath, maxDimension = 896)
        if (bitmap == null) {
            val fallbackColor = PhotoAnalyzer.analyzeGarmentColorsFromPath(photoPath)
            return@withContext LocalVisionResult(
                primaryName = buildNamedPiece(fallbackColor.primaryColor, null, "Everyday Top"),
                primaryCategory = categoryHint ?: Category.TOPS,
                colorReport = fallbackColor,
                occasions = setOf(Occasion.CASUAL),
                confidence = 58,
                rawLabels = emptyList(),
                alternatives = emptyList(),
                stylingNote = buildStylingNote(categoryHint ?: Category.TOPS, fallbackColor.primaryColor),
                croppedBitmap = null,
            )
        }

        val singleObjectDetector = ObjectDetection.getClient(
            ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
                .enableClassification()
                .build()
        )
        val stillLabeler = ImageLabeling.getClient(
            ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.32f)
                .build()
        )

        try {
            val fullInput = InputImage.fromBitmap(bitmap, 0)
            val detectedObjects = singleObjectDetector.process(fullInput).awaitOrNull().orEmpty()
            val fullLabels = stillLabeler.process(fullInput).awaitOrNull().orEmpty()

            val mlObjectRect = selectBestObjectRect(detectedObjects, bitmap.width, bitmap.height)
            val normObjectBounds = mlObjectRect?.let { r ->
                RectF(
                    (r.left.toFloat() / bitmap.width).coerceIn(0f, 0.92f),
                    (r.top.toFloat() / bitmap.height).coerceIn(0f, 0.92f),
                    (r.right.toFloat() / bitmap.width).coerceIn(0.08f, 1f),
                    (r.bottom.toFloat() / bitmap.height).coerceIn(0.08f, 1f),
                )
            }

            // Perceptual CIELAB colour analysis constrained to the detected garment box
            val colorReport = PhotoAnalyzer.analyzeGarmentColors(bitmap, normObjectBounds)
            val effectiveBounds = normObjectBounds ?: colorReport.foregroundBounds

            // Second-pass tight crop classification removes distracting bedroom/desk background
            val cropped = PhotoAnalyzer.cropToNormalizedBounds(bitmap, effectiveBounds, paddingFraction = 0.06f)
            val cropLabels = stillLabeler.process(InputImage.fromBitmap(cropped, 0)).awaitOrNull().orEmpty()

            val boxPixelW = (effectiveBounds.width() * bitmap.width).coerceAtLeast(1f)
            val boxPixelH = (effectiveBounds.height() * bitmap.height).coerceAtLeast(1f)
            val aspectRatio = boxPixelH / boxPixelW

            val textureTag = detectFabricTextureModifier(fullLabels + cropLabels)
            val ranked = rankGarmentCandidates(
                fullLabels = fullLabels,
                cropLabels = cropLabels,
                boxAspectRatio = aspectRatio,
                categoryHint = categoryHint,
            )

            val primaryColor = colorReport.primaryColor
            val topArchetype = ranked.firstOrNull()
            val resolvedCategory = categoryHint
                ?: topArchetype?.first?.category
                ?: inferCategoryFromAspectRatio(aspectRatio)

            val primaryNoun = if (topArchetype != null && (categoryHint == null || topArchetype.first.category == categoryHint)) {
                topArchetype.first.displayNoun
            } else {
                defaultNounForCategory(resolvedCategory)
            }

            val primaryName = buildNamedPiece(primaryColor, textureTag, primaryNoun)
            val primaryOccasions = topArchetype?.first?.occasions
                ?.takeIf { categoryHint == null || topArchetype.first.category == categoryHint }
                ?: defaultOccasions(resolvedCategory, primaryColor)

            val baseScore = topArchetype?.second ?: 0.56f
            val confidencePct = ((baseScore * 0.72f + colorReport.colorConfidence * 0.28f) * 100f)
                .roundToInt()
                .coerceIn(58, 97)

            // Build up to 3 distinct alternative garment suggestions for 1-tap correction
            val suggestionList = buildAlternativeSuggestions(
                ranked = ranked,
                primaryName = primaryName,
                primaryCategory = resolvedCategory,
                primaryColor = primaryColor,
                textureTag = textureTag,
            )

            val informativeTags = (cropLabels + fullLabels)
                .sortedByDescending { it.confidence }
                .map { it.text.trim() }
                .filter { lbl -> lbl.lowercase(Locale.ROOT) !in nonSpecificLabels }
                .distinctBy { it.lowercase(Locale.ROOT) }
                .take(4)

            return@withContext LocalVisionResult(
                primaryName = primaryName,
                primaryCategory = resolvedCategory,
                colorReport = colorReport,
                occasions = primaryOccasions,
                confidence = confidencePct,
                rawLabels = informativeTags,
                alternatives = suggestionList,
                stylingNote = buildStylingNote(resolvedCategory, primaryColor),
                croppedBitmap = cropped,
            )
        } finally {
            bitmap.recycle()
            runCatching { singleObjectDetector.close() }
            runCatching { stillLabeler.close() }
        }
    }

    private fun selectBestObjectRect(
        objects: List<DetectedObject>,
        frameW: Int,
        frameH: Int,
    ): Rect? {
        if (objects.isEmpty() || frameW <= 0 || frameH <= 0) return null
        val frameArea = (frameW * frameH).toFloat()
        val cx = frameW * 0.5f
        val cy = frameH * 0.5f

        return objects.maxByOrNull { obj ->
            val r = obj.boundingBox
            val areaFrac = ((r.width().coerceAtLeast(1) * r.height().coerceAtLeast(1)) / frameArea)
                .coerceIn(0.01f, 1f)
            val isFashion = obj.labels.any { it.text == PredefinedCategory.FASHION_GOOD }
            val dx = (r.exactCenterX() - cx) / frameW
            val dy = (r.exactCenterY() - cy) / frameH
            val centerBonus = (1f - (dx * dx + dy * dy)).coerceIn(0.2f, 1f)
            // Prefer centrally framed fashion objects covering 12%..92% of the viewfinder
            val sizeScore = if (areaFrac in 0.08f..0.94f) 1.0f else 0.45f
            (if (isFashion) 2.2f else 1.0f) * centerBonus * sizeScore * kotlin.math.sqrt(areaFrac)
        }?.boundingBox
    }

    private fun rankGarmentCandidates(
        fullLabels: List<ImageLabel>,
        cropLabels: List<ImageLabel>,
        boxAspectRatio: Float?,
        categoryHint: Category?,
    ): List<Pair<GarmentArchetype, Float>> {
        // Merge full-frame and tight-crop ML Kit labels (giving tight crop 1.25x weight)
        val mergedScores = HashMap<String, Float>()
        for (lbl in fullLabels) {
            val key = lbl.text.lowercase(Locale.ROOT).trim()
            mergedScores[key] = maxOf(mergedScores[key] ?: 0f, lbl.confidence)
        }
        for (lbl in cropLabels) {
            val key = lbl.text.lowercase(Locale.ROOT).trim()
            val boosted = (lbl.confidence * 1.18f).coerceAtMost(0.99f)
            mergedScores[key] = maxOf(mergedScores[key] ?: 0f, boosted)
        }

        val scored = ArrayList<Pair<GarmentArchetype, Float>>()
        for (arch in fashionArchetypes) {
            var bestMatch = 0f
            var hitCount = 0
            for (kw in arch.keywords) {
                for ((labelText, conf) in mergedScores) {
                    if (labelText == kw ||
                        labelText.contains(kw) ||
                        (kw.length >= 5 && kw.contains(labelText) && labelText !in nonSpecificLabels)
                    ) {
                        val exactBonus = if (labelText == kw) 1.08f else 0.94f
                        bestMatch = maxOf(bestMatch, conf * exactBonus)
                        hitCount++
                    }
                }
            }
            if (bestMatch <= 0f) continue

            var total = bestMatch * arch.weightBoost + (hitCount - 1).coerceAtLeast(0) * 0.04f

            // Geometric aspect-ratio consistency prior (tall dresses/trousers vs wide shoes vs square tops)
            if (boxAspectRatio != null) {
                total *= when (arch.category) {
                    Category.SHOES -> if (boxAspectRatio < 0.92f) 1.12f else if (boxAspectRatio > 1.45f) 0.78f else 1.0f
                    Category.DRESSES -> if (boxAspectRatio > 1.32f) 1.14f else if (boxAspectRatio < 0.85f) 0.76f else 1.0f
                    Category.BOTTOMS -> if (boxAspectRatio > 1.12f) 1.08f else 0.96f
                    Category.TOPS, Category.LAYERS -> if (boxAspectRatio in 0.72f..1.42f) 1.06f else 0.94f
                }
            }

            if (categoryHint != null) {
                total *= if (arch.category == categoryHint) 1.45f else 0.55f
            }

            scored += arch to total.coerceIn(0.25f, 0.97f)
        }

        return scored.sortedByDescending { it.second }
    }

    private fun detectFabricTextureModifier(labels: List<ImageLabel>): String? {
        val topLabels = labels.filter { it.confidence >= 0.45f }
            .sortedByDescending { it.confidence }
        for (lbl in topLabels) {
            val lower = lbl.text.lowercase(Locale.ROOT)
            for ((kw, mod) in fabricTextureModifiers) {
                if (lower.contains(kw)) return mod
            }
        }
        return null
    }

    private fun buildNamedPiece(
        color: GarmentColor,
        textureModifier: String?,
        displayNoun: String,
    ): String {
        val colorWord = color.name.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() }
        return if (textureModifier != null && !displayNoun.contains(textureModifier, ignoreCase = true)) {
            // Replace generic leading adjective if present so names stay crisp (2-4 words)
            val parts = displayNoun.split(' ')
            val conciseNoun = if (parts.size >= 3) parts.drop(1).joinToString(" ") else displayNoun
            "$colorWord $textureModifier $conciseNoun"
        } else {
            "$colorWord $displayNoun"
        }
    }

    private fun buildAlternativeSuggestions(
        ranked: List<Pair<GarmentArchetype, Float>>,
        primaryName: String,
        primaryCategory: Category,
        primaryColor: GarmentColor,
        textureTag: String?,
    ): List<GarmentSuggestion> {
        val results = ArrayList<GarmentSuggestion>(3)
        val seenNames = HashSet<String>().apply { add(primaryName.lowercase(Locale.ROOT)) }

        for ((arch, score) in ranked.drop(1)) {
            val candidateName = buildNamedPiece(primaryColor, textureTag, arch.displayNoun)
            if (seenNames.add(candidateName.lowercase(Locale.ROOT))) {
                results += GarmentSuggestion(
                    name = candidateName,
                    category = arch.category,
                    occasions = arch.occasions,
                    confidence = (score * 92f).roundToInt().coerceIn(45, 91),
                )
            }
            if (results.size >= 3) break
        }

        // Always provide a sensible cross-category sibling option (e.g. Tops <-> Layers, Bottoms <-> Dresses)
        if (results.size < 2) {
            val siblingCat = when (primaryCategory) {
                Category.TOPS -> Category.LAYERS
                Category.LAYERS -> Category.TOPS
                Category.BOTTOMS -> Category.DRESSES
                Category.DRESSES -> Category.BOTTOMS
                Category.SHOES -> Category.TOPS
            }
            val siblingName = buildNamedPiece(primaryColor, textureTag, defaultNounForCategory(siblingCat))
            if (seenNames.add(siblingName.lowercase(Locale.ROOT))) {
                results += GarmentSuggestion(
                    name = siblingName,
                    category = siblingCat,
                    occasions = defaultOccasions(siblingCat, primaryColor),
                    confidence = 62,
                )
            }
        }
        return results
    }

    private fun inferCategoryFromAspectRatio(ratio: Float): Category = when {
        ratio > 1.55f -> Category.DRESSES
        ratio > 1.24f -> Category.BOTTOMS
        ratio < 0.68f -> Category.SHOES
        else -> Category.TOPS
    }

    private fun defaultNounForCategory(category: Category): String = when (category) {
        Category.TOPS -> "Relaxed Everyday Top"
        Category.BOTTOMS -> "Tailored Trousers"
        Category.DRESSES -> "Draped Midi Dress"
        Category.LAYERS -> "Structured Overshirt"
        Category.SHOES -> "Clean Everyday Sneakers"
    }

    private fun defaultOccasions(category: Category, color: GarmentColor): Set<Occasion> =
        when (category) {
            Category.DRESSES -> setOf(Occasion.CASUAL, Occasion.EVENT)
            Category.LAYERS -> if (color.isNeutral) setOf(Occasion.WORK, Occasion.CASUAL) else setOf(Occasion.CASUAL, Occasion.EVENT)
            Category.SHOES -> setOf(Occasion.CASUAL, Occasion.WORK)
            else -> if (color.isNeutral) setOf(Occasion.WORK, Occasion.CASUAL) else setOf(Occasion.CASUAL)
        }

    private fun buildStylingNote(category: Category, color: GarmentColor): String {
        val tone = if (color.isNeutral) "versatile ${color.name.lowercase()} neutral" else "expressive ${color.name.lowercase()} statement tone"
        return when (category) {
            Category.TOPS -> "A $tone — pair with structured bottoms and clean footwear for effortless balance."
            Category.BOTTOMS -> "Anchors crisp neutral tops and layers cleanly across casual or smart-casual plans."
            Category.DRESSES -> "Style solo in warm weather or layer with a soft cardigan or blazer for cool A/C."
            Category.LAYERS -> "Adds instant architectural structure over monochrome tees, shirts, or dresses."
            Category.SHOES -> "Grounds both tailored trousers and relaxed weekend silhouettes."
        }
    }

    private suspend fun <T> Task<T>.awaitOrNull(): T? =
        suspendCancellableCoroutine { cont ->
            addOnSuccessListener { res ->
                if (cont.isActive) cont.resume(res)
            }
            addOnFailureListener {
                if (cont.isActive) cont.resume(null)
            }
            addOnCanceledListener {
                if (cont.isActive) cont.resume(null)
            }
        }
}
