package com.meowmatch.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.meowmatch.domain.LiveWeatherReading
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class CachedWeatherPreference(
    val useGpsWeather: Boolean = true,
    val lastReading: LiveWeatherReading? = null,
)

/** User session and preferences, persisted with DataStore. */
class SettingsRepository(context: Context) {

    private val store = context.applicationContext.settingsStore
    private val weatherJson = Json { ignoreUnknownKeys = true }

    private object Keys {
        val loggedIn = booleanPreferencesKey("logged_in")
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val name = stringPreferencesKey("name")
        val email = stringPreferencesKey("email")
        val accountProvider = stringPreferencesKey("account_provider")
        val avatarPath = stringPreferencesKey("avatar_path")
        val accountUid = stringPreferencesKey("account_uid")
        val style = stringPreferencesKey("style")
        val units = stringPreferencesKey("units")
        val appearance = stringPreferencesKey("appearance")
        val textSize = stringPreferencesKey("text_size")
        val undertone = stringPreferencesKey("undertone")
        val fit = stringPreferencesKey("fit")
        val geminiApiKey = stringPreferencesKey("gemini_api_key")
        val useGpsWeather = booleanPreferencesKey("use_gps_weather")
        val cachedLiveWeather = stringPreferencesKey("cached_live_weather")
        fun body(m: BodyMeasurement) = doublePreferencesKey("body_${m.name.lowercase()}")
    }

    val settings: Flow<AppSettings> = store.data.map { p ->
        AppSettings(
            loggedIn = p[Keys.loggedIn] ?: false,
            onboardingDone = p[Keys.onboardingDone] ?: false,
            name = p[Keys.name].orEmpty(),
            email = p[Keys.email].orEmpty(),
            accountProvider = p[Keys.accountProvider].toEnumOrNull<AccountProvider>(),
            avatarPath = p[Keys.avatarPath]?.takeIf { it.isNotBlank() },
            accountUid = p[Keys.accountUid].orEmpty(),
            style = p[Keys.style].toEnumOrNull<StylePreference>(),
            units = p[Keys.units].toEnumOrNull<Units>() ?: Units.CM,
            appearance = p[Keys.appearance].toEnumOrNull<Appearance>() ?: Appearance.SYSTEM,
            textSize = p[Keys.textSize].toEnumOrNull<TextSize>() ?: TextSize.MEDIUM,
            undertone = p[Keys.undertone].toEnumOrNull<Undertone>(),
            fit = p[Keys.fit].toEnumOrNull<Fit>(),
            body = BodyMeasurement.entries.mapNotNull { m -> p[Keys.body(m)]?.let { m to it } }.toMap(),
            geminiApiKey = p[Keys.geminiApiKey].orEmpty(),
        )
    }

    val weatherPreference: Flow<CachedWeatherPreference> = store.data.map { p ->
        val raw = p[Keys.cachedLiveWeather]
        val reading = raw?.let {
            runCatching { weatherJson.decodeFromString<LiveWeatherReading>(it) }.getOrNull()
        }
        CachedWeatherPreference(
            useGpsWeather = p[Keys.useGpsWeather] ?: true,
            lastReading = reading,
        )
    }

    suspend fun setUseGpsWeather(enabled: Boolean) = store.edit {
        it[Keys.useGpsWeather] = enabled
    }

    suspend fun saveCachedWeather(reading: LiveWeatherReading) = store.edit {
        it[Keys.useGpsWeather] = true
        it[Keys.cachedLiveWeather] = weatherJson.encodeToString(reading)
    }

    suspend fun logIn(
        name: String,
        email: String,
        provider: AccountProvider = AccountProvider.EMAIL,
        avatarPath: String? = null,
        uid: String = "",
    ) = store.edit {
        it[Keys.loggedIn] = true
        it[Keys.email] = email
        it[Keys.accountProvider] = provider.name
        if (uid.isNotBlank()) it[Keys.accountUid] = uid else it.remove(Keys.accountUid)
        if (!avatarPath.isNullOrBlank()) {
            it[Keys.avatarPath] = avatarPath
        } else {
            it.remove(Keys.avatarPath)
        }
        if (name.isNotBlank()) {
            it[Keys.name] = name
        } else if (it[Keys.name].isNullOrBlank() || provider == AccountProvider.GOOGLE) {
            it[Keys.name] = nameFromEmail(email)
        }
    }

    suspend fun signOut() = store.edit {
        it[Keys.loggedIn] = false
        it.remove(Keys.name)
        it.remove(Keys.email)
        it.remove(Keys.accountProvider)
        it.remove(Keys.avatarPath)
        it.remove(Keys.accountUid)
    }

    suspend fun clearAll() = store.edit { it.clear() }

    suspend fun setOnboardingDone() = store.edit { it[Keys.onboardingDone] = true }

    suspend fun updateProfile(name: String, email: String) = store.edit {
        it[Keys.name] = name
        it[Keys.email] = email
    }

    suspend fun setStyle(style: StylePreference) = store.edit { it[Keys.style] = style.name }
    suspend fun setUnits(units: Units) = store.edit { it[Keys.units] = units.name }
    suspend fun setAppearance(appearance: Appearance) = store.edit { it[Keys.appearance] = appearance.name }
    suspend fun setTextSize(size: TextSize) = store.edit { it[Keys.textSize] = size.name }
    suspend fun setGeminiApiKey(apiKey: String) = store.edit {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) it.remove(Keys.geminiApiKey) else it[Keys.geminiApiKey] = trimmed
    }

    suspend fun saveBodyProfile(
        body: Map<BodyMeasurement, Double>,
        undertone: Undertone?,
        fit: Fit?,
    ) = store.edit { p ->
        BodyMeasurement.entries.forEach { m ->
            val v = body[m]
            if (v == null) p.remove(Keys.body(m)) else p[Keys.body(m)] = v
        }
        if (undertone == null) p.remove(Keys.undertone) else p[Keys.undertone] = undertone.name
        if (fit == null) p.remove(Keys.fit) else p[Keys.fit] = fit.name
    }

    private fun nameFromEmail(email: String): String =
        email.substringBefore('@').split('.', '_', '-')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
}

private inline fun <reified T : Enum<T>> String?.toEnumOrNull(): T? =
    this?.let { v -> enumValues<T>().firstOrNull { it.name == v } }
