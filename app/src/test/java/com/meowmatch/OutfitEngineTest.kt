package com.meowmatch

import com.meowmatch.data.AccountProvider
import com.meowmatch.data.AppSettings
import com.meowmatch.data.Category
import com.meowmatch.data.Occasion
import com.meowmatch.data.SeedData
import com.meowmatch.data.Undertone
import com.meowmatch.data.Units
import com.meowmatch.domain.DailyMixSlot
import com.meowmatch.domain.GoogleAccountAuthManager
import com.meowmatch.domain.LocalWeatherService
import com.meowmatch.domain.OutfitEngine
import com.meowmatch.domain.WeatherCondition
import com.meowmatch.domain.WeatherPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class OutfitEngineTest {

    private val demoGarments = SeedData.wardrobe(now = 1_700_000_000_000L).garments

    @Test
    fun buildDailyMix_organizesOwnedWardrobeIntoThreeDedicatedBoxesInOrder() {
        val mix = OutfitEngine.buildDailyMix(
            wardrobe = demoGarments,
            occasion = Occasion.WORK,
            weather = WeatherPreset.COOL_AC,
            undertone = Undertone.WARM,
        )
        assertNotNull(mix)

        // Box 1 - Shirts: a base topwear piece, optionally comboed with a second topwear layer
        val shirtBase = mix!!.shirtBase
        assertNotNull(shirtBase)
        assertTrue(shirtBase!!.category in setOf(Category.TOPS, Category.LAYERS, Category.DRESSES))
        mix.shirtCombo?.let { combo ->
            assertTrue(combo.category in setOf(Category.TOPS, Category.LAYERS))
            assertNotEquals(shirtBase.id, combo.id)
        }

        // Box 2 - Footwear, Box 3 - Pants
        assertEquals(Category.SHOES, mix.footwear?.category)
        assertEquals(Category.BOTTOMS, mix.pants?.category)

        // Flattened order is always Shirts (+ combo) -> Footwear -> Pants
        val expectedOrder = listOfNotNull(mix.shirtBase, mix.shirtCombo, mix.footwear, mix.pants)
        assertEquals(expectedOrder.map { it.id }, mix.garmentIds)

        val pieces = mix.garments
        assertTrue(pieces.size in 2..4)
        assertEquals(pieces.size, pieces.map { it.id }.distinct().size)
        assertTrue(pieces.all { owned -> demoGarments.any { it.id == owned.id } })
    }

    @Test
    fun organizeIntoDailyMix_routesEachCategoryToItsOwnBox() {
        val shirt = demoGarments.first { it.id == "seed-shirt" }
        val blazer = demoGarments.first { it.id == "seed-blazer" }
        val loafers = demoGarments.first { it.id == "seed-loafers" }
        val trousers = demoGarments.first { it.id == "seed-trousers" }

        // Deliberately scrambled input order
        val mix = OutfitEngine.organizeIntoDailyMix(
            pieces = listOf(trousers, shirt, loafers, blazer),
            occasion = Occasion.WORK,
        )

        assertEquals(shirt.id, mix.shirtBase?.id)
        assertEquals(blazer.id, mix.shirtCombo?.id)
        assertEquals(loafers.id, mix.footwear?.id)
        assertEquals(trousers.id, mix.pants?.id)
        assertEquals(
            listOf(shirt.id, blazer.id, loafers.id, trousers.id),
            mix.garmentIds,
        )
    }

    @Test
    fun mixAnotherOutfit_variesCombinationWithAvoidHistory() {
        val first = OutfitEngine.buildDailyMix(
            wardrobe = demoGarments,
            occasion = Occasion.CASUAL,
            weather = WeatherPreset.WARM_HUMID,
            undertone = Undertone.NEUTRAL,
            variationSeed = 0,
        )!!
        val second = OutfitEngine.buildDailyMix(
            wardrobe = demoGarments,
            occasion = Occasion.CASUAL,
            weather = WeatherPreset.WARM_HUMID,
            undertone = Undertone.NEUTRAL,
            variationSeed = 1,
            avoidIds = setOf(first.garmentIds),
        )!!
        assertNotEquals(first.garmentIds, second.garmentIds)
    }

    @Test
    fun toggleShirtCombo_layersTopwearOverShirtAndLocksFootwearAndPants() {
        val shirt = demoGarments.first { it.id == "seed-shirt" }
        val loafers = demoGarments.first { it.id == "seed-loafers" }
        val trousers = demoGarments.first { it.id == "seed-trousers" }
        val solo = OutfitEngine.organizeIntoDailyMix(
            pieces = listOf(shirt, loafers, trousers),
            occasion = Occasion.WORK,
        )
        assertNull(solo.shirtCombo)
        assertTrue(OutfitEngine.canComboShirt(solo, demoGarments))

        // Combo on: a second topwear layer joins the Shirt box (e.g. a blazer over the white shirt)
        val comboed = OutfitEngine.toggleShirtCombo(
            current = solo,
            wardrobe = demoGarments,
            occasion = Occasion.WORK,
            undertone = Undertone.WARM,
        )
        val combo = comboed.shirtCombo
        assertNotNull(combo)
        assertTrue(combo!!.category in setOf(Category.TOPS, Category.LAYERS))
        assertNotEquals(shirt.id, combo.id)
        assertEquals(shirt.id, comboed.shirtBase?.id)
        assertEquals(loafers.id, comboed.footwear?.id)
        assertEquals(trousers.id, comboed.pants?.id)
        assertEquals(listOf(shirt.id, combo.id, loafers.id, trousers.id), comboed.garmentIds)

        // Combo off: back to a solo shirt, other boxes still untouched
        val backToSolo = OutfitEngine.toggleShirtCombo(
            current = comboed,
            wardrobe = demoGarments,
            occasion = Occasion.WORK,
            undertone = Undertone.WARM,
        )
        assertNull(backToSolo.shirtCombo)
        assertEquals(listOf(shirt.id, loafers.id, trousers.id), backToSolo.garmentIds)
    }

    @Test
    fun canComboShirt_isFalseForDressBaseAndEmptyShirtBox() {
        val dress = demoGarments.first { it.id == "seed-dress" }
        val loafers = demoGarments.first { it.id == "seed-loafers" }
        val dressMix = OutfitEngine.organizeIntoDailyMix(listOf(dress, loafers))
        assertEquals(dress.id, dressMix.shirtBase?.id)
        assertFalse(OutfitEngine.canComboShirt(dressMix, demoGarments))

        val noShirtMix = OutfitEngine.organizeIntoDailyMix(
            listOf(loafers, demoGarments.first { it.id == "seed-trousers" }),
        )
        assertNull(noShirtMix.shirtBase)
        assertFalse(OutfitEngine.canComboShirt(noShirtMix, demoGarments))
    }

    @Test
    fun swapSlot_changesOnlyTargetedBoxAndLocksTheOtherBoxes() {
        val shirt = demoGarments.first { it.id == "seed-shirt" }
        val blazer = demoGarments.first { it.id == "seed-blazer" }
        val loafers = demoGarments.first { it.id == "seed-loafers" }
        val trousers = demoGarments.first { it.id == "seed-trousers" }
        val initial = OutfitEngine.organizeIntoDailyMix(
            pieces = listOf(shirt, blazer, loafers, trousers),
            occasion = null,
        )

        fun swap(slot: DailyMixSlot) = OutfitEngine.swapSlot(
            current = initial,
            slot = slot,
            wardrobe = demoGarments,
            occasion = null,
            undertone = null,
        )

        val swappedShirt = swap(DailyMixSlot.SHIRT_PRIMARY)
        assertNotEquals(initial.shirtBase?.id, swappedShirt.shirtBase?.id)
        assertEquals(Category.TOPS, swappedShirt.shirtBase?.category)
        assertEquals(initial.shirtCombo?.id, swappedShirt.shirtCombo?.id)
        assertEquals(initial.footwear?.id, swappedShirt.footwear?.id)
        assertEquals(initial.pants?.id, swappedShirt.pants?.id)

        val swappedCombo = swap(DailyMixSlot.SHIRT_COMBO)
        assertNotEquals(initial.shirtCombo?.id, swappedCombo.shirtCombo?.id)
        assertEquals(initial.shirtBase?.id, swappedCombo.shirtBase?.id)
        assertEquals(initial.footwear?.id, swappedCombo.footwear?.id)
        assertEquals(initial.pants?.id, swappedCombo.pants?.id)

        val swappedFootwear = swap(DailyMixSlot.FOOTWEAR)
        assertNotEquals(initial.footwear?.id, swappedFootwear.footwear?.id)
        assertEquals(Category.SHOES, swappedFootwear.footwear?.category)
        assertEquals(initial.shirtBase?.id, swappedFootwear.shirtBase?.id)
        assertEquals(initial.shirtCombo?.id, swappedFootwear.shirtCombo?.id)
        assertEquals(initial.pants?.id, swappedFootwear.pants?.id)

        val swappedPants = swap(DailyMixSlot.PANTS)
        assertNotEquals(initial.pants?.id, swappedPants.pants?.id)
        assertEquals(Category.BOTTOMS, swappedPants.pants?.category)
        assertEquals(initial.shirtBase?.id, swappedPants.shirtBase?.id)
        assertEquals(initial.shirtCombo?.id, swappedPants.shirtCombo?.id)
        assertEquals(initial.footwear?.id, swappedPants.footwear?.id)
    }

    @Test
    fun goesWellWith_returnsThreeComplementaryOwnedPieces() {
        val target = demoGarments.first()
        val pairings = OutfitEngine.goesWellWith(target, demoGarments, Undertone.WARM)
        assertEquals(3, pairings.items.size)
        assertFalse(pairings.items.any { it.id == target.id })
        assertEquals(3, pairings.items.map { it.category }.distinct().size)
    }

    @Test
    fun formatMeasurement_convertsCmAndInchesAndKeepsShoeSizeUnitless() {
        assertEquals("80 cm", OutfitEngine.formatMeasurement(80.0, isLength = true, units = Units.CM))
        assertEquals("31.5 in", OutfitEngine.formatMeasurement(80.0, isLength = true, units = Units.INCH))
        assertEquals("39", OutfitEngine.formatMeasurement(39.0, isLength = false, units = Units.INCH))
    }

    @Test
    fun localWeatherService_classifiesConditionsAndMapsOutfitPresets() {
        val tropicalAfternoon = LocalWeatherService.classifyCondition(
            tempC = 31.2,
            humidity = 75,
            windKmh = 8.0,
            weatherCode = 1,
            isDay = true,
        )
        assertEquals(WeatherCondition.HOT_HUMID, tropicalAfternoon)
        assertEquals(
            WeatherPreset.WARM_HUMID,
            LocalWeatherService.mapToWeatherPreset(31.2, tropicalAfternoon),
        )

        val rainShowers = LocalWeatherService.classifyCondition(
            tempC = 25.0,
            humidity = 88,
            windKmh = 14.0,
            weatherCode = 80,
            isDay = true,
        )
        assertEquals(WeatherCondition.DRIZZLE, rainShowers)
        assertEquals(
            WeatherPreset.BREEZY_RAIN,
            LocalWeatherService.mapToWeatherPreset(25.0, rainShowers),
        )

        val coolMorning = LocalWeatherService.classifyCondition(
            tempC = 17.5,
            humidity = 55,
            windKmh = 6.0,
            weatherCode = 0,
            isDay = true,
        )
        assertEquals(WeatherCondition.COOL, coolMorning)
        assertEquals(
            WeatherPreset.COOL_AC,
            LocalWeatherService.mapToWeatherPreset(17.5, coolMorning),
        )
    }

    @Test
    fun googleAccountAuth_derivesCleanDisplayNameAndInitials() {
        val derived = GoogleAccountAuthManager.displayNameFromEmail("eduard.wilhelm@gmail.com")
        assertEquals("Eduard Wilhelm", derived)

        val settings = AppSettings(
            loggedIn = true,
            name = derived,
            email = "eduard.wilhelm@gmail.com",
            accountProvider = AccountProvider.GOOGLE,
        )
        assertEquals("EW", settings.initials)
        assertEquals("Eduard", settings.firstName)
    }
}
