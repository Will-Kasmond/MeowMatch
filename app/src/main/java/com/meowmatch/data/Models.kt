package com.meowmatch.data

import androidx.annotation.StringRes
import com.meowmatch.R
import kotlinx.serialization.Serializable

enum class Category(@StringRes val label: Int, val measurements: List<MeasurementType>) {
    TOPS(R.string.category_tops, listOf(MeasurementType.CHEST, MeasurementType.LENGTH, MeasurementType.SLEEVE)),
    BOTTOMS(R.string.category_bottoms, listOf(MeasurementType.WAIST, MeasurementType.RISE, MeasurementType.INSEAM)),
    DRESSES(R.string.category_dresses, listOf(MeasurementType.BUST, MeasurementType.WAIST, MeasurementType.DRESS_LENGTH)),
    LAYERS(R.string.category_layers, listOf(MeasurementType.CHEST, MeasurementType.LENGTH, MeasurementType.SLEEVE)),
    SHOES(R.string.category_shoes, listOf(MeasurementType.SHOE_SIZE, MeasurementType.FOOT_LENGTH, MeasurementType.FOOT_WIDTH)),
}

/**
 * Garment measurement. Lengths are always stored in centimetres and converted for display.
 * [start] is the value a stepper jumps to on the first "+" tap (Phase 3 fix #6).
 */
enum class MeasurementType(@StringRes val label: Int, val start: Double, val isLength: Boolean = true) {
    CHEST(R.string.measure_chest, 90.0),
    LENGTH(R.string.measure_length, 65.0),
    SLEEVE(R.string.measure_sleeve, 60.0),
    WAIST(R.string.measure_waist, 80.0),
    RISE(R.string.measure_rise, 25.0),
    INSEAM(R.string.measure_inseam, 75.0),
    BUST(R.string.measure_bust, 88.0),
    DRESS_LENGTH(R.string.measure_length, 100.0),
    SHOE_SIZE(R.string.measure_shoe_size, 39.0, isLength = false),
    FOOT_LENGTH(R.string.measure_foot_length, 24.0),
    FOOT_WIDTH(R.string.measure_foot_width, 9.0),
}

enum class Temperature { WARM, COOL, NEUTRAL }

/** Named colours. Every swatch is always shown together with its text label (never colour alone). */
enum class GarmentColor(
    @StringRes val label: Int,
    val argb: Long,
    val isNeutral: Boolean,
    val temperature: Temperature,
) {
    WHITE(R.string.color_white, 0xFFFFFFFF, true, Temperature.NEUTRAL),
    CREAM(R.string.color_cream, 0xFFF3E9D2, true, Temperature.WARM),
    OAT(R.string.color_oat, 0xFFD9C8A9, true, Temperature.WARM),
    BEIGE(R.string.color_beige, 0xFFD2B48C, true, Temperature.WARM),
    BROWN(R.string.color_brown, 0xFF8A5A3B, true, Temperature.WARM),
    CHOCOLATE(R.string.color_chocolate, 0xFF4E3224, true, Temperature.WARM),
    GREY(R.string.color_grey, 0xFF9A9A9E, true, Temperature.COOL),
    CHARCOAL(R.string.color_charcoal, 0xFF3C3D42, true, Temperature.COOL),
    BLACK(R.string.color_black, 0xFF1B1B1D, true, Temperature.NEUTRAL),
    NAVY(R.string.color_navy, 0xFF1F2A4A, true, Temperature.COOL),
    BLUE(R.string.color_blue, 0xFF5B7FB0, true, Temperature.COOL), // denim behaves like a neutral
    PINK(R.string.color_pink, 0xFFE9A8BD, false, Temperature.COOL),
    RED(R.string.color_red, 0xFFB3283A, false, Temperature.WARM),
    YELLOW(R.string.color_yellow, 0xFFE8C547, false, Temperature.WARM),
    OLIVE(R.string.color_olive, 0xFF6B6A3A, false, Temperature.WARM),
    GREEN(R.string.color_green, 0xFF4F7A5A, false, Temperature.COOL),
    PURPLE(R.string.color_purple, 0xFF7A5C9E, false, Temperature.COOL),
}

enum class Occasion(@StringRes val label: Int) {
    WORK(R.string.occasion_work),
    CASUAL(R.string.occasion_casual),
    SPORT(R.string.occasion_sport),
    EVENT(R.string.occasion_event),
}

enum class StylePreference(@StringRes val label: Int) {
    FEMININE(R.string.style_feminine),
    MASCULINE(R.string.style_masculine),
}

enum class Units(@StringRes val label: Int) {
    CM(R.string.units_cm),
    INCH(R.string.units_inch),
}

enum class Appearance(@StringRes val label: Int) {
    SYSTEM(R.string.appearance_system),
    LIGHT(R.string.appearance_light),
    DARK(R.string.appearance_dark),
}

enum class TextSize(@StringRes val label: Int, val scale: Float) {
    SMALL(R.string.text_size_small, 0.9f),
    MEDIUM(R.string.text_size_medium, 1.0f),
    LARGE(R.string.text_size_large, 1.2f),
}

enum class Undertone(@StringRes val label: Int, @StringRes val hint: Int) {
    WARM(R.string.undertone_warm, R.string.undertone_warm_hint),
    COOL(R.string.undertone_cool, R.string.undertone_cool_hint),
    NEUTRAL(R.string.undertone_neutral, R.string.undertone_neutral_hint),
}

enum class Fit(@StringRes val label: Int) {
    SLIM(R.string.fit_slim),
    REGULAR(R.string.fit_regular),
    RELAXED(R.string.fit_relaxed),
}

enum class BodyMeasurement(@StringRes val label: Int, val start: Double) {
    HEIGHT(R.string.body_height, 160.0),
    CHEST(R.string.body_chest, 88.0),
    WAIST(R.string.body_waist, 72.0),
    HIPS(R.string.body_hips, 95.0),
}

@Serializable
data class Garment(
    val id: String,
    val name: String,
    val category: Category,
    val color: GarmentColor,
    val measurements: Map<MeasurementType, Double> = emptyMap(),
    val occasions: Set<Occasion> = emptySet(),
    val photoPath: String? = null,
    val addedAt: Long,
)

@Serializable
data class SavedLook(
    val id: String,
    val name: String,
    val garmentIds: List<String> = emptyList(),
    val communityLookId: String? = null,
    val savedAt: Long,
)

@Serializable
data class WardrobeData(
    val garments: List<Garment> = emptyList(),
    val savedLooks: List<SavedLook> = emptyList(),
)

enum class DiscoverTag(@StringRes val label: Int) {
    MINIMAL(R.string.discover_minimal),
    STREETWEAR(R.string.discover_streetwear),
    WORKWEAR(R.string.discover_workwear),
    TRENDING(R.string.discover_trending),
}

/** A community look shown in Discover. [style] null means suitable for every style preference. */
data class CommunityLook(
    val id: String,
    val author: String,
    val city: String,
    @StringRes val title: Int,
    @StringRes val note: Int,
    val tags: Set<DiscoverTag>,
    val style: StylePreference?,
    val pieces: List<Pair<Category, GarmentColor>>,
)

enum class AccountProvider(@param:StringRes val badgeRes: Int) {
    GOOGLE(R.string.profile_google_badge),
    EMAIL(R.string.profile_email_badge),
    DEMO(R.string.profile_demo_badge),
}

data class AppSettings(
    val loggedIn: Boolean = false,
    val onboardingDone: Boolean = false,
    val name: String = "",
    val email: String = "",
    val accountProvider: AccountProvider? = null,
    val avatarPath: String? = null,
    val accountUid: String = "",
    val style: StylePreference? = null,
    val units: Units = Units.CM,
    val appearance: Appearance = Appearance.SYSTEM,
    val textSize: TextSize = TextSize.MEDIUM,
    val undertone: Undertone? = null,
    val fit: Fit? = null,
    val body: Map<BodyMeasurement, Double> = emptyMap(),
    val geminiApiKey: String = "",
) {
    val initials: String
        get() = (if (loggedIn) name else "")
            .split(' ')
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "MM" }

    val firstName: String
        get() = if (loggedIn) name.trim().substringBefore(' ') else ""
}
