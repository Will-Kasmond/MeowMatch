package com.meowmatch.domain

import androidx.annotation.StringRes
import com.meowmatch.R
import com.meowmatch.data.Category
import com.meowmatch.data.Garment
import com.meowmatch.data.GarmentColor
import com.meowmatch.data.MeasurementType
import com.meowmatch.data.Occasion
import com.meowmatch.data.Temperature
import com.meowmatch.data.Undertone
import com.meowmatch.data.Units
import java.util.Locale
import kotlin.math.roundToInt

enum class WeatherPreset(@param:StringRes val labelRes: Int, val prefersLayer: Boolean) {
    COOL_AC(R.string.weather_cool_ac, prefersLayer = true),
    WARM_HUMID(R.string.weather_warm_humid, prefersLayer = false),
    BREEZY_RAIN(R.string.weather_breezy_rain, prefersLayer = true);

    fun next(): WeatherPreset = entries[(ordinal + 1) % entries.size]
}

/**
 * Dedicated slots in the 3-box Daily Mix layout:
 * 1. Shirt box ([SHIRT_PRIMARY] + optional [SHIRT_COMBO] topwear layer such as a blazer/cardigan)
 * 2. Footwear box ([FOOTWEAR])
 * 3. Pants box ([PANTS])
 */
enum class DailyMixSlot {
    SHIRT_PRIMARY,
    SHIRT_COMBO,
    FOOTWEAR,
    PANTS,
}

data class DailyMix(
    val shirtBase: Garment?,
    val shirtCombo: Garment? = null,
    val footwear: Garment?,
    val pants: Garment?,
    @param:StringRes val titleRes: Int,
    @param:StringRes val subtitleRes: Int,
) {
    val shirtPieces: List<Garment>
        get() = listOfNotNull(shirtBase, shirtCombo)

    /**
     * Ordered strictly by the 3 boxes:
     * 1. Shirts (+ Topwear Combo if active)
     * 2. Footwear
     * 3. Pants
     */
    val garments: List<Garment>
        get() = buildList {
            if (shirtBase != null) add(shirtBase)
            if (shirtCombo != null) add(shirtCombo)
            if (footwear != null) add(footwear)
            if (pants != null) add(pants)
        }

    val garmentIds: List<String>
        get() = garments.map { it.id }
}

data class PairingsResult(
    val items: List<Garment>,
    @param:StringRes val noteRes: Int,
)

object OutfitEngine {

    private data class CandidateSlots(
        val shirtBase: Garment?,
        val shirtCombo: Garment?,
        val footwear: Garment?,
        val pants: Garment?,
    ) {
        val pieces: List<Garment>
            get() = listOfNotNull(shirtBase, shirtCombo, footwear, pants)

        val ids: List<String>
            get() = pieces.map { it.id }
    }

    /**
     * Organizes an arbitrary collection of [pieces] into the canonical 3-box [DailyMix] structure:
     * Shirts (+ optional topwear combo), Footwear, and Pants.
     */
    fun organizeIntoDailyMix(
        pieces: List<Garment>,
        occasion: Occasion? = null,
        @StringRes titleResOverride: Int? = null,
        @StringRes subtitleResOverride: Int? = null,
    ): DailyMix {
        val distinct = pieces.distinctBy { it.id }
        val footwear = distinct.firstOrNull { it.category == Category.SHOES }
        val pants = distinct.firstOrNull { it.category == Category.BOTTOMS }

        val topwear = distinct.filter {
            it.category == Category.TOPS ||
                it.category == Category.LAYERS ||
                it.category == Category.DRESSES
        }

        val (shirtBase, shirtCombo) = when {
            topwear.isEmpty() -> null to null
            topwear.size == 1 -> topwear[0] to null
            else -> {
                val primaryTop = topwear.firstOrNull { it.category == Category.TOPS } ?: topwear[0]
                val rest = topwear.filter { it.id != primaryTop.id }
                val secondaryLayer = rest.firstOrNull { it.category == Category.LAYERS } ?: rest.firstOrNull()
                primaryTop to secondaryLayer
            }
        }

        val ordered = listOfNotNull(shirtBase, shirtCombo, footwear, pants)
        return DailyMix(
            shirtBase = shirtBase,
            shirtCombo = shirtCombo,
            footwear = footwear,
            pants = pants,
            titleRes = titleResOverride ?: titleFor(ordered),
            subtitleRes = subtitleResOverride ?: subtitleFor(occasion),
        )
    }

    /**
     * Synthesizes a Daily Mix organized into the 3 dedicated boxes:
     * 1. **Shirts** (base shirt/top, optionally comboed with a blazer/cardigan/topwear layer)
     * 2. **Footwear** (`Category.SHOES`)
     * 3. **Pants** (`Category.BOTTOMS`)
     */
    fun buildDailyMix(
        wardrobe: List<Garment>,
        occasion: Occasion?,
        weather: WeatherPreset,
        undertone: Undertone?,
        variationSeed: Int = 0,
        avoidIds: Set<List<String>> = emptySet(),
    ): DailyMix? {
        if (wardrobe.size < 2) return null

        fun pool(cat: Category): List<Garment> {
            val exact = wardrobe.filter {
                it.category == cat && (occasion == null || it.occasions.isEmpty() || occasion in it.occasions)
            }
            return exact.ifEmpty { wardrobe.filter { it.category == cat } }
        }

        val tops = pool(Category.TOPS)
        val layers = pool(Category.LAYERS)
        val shoes = pool(Category.SHOES)
        val bottoms = pool(Category.BOTTOMS)
        val dresses = pool(Category.DRESSES)

        val baseShirtOptions: List<Garment?> = when {
            tops.isNotEmpty() -> tops
            layers.isNotEmpty() -> layers
            dresses.isNotEmpty() -> dresses
            else -> listOf(null)
        }
        val shoeOptions: List<Garment?> = shoes.ifEmpty { listOf(null) }
        val pantsOptions: List<Garment?> = bottoms.ifEmpty { listOf(null) }

        val candidates = mutableListOf<CandidateSlots>()

        for (base in baseShirtOptions) {
            val comboCandidates = if (base != null && base.category != Category.DRESSES) {
                comboTopwearPoolFor(base, layers, tops)
            } else {
                emptyList()
            }

            for (shoe in shoeOptions) {
                for (pant in pantsOptions) {
                    val solo = CandidateSlots(
                        shirtBase = base,
                        shirtCombo = null,
                        footwear = shoe,
                        pants = pant,
                    )
                    if (solo.pieces.size >= 2) {
                        candidates += solo
                    }

                    if (base != null && comboCandidates.isNotEmpty()) {
                        val anchorPieces = listOfNotNull(base, shoe, pant)
                        val topLayers = comboCandidates
                            .sortedByDescending { layer ->
                                val outerBonus = if (layer.category == Category.LAYERS) 4 else 0
                                harmonyScore(anchorPieces + layer, undertone) + outerBonus
                            }
                            .take(2)

                        for (layer in topLayers) {
                            val layered = CandidateSlots(
                                shirtBase = base,
                                shirtCombo = layer,
                                footwear = shoe,
                                pants = pant,
                            )
                            if (layered.pieces.size >= 2) {
                                candidates += layered
                            }
                        }
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            return organizeIntoDailyMix(wardrobe.take(3), occasion)
        }

        val wantsComboLayer = weather.prefersLayer ||
            occasion == Occasion.WORK ||
            occasion == Occasion.EVENT

        val ranked = candidates
            .distinctBy { it.ids }
            .sortedByDescending { cand ->
                val pieces = cand.pieces
                val baseScore = harmonyScore(pieces, undertone)
                val occasionBonus = if (occasion != null) {
                    pieces.count { occasion in it.occasions } * 4
                } else {
                    0
                }
                val filledBoxesBonus =
                    (if (cand.shirtBase != null) 4 else 0) +
                        (if (cand.footwear != null) 4 else 0) +
                        (if (cand.pants != null) 4 else 0)

                val comboScore = when {
                    cand.shirtCombo != null && wantsComboLayer && occasion != Occasion.SPORT -> {
                        val blazerOverShirtBonus =
                            if (cand.shirtBase?.category == Category.TOPS &&
                                cand.shirtCombo.category == Category.LAYERS
                            ) 6 else 3
                        blazerOverShirtBonus
                    }
                    cand.shirtCombo == null && (!wantsComboLayer || occasion == Occasion.SPORT) -> 4
                    cand.shirtCombo != null && occasion == Occasion.SPORT -> -6
                    else -> 0
                }

                baseScore + occasionBonus + filledBoxesBonus + comboScore
            }

        val filtered = ranked.filterNot { it.ids in avoidIds }.ifEmpty { ranked }
        val topTier = filtered.take(minOf(6, filtered.size))
        val chosen = topTier[variationSeed.mod(topTier.size)]
        val chosenPieces = chosen.pieces

        return DailyMix(
            shirtBase = chosen.shirtBase,
            shirtCombo = chosen.shirtCombo,
            footwear = chosen.footwear,
            pants = chosen.pants,
            titleRes = titleFor(chosenPieces),
            subtitleRes = subtitleFor(occasion),
        )
    }

    /**
     * Returns `true` when the user owns at least one additional topwear piece (`LAYERS` or `TOPS`)
     * that can be paired with [current]'s shirt in the Shirt box.
     */
    fun canComboShirt(current: DailyMix, wardrobe: List<Garment>): Boolean {
        val base = current.shirtBase ?: return false
        if (base.category == Category.DRESSES) return false
        return wardrobe.any {
            it.id != base.id && (it.category == Category.LAYERS || it.category == Category.TOPS)
        }
    }

    /**
     * Toggles the topwear combo layer inside the Shirt box (e.g., adding an Everyday blazer over a
     * white Cotton shirt, or returning to a solo shirt) while locking Footwear and Pants.
     */
    fun toggleShirtCombo(
        current: DailyMix,
        wardrobe: List<Garment>,
        occasion: Occasion?,
        undertone: Undertone?,
    ): DailyMix {
        if (current.shirtCombo != null) {
            val updatedPieces = listOfNotNull(current.shirtBase, current.footwear, current.pants)
            return current.copy(
                shirtCombo = null,
                titleRes = titleFor(updatedPieces),
                subtitleRes = subtitleFor(occasion),
            )
        }

        val base = current.shirtBase ?: return current
        val allLayers = wardrobe.filter { it.category == Category.LAYERS && it.id != base.id }
        val allOtherTops = wardrobe.filter { it.category == Category.TOPS && it.id != base.id }
        val candidates = (allLayers + allOtherTops).distinctBy { it.id }
        if (candidates.isEmpty()) return current

        val locked = listOfNotNull(base, current.footwear, current.pants)
        val bestCombo = candidates.maxWithOrNull(
            compareBy<Garment> { it.category == Category.LAYERS }
                .thenBy { occasion == null || it.occasions.isEmpty() || occasion in it.occasions }
                .thenBy { candidate -> harmonyScore(locked + candidate, undertone) }
        ) ?: return current

        val updatedPieces = listOfNotNull(base, bestCombo, current.footwear, current.pants)
        return current.copy(
            shirtCombo = bestCombo,
            titleRes = titleFor(updatedPieces),
            subtitleRes = subtitleFor(occasion),
        )
    }

    /**
     * Swaps only the targeted [DailyMixSlot] within its dedicated category box while locking all
     * other boxes in place.
     */
    fun swapSlot(
        current: DailyMix,
        slot: DailyMixSlot,
        wardrobe: List<Garment>,
        occasion: Occasion?,
        undertone: Undertone?,
    ): DailyMix {
        return when (slot) {
            DailyMixSlot.SHIRT_PRIMARY -> {
                val target = current.shirtBase
                val excludedIds = setOfNotNull(current.shirtCombo?.id, current.footwear?.id, current.pants?.id)
                val primaryPool = wardrobe.filter { it.category == Category.TOPS && it.id !in excludedIds }
                    .ifEmpty { wardrobe.filter { it.category == Category.LAYERS && it.id !in excludedIds } }
                val locked = listOfNotNull(current.shirtCombo, current.footwear, current.pants)
                val next = pickNextInSlot(target, primaryPool, locked, occasion, undertone) ?: return current
                val updated = current.copy(shirtBase = next)
                updated.copy(titleRes = titleFor(updated.garments), subtitleRes = subtitleFor(occasion))
            }

            DailyMixSlot.SHIRT_COMBO -> {
                val target = current.shirtCombo ?: return toggleShirtCombo(current, wardrobe, occasion, undertone)
                val excludedIds = setOfNotNull(current.shirtBase?.id, current.footwear?.id, current.pants?.id)
                val layersFirst = wardrobe.filter { it.category == Category.LAYERS && it.id !in excludedIds }
                val otherTops = wardrobe.filter { it.category == Category.TOPS && it.id !in excludedIds }
                val comboPool = (layersFirst + otherTops).distinctBy { it.id }
                val locked = listOfNotNull(current.shirtBase, current.footwear, current.pants)
                val next = pickNextInSlot(
                    target = target,
                    pool = comboPool,
                    locked = locked,
                    occasion = occasion,
                    undertone = undertone,
                    preferOuterLayer = true,
                ) ?: return current
                val updated = current.copy(shirtCombo = next)
                updated.copy(titleRes = titleFor(updated.garments), subtitleRes = subtitleFor(occasion))
            }

            DailyMixSlot.FOOTWEAR -> {
                val target = current.footwear
                val shoePool = wardrobe.filter { it.category == Category.SHOES }
                val locked = listOfNotNull(current.shirtBase, current.shirtCombo, current.pants)
                val next = pickNextInSlot(target, shoePool, locked, occasion, undertone) ?: return current
                val updated = current.copy(footwear = next)
                updated.copy(titleRes = titleFor(updated.garments), subtitleRes = subtitleFor(occasion))
            }

            DailyMixSlot.PANTS -> {
                val target = current.pants
                val pantsPool = wardrobe.filter { it.category == Category.BOTTOMS }
                val locked = listOfNotNull(current.shirtBase, current.shirtCombo, current.footwear)
                val next = pickNextInSlot(target, pantsPool, locked, occasion, undertone) ?: return current
                val updated = current.copy(pants = next)
                updated.copy(titleRes = titleFor(updated.garments), subtitleRes = subtitleFor(occasion))
            }
        }
    }

    private fun comboTopwearPoolFor(
        base: Garment,
        layers: List<Garment>,
        tops: List<Garment>,
    ): List<Garment> {
        val outerLayers = layers.filter { it.id != base.id }
        val knitOrOvershirtTops = tops.filter { candidate ->
            candidate.id != base.id && isLayerableTop(base = base, over = candidate)
        }
        return (outerLayers + knitOrOvershirtTops).distinctBy { it.id }
    }

    private fun isLayerableTop(base: Garment, over: Garment): Boolean {
        val overLower = over.name.lowercase(Locale.ROOT)
        val baseLower = base.name.lowercase(Locale.ROOT)
        val overIsSweaterOrVest = listOf("sweater", "knit", "cardigan", "vest", "hoodie", "overshirt", "jacket", "blazer")
            .any { it in overLower }
        val baseIsShirtOrTee = listOf("shirt", "tee", "t-shirt", "polo", "tank", "cami")
            .any { it in baseLower }
        return overIsSweaterOrVest && baseIsShirtOrTee
    }

    private fun pickNextInSlot(
        target: Garment?,
        pool: List<Garment>,
        locked: List<Garment>,
        occasion: Occasion?,
        undertone: Undertone?,
        preferOuterLayer: Boolean = false,
    ): Garment? {
        val alternatives = pool.filter { it.id != target?.id }
        if (alternatives.isEmpty()) return target

        val ordered = alternatives.sortedWith(
            compareByDescending<Garment> { preferOuterLayer && it.category == Category.LAYERS }
                .thenByDescending { occasion == null || it.occasions.isEmpty() || occasion in it.occasions }
                .thenByDescending { candidate -> harmonyScore(locked + candidate, undertone) }
                .thenBy { it.id }
        )

        if (target == null) return ordered.first()

        val allInSlot = (listOf(target) + ordered).distinctBy { it.id }
        val currentIdx = allInSlot.indexOfFirst { it.id == target.id }.coerceAtLeast(0)
        return allInSlot[(currentIdx + 1) % allInSlot.size]
    }

    /**
     * Finds up to 3 compatible items owned by the user for the Item Detail "Goes well with" row.
     */
    fun goesWellWith(
        item: Garment,
        wardrobe: List<Garment>,
        undertone: Undertone?,
    ): PairingsResult {
        val desiredCategories = when (item.category) {
            Category.TOPS -> listOf(Category.LAYERS, Category.SHOES, Category.BOTTOMS)
            Category.BOTTOMS -> listOf(Category.TOPS, Category.LAYERS, Category.SHOES)
            Category.DRESSES -> listOf(Category.LAYERS, Category.SHOES, Category.TOPS)
            Category.LAYERS -> listOf(Category.TOPS, Category.SHOES, Category.BOTTOMS)
            Category.SHOES -> listOf(Category.TOPS, Category.LAYERS, Category.BOTTOMS)
        }

        val picked = mutableListOf<Garment>()
        for (cat in desiredCategories) {
            val best = wardrobe
                .filter { it.category == cat && it.id != item.id && it !in picked }
                .maxByOrNull { candidate ->
                    val sharedOccasions = item.occasions.intersect(candidate.occasions).size * 3
                    pairScore(item.color, candidate.color, undertone) + sharedOccasions
                }
            if (best != null) picked += best
        }

        if (picked.size < 3) {
            val extras = wardrobe
                .filter { it.id != item.id && it !in picked }
                .sortedByDescending { pairScore(item.color, it.color, undertone) }
                .take(3 - picked.size)
            picked += extras
        }

        val noteRes = when (item.color.temperature) {
            Temperature.WARM -> R.string.detail_pair_note_warm
            Temperature.COOL -> R.string.detail_pair_note_cool
            Temperature.NEUTRAL -> R.string.detail_pair_note_neutral
        }
        return PairingsResult(picked.take(3), noteRes)
    }

    private fun harmonyScore(pieces: List<Garment>, undertone: Undertone?): Int {
        if (pieces.isEmpty()) return 0
        var score = 10
        val colors = pieces.map { it.color }
        val nonNeutrals = colors.filterNot { it.isNeutral }
        // At most one statement accent colour keeps daily outfits effortless & wearable
        score += when (nonNeutrals.size) {
            0 -> 8
            1 -> 10
            2 -> 2
            else -> -6
        }
        var pairTotal = 0
        var pairCount = 0
        for (i in colors.indices) {
            for (j in i + 1 until colors.size) {
                pairTotal += pairScore(colors[i], colors[j], undertone)
                pairCount++
            }
        }
        // Normalize pair score by pair count so 4-piece outfits and 3-piece outfits compete fairly
        if (pairCount > 0) {
            score += (pairTotal * 3) / pairCount
        }
        // Face-framing pieces (tops, layers, dresses) flatter user's skin undertone
        if (undertone != null) {
            val topwear = pieces.filter { it.category in setOf(Category.TOPS, Category.LAYERS, Category.DRESSES) }
            if (topwear.isNotEmpty()) {
                score += topwear.sumOf { undertoneBonus(it.color, undertone) } / topwear.size
            }
        }
        return score
    }

    private fun pairScore(a: GarmentColor, b: GarmentColor, undertone: Undertone?): Int {
        var s = 0
        if (a.isNeutral || b.isNeutral) s += 5
        if (a != b) s += 2 // subtle contrast beats head-to-toe identical swatch
        if (a.temperature == b.temperature || a.temperature == Temperature.NEUTRAL || b.temperature == Temperature.NEUTRAL) {
            s += 4
        }
        if (undertone != null) {
            s += undertoneBonus(b, undertone) / 2
        }
        return s
    }

    private fun undertoneBonus(color: GarmentColor, undertone: Undertone): Int = when (undertone) {
        Undertone.WARM -> when (color.temperature) {
            Temperature.WARM -> 5
            Temperature.NEUTRAL -> 3
            Temperature.COOL -> 0
        }
        Undertone.COOL -> when (color.temperature) {
            Temperature.COOL -> 5
            Temperature.NEUTRAL -> 3
            Temperature.WARM -> 0
        }
        Undertone.NEUTRAL -> 3
    }

    @StringRes
    private fun titleFor(pieces: List<Garment>): Int {
        val colors = pieces.map { it.color }
        val hasLayer = pieces.any { it.category == Category.LAYERS }
        return when {
            hasLayer && colors.all { it.isNeutral } -> R.string.mix_title_soft_structure
            colors.any { it.temperature == Temperature.WARM } && colors.none { it.temperature == Temperature.COOL && !it.isNeutral } ->
                R.string.mix_title_warm_harmony
            colors.any { it == GarmentColor.WHITE || it == GarmentColor.CREAM } &&
                colors.any { it == GarmentColor.CHARCOAL || it == GarmentColor.BLACK || it == GarmentColor.NAVY } ->
                R.string.mix_title_clean_contrast
            colors.any { it.temperature == Temperature.COOL } -> R.string.mix_title_cool_polish
            else -> R.string.mix_title_everyday_ease
        }
    }

    @StringRes
    private fun subtitleFor(occasion: Occasion?): Int = when (occasion) {
        Occasion.WORK -> R.string.mix_sub_work
        Occasion.CASUAL -> R.string.mix_sub_casual
        Occasion.SPORT -> R.string.mix_sub_sport
        Occasion.EVENT -> R.string.mix_sub_event
        null -> R.string.mix_sub_elevated
    }

    /** Formats a stored centimetre value according to [units]. */
    fun formatMeasurement(cmValue: Double, isLength: Boolean, units: Units): String {
        if (!isLength) {
            return cmValue.roundToInt().toString()
        }
        return when (units) {
            Units.CM -> "${cmValue.roundToInt()} cm"
            Units.INCH -> {
                val inches = cmValue / 2.54
                val roundedHalf = (inches * 2.0).roundToInt() / 2.0
                val text = if (roundedHalf % 1.0 == 0.0) {
                    roundedHalf.roundToInt().toString()
                } else {
                    String.format(Locale.US, "%.1f", roundedHalf)
                }
                "$text in"
            }
        }
    }

    /** Step size stored in cm for a single + or − tap. */
    fun stepCm(type: MeasurementType, units: Units): Double {
        if (!type.isLength) return 1.0
        return when (units) {
            Units.CM -> 1.0
            Units.INCH -> 1.27 // 0.5 inch increments
        }
    }

    fun stepLabel(isLength: Boolean, units: Units): String {
        if (!isLength) return "1"
        return when (units) {
            Units.CM -> "1 cm"
            Units.INCH -> "0.5 in"
        }
    }
}
