package com.meowmatch.domain

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.meowmatch.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

enum class WeatherCondition(@param:StringRes val labelRes: Int) {
    SUNNY(R.string.weather_cond_sunny),
    CLEAR_NIGHT(R.string.weather_cond_clear_night),
    HOT_HUMID(R.string.weather_cond_hot_humid),
    PARTLY_CLOUDY(R.string.weather_cond_partly_cloudy),
    CLOUDY(R.string.weather_cond_cloudy),
    BREEZY(R.string.weather_cond_breezy),
    COOL(R.string.weather_cond_cool),
    COLD(R.string.weather_cond_cold),
    FOGGY(R.string.weather_cond_foggy),
    DRIZZLE(R.string.weather_cond_drizzle),
    RAIN(R.string.weather_cond_rain),
    THUNDERSTORM(R.string.weather_cond_storm),
    SNOW(R.string.weather_cond_snow),
}

@Serializable
data class LiveWeatherReading(
    val temperatureCelsius: Double,
    val feelsLikeCelsius: Double,
    val humidityPercent: Int,
    val windKmh: Double,
    val weatherCode: Int,
    val isDay: Boolean,
    val condition: WeatherCondition,
    val mappedPreset: WeatherPreset,
    val locationName: String? = null,
    val updatedAtMillis: Long,
) {
    val roundedTempC: Int
        get() = temperatureCelsius.roundToInt()

    val roundedFeelsLikeC: Int
        get() = feelsLikeCelsius.roundToInt()
}

enum class WeatherSyncError {
    PERMISSION_DENIED,
    LOCATION_OFF,
    UNAVAILABLE,
}

data class WeatherUiState(
    val useGpsWeather: Boolean = true,
    val isSyncing: Boolean = false,
    val liveReading: LiveWeatherReading? = null,
    val error: WeatherSyncError? = null,
)

sealed interface WeatherSyncResult {
    data class Success(val reading: LiveWeatherReading) : WeatherSyncResult
    data object PermissionMissing : WeatherSyncResult
    data object LocationDisabled : WeatherSyncResult
    data class Failure(val reason: String) : WeatherSyncResult
}

/**
 * Resolves the device's local GPS/network coordinates and fetches real-time temperature and
 * weather conditions from Open-Meteo, mapping them to [WeatherCondition] and [WeatherPreset].
 */
class LocalWeatherService(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }

    fun hasLocationPermission(): Boolean = hasLocationPermission(appContext)

    suspend fun fetchCurrentWeather(forceFreshLocation: Boolean = false): WeatherSyncResult =
        withContext(Dispatchers.IO) {
            if (!hasLocationPermission()) {
                return@withContext WeatherSyncResult.PermissionMissing
            }

            val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return@withContext WeatherSyncResult.Failure("LocationManager unavailable")

            if (!LocationManagerCompat.isLocationEnabled(locationManager)) {
                return@withContext WeatherSyncResult.LocationDisabled
            }

            val location = resolveBestLocation(locationManager, forceFreshLocation)
                ?: return@withContext WeatherSyncResult.Failure("Unable to obtain GPS fix")

            val placeName = resolveCityName(location.latitude, location.longitude)
            fetchOpenMeteoWeather(
                latitude = location.latitude,
                longitude = location.longitude,
                locationName = placeName,
            )
        }

    @SuppressLint("MissingPermission")
    private suspend fun resolveBestLocation(
        locationManager: LocationManager,
        forceFresh: Boolean,
    ): Location? {
        val hasFine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

        val candidateProviders = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (hasFine) {
                add(LocationManager.GPS_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }.distinct()

        val enabledProviders = candidateProviders.filter { provider ->
            runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
        }

        val bestLastKnown = candidateProviders
            .mapNotNull { provider ->
                runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
            }
            .maxByOrNull { it.time }

        val now = System.currentTimeMillis()
        if (!forceFresh && bestLastKnown != null && (now - bestLastKnown.time) <= FRESH_CACHE_MAX_AGE_MS) {
            return bestLastKnown
        }

        val activeProviders = enabledProviders.filter { it != LocationManager.PASSIVE_PROVIDER }
        if (activeProviders.isEmpty()) {
            return bestLastKnown
        }

        val liveFix = withTimeoutOrNull(7.seconds) {
            raceProvidersForLocation(locationManager, activeProviders)
        }

        return liveFix ?: bestLastKnown
    }

    @SuppressLint("MissingPermission")
    private suspend fun raceProvidersForLocation(
        locationManager: LocationManager,
        providers: List<String>,
    ): Location? = coroutineScope {
        val result = CompletableDeferred<Location?>()
        val signals = mutableListOf<CancellationSignal>()

        val jobs = providers.map { provider ->
            val signal = CancellationSignal()
            signals += signal
            launch {
                val loc = requestSingleProviderLocation(locationManager, provider, signal)
                if (loc != null && result.complete(loc)) {
                    signals.forEach { runCatching { it.cancel() } }
                }
            }
        }

        launch {
            jobs.joinAll()
            result.complete(null)
        }

        try {
            result.await()
        } finally {
            signals.forEach { runCatching { it.cancel() } }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleProviderLocation(
        locationManager: LocationManager,
        provider: String,
        signal: CancellationSignal,
    ): Location? = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { runCatching { signal.cancel() } }
        try {
            locationManager.getCurrentLocation(
                provider,
                signal,
                ContextCompat.getMainExecutor(appContext),
            ) { location ->
                if (cont.isActive) {
                    cont.resume(location)
                }
            }
        } catch (_: Throwable) {
            if (cont.isActive) {
                cont.resume(null)
            }
        }
    }

    private suspend fun resolveCityName(latitude: Double, longitude: Double): String? {
        if (!Geocoder.isPresent()) return null
        return withTimeoutOrNull(2500.milliseconds) {
            runCatching {
                val geocoder = Geocoder(appContext, Locale.getDefault())
                val address: Address? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(latitude, longitude, 1) { addresses ->
                            if (cont.isActive) {
                                cont.resume(addresses.firstOrNull())
                            }
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()
                }
                address?.locality?.takeIf { it.isNotBlank() }
                    ?: address?.subAdminArea?.takeIf { it.isNotBlank() }
                    ?: address?.subLocality?.takeIf { it.isNotBlank() }
                    ?: address?.adminArea?.takeIf { it.isNotBlank() }
            }.getOrNull()
        }
    }

    private fun fetchOpenMeteoWeather(
        latitude: Double,
        longitude: Double,
        locationName: String?,
    ): WeatherSyncResult {
        val urlString = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m" +
                "&wind_speed_unit=kmh&timezone=auto",
            latitude,
            longitude,
        )

        return runCatching {
            val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "MeowMatch-Android/1.0")
            }

            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    return WeatherSyncResult.Failure("Weather HTTP $code")
                }
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val root = json.parseToJsonElement(body).jsonObject
                val current = root["current"]?.jsonObject
                    ?: return WeatherSyncResult.Failure("Missing current weather block")

                val tempC = current["temperature_2m"]?.jsonPrimitive?.doubleOrNull
                    ?: return WeatherSyncResult.Failure("Missing temperature_2m")
                val feelsLikeC = current["apparent_temperature"]?.jsonPrimitive?.doubleOrNull ?: tempC
                val humidity = current["relative_humidity_2m"]?.jsonPrimitive?.intOrNull ?: 60
                val windKmh = current["wind_speed_10m"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                val weatherCode = current["weather_code"]?.jsonPrimitive?.intOrNull ?: 0
                val isDay = (current["is_day"]?.jsonPrimitive?.intOrNull ?: 1) == 1

                val condition = classifyCondition(
                    tempC = tempC,
                    humidity = humidity,
                    windKmh = windKmh,
                    weatherCode = weatherCode,
                    isDay = isDay,
                )
                val preset = mapToWeatherPreset(tempC = tempC, condition = condition)

                WeatherSyncResult.Success(
                    LiveWeatherReading(
                        temperatureCelsius = tempC,
                        feelsLikeCelsius = feelsLikeC,
                        humidityPercent = humidity,
                        windKmh = windKmh,
                        weatherCode = weatherCode,
                        isDay = isDay,
                        condition = condition,
                        mappedPreset = preset,
                        locationName = locationName,
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                )
            } finally {
                connection.disconnect()
            }
        }.getOrElse { e ->
            WeatherSyncResult.Failure(e.message ?: "Network error")
        }
    }

    companion object {
        private const val FRESH_CACHE_MAX_AGE_MS = 15 * 60 * 1_000L

        fun hasLocationPermission(context: Context): Boolean {
            val fine = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            val coarse = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            return fine || coarse
        }

        /**
         * Maps WMO weather code + ambient temperature, humidity, and wind speed into a concise,
         * wardrobe-relevant [WeatherCondition].
         */
        fun classifyCondition(
            tempC: Double,
            humidity: Int,
            windKmh: Double,
            weatherCode: Int,
            isDay: Boolean,
        ): WeatherCondition = when {
            weatherCode >= 95 -> WeatherCondition.THUNDERSTORM
            weatherCode in 71..77 || weatherCode in 85..86 -> WeatherCondition.SNOW
            weatherCode in setOf(56, 57, 63, 65, 66, 67, 81, 82) -> WeatherCondition.RAIN
            weatherCode in setOf(51, 53, 55, 61, 80) -> WeatherCondition.DRIZZLE
            weatherCode in 45..48 -> WeatherCondition.FOGGY
            windKmh >= 25.0 -> WeatherCondition.BREEZY
            tempC < 10.0 -> WeatherCondition.COLD
            tempC <= 20.5 && weatherCode in 0..2 -> WeatherCondition.COOL
            tempC >= 28.0 && humidity >= 68 && weatherCode in 0..2 -> WeatherCondition.HOT_HUMID
            weatherCode == 3 -> WeatherCondition.CLOUDY
            weatherCode == 2 -> WeatherCondition.PARTLY_CLOUDY
            isDay -> WeatherCondition.SUNNY
            else -> WeatherCondition.CLEAR_NIGHT
        }

        /**
         * Maps real-time weather to [OutfitEngine]'s [WeatherPreset] so Daily Mix layering
         * adapts automatically to local conditions.
         */
        fun mapToWeatherPreset(
            tempC: Double,
            condition: WeatherCondition,
        ): WeatherPreset = when (condition) {
            WeatherCondition.DRIZZLE,
            WeatherCondition.RAIN,
            WeatherCondition.THUNDERSTORM,
            WeatherCondition.BREEZY,
            WeatherCondition.FOGGY,
            -> WeatherPreset.BREEZY_RAIN

            WeatherCondition.COOL,
            WeatherCondition.COLD,
            WeatherCondition.SNOW,
            -> WeatherPreset.COOL_AC

            WeatherCondition.SUNNY,
            WeatherCondition.CLEAR_NIGHT,
            WeatherCondition.HOT_HUMID,
            WeatherCondition.PARTLY_CLOUDY,
            WeatherCondition.CLOUDY,
            -> if (tempC < 22.5) WeatherPreset.COOL_AC else WeatherPreset.WARM_HUMID
        }
    }
}
