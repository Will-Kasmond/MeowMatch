package com.meowmatch.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.Base64
import androidx.annotation.StringRes
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.ExperimentalGenAiApi
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.FunctionArgValue
import com.google.mlkit.genai.prompt.Feature
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.meowmatch.BuildConfig
import com.meowmatch.R
import com.meowmatch.data.Category
import com.meowmatch.data.Garment
import com.meowmatch.data.GarmentColor
import com.meowmatch.data.Occasion
import com.meowmatch.data.Undertone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID

enum class GeminiBackendStatus(@StringRes val labelRes: Int) {
    FIREBASE_AI(R.string.gemini_status_firebase),
    GEMINI_API_KEY(R.string.gemini_status_api_key),
    ON_DEVICE_NANO(R.string.gemini_status_ondevice),
    SMART_LOCAL(R.string.gemini_status_smart),
}

data class ScannedGarmentAnalysis(
    val name: String,
    val category: Category,
    val color: GarmentColor,
    val occasions: Set<Occasion>,
    val stylingNote: String,
    val identifiedBy: String,
    val confidence: Int = 88,
    val detectedLabels: List<String> = emptyList(),
    val candidateColors: List<GarmentColor> = emptyList(),
    val alternatives: List<GarmentSuggestion> = emptyList(),
)

sealed interface BotAttachment {
    data class IdentifiedItem(
        val name: String,
        val category: Category,
        val color: GarmentColor,
        val occasions: Set<Occasion>,
        val photoPath: String?,
        val savedGarmentId: String?,
    ) : BotAttachment

    data class OutfitProposal(
        val lookTitle: String,
        val garmentIds: List<String>,
        val occasion: Occasion?,
        val nanoBananaImagePath: String? = null,
    ) : BotAttachment

    data class NanoBananaRender(
        val imagePath: String,
        val caption: String,
        val isGenerativeCloud: Boolean,
    ) : BotAttachment
}

data class GeminiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val executedTools: List<String> = emptyList(),
    val attachments: List<BotAttachment> = emptyList(),
    val attachedPhotoPath: String? = null,
)

/**
 * Callbacks allowing Gemini's built-in function calling tools to read and mutate the live wardrobe,
 * save scanned garments, mix & match outfits, and save looks.
 */
interface WardrobeToolHost {
    fun currentWardrobe(): List<Garment>
    fun currentUndertone(): Undertone?
    fun currentWeather(): WeatherPreset
    fun currentWeatherDescription(): String = currentWeather().name
    fun createPhotoFile(): File
    fun saveScannedGarmentFromTool(
        name: String,
        category: Category,
        color: GarmentColor,
        occasions: Set<Occasion>,
        photoPath: String?,
    ): Garment

    fun applyOutfitMixFromTool(
        garmentIds: List<String>,
        occasion: Occasion?,
    ): List<Garment>

    fun saveOutfitLookFromTool(
        title: String,
        garmentIds: List<String>,
    ): Boolean
}

/**
 * Multi-tier Gemini Camera Clothing Scanner, Built-in Function-Calling Stylist Bot, and
 * Nano Banana (`gemini-nano-banana-3`) Studio & Outfit Flat-Lay Generator.
 *
 * Tier priority:
 * 1. **Firebase AI Logic** (`com.google.firebase:firebase-ai`) with `gemini-4-hydrogen` (multimodal
 *    vision, structured output & function calling) and `gemini-nano-banana-3` (image generation &
 *    conversational garment/outfit editing) whenever Firebase is configured (`google-services.json`).
 * 2. **Gemini Developer API** (optional user or `local.properties` API key) calling the same
 *    `gemini-4-hydrogen` and `gemini-nano-banana-3` models directly over HTTPS.
 * 3. **On-device Gemini Nano** via ML Kit GenAI Prompt API (`com.google.mlkit:genai-prompt`) with
 *    multimodal `ImagePart` garment identification and dynamic `FunctionDeclaration` tool calling.
 * 4. **Smart Local Fallback** (`PhotoAnalyzer` + `OutfitEngine` + Studio Canvas Compositor) so the
 *    camera scanner, tool loop, and flat-lay preview work reliably even offline or on emulators.
 */
class GeminiWardrobeBot(private val appContext: Context) {

    companion object {
        // Official model names verified from https://firebase.google.com/docs/ai-logic/models.md.txt
        const val MODEL_GEMINI_GENERAL = "gemini-4-hydrogen"
        const val MODEL_GEMINI_FALLBACK = "gemini-3.8-flash"
        const val MODEL_NANO_BANANA_PRIMARY = "gemini-nano-banana-3"
        const val MODEL_NANO_BANANA_SECONDARY = "gemini-nano-banana-2.1"
        const val MODEL_NANO_BANANA_FLASH = "gemini-3.1-flash-image"
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val onDeviceModel by lazy {
        runCatching { Generation.getClient() }.getOrNull()
    }
    @Volatile
    private var onDeviceReady: Boolean = false

    suspend fun detectBackendStatus(userApiKey: String): GeminiBackendStatus {
        if (isFirebaseConfigured()) return GeminiBackendStatus.FIREBASE_AI
        if (effectiveApiKey(userApiKey).isNotEmpty()) return GeminiBackendStatus.GEMINI_API_KEY
        if (ensureOnDeviceNanoReady()) return GeminiBackendStatus.ON_DEVICE_NANO
        return GeminiBackendStatus.SMART_LOCAL
    }

    private fun isFirebaseConfigured(): Boolean {
        val hasApp = runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false)
        if (hasApp) {
            AppCheckInstaller.ensureInstalled()
        }
        return hasApp
    }

    private fun effectiveApiKey(userApiKey: String): String =
        userApiKey.trim().ifEmpty { BuildConfig.LOCAL_GEMINI_API_KEY.trim() }

    private suspend fun ensureOnDeviceNanoReady(): Boolean = withContext(Dispatchers.IO) {
        if (onDeviceReady) return@withContext true
        val model = onDeviceModel ?: return@withContext false
        runCatching {
            when (model.checkStatus()) {
                FeatureStatus.AVAILABLE -> {
                    runCatching { model.warmup() }
                    onDeviceReady = true
                }
                FeatureStatus.DOWNLOADABLE -> {
                    model.download().collect { status ->
                        if (status is DownloadStatus.DownloadCompleted) {
                            onDeviceReady = true
                        }
                    }
                    if (onDeviceReady) {
                        runCatching { model.warmup() }
                    }
                }
                else -> Unit
            }
        }
        onDeviceReady
    }

    fun close() {
        runCatching { onDeviceModel?.close() }
    }

    // -------------------------------------------------------------------------
    // 1. CAMERA GARMENT IDENTIFICATION (Multimodal Vision + Structured Output)
    // -------------------------------------------------------------------------

    suspend fun identifyScannedGarment(
        photoPath: String,
        userApiKey: String,
        categoryHint: Category? = null,
    ): ScannedGarmentAnalysis = withContext(Dispatchers.IO) {
        // Always run bundled ML Kit Object Detection + Two-Pass Image Labeling + CIELAB color isolation first.
        // This produces a tight background-removed crop, calibrated colours, and offline fashion recognition.
        val localVision = GarmentVisionAnalyzer.analyzeStillPhoto(
            photoPath = photoPath,
            categoryHint = categoryHint,
        )
        val pixelColor = localVision.colorReport.primaryColor
        val candidateColors = localVision.colorReport.candidateColors
        val visionBitmap = localVision.croppedBitmap
            ?: PhotoAnalyzer.loadDownsampledBitmap(photoPath, maxDimension = 768)

        val telemetryHint = buildString {
            if (localVision.rawLabels.isNotEmpty()) {
                append("On-device ML Kit vision detected labels: ${localVision.rawLabels.joinToString(", ")}. ")
            }
            append("Calibrated perceptual fabric palette candidates: ${candidateColors.joinToString(", ") { it.name }}. ")
            if (categoryHint != null) {
                append("User locked wardrobe category to ${categoryHint.name} — strictly classify inside ${categoryHint.name}. ")
            }
        }

        if (visionBitmap != null) {
            try {
                // Tier 1: Firebase AI Logic (gemini-4-hydrogen + structured Schema on cropped garment)
                if (isFirebaseConfigured()) {
                    identifyViaFirebaseAi(visionBitmap, telemetryHint, pixelColor, categoryHint)?.let { cloud ->
                        return@withContext enrichCloudAnalysis(cloud, localVision, "Gemini 4 Hydrogen")
                    }
                }

                // Tier 2: Gemini Developer API Key
                val key = effectiveApiKey(userApiKey)
                if (key.isNotEmpty()) {
                    identifyViaRestApi(visionBitmap, key, telemetryHint, pixelColor, categoryHint)?.let { cloud ->
                        return@withContext enrichCloudAnalysis(cloud, localVision, "Gemini + Nano Banana")
                    }
                }

                // Tier 3: On-device Gemini Nano (ML Kit GenAI Prompt API)
                if (ensureOnDeviceNanoReady()) {
                    identifyViaOnDeviceNano(visionBitmap, telemetryHint, pixelColor, categoryHint)?.let { nano ->
                        return@withContext enrichCloudAnalysis(nano, localVision, "Gemini Nano (On-device)")
                    }
                }
            } finally {
                visionBitmap.recycle()
            }
        }

        // Tier 4: Bundled On-Device ML Kit Fashion Vision + CIELAB Perceptual Colour Engine
        ScannedGarmentAnalysis(
            name = localVision.primaryName,
            category = localVision.primaryCategory,
            color = pixelColor,
            occasions = localVision.occasions,
            stylingNote = localVision.stylingNote,
            identifiedBy = "ML Kit Vision",
            confidence = localVision.confidence,
            detectedLabels = localVision.rawLabels,
            candidateColors = candidateColors,
            alternatives = localVision.alternatives,
        )
    }

    private fun enrichCloudAnalysis(
        base: ScannedGarmentAnalysis,
        localVision: LocalVisionResult,
        engineLabel: String,
    ): ScannedGarmentAnalysis {
        val mergedColors = (listOf(base.color) + localVision.colorReport.candidateColors).distinct().take(4)
        val mergedAlternatives = buildList {
            if (!localVision.primaryName.equals(base.name, ignoreCase = true)) {
                add(
                    GarmentSuggestion(
                        name = localVision.primaryName,
                        category = localVision.primaryCategory,
                        occasions = localVision.occasions,
                        confidence = localVision.confidence,
                    )
                )
            }
            addAll(localVision.alternatives.filterNot { it.name.equals(base.name, ignoreCase = true) })
        }.take(3)

        return base.copy(
            identifiedBy = engineLabel,
            confidence = maxOf(93, localVision.confidence),
            detectedLabels = localVision.rawLabels,
            candidateColors = mergedColors,
            alternatives = mergedAlternatives,
        )
    }

    private val garmentIdentificationSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "name" to Schema.string("Specific editorial name of the scanned garment (2 to 4 words, e.g. 'Navy Straight Jeans', 'Cream Cable Cardigan', 'White Leather Sneakers')."),
                "category" to Schema.enumeration(
                    values = Category.entries.map { it.name },
                    description = "Exact wardrobe category for the garment.",
                ),
                "color" to Schema.enumeration(
                    values = GarmentColor.entries.map { it.name },
                    description = "True fabric colour of the garment ignoring lighting cast and background.",
                ),
                "occasions" to Schema.array(
                    items = Schema.enumeration(Occasion.entries.map { it.name }),
                    description = "1 to 3 suitable occasions for wearing this piece.",
                ),
                "stylingNote" to Schema.string("One concise stylist sentence on how to mix and match this item."),
            ),
        )
    }

    private suspend fun identifyViaFirebaseAi(
        bitmap: Bitmap,
        telemetryHint: String,
        fallbackColor: GarmentColor,
        categoryHint: Category?,
    ): ScannedGarmentAnalysis? =
        runCatching {
            val ai = Firebase.ai(
                backend = GenerativeBackend.googleAI(),
                useLimitedUseAppCheckTokens = true,
            )
            // Note: Do NOT set deprecated sampling params (temperature/topP/topK) per Firebase AI Logic spec
            val model = ai.generativeModel(
                modelName = MODEL_GEMINI_GENERAL,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = garmentIdentificationSchema
                },
            )
            val prompt = content {
                image(bitmap)
                text(
                    "Identify the exact piece of clothing or footwear in this cropped camera scan. " +
                        "$telemetryHint" +
                        "Inspect silhouette, neckline/collar, sleeve length, waistband/hem, fabric weave, and true colour " +
                        "(compensating for indoor warm/cool shadows). Ignore any remaining background surface and return " +
                        "its specific editorial name, category, dominant colour, occasions, and a mix-and-match tip."
                )
            }
            val response = model.generateContent(prompt)
            parseGarmentJson(response.text.orEmpty(), fallbackColor, categoryHint)
        }.getOrNull()

    private suspend fun identifyViaRestApi(
        bitmap: Bitmap,
        apiKey: String,
        telemetryHint: String,
        fallbackColor: GarmentColor,
        categoryHint: Category?,
    ): ScannedGarmentAnalysis? {
        val jpegBase64 = encodeBitmapBase64(bitmap, maxDim = 720)
        val payload = buildJsonObject {
            put(
                "contents",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put(
                                "parts",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put(
                                                "inline_data",
                                                buildJsonObject {
                                                    put("mime_type", "image/jpeg")
                                                    put("data", jpegBase64)
                                                },
                                            )
                                        }
                                    )
                                    add(
                                        buildJsonObject {
                                            put(
                                                "text",
                                                "Identify the scanned clothing or shoe in this cropped photo. $telemetryHint" +
                                                    "Inspect garment cut, collar/waist/sole details, fabric texture, and true fabric colour. " +
                                                    "Return JSON with keys: " +
                                                    "\"name\" (specific 2-4 word editorial garment name), " +
                                                    "\"category\" (one of ${Category.entries.joinToString { it.name }}), " +
                                                    "\"color\" (one of ${GarmentColor.entries.joinToString { it.name }}), " +
                                                    "\"occasions\" (array from ${Occasion.entries.joinToString { it.name }}), " +
                                                    "\"stylingNote\" (1 short mix-and-match tip)."
                                            )
                                        }
                                    )
                                },
                            )
                        }
                    )
                },
            )
            put(
                "generationConfig",
                buildJsonObject {
                    put("responseMimeType", "application/json")
                },
            )
        }

        for (modelName in listOf(MODEL_GEMINI_GENERAL, MODEL_GEMINI_FALLBACK)) {
            val resp = postGeminiRest(modelName, apiKey, payload) ?: continue
            val text = extractFirstTextFromRest(resp) ?: continue
            parseGarmentJson(text, fallbackColor, categoryHint)?.let { return it }
        }
        return null
    }

    private suspend fun identifyViaOnDeviceNano(
        bitmap: Bitmap,
        telemetryHint: String,
        fallbackColor: GarmentColor,
        categoryHint: Category?,
    ): ScannedGarmentAnalysis? = runCatching {
        val model = onDeviceModel ?: return@runCatching null
        val promptText =
            "Identify the clothing item in this cropped photo. $telemetryHint" +
                "Reply strictly as compact JSON with keys " +
                "name, category (${Category.entries.joinToString("/") { it.name }}), " +
                "color (${GarmentColor.entries.joinToString("/") { it.name }}), " +
                "occasions (array of WORK/CASUAL/SPORT/EVENT), and stylingNote."
        val req = GenerateContentRequest.Builder(
            com.google.mlkit.genai.prompt.ImagePart(bitmap),
            com.google.mlkit.genai.prompt.TextPart(promptText),
        ).apply {
            temperature = 0.15f
            maxOutputTokens = 256
        }.build()
        val res = model.generateContent(req)
        val raw = res.candidates.firstOrNull()?.text.orEmpty()
        parseGarmentJson(raw, fallbackColor, categoryHint)
    }.getOrNull()

    private fun parseGarmentJson(
        rawText: String,
        fallbackColor: GarmentColor = GarmentColor.CREAM,
        categoryHint: Category? = null,
    ): ScannedGarmentAnalysis? = runCatching {
        val cleaned = rawText
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return@runCatching null
        val obj = json.parseToJsonElement(cleaned.substring(start, end + 1)).jsonObject

        val catName = obj["category"]?.jsonPrimitive?.contentOrNull?.uppercase(Locale.ROOT)
        val category = categoryHint
            ?: Category.entries.firstOrNull { it.name == catName }
            ?: inferCategoryFromName(obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty())
        val colorName = obj["color"]?.jsonPrimitive?.contentOrNull?.uppercase(Locale.ROOT)
        val color = GarmentColor.entries.firstOrNull { it.name == colorName } ?: fallbackColor

        val occs = obj["occasions"]?.let { el ->
            runCatching {
                el.jsonArray.mapNotNull { item ->
                    val v = item.jsonPrimitive.contentOrNull?.uppercase(Locale.ROOT)
                    Occasion.entries.firstOrNull { it.name == v }
                }.toSet()
            }.getOrNull()
        }.orEmpty().ifEmpty { defaultOccasionsFor(category, color) }

        val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: defaultEditorialName(category, color)

        val note = obj["stylingNote"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: defaultStylingNote(category, color)

        ScannedGarmentAnalysis(
            name = name,
            category = category,
            color = color,
            occasions = occs,
            stylingNote = note,
            identifiedBy = "Gemini",
        )
    }.getOrNull()

    // -------------------------------------------------------------------------
    // 2. NANO BANANA IMAGE GENERATION & STUDIO EDITING (gemini-nano-banana-3)
    // -------------------------------------------------------------------------

    /**
     * Uses Gemini Nano Banana (`gemini-nano-banana-3`) to turn a raw camera scan into a clean,
     * studio-lit editorial garment flat-lay on an alabaster-cream background, saving the resulting
     * image into [destFile].
     */
    suspend fun generateNanoBananaGarmentStudio(
        sourcePhotoPath: String,
        garmentName: String,
        category: Category,
        color: GarmentColor,
        destFile: File,
        userApiKey: String,
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val sourceBitmap = PhotoAnalyzer.loadDownsampledBitmap(sourcePhotoPath, maxDimension = 768)
        val promptText =
            "Transform this scanned clothing item ($garmentName, ${color.name.lowercase()} ${category.name.lowercase()}) " +
                "into a clean, high-fashion editorial flat-lay product photograph centered on a soft warm alabaster-cream " +
                "studio background (#FAF6F4). Preserve the exact garment design, fabric texture, silhouette, and colour while " +
                "removing background clutter and wrinkles."

        if (sourceBitmap != null) {
            try {
                // Tier 1: Firebase AI Logic Nano Banana 3
                if (isFirebaseConfigured()) {
                    generateNanoBananaViaFirebase(listOf(sourceBitmap), promptText)?.let { genBmp ->
                        saveBitmapJpeg(genBmp, destFile)
                        genBmp.recycle()
                        return@withContext destFile.absolutePath to true
                    }
                }
                // Tier 2: Direct Gemini Developer API Nano Banana
                val key = effectiveApiKey(userApiKey)
                if (key.isNotEmpty()) {
                    generateNanoBananaViaRest(listOf(sourceBitmap), promptText, key)?.let { genBmp ->
                        saveBitmapJpeg(genBmp, destFile)
                        genBmp.recycle()
                        return@withContext destFile.absolutePath to true
                    }
                }
            } finally {
                // Keep sourceBitmap for studio compositor fallback below if needed
            }
        }

        // Offline / pre-Blaze editorial studio card render so user always gets a polished cutout card
        val studioBmp = renderLocalStudioCutoutCard(sourceBitmap, garmentName, category, color)
        sourceBitmap?.recycle()
        saveBitmapJpeg(studioBmp, destFile)
        studioBmp.recycle()
        destFile.absolutePath to false
    }

    /**
     * Uses Gemini Nano Banana (`gemini-nano-banana-3`) to synthesize a cohesive outfit flat-lay
     * lookbook visual combining [pieces] from the user's wardrobe.
     */
    suspend fun generateNanoBananaOutfitFlatLay(
        pieces: List<Garment>,
        occasion: Occasion?,
        destFile: File,
        userApiKey: String,
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val referenceBitmaps = pieces.mapNotNull { g ->
            g.photoPath?.let { PhotoAnalyzer.loadDownsampledBitmap(it, maxDimension = 512) }
        }
        val pieceDescriptions = pieces.joinToString(", ") { g ->
            "${g.name} (${g.color.name.lowercase()} ${g.category.name.lowercase()})"
        }
        val occText = occasion?.name?.lowercase() ?: "everyday elevated"
        val promptText =
            "Create a clean luxury editorial fashion flat-lay outfit collage arranged neatly on a soft warm " +
                "alabaster-blush studio surface (#FFFDFD). Include exclusively these $occText wardrobe pieces: " +
                "$pieceDescriptions. Maintain true garment colours, realistic fabric lighting, and balanced magazine composition."

        try {
            if (isFirebaseConfigured()) {
                generateNanoBananaViaFirebase(referenceBitmaps, promptText)?.let { genBmp ->
                    saveBitmapJpeg(genBmp, destFile)
                    genBmp.recycle()
                    return@withContext destFile.absolutePath to true
                }
            }
            val key = effectiveApiKey(userApiKey)
            if (key.isNotEmpty()) {
                generateNanoBananaViaRest(referenceBitmaps, promptText, key)?.let { genBmp ->
                    saveBitmapJpeg(genBmp, destFile)
                    genBmp.recycle()
                    return@withContext destFile.absolutePath to true
                }
            }
        } finally {
            referenceBitmaps.forEach { it.recycle() }
        }

        val collage = renderLocalOutfitLookbookFlatLay(pieces, occasion)
        saveBitmapJpeg(collage, destFile)
        collage.recycle()
        destFile.absolutePath to false
    }

    private suspend fun generateNanoBananaViaFirebase(
        inputImages: List<Bitmap>,
        promptText: String,
    ): Bitmap? {
        val ai = runCatching {
            Firebase.ai(
                backend = GenerativeBackend.googleAI(),
                useLimitedUseAppCheckTokens = true,
            )
        }.getOrNull() ?: return null

        for (modelName in listOf(MODEL_NANO_BANANA_PRIMARY, MODEL_NANO_BANANA_SECONDARY, MODEL_NANO_BANANA_FLASH)) {
            val generated = runCatching {
                val model = ai.generativeModel(
                    modelName = modelName,
                    generationConfig = generationConfig {
                        responseModalities = listOf(ResponseModality.TEXT, ResponseModality.IMAGE)
                    },
                )
                val req = content {
                    inputImages.forEach { bmp -> image(bmp) }
                    text(promptText)
                }
                val res = model.generateContent(req)
                val parts = res.candidates.firstOrNull()?.content?.parts.orEmpty()
                parts.filterIsInstance<ImagePart>().firstOrNull()?.image
                    ?: parts.filterIsInstance<InlineDataPart>()
                        .firstOrNull { it.mimeType.startsWith("image/") }
                        ?.let { BitmapFactory.decodeByteArray(it.inlineData, 0, it.inlineData.size) }
            }.getOrNull()
            if (generated != null) return generated
        }
        return null
    }

    private suspend fun generateNanoBananaViaRest(
        inputImages: List<Bitmap>,
        promptText: String,
        apiKey: String,
    ): Bitmap? {
        val partsArray = buildJsonArray {
            inputImages.forEach { bmp ->
                add(
                    buildJsonObject {
                        put(
                            "inline_data",
                            buildJsonObject {
                                put("mime_type", "image/jpeg")
                                put("data", encodeBitmapBase64(bmp, maxDim = 512))
                            },
                        )
                    }
                )
            }
            add(buildJsonObject { put("text", promptText) })
        }
        val payload = buildJsonObject {
            put(
                "contents",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put("parts", partsArray)
                        }
                    )
                },
            )
            put(
                "generationConfig",
                buildJsonObject {
                    put(
                        "responseModalities",
                        buildJsonArray {
                            add(JsonPrimitive("TEXT"))
                            add(JsonPrimitive("IMAGE"))
                        },
                    )
                },
            )
        }

        for (modelName in listOf(MODEL_NANO_BANANA_PRIMARY, MODEL_NANO_BANANA_SECONDARY, MODEL_NANO_BANANA_FLASH)) {
            val resp = postGeminiRest(modelName, apiKey, payload) ?: continue
            val bmp = extractFirstImageFromRest(resp)
            if (bmp != null) return bmp
        }
        return null
    }

    // -------------------------------------------------------------------------
    // 3. MULTI-TURN GEMINI STYLIST BOT WITH BUILT-IN FUNCTION CALLING
    // -------------------------------------------------------------------------

    private val firebaseFunctionDeclarations: List<FunctionDeclaration> by lazy {
        listOf(
            FunctionDeclaration(
                name = "getWardrobeInventory",
                description = "Lists the user's saved wardrobe clothing items (id, name, category, color, occasions) so outfits are mixed strictly from items they own.",
                parameters = mapOf(
                    "category" to Schema.string("Optional category filter: TOPS, BOTTOMS, DRESSES, LAYERS, SHOES, or ALL."),
                ),
                optionalParameters = listOf("category"),
            ),
            FunctionDeclaration(
                name = "identifyAndSaveScannedGarment",
                description = "Identifies and saves the currently scanned camera clothing item (or a newly described piece) directly into the user's wardrobe.",
                parameters = mapOf(
                    "name" to Schema.string("Descriptive editorial garment name, e.g. 'Cream Cable Cardigan'."),
                    "category" to Schema.enumeration(
                        values = Category.entries.map { it.name },
                        description = "Wardrobe category.",
                    ),
                    "color" to Schema.enumeration(
                        values = GarmentColor.entries.map { it.name },
                        description = "Dominant garment colour.",
                    ),
                    "occasions" to Schema.array(
                        items = Schema.enumeration(Occasion.entries.map { it.name }),
                        description = "Suitable occasions.",
                    ),
                ),
                optionalParameters = listOf("occasions"),
            ),
            FunctionDeclaration(
                name = "mixAndMatchOutfit",
                description = "Mixes and matches a coordinated 2-to-3 piece outfit from the user's wardrobe for a given occasion, weather, or anchor garment ID, and applies it to the Home Daily Mix.",
                parameters = mapOf(
                    "occasion" to Schema.string("Target occasion: WORK, CASUAL, SPORT, EVENT, or ANY."),
                    "anchorGarmentId" to Schema.string("Optional garment ID that must be included in the outfit (such as the newly scanned garment)."),
                    "customGarmentIds" to Schema.array(
                        items = Schema.string("Specific garment IDs chosen from getWardrobeInventory."),
                        description = "Optional explicit list of 2 to 3 garment IDs to combine.",
                    ),
                    "lookTitle" to Schema.string("Short editorial title for this outfit combination, e.g. 'Crisp Monochrome'."),
                ),
                optionalParameters = listOf("occasion", "anchorGarmentId", "customGarmentIds", "lookTitle"),
            ),
            FunctionDeclaration(
                name = "saveCurrentOutfitLook",
                description = "Bookmarks and saves a mixed-and-matched outfit combination into Saved Looks.",
                parameters = mapOf(
                    "lookName" to Schema.string("Editorial name for the saved outfit look."),
                    "garmentIds" to Schema.array(
                        items = Schema.string("Garment ID in the outfit."),
                        description = "The 2 or 3 garment IDs that make up the look.",
                    ),
                ),
            ),
            FunctionDeclaration(
                name = "generateNanoBananaVisual",
                description = "Uses Gemini Nano Banana to generate either a clean studio cutout of the scanned garment (GARMENT_STUDIO) or an editorial flat-lay lookbook image of the mixed outfit (OUTFIT_FLATLAY).",
                parameters = mapOf(
                    "mode" to Schema.enumeration(
                        values = listOf("GARMENT_STUDIO", "OUTFIT_FLATLAY"),
                        description = "Whether to render the single scanned garment or the multi-piece outfit flat-lay.",
                    ),
                    "garmentIds" to Schema.array(
                        items = Schema.string("Garment IDs to visualize in OUTFIT_FLATLAY mode."),
                        description = "Garment IDs for the outfit flat-lay.",
                    ),
                ),
                optionalParameters = listOf("garmentIds"),
            ),
        )
    }

    private val mlKitFunctionDeclarations: List<com.google.mlkit.genai.schema.tools.FunctionDeclaration> by lazy {
        val FT = com.google.mlkit.genai.schema.tools.FunctionType
        listOf(
            com.google.mlkit.genai.schema.tools.FunctionDeclaration(
                name = "getWardrobeInventory",
                description = "List all garments in the user's wardrobe.",
                parameters = com.google.mlkit.genai.schema.tools.FunctionSchema(
                    type = FT.OBJECT,
                    properties = mapOf(
                        "category" to com.google.mlkit.genai.schema.tools.FunctionSchema(
                            type = FT.STRING,
                            description = "Optional category filter or ALL",
                        ),
                    ),
                ),
            ),
            com.google.mlkit.genai.schema.tools.FunctionDeclaration(
                name = "identifyAndSaveScannedGarment",
                description = "Save the scanned camera clothing item into the wardrobe.",
                parameters = com.google.mlkit.genai.schema.tools.FunctionSchema(
                    type = FT.OBJECT,
                    properties = mapOf(
                        "name" to com.google.mlkit.genai.schema.tools.FunctionSchema(type = FT.STRING, description = "Garment name"),
                        "category" to com.google.mlkit.genai.schema.tools.FunctionSchema(
                            type = FT.STRING,
                            enum = Category.entries.map { it.name },
                        ),
                        "color" to com.google.mlkit.genai.schema.tools.FunctionSchema(
                            type = FT.STRING,
                            enum = GarmentColor.entries.map { it.name },
                        ),
                    ),
                    required = listOf("name", "category", "color"),
                ),
            ),
            com.google.mlkit.genai.schema.tools.FunctionDeclaration(
                name = "mixAndMatchOutfit",
                description = "Mix and match an outfit from the user's wardrobe for an occasion.",
                parameters = com.google.mlkit.genai.schema.tools.FunctionSchema(
                    type = FT.OBJECT,
                    properties = mapOf(
                        "occasion" to com.google.mlkit.genai.schema.tools.FunctionSchema(
                            type = FT.STRING,
                            description = "WORK, CASUAL, SPORT, EVENT, or ANY",
                        ),
                        "anchorGarmentId" to com.google.mlkit.genai.schema.tools.FunctionSchema(
                            type = FT.STRING,
                            description = "Optional garment ID to build around",
                        ),
                        "lookTitle" to com.google.mlkit.genai.schema.tools.FunctionSchema(
                            type = FT.STRING,
                            description = "Short outfit title",
                        ),
                    ),
                ),
            ),
            com.google.mlkit.genai.schema.tools.FunctionDeclaration(
                name = "saveCurrentOutfitLook",
                description = "Save an outfit combination to Saved Looks.",
                parameters = com.google.mlkit.genai.schema.tools.FunctionSchema(
                    type = FT.OBJECT,
                    properties = mapOf(
                        "lookName" to com.google.mlkit.genai.schema.tools.FunctionSchema(type = FT.STRING),
                    ),
                    required = listOf("lookName"),
                ),
            ),
            com.google.mlkit.genai.schema.tools.FunctionDeclaration(
                name = "generateNanoBananaVisual",
                description = "Generate a Nano Banana studio cutout or outfit flat-lay image.",
                parameters = com.google.mlkit.genai.schema.tools.FunctionSchema(
                    type = FT.OBJECT,
                    properties = mapOf(
                        "mode" to com.google.mlkit.genai.schema.tools.FunctionSchema(
                            type = FT.STRING,
                            enum = listOf("GARMENT_STUDIO", "OUTFIT_FLATLAY"),
                        ),
                    ),
                    required = listOf("mode"),
                ),
            ),
        )
    }

    private inner class ToolSessionTracker(
        val host: WardrobeToolHost,
        val activeScanPhotoPath: String?,
        val userApiKey: String,
    ) {
        val executedTools = mutableListOf<String>()
        val attachments = mutableListOf<BotAttachment>()
        var lastMixedIds: List<String> = emptyList()
        var lastOccasion: Occasion? = null

        suspend fun executeTool(name: String, args: JsonObject): JsonObject {
            executedTools += name
            return when (name) {
                "getWardrobeInventory" -> {
                    val catFilter = args["category"]?.jsonPrimitive?.contentOrNull?.uppercase(Locale.ROOT)
                    val items = host.currentWardrobe().filter {
                        catFilter == null || catFilter == "ALL" || it.category.name == catFilter
                    }
                    buildJsonObject {
                        put("count", items.size)
                        put(
                            "garments",
                            buildJsonArray {
                                items.forEach { g ->
                                    add(
                                        buildJsonObject {
                                            put("id", g.id)
                                            put("name", g.name)
                                            put("category", g.category.name)
                                            put("color", g.color.name)
                                            put(
                                                "occasions",
                                                buildJsonArray { g.occasions.forEach { add(JsonPrimitive(it.name)) } },
                                            )
                                        }
                                    )
                                }
                            },
                        )
                    }
                }

                "identifyAndSaveScannedGarment" -> {
                    val rawName = args["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val catName = args["category"]?.jsonPrimitive?.contentOrNull?.uppercase(Locale.ROOT)
                    val colName = args["color"]?.jsonPrimitive?.contentOrNull?.uppercase(Locale.ROOT)
                    val detected = if (activeScanPhotoPath != null && (catName == null || colName == null || rawName.isBlank())) {
                        identifyScannedGarment(activeScanPhotoPath, userApiKey)
                    } else null

                    val category = Category.entries.firstOrNull { it.name == catName }
                        ?: detected?.category
                        ?: Category.TOPS
                    val color = GarmentColor.entries.firstOrNull { it.name == colName }
                        ?: detected?.color
                        ?: GarmentColor.CREAM
                    val occs = args["occasions"]?.let { el ->
                        runCatching {
                            el.jsonArray.mapNotNull { item ->
                                val v = item.jsonPrimitive.contentOrNull?.uppercase(Locale.ROOT)
                                Occasion.entries.firstOrNull { it.name == v }
                            }.toSet()
                        }.getOrNull()
                    }.orEmpty().ifEmpty { detected?.occasions ?: defaultOccasionsFor(category, color) }

                    val finalName = rawName.ifBlank { detected?.name ?: defaultEditorialName(category, color) }
                    val saved = host.saveScannedGarmentFromTool(
                        name = finalName,
                        category = category,
                        color = color,
                        occasions = occs,
                        photoPath = activeScanPhotoPath,
                    )
                    attachments += BotAttachment.IdentifiedItem(
                        name = saved.name,
                        category = saved.category,
                        color = saved.color,
                        occasions = saved.occasions,
                        photoPath = saved.photoPath,
                        savedGarmentId = saved.id,
                    )
                    buildJsonObject {
                        put("status", "SAVED")
                        put("garmentId", saved.id)
                        put("name", saved.name)
                        put("category", saved.category.name)
                        put("color", saved.color.name)
                    }
                }

                "mixAndMatchOutfit" -> {
                    val occStr = args["occasion"]?.jsonPrimitive?.contentOrNull?.uppercase(Locale.ROOT)
                    val occasion = Occasion.entries.firstOrNull { it.name == occStr }
                    val anchorId = args["anchorGarmentId"]?.jsonPrimitive?.contentOrNull
                    val explicitIds = args["customGarmentIds"]?.let { el ->
                        runCatching {
                            el.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }
                        }.getOrNull()
                    }.orEmpty()
                    val title = args["lookTitle"]?.jsonPrimitive?.contentOrNull?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: "Gemini Curated Mix"

                    val wardrobe = host.currentWardrobe()
                    val chosenPieces = resolveMixPieces(
                        wardrobe = wardrobe,
                        explicitIds = explicitIds,
                        anchorId = anchorId,
                        occasion = occasion,
                        weather = host.currentWeather(),
                        undertone = host.currentUndertone(),
                    )
                    val ids = chosenPieces.map { it.id }
                    host.applyOutfitMixFromTool(ids, occasion)
                    lastMixedIds = ids
                    lastOccasion = occasion

                    attachments += BotAttachment.OutfitProposal(
                        lookTitle = title,
                        garmentIds = ids,
                        occasion = occasion,
                    )
                    buildJsonObject {
                        put("status", "MIX_APPLIED")
                        put("lookTitle", title)
                        put(
                            "pieces",
                            buildJsonArray {
                                chosenPieces.forEach { g ->
                                    add(
                                        buildJsonObject {
                                            put("id", g.id)
                                            put("name", g.name)
                                            put("category", g.category.name)
                                            put("color", g.color.name)
                                        }
                                    )
                                }
                            },
                        )
                    }
                }

                "saveCurrentOutfitLook" -> {
                    val lookName = args["lookName"]?.jsonPrimitive?.contentOrNull?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: "Gemini Saved Mix"
                    val ids = args["garmentIds"]?.let { el ->
                        runCatching {
                            el.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }
                        }.getOrNull()
                    }.orEmpty().ifEmpty { lastMixedIds }

                    val targetIds = ids.ifEmpty {
                        OutfitEngine.buildDailyMix(
                            wardrobe = host.currentWardrobe(),
                            occasion = lastOccasion,
                            weather = host.currentWeather(),
                            undertone = host.currentUndertone(),
                        )?.garmentIds.orEmpty()
                    }
                    val ok = host.saveOutfitLookFromTool(lookName, targetIds)
                    buildJsonObject {
                        put("status", if (ok) "LOOK_SAVED" else "NO_ITEMS")
                        put("lookName", lookName)
                        put("pieceCount", targetIds.size)
                    }
                }

                "generateNanoBananaVisual" -> {
                    val mode = args["mode"]?.jsonPrimitive?.contentOrNull?.uppercase(Locale.ROOT)
                        ?: if (activeScanPhotoPath != null && lastMixedIds.isEmpty()) "GARMENT_STUDIO" else "OUTFIT_FLATLAY"

                    if (mode == "GARMENT_STUDIO" && activeScanPhotoPath != null) {
                        val analysis = identifyScannedGarment(activeScanPhotoPath, userApiKey)
                        val out = host.createPhotoFile()
                        val (path, isCloud) = generateNanoBananaGarmentStudio(
                            sourcePhotoPath = activeScanPhotoPath,
                            garmentName = analysis.name,
                            category = analysis.category,
                            color = analysis.color,
                            destFile = out,
                            userApiKey = userApiKey,
                        )
                        attachments += BotAttachment.NanoBananaRender(
                            imagePath = path,
                            caption = "${analysis.name} · Studio Cutout",
                            isGenerativeCloud = isCloud,
                        )
                        buildJsonObject {
                            put("status", "IMAGE_GENERATED")
                            put("mode", "GARMENT_STUDIO")
                            put("generativeCloud", isCloud)
                        }
                    } else {
                        val ids = args["garmentIds"]?.let { el ->
                            runCatching { el.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull } }.getOrNull()
                        }.orEmpty().ifEmpty { lastMixedIds }
                        val wardrobe = host.currentWardrobe()
                        val pieces = ids.mapNotNull { id -> wardrobe.firstOrNull { it.id == id } }
                            .ifEmpty {
                                OutfitEngine.buildDailyMix(
                                    wardrobe = wardrobe,
                                    occasion = lastOccasion,
                                    weather = host.currentWeather(),
                                    undertone = host.currentUndertone(),
                                )?.garments.orEmpty()
                            }
                        if (pieces.isEmpty()) {
                            buildJsonObject { put("status", "WARDROBE_EMPTY") }
                        } else {
                            val out = host.createPhotoFile()
                            val (path, isCloud) = generateNanoBananaOutfitFlatLay(
                                pieces = pieces,
                                occasion = lastOccasion,
                                destFile = out,
                                userApiKey = userApiKey,
                            )
                            attachments += BotAttachment.NanoBananaRender(
                                imagePath = path,
                                caption = pieces.joinToString(" + ") { it.name },
                                isGenerativeCloud = isCloud,
                            )
                            buildJsonObject {
                                put("status", "IMAGE_GENERATED")
                                put("mode", "OUTFIT_FLATLAY")
                                put("generativeCloud", isCloud)
                            }
                        }
                    }
                }

                else -> buildJsonObject { put("error", "Unknown function $name") }
            }
        }
    }

    suspend fun sendChatTurn(
        userPrompt: String,
        priorMessages: List<GeminiChatMessage>,
        activeScanPhotoPath: String?,
        userApiKey: String,
        host: WardrobeToolHost,
    ): GeminiChatMessage = withContext(Dispatchers.IO) {
        val tracker = ToolSessionTracker(host, activeScanPhotoPath, userApiKey)
        val scanBitmap = activeScanPhotoPath?.let {
            PhotoAnalyzer.loadDownsampledBitmap(it, maxDimension = 640)
        }

        val systemPrompt = buildStylistSystemInstruction(host, activeScanPhotoPath != null)

        try {
            // Tier 1: Firebase AI Logic with built-in FunctionDeclarations
            if (isFirebaseConfigured()) {
                runFirebaseFunctionCallingTurn(
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    priorMessages = priorMessages,
                    scanBitmap = scanBitmap,
                    tracker = tracker,
                )?.let { replyText ->
                    return@withContext GeminiChatMessage(
                        isUser = false,
                        text = replyText,
                        executedTools = tracker.executedTools.distinct(),
                        attachments = tracker.attachments.toList(),
                    )
                }
            }

            // Tier 2: Gemini Developer API Key with built-in FunctionDeclarations
            val key = effectiveApiKey(userApiKey)
            if (key.isNotEmpty()) {
                runRestFunctionCallingTurn(
                    apiKey = key,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    priorMessages = priorMessages,
                    scanBitmap = scanBitmap,
                    tracker = tracker,
                )?.let { replyText ->
                    return@withContext GeminiChatMessage(
                        isUser = false,
                        text = replyText,
                        executedTools = tracker.executedTools.distinct(),
                        attachments = tracker.attachments.toList(),
                    )
                }
            }

            // Tier 3: On-device Gemini Nano with ML Kit FunctionDeclaration tools
            if (ensureOnDeviceNanoReady()) {
                runOnDeviceFunctionCallingTurn(
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    scanBitmap = scanBitmap,
                    tracker = tracker,
                )?.let { replyText ->
                    return@withContext GeminiChatMessage(
                        isUser = false,
                        text = replyText,
                        executedTools = tracker.executedTools.distinct(),
                        attachments = tracker.attachments.toList(),
                    )
                }
            }
        } finally {
            scanBitmap?.recycle()
        }

        // Tier 4: Deterministic Smart Local Tool Router so every tool workflow works offline too
        val fallbackReply = runSmartLocalToolTurn(
            userPrompt = userPrompt,
            activeScanPhotoPath = activeScanPhotoPath,
            tracker = tracker,
        )
        GeminiChatMessage(
            isUser = false,
            text = fallbackReply,
            executedTools = tracker.executedTools.distinct(),
            attachments = tracker.attachments.toList(),
        )
    }

    private fun buildStylistSystemInstruction(host: WardrobeToolHost, hasScannedPhoto: Boolean): String {
        val inventorySummary = host.currentWardrobe().take(24).joinToString("; ") { g ->
            "[id=${g.id}] ${g.name} (${g.category.name}, ${g.color.name}, ${g.occasions.joinToString("/") { it.name }})"
        }
        val undertone = host.currentUndertone()?.name ?: "UNSPECIFIED"
        return "You are the Meow - Match Gemini Stylist & Camera Bot with Nano Banana visual studio tools. " +
            "User skin undertone: $undertone. Current weather: ${host.currentWeatherDescription()}. " +
            "Active camera scan attached: $hasScannedPhoto. " +
            "Current wardrobe (${host.currentWardrobe().size} items): $inventorySummary. " +
            "RULES: " +
            "1. When the user asks to identify or save a scanned clothing photo, call `identifyAndSaveScannedGarment`. " +
            "2. When the user asks to mix & match or build an outfit, call `mixAndMatchOutfit` using ONLY real garment IDs from their wardrobe (plus any newly saved scan). " +
            "3. When the user asks to save/bookmark a look, call `saveCurrentOutfitLook`. " +
            "4. When the user mentions Nano Banana, flat-lay, studio cutout, or visualizing an item/outfit, call `generateNanoBananaVisual`. " +
            "5. Keep your final reply warm, editorial, and concise (2-4 sentences) explaining why the colours and proportions work together."
    }

    private suspend fun runFirebaseFunctionCallingTurn(
        systemPrompt: String,
        userPrompt: String,
        priorMessages: List<GeminiChatMessage>,
        scanBitmap: Bitmap?,
        tracker: ToolSessionTracker,
    ): String? = runCatching {
        val ai = Firebase.ai(
            backend = GenerativeBackend.googleAI(),
            useLimitedUseAppCheckTokens = true,
        )
        val model = ai.generativeModel(
            modelName = MODEL_GEMINI_GENERAL,
            tools = listOf(Tool.functionDeclarations(firebaseFunctionDeclarations)),
            systemInstruction = content { text(systemPrompt) },
        )

        val history = priorMessages
            .drop(1) // skip static welcome bubble
            .takeLast(6)
            .filter { it.text.isNotBlank() }
            .map { msg ->
                Content(
                    role = if (msg.isUser) "user" else "model",
                    parts = listOf(com.google.firebase.ai.type.TextPart(msg.text)),
                )
            }
            .toMutableList()

        val chat = model.startChat(history = history)
        val initialMessage = content {
            if (scanBitmap != null) {
                image(scanBitmap)
            }
            text(userPrompt)
        }

        var response = chat.sendMessage(initialMessage)
        var guard = 0
        while (response.functionCalls.isNotEmpty() && guard < 5) {
            guard++
            val responseParts = response.functionCalls.map { call: FunctionCallPart ->
                val resultJson = tracker.executeTool(call.name, JsonObject(call.args))
                FunctionResponsePart(call.name, resultJson, call.id)
            }
            response = chat.sendMessage(Content(role = "user", parts = responseParts))
        }
        response.text?.trim()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private suspend fun runRestFunctionCallingTurn(
        apiKey: String,
        systemPrompt: String,
        userPrompt: String,
        priorMessages: List<GeminiChatMessage>,
        scanBitmap: Bitmap?,
        tracker: ToolSessionTracker,
    ): String? {
        val toolsJson = buildJsonArray {
            add(
                buildJsonObject {
                    put("functionDeclarations", encodeRestFunctionDeclarations())
                }
            )
        }

        val contents = mutableListOf<JsonObject>()
        priorMessages.drop(1).takeLast(6).filter { it.text.isNotBlank() }.forEach { msg ->
            contents += buildJsonObject {
                put("role", if (msg.isUser) "user" else "model")
                put(
                    "parts",
                    buildJsonArray {
                        add(buildJsonObject { put("text", msg.text) })
                    },
                )
            }
        }

        contents += buildJsonObject {
            put("role", "user")
            put(
                "parts",
                buildJsonArray {
                    if (scanBitmap != null) {
                        add(
                            buildJsonObject {
                                put(
                                    "inline_data",
                                    buildJsonObject {
                                        put("mime_type", "image/jpeg")
                                        put("data", encodeBitmapBase64(scanBitmap, maxDim = 512))
                                    },
                                )
                            }
                        )
                    }
                    add(buildJsonObject { put("text", userPrompt) })
                },
            )
        }

        var guard = 0
        while (guard < 5) {
            guard++
            val payload = buildJsonObject {
                put(
                    "systemInstruction",
                    buildJsonObject {
                        put(
                            "parts",
                            buildJsonArray { add(buildJsonObject { put("text", systemPrompt) }) },
                        )
                    },
                )
                put("tools", toolsJson)
                put("contents", JsonArray(contents))
            }

            val resp = postGeminiRest(MODEL_GEMINI_GENERAL, apiKey, payload)
                ?: postGeminiRest(MODEL_GEMINI_FALLBACK, apiKey, payload)
                ?: return null

            val candidateContent = resp["candidates"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("content")?.jsonObject ?: return null
            val parts = candidateContent["parts"]?.jsonArray ?: return null

            contents += candidateContent

            val calls = parts.mapNotNull { it.jsonObject["functionCall"]?.jsonObject }
            if (calls.isEmpty()) {
                return parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                    .joinToString("\n")
                    .trim()
                    .takeIf { it.isNotBlank() }
            }

            val fnResponses = buildJsonArray {
                for (call in calls) {
                    val fnName = call["name"]?.jsonPrimitive?.contentOrNull ?: continue
                    val fnArgs = call["args"]?.jsonObject ?: JsonObject(emptyMap())
                    val resultObj = tracker.executeTool(fnName, fnArgs)
                    add(
                        buildJsonObject {
                            put(
                                "functionResponse",
                                buildJsonObject {
                                    put("name", fnName)
                                    put("response", resultObj)
                                },
                            )
                        }
                    )
                }
            }
            contents += buildJsonObject {
                put("role", "user")
                put("parts", fnResponses)
            }
        }
        return null
    }

    @OptIn(ExperimentalGenAiApi::class)
    private suspend fun runOnDeviceFunctionCallingTurn(
        systemPrompt: String,
        userPrompt: String,
        scanBitmap: Bitmap?,
        tracker: ToolSessionTracker,
    ): String? = runCatching {
        val model = onDeviceModel ?: return@runCatching null
        val supportsTools = model.getAvailableFeatures().contains(Feature.FUNCTION_CALLING)
        val combinedPrompt = "$systemPrompt\n\nUser request: $userPrompt"

        if (!supportsTools) return@runCatching null

        val userContentBuilder = com.google.mlkit.genai.prompt.Content.builder()
            .setRole(com.google.mlkit.genai.prompt.Content.Role.USER)
        if (scanBitmap != null) {
            userContentBuilder.image(scanBitmap)
        }
        userContentBuilder.text(combinedPrompt)

        val history = mutableListOf(userContentBuilder.build())
        val firstReq = GenerateContentRequest.Builder(history)
            .setTools(mlKitFunctionDeclarations)
            .build()
        val firstRes = model.generateContent(firstReq)
        val candidate = firstRes.candidates.firstOrNull() ?: return@runCatching null

        if (candidate.functionCalls.isEmpty()) {
            return@runCatching candidate.text.trim().takeIf { it.isNotBlank() }
        }

        val modelTurn = com.google.mlkit.genai.prompt.Content.builder()
            .setRole(com.google.mlkit.genai.prompt.Content.Role.MODEL)
        val responseTurn = com.google.mlkit.genai.prompt.Content.builder()
            .setRole(com.google.mlkit.genai.prompt.Content.Role.USER)

        for (call in candidate.functionCalls) {
            modelTurn.addPart(com.google.mlkit.genai.prompt.FunctionCallPart(call))
            val argsJson = buildJsonObject {
                call.arguments.forEach { (k, v) ->
                    when (v) {
                        is FunctionArgValue.StringValue -> put(k, v.value)
                        is FunctionArgValue.BoolValue -> put(k, v.value)
                        is FunctionArgValue.IntValue -> put(k, v.value)
                        is FunctionArgValue.DoubleValue -> put(k, v.value)
                        else -> put(k, v.toString())
                    }
                }
            }
            val toolJson = tracker.executeTool(call.name, argsJson)
            val responseMap: Map<String, Any?> = toolJson.mapValues { (_, el) ->
                (el as? JsonPrimitive)?.contentOrNull ?: el.toString()
            }
            responseTurn.addPart(
                com.google.mlkit.genai.prompt.FunctionResponsePart.create(call.id, call.name, responseMap)
            )
        }

        history += modelTurn.build()
        history += responseTurn.build()

        val finalRes = model.generateContent(GenerateContentRequest.Builder(history).build())
        finalRes.candidates.firstOrNull()?.text?.trim()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /**
     * Local intent + tool executor when offline or when running on an emulator before Firebase /
     * Gemini API credentials are configured, ensuring all 5 built-in functions execute seamlessly.
     */
    private suspend fun runSmartLocalToolTurn(
        userPrompt: String,
        activeScanPhotoPath: String?,
        tracker: ToolSessionTracker,
    ): String {
        val lower = userPrompt.lowercase(Locale.ROOT)
        val wantsIdentifyOrSaveScan = activeScanPhotoPath != null && (
            "identify" in lower || "scan" in lower || "what is" in lower || "save item" in lower ||
                "save scan" in lower || "add" in lower || "kenal" in lower || "识别" in lower
            )
        val wantsSaveLook = ("save" in lower && "look" in lower) ||
            ("bookmark" in lower) || ("simpan gaya" in lower) || ("收藏" in lower)
        val wantsNanoBanana = "nano" in lower || "banana" in lower || "flat-lay" in lower ||
            "flatlay" in lower || "studio" in lower || "render" in lower || "visual" in lower || "平铺" in lower
        val wantsMix = "mix" in lower || "match" in lower || "outfit" in lower || "wear" in lower ||
            "pair" in lower || "work" in lower || "casual" in lower || "sport" in lower ||
            "event" in lower || "padan" in lower || "搭配" in lower || "混搭" in lower

        val notes = mutableListOf<String>()
        var newlySavedId: String? = null

        if (wantsIdentifyOrSaveScan) {
            val res = tracker.executeTool("identifyAndSaveScannedGarment", JsonObject(emptyMap()))
            val name = res["name"]?.jsonPrimitive?.contentOrNull ?: "Scanned piece"
            val cat = res["category"]?.jsonPrimitive?.contentOrNull?.lowercase() ?: "piece"
            val col = res["color"]?.jsonPrimitive?.contentOrNull?.lowercase() ?: ""
            newlySavedId = res["garmentId"]?.jsonPrimitive?.contentOrNull
            notes += "I identified your scanned piece as **$name** ($col $cat) and saved it directly to your wardrobe."
        }

        if (wantsMix || (newlySavedId != null && "mix" in lower)) {
            val occ = when {
                "work" in lower || "office" in lower || "kerja" in lower || "通勤" in lower -> "WORK"
                "sport" in lower || "gym" in lower || "sukan" in lower || "运动" in lower -> "SPORT"
                "event" in lower || "dinner" in lower || "party" in lower || "majlis" in lower || "聚会" in lower -> "EVENT"
                "casual" in lower || "weekend" in lower || "santai" in lower || "休闲" in lower -> "CASUAL"
                else -> "ANY"
            }
            tracker.executeTool("getWardrobeInventory", JsonObject(emptyMap()))
            val mixRes = tracker.executeTool(
                "mixAndMatchOutfit",
                buildJsonObject {
                    put("occasion", occ)
                    if (newlySavedId != null) put("anchorGarmentId", newlySavedId)
                    put(
                        "lookTitle",
                        if (occ == "ANY") "Effortless Harmony" else "${occ.lowercase().replaceFirstChar { it.uppercase() }} Edit",
                    )
                },
            )
            val pieceNames = mixRes["pieces"]?.jsonArray?.mapNotNull {
                it.jsonObject["name"]?.jsonPrimitive?.contentOrNull
            }.orEmpty()
            if (pieceNames.isNotEmpty()) {
                notes += "I mixed and matched **${pieceNames.joinToString(" + ")}** from your wardrobe and applied it to your Home Daily Mix for balanced colour temperature and proportion."
            }
        }

        if (wantsNanoBanana) {
            val mode = if (activeScanPhotoPath != null && !wantsMix && tracker.lastMixedIds.isEmpty()) {
                "GARMENT_STUDIO"
            } else {
                "OUTFIT_FLATLAY"
            }
            tracker.executeTool(
                "generateNanoBananaVisual",
                buildJsonObject { put("mode", mode) },
            )
            notes += if (mode == "GARMENT_STUDIO") {
                "Rendered a clean studio product card for your scanned piece."
            } else {
                "Generated an editorial Nano Banana flat-lay lookbook preview of your matched outfit."
            }
        }

        if (wantsSaveLook) {
            val saveRes = tracker.executeTool(
                "saveCurrentOutfitLook",
                buildJsonObject { put("lookName", "Gemini Curated Look") },
            )
            if (saveRes["status"]?.jsonPrimitive?.contentOrNull == "LOOK_SAVED") {
                notes += "Bookmarked this combination in your Saved Looks."
            }
        }

        if (notes.isEmpty()) {
            // Default helpful stylist action: inspect wardrobe and build a fresh outfit mix
            tracker.executeTool("getWardrobeInventory", JsonObject(emptyMap()))
            val mixRes = tracker.executeTool("mixAndMatchOutfit", buildJsonObject { put("occasion", "ANY") })
            val pieceNames = mixRes["pieces"]?.jsonArray?.mapNotNull {
                it.jsonObject["name"]?.jsonPrimitive?.contentOrNull
            }.orEmpty()
            notes += if (pieceNames.isNotEmpty()) {
                "Here is a fresh mix from your wardrobe: **${pieceNames.joinToString(" + ")}**. Tap any quick chip below to render a Nano Banana flat-lay, filter by occasion, or save this look!"
            } else {
                "Add or scan at least two clothing pieces with the camera so I can mix and match complete outfits for you."
            }
        }

        return notes.joinToString(" ")
    }

    private fun resolveMixPieces(
        wardrobe: List<Garment>,
        explicitIds: List<String>,
        anchorId: String?,
        occasion: Occasion?,
        weather: WeatherPreset,
        undertone: Undertone?,
    ): List<Garment> {
        val explicit = explicitIds.mapNotNull { id -> wardrobe.firstOrNull { it.id == id } }.distinctBy { it.id }
        if (explicit.size >= 2) return explicit.take(3)

        val anchor = anchorId?.let { id -> wardrobe.firstOrNull { it.id == id } }
        if (anchor != null) {
            val pairings = OutfitEngine.goesWellWith(anchor, wardrobe, undertone).items
            val combined = (listOf(anchor) + pairings).distinctBy { it.id }.take(3)
            if (combined.size >= 2) return combined
        }

        return OutfitEngine.buildDailyMix(
            wardrobe = wardrobe,
            occasion = occasion,
            weather = weather,
            undertone = undertone,
            variationSeed = (System.currentTimeMillis() % 7).toInt(),
        )?.garments ?: wardrobe.take(3)
    }

    // -------------------------------------------------------------------------
    // 4. REST & STUDIO LOOKBOOK CANVAS HELPERS
    // -------------------------------------------------------------------------

    private fun encodeRestFunctionDeclarations(): JsonArray = buildJsonArray {
        add(
            buildJsonObject {
                put("name", "getWardrobeInventory")
                put("description", "Lists the user's saved wardrobe clothing items so outfits use items they own.")
                put(
                    "parameters",
                    buildJsonObject {
                        put("type", "OBJECT")
                        put(
                            "properties",
                            buildJsonObject {
                                put(
                                    "category",
                                    buildJsonObject {
                                        put("type", "STRING")
                                        put("description", "TOPS, BOTTOMS, DRESSES, LAYERS, SHOES, or ALL")
                                    },
                                )
                            },
                        )
                    },
                )
            }
        )
        add(
            buildJsonObject {
                put("name", "identifyAndSaveScannedGarment")
                put("description", "Identifies and saves the scanned camera garment directly into the wardrobe.")
                put(
                    "parameters",
                    buildJsonObject {
                        put("type", "OBJECT")
                        put(
                            "properties",
                            buildJsonObject {
                                put("name", buildJsonObject { put("type", "STRING") })
                                put(
                                    "category",
                                    buildJsonObject {
                                        put("type", "STRING")
                                        put("enum", buildJsonArray { Category.entries.forEach { add(JsonPrimitive(it.name)) } })
                                    },
                                )
                                put(
                                    "color",
                                    buildJsonObject {
                                        put("type", "STRING")
                                        put("enum", buildJsonArray { GarmentColor.entries.forEach { add(JsonPrimitive(it.name)) } })
                                    },
                                )
                                put(
                                    "occasions",
                                    buildJsonObject {
                                        put("type", "ARRAY")
                                        put(
                                            "items",
                                            buildJsonObject {
                                                put("type", "STRING")
                                                put("enum", buildJsonArray { Occasion.entries.forEach { add(JsonPrimitive(it.name)) } })
                                            },
                                        )
                                    },
                                )
                            },
                        )
                        put("required", buildJsonArray { add(JsonPrimitive("name")); add(JsonPrimitive("category")); add(JsonPrimitive("color")) })
                    },
                )
            }
        )
        add(
            buildJsonObject {
                put("name", "mixAndMatchOutfit")
                put("description", "Mixes and matches 2 to 3 wardrobe garments into a cohesive outfit and applies it to Home.")
                put(
                    "parameters",
                    buildJsonObject {
                        put("type", "OBJECT")
                        put(
                            "properties",
                            buildJsonObject {
                                put("occasion", buildJsonObject { put("type", "STRING") })
                                put("anchorGarmentId", buildJsonObject { put("type", "STRING") })
                                put(
                                    "customGarmentIds",
                                    buildJsonObject {
                                        put("type", "ARRAY")
                                        put("items", buildJsonObject { put("type", "STRING") })
                                    },
                                )
                                put("lookTitle", buildJsonObject { put("type", "STRING") })
                            },
                        )
                    },
                )
            }
        )
        add(
            buildJsonObject {
                put("name", "saveCurrentOutfitLook")
                put("description", "Saves an outfit combination into Saved Looks.")
                put(
                    "parameters",
                    buildJsonObject {
                        put("type", "OBJECT")
                        put(
                            "properties",
                            buildJsonObject {
                                put("lookName", buildJsonObject { put("type", "STRING") })
                                put(
                                    "garmentIds",
                                    buildJsonObject {
                                        put("type", "ARRAY")
                                        put("items", buildJsonObject { put("type", "STRING") })
                                    },
                                )
                            },
                        )
                        put("required", buildJsonArray { add(JsonPrimitive("lookName")) })
                    },
                )
            }
        )
        add(
            buildJsonObject {
                put("name", "generateNanoBananaVisual")
                put("description", "Generates a Nano Banana studio garment cutout or outfit flat-lay image.")
                put(
                    "parameters",
                    buildJsonObject {
                        put("type", "OBJECT")
                        put(
                            "properties",
                            buildJsonObject {
                                put(
                                    "mode",
                                    buildJsonObject {
                                        put("type", "STRING")
                                        put("enum", buildJsonArray { add(JsonPrimitive("GARMENT_STUDIO")); add(JsonPrimitive("OUTFIT_FLATLAY")) })
                                    },
                                )
                                put(
                                    "garmentIds",
                                    buildJsonObject {
                                        put("type", "ARRAY")
                                        put("items", buildJsonObject { put("type", "STRING") })
                                    },
                                )
                            },
                        )
                        put("required", buildJsonArray { add(JsonPrimitive("mode")) })
                    },
                )
            }
        )
    }

    private fun postGeminiRest(modelName: String, apiKey: String, body: JsonObject): JsonObject? =
        runCatching {
            val endpoint = URL(
                "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent"
            )
            val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 18_000
                readTimeout = 45_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            try {
                conn.outputStream.use { out ->
                    out.write(body.toString().toByteArray(Charsets.UTF_8))
                }
                if (conn.responseCode !in 200..299) return@runCatching null
                val respStr = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                json.parseToJsonElement(respStr).jsonObject
            } finally {
                conn.disconnect()
            }
        }.getOrNull()

    private fun extractFirstTextFromRest(resp: JsonObject): String? =
        resp["candidates"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray
            ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
            ?.joinToString("\n")
            ?.takeIf { it.isNotBlank() }

    private fun extractFirstImageFromRest(resp: JsonObject): Bitmap? {
        val parts = resp["candidates"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray ?: return null
        for (partEl in parts) {
            val obj = partEl.jsonObject
            val inline = obj["inlineData"]?.jsonObject ?: obj["inline_data"]?.jsonObject ?: continue
            val mime = inline["mimeType"]?.jsonPrimitive?.contentOrNull
                ?: inline["mime_type"]?.jsonPrimitive?.contentOrNull
                ?: ""
            if (mime.startsWith("image/")) {
                val b64 = inline["data"]?.jsonPrimitive?.contentOrNull ?: continue
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (decoded != null) return decoded
            }
        }
        return null
    }

    private fun encodeBitmapBase64(bitmap: Bitmap, maxDim: Int = 640): String {
        val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
            val ratio = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        } else bitmap
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
        if (scaled !== bitmap) scaled.recycle()
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    private fun saveBitmapJpeg(bitmap: Bitmap, dest: File) {
        dest.parentFile?.mkdirs()
        dest.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
    }

    private fun renderLocalStudioCutoutCard(
        source: Bitmap?,
        name: String,
        category: Category,
        garmentColor: GarmentColor,
    ): Bitmap {
        val width = 800
        val height = 880
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Warm editorial studio backdrop
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                intArrayOf(0xFFFFFDFD.toInt(), 0xFFF7EEF1.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Inner studio mat frame
        val cardRect = RectF(56f, 56f, width - 56f, height - 150f)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x16381924 }
        canvas.drawRoundRect(RectF(cardRect.left, cardRect.top + 10f, cardRect.right, cardRect.bottom + 10f), 42f, 42f, shadowPaint)

        val matPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF4EFEA.toInt() }
        canvas.drawRoundRect(cardRect, 42f, 42f, matPaint)

        if (source != null) {
            // Isolate tight foreground garment bounds to remove outer room clutter
            val fgBounds = PhotoAnalyzer.analyzeGarmentColors(source).foregroundBounds
            val cropped = PhotoAnalyzer.cropToNormalizedBounds(source, fgBounds, paddingFraction = 0.05f)

            val pad = 44f
            val availW = cardRect.width() - pad * 2
            val availH = cardRect.height() - pad * 2
            val scale = minOf(availW / cropped.width, availH / cropped.height)
            val drawW = cropped.width * scale
            val drawH = cropped.height * scale
            val left = cardRect.centerX() - drawW / 2f
            val top = cardRect.centerY() - drawH / 2f
            canvas.drawBitmap(cropped, null, RectF(left, top, left + drawW, top + drawH), Paint(Paint.FILTER_BITMAP_FLAG))
            if (cropped !== source) cropped.recycle()
        } else {
            drawSimpleGarmentMotif(canvas, cardRect, category, garmentColor)
        }

        // Caption bar at bottom
        val swatchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = garmentColor.argb.toInt() }
        canvas.drawCircle(84f, height - 78f, 18f, swatchPaint)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = 0xFFE6C8D2.toInt()
        }
        canvas.drawCircle(84f, height - 78f, 18f, borderPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF28151D.toInt()
            textSize = 32f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText(name.take(28), 118f, height - 78f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF6C545E.toInt()
            textSize = 22f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText(
            "${category.name.lowercase().replaceFirstChar { it.uppercase() }} · ${garmentColor.name.lowercase().replaceFirstChar { it.uppercase() }} · Studio Cutout",
            118f,
            height - 44f,
            subPaint,
        )
        return out
    }

    private fun renderLocalOutfitLookbookFlatLay(
        pieces: List<Garment>,
        occasion: Occasion?,
    ): Bitmap {
        val width = 960
        val height = 760
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(0xFFFFFDFD.toInt(), 0xFFFBE9EF.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val slots = when (pieces.size) {
            1 -> listOf(RectF(180f, 70f, 780f, 610f))
            2 -> listOf(
                RectF(48f, 80f, 464f, 610f),
                RectF(496f, 80f, 912f, 610f),
            )
            else -> listOf(
                RectF(44f, 70f, 476f, 344f),
                RectF(44f, 368f, 476f, 618f),
                RectF(502f, 70f, 916f, 618f),
            )
        }

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF3EFEA.toInt() }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = 0xFFE6C8D2.toInt()
        }

        pieces.take(3).forEachIndexed { idx, g ->
            val rect = slots[idx]
            canvas.drawRoundRect(rect, 32f, 32f, cardPaint)
            canvas.drawRoundRect(rect, 32f, 32f, strokePaint)

            val bmp = g.photoPath?.let { path ->
                runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
            }
            if (bmp != null) {
                val pad = 22f
                val availW = rect.width() - pad * 2
                val availH = rect.height() - pad * 2 - 28f
                val scale = minOf(availW / bmp.width, availH / bmp.height)
                val dw = bmp.width * scale
                val dh = bmp.height * scale
                val l = rect.centerX() - dw / 2f
                val t = rect.top + pad + (availH - dh) / 2f
                canvas.drawBitmap(bmp, null, RectF(l, t, l + dw, t + dh), Paint(Paint.FILTER_BITMAP_FLAG))
                bmp.recycle()
            } else {
                drawSimpleGarmentMotif(canvas, rect, g.category, g.color)
            }

            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF28151D.toInt()
                textSize = 21f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText(g.name.take(22), rect.left + 22f, rect.bottom - 18f, labelPaint)
        }

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF6B233B.toInt()
            textSize = 26f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val tag = occasion?.name?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Daily Mix"
        canvas.drawText("Meow - Match · Nano Banana Lookbook ($tag)", 48f, height - 54f, footerPaint)
        return out
    }

    private fun drawSimpleGarmentMotif(
        canvas: Canvas,
        rect: RectF,
        category: Category,
        garmentColor: GarmentColor,
    ) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = garmentColor.argb.toInt() }
        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = 0xFF5A4B51.toInt()
        }
        val cx = rect.centerX()
        val cy = rect.centerY() - 10f
        val r = minOf(rect.width(), rect.height()) * 0.28f
        when (category) {
            Category.TOPS, Category.LAYERS -> {
                val body = RectF(cx - r * 0.75f, cy - r * 0.85f, cx + r * 0.75f, cy + r * 0.9f)
                canvas.drawRoundRect(body, 22f, 22f, fill)
                canvas.drawRoundRect(body, 22f, 22f, outline)
            }
            Category.BOTTOMS -> {
                val leftLeg = RectF(cx - r * 0.7f, cy - r * 0.9f, cx - 6f, cy + r)
                val rightLeg = RectF(cx + 6f, cy - r * 0.9f, cx + r * 0.7f, cy + r)
                canvas.drawRoundRect(leftLeg, 16f, 16f, fill)
                canvas.drawRoundRect(rightLeg, 16f, 16f, fill)
                canvas.drawRoundRect(leftLeg, 16f, 16f, outline)
                canvas.drawRoundRect(rightLeg, 16f, 16f, outline)
            }
            Category.DRESSES -> {
                val skirt = RectF(cx - r * 0.85f, cy - r * 0.95f, cx + r * 0.85f, cy + r * 1.05f)
                canvas.drawRoundRect(skirt, 36f, 36f, fill)
                canvas.drawRoundRect(skirt, 36f, 36f, outline)
            }
            Category.SHOES -> {
                val leftShoe = RectF(cx - r * 0.8f, cy - r * 0.45f, cx - 10f, cy + r * 0.55f)
                val rightShoe = RectF(cx + 10f, cy - r * 0.45f, cx + r * 0.8f, cy + r * 0.55f)
                canvas.drawRoundRect(leftShoe, 28f, 28f, fill)
                canvas.drawRoundRect(rightShoe, 28f, 28f, fill)
                canvas.drawRoundRect(leftShoe, 28f, 28f, outline)
                canvas.drawRoundRect(rightShoe, 28f, 28f, outline)
            }
        }
    }

    private fun inferCategoryFromName(name: String): Category {
        val l = name.lowercase(Locale.ROOT)
        return when {
            listOf("dress", "gown", "midi", "maxi", "slip").any { it in l } -> Category.DRESSES
            listOf("pant", "trouser", "jean", "denim", "skirt", "short", "chino").any { it in l } -> Category.BOTTOMS
            listOf("jacket", "coat", "blazer", "cardigan", "hoodie", "outer", "trench").any { it in l } -> Category.LAYERS
            listOf("shoe", "sneaker", "loafer", "boot", "heel", "flat", "sandal").any { it in l } -> Category.SHOES
            else -> Category.TOPS
        }
    }

    private fun defaultEditorialName(category: Category, color: GarmentColor): String {
        val colorWord = color.name.lowercase().replaceFirstChar { it.uppercase() }
        val noun = when (category) {
            Category.TOPS -> "Relaxed Poplin Top"
            Category.BOTTOMS -> "Tailored Pleat Trousers"
            Category.DRESSES -> "Draped Midi Dress"
            Category.LAYERS -> "Structured Overshirt"
            Category.SHOES -> "Clean Leather Sneakers"
        }
        return "$colorWord $noun"
    }

    private fun defaultOccasionsFor(category: Category, color: GarmentColor): Set<Occasion> =
        when (category) {
            Category.DRESSES -> setOf(Occasion.CASUAL, Occasion.EVENT)
            Category.LAYERS -> if (color.isNeutral) setOf(Occasion.WORK, Occasion.CASUAL) else setOf(Occasion.CASUAL, Occasion.EVENT)
            Category.SHOES -> setOf(Occasion.CASUAL, Occasion.WORK)
            else -> if (color.isNeutral) setOf(Occasion.WORK, Occasion.CASUAL) else setOf(Occasion.CASUAL)
        }

    private fun defaultStylingNote(category: Category, color: GarmentColor): String {
        val tone = if (color.isNeutral) "versatile neutral" else "statement ${color.name.lowercase()} accent"
        return when (category) {
            Category.TOPS -> "A $tone top — ground it with tailored bottoms and clean footwear."
            Category.BOTTOMS -> "Balances effortlessly with crisp neutral tops and a lightweight outer layer."
            Category.DRESSES -> "Pair with minimal footwear and a soft cardigan or blazer for cool A/C."
            Category.LAYERS -> "Layer over monochrome basics to add instant editorial structure."
            Category.SHOES -> "Anchors both smart-casual work trousers and relaxed weekend denim."
        }
    }
}
