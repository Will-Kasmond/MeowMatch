package com.meowmatch.data

import com.meowmatch.R

/** Demo wardrobe (matches the Figma prototype) and the community feed. */
object SeedData {

    fun wardrobe(now: Long = System.currentTimeMillis()): WardrobeData {
        var t = now
        fun g(id: String, name: String, c: Category, col: GarmentColor, vararg o: Occasion) =
            Garment(id, name, c, col, occasions = o.toSet(), addedAt = t--)

        val garments = listOf(
            g("seed-sweater", "Cable-knit sweater", Category.TOPS, GarmentColor.CREAM, Occasion.CASUAL, Occasion.WORK),
            g("seed-trousers", "Tailored trousers", Category.BOTTOMS, GarmentColor.CHARCOAL, Occasion.WORK, Occasion.EVENT),
            g("seed-shirt", "Cotton shirt", Category.TOPS, GarmentColor.WHITE, Occasion.WORK, Occasion.CASUAL, Occasion.EVENT),
            g("seed-jeans", "Straight-leg jeans", Category.BOTTOMS, GarmentColor.BLUE, Occasion.CASUAL),
            g("seed-blazer", "Everyday blazer", Category.LAYERS, GarmentColor.OAT, Occasion.WORK, Occasion.EVENT),
            g("seed-loafers", "Leather loafers", Category.SHOES, GarmentColor.CHOCOLATE, Occasion.WORK, Occasion.CASUAL, Occasion.EVENT),
            g("seed-dress", "Wrap midi dress", Category.DRESSES, GarmentColor.NAVY, Occasion.EVENT, Occasion.WORK),
            g("seed-tee", "Relaxed tee", Category.TOPS, GarmentColor.GREY, Occasion.CASUAL, Occasion.SPORT),
            g("seed-joggers", "Track joggers", Category.BOTTOMS, GarmentColor.BLACK, Occasion.SPORT, Occasion.CASUAL),
            g("seed-sneakers", "White sneakers", Category.SHOES, GarmentColor.WHITE, Occasion.CASUAL, Occasion.SPORT),
            g("seed-cardigan", "Soft cardigan", Category.LAYERS, GarmentColor.PINK, Occasion.CASUAL),
            g("seed-skirt", "Pleated skirt", Category.BOTTOMS, GarmentColor.BEIGE, Occasion.WORK, Occasion.CASUAL),
        )
        val looks = listOf(
            SavedLook("look-soft-structure", "Soft structure", listOf("seed-sweater", "seed-trousers", "seed-loafers"), savedAt = now),
            SavedLook("look-c1", "", communityLookId = "amelie", savedAt = now - 1),
            SavedLook("look-c2", "", communityLookId = "kai", savedAt = now - 2),
            SavedLook("look-c3", "", communityLookId = "zuri", savedAt = now - 3),
        )
        return WardrobeData(garments, looks)
    }

    val community: List<CommunityLook> = listOf(
        CommunityLook(
            "amelie", "Amélie R.", "Paris", R.string.look_soft_tailoring, R.string.look_soft_tailoring_note,
            setOf(DiscoverTag.MINIMAL, DiscoverTag.WORKWEAR), StylePreference.FEMININE,
            listOf(Category.TOPS to GarmentColor.CREAM, Category.BOTTOMS to GarmentColor.CHARCOAL, Category.SHOES to GarmentColor.CHOCOLATE),
        ),
        CommunityLook(
            "kai", "Kai M.", "Seoul", R.string.look_weekend_ease, R.string.look_weekend_ease_note,
            setOf(DiscoverTag.STREETWEAR, DiscoverTag.TRENDING), null,
            listOf(Category.TOPS to GarmentColor.WHITE, Category.BOTTOMS to GarmentColor.BLUE, Category.SHOES to GarmentColor.WHITE),
        ),
        CommunityLook(
            "zuri", "Zuri A.", "London", R.string.look_off_duty_layers, R.string.look_off_duty_layers_note,
            setOf(DiscoverTag.MINIMAL, DiscoverTag.TRENDING), StylePreference.FEMININE,
            listOf(Category.LAYERS to GarmentColor.OAT, Category.BOTTOMS to GarmentColor.BLUE, Category.SHOES to GarmentColor.CHOCOLATE),
        ),
        CommunityLook(
            "sofia", "Sofia L.", "Copenhagen", R.string.look_playful_prep, R.string.look_playful_prep_note,
            setOf(DiscoverTag.TRENDING), StylePreference.FEMININE,
            listOf(Category.TOPS to GarmentColor.PINK, Category.BOTTOMS to GarmentColor.BEIGE, Category.SHOES to GarmentColor.CHOCOLATE),
        ),
        CommunityLook(
            "daniel", "Daniel O.", "Lagos", R.string.look_clean_lines, R.string.look_clean_lines_note,
            setOf(DiscoverTag.WORKWEAR, DiscoverTag.MINIMAL), StylePreference.MASCULINE,
            listOf(Category.LAYERS to GarmentColor.NAVY, Category.BOTTOMS to GarmentColor.GREY, Category.SHOES to GarmentColor.WHITE),
        ),
        CommunityLook(
            "hiro", "Hiro T.", "Tokyo", R.string.look_quiet_utility, R.string.look_quiet_utility_note,
            setOf(DiscoverTag.STREETWEAR), StylePreference.MASCULINE,
            listOf(Category.LAYERS to GarmentColor.OLIVE, Category.TOPS to GarmentColor.BLACK, Category.BOTTOMS to GarmentColor.CHARCOAL),
        ),
        CommunityLook(
            "arif", "Arif H.", "Kuala Lumpur", R.string.look_linen_breeze, R.string.look_linen_breeze_note,
            setOf(DiscoverTag.MINIMAL, DiscoverTag.WORKWEAR, DiscoverTag.TRENDING), null,
            listOf(Category.TOPS to GarmentColor.WHITE, Category.BOTTOMS to GarmentColor.BEIGE, Category.SHOES to GarmentColor.BROWN),
        ),
    )

    fun communityLook(id: String?): CommunityLook? = community.firstOrNull { it.id == id }
}
