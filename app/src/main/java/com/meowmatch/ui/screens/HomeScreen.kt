package com.meowmatch.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMade
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Thunderstorm
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meowmatch.R
import com.meowmatch.data.AppSettings
import com.meowmatch.data.Garment
import com.meowmatch.data.Occasion
import com.meowmatch.domain.DailyMix
import com.meowmatch.domain.DailyMixSlot
import com.meowmatch.domain.LocalWeatherService
import com.meowmatch.domain.WeatherCondition
import com.meowmatch.domain.WeatherPreset
import com.meowmatch.domain.WeatherSyncError
import com.meowmatch.domain.WeatherUiState
import com.meowmatch.ui.components.BookmarkCircleButton
import com.meowmatch.ui.components.ColorSwatchDot
import com.meowmatch.ui.components.DailyMixCollage
import com.meowmatch.ui.components.MeowFilterChip
import com.meowmatch.ui.components.PrimaryPillButton
import java.util.Calendar

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

@Composable
fun HomeScreen(
    contentPadding: PaddingValues,
    settings: AppSettings,
    garmentCount: Int,
    savedLooksCount: Int,
    dailyMix: DailyMix?,
    selectedOccasion: Occasion?,
    weather: WeatherPreset,
    weatherState: WeatherUiState,
    isMixSaved: Boolean,
    canComboShirt: Boolean,
    onSelectOccasion: (Occasion?) -> Unit,
    onSyncLocalWeather: (Boolean) -> Unit,
    onLocationPermissionResult: (Boolean) -> Unit,
    onSelectManualWeather: (WeatherPreset) -> Unit,
    onSwapSlot: (DailyMixSlot) -> Unit,
    onToggleShirtCombo: () -> Unit,
    onMixAnother: () -> Unit,
    onToggleSaveMix: (DailyMix, String) -> Unit,
    onOpenGarment: (Garment) -> Unit,
    onOpenWardrobe: () -> Unit,
    onOpenSavedLooks: () -> Unit,
    onOpenAdd: () -> Unit,
    onOpenGeminiBot: () -> Unit,
) {
    val context = LocalContext.current
    var hasAutoPromptedLocation by rememberSaveable { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            LocalWeatherService.hasLocationPermission(context)
        onLocationPermissionResult(granted)
    }

    LaunchedEffect(weatherState.useGpsWeather) {
        if (!weatherState.useGpsWeather) return@LaunchedEffect
        if (LocalWeatherService.hasLocationPermission(context)) {
            val ageMs = weatherState.liveReading?.let { System.currentTimeMillis() - it.updatedAtMillis }
            if (ageMs == null || ageMs > 10 * 60 * 1_000L) {
                onSyncLocalWeather(false)
            }
        } else if (!hasAutoPromptedLocation) {
            hasAutoPromptedLocation = true
            locationPermissionLauncher.launch(LOCATION_PERMISSIONS)
        }
    }

    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greetingRes = when {
        hour < 12 -> R.string.home_greeting_morning
        hour < 18 -> R.string.home_greeting_afternoon
        else -> R.string.home_greeting_evening
    }
    val displayName = settings.firstName.ifBlank { stringResource(R.string.home_friend) }.uppercase()

    LazyColumn(
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 4.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = 20.dp,
            end = 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .consumeWindowInsets(contentPadding),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(greetingRes, displayName),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                LocalWeatherPill(
                    weather = weather,
                    weatherState = weatherState,
                    onRequestOrRefreshGps = {
                        if (LocalWeatherService.hasLocationPermission(context)) {
                            onSyncLocalWeather(true)
                        } else {
                            locationPermissionLauncher.launch(LOCATION_PERMISSIONS)
                        }
                    },
                    onSelectManualWeather = onSelectManualWeather,
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.home_headline),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.home_subheadline),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Occasion filter row (Phase 1 Step 5 MVP Must-Have: Work, Casual, Sport, Event)
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                MeowFilterChip(
                    label = stringResource(R.string.occasion_all),
                    selected = selectedOccasion == null,
                    onClick = { onSelectOccasion(null) },
                )
                Occasion.entries.forEach { occ ->
                    MeowFilterChip(
                        label = stringResource(occ.label),
                        selected = selectedOccasion == occ,
                        onClick = { onSelectOccasion(occ) },
                    )
                }
            }
        }

        // THE DAILY MIX card (Figma Page 4)
        item {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.home_daily_mix),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = stringResource(R.string.home_from_wardrobe),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    if (dailyMix != null) {
                        val mixTitle = stringResource(dailyMix.titleRes)
                        val mixSub = stringResource(dailyMix.subtitleRes)

                        // 3 dedicated boxes in order: Shirts (+ topwear combo), Footwear, Pants
                        DailyMixCollage(
                            mix = dailyMix,
                            canComboShirt = canComboShirt,
                            onSwapSlot = onSwapSlot,
                            onToggleShirtCombo = onToggleShirtCombo,
                            onOpenGarment = onOpenGarment,
                            onAddGarment = onOpenAdd,
                        )

                        Spacer(Modifier.height(12.dp))

                        // Piece name & swatch chips for perceptible colour + text clarity
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            dailyMix.garments.forEach { g ->
                                Surface(
                                    onClick = { onOpenGarment(g) },
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    ) {
                                        ColorSwatchDot(color = g.color, size = 12.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "${g.name} · ${stringResource(g.color.label)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mixTitle,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.home_pieces_count,
                                        dailyMix.garments.size,
                                        mixSub,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                if (settings.undertone != null) {
                                    Text(
                                        text = stringResource(
                                            R.string.mix_undertone_match,
                                            stringResource(settings.undertone.label),
                                        ),
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                            BookmarkCircleButton(
                                saved = isMixSaved,
                                onClick = { onToggleSaveMix(dailyMix, mixTitle) },
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        PrimaryPillButton(
                            text = stringResource(R.string.home_mix_another),
                            leadingIcon = Icons.Outlined.Shuffle,
                            onClick = onMixAnother,
                        )

                        Spacer(Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = onOpenGeminiBot,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                contentColor = MaterialTheme.colorScheme.secondary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.gemini_home_bot_cta),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.home_empty_wardrobe),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(vertical = 18.dp),
                        )
                        PrimaryPillButton(
                            text = stringResource(R.string.home_add_item),
                            leadingIcon = Icons.Outlined.Add,
                            onClick = onOpenAdd,
                        )
                    }
                }
            }
        }

        // Your collection summary cards
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.home_your_collection),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                TextButton(onClick = onOpenAdd) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.home_add_item),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                CollectionSummaryCard(
                    icon = Icons.Outlined.Checkroom,
                    title = stringResource(R.string.home_wardrobe),
                    countLabel = stringResource(R.string.home_wardrobe_count, garmentCount),
                    onClick = onOpenWardrobe,
                    modifier = Modifier.weight(1f),
                )
                CollectionSummaryCard(
                    icon = Icons.Outlined.BookmarkBorder,
                    title = stringResource(R.string.home_saved_looks),
                    countLabel = stringResource(R.string.home_saved_count, savedLooksCount),
                    onClick = onOpenSavedLooks,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CollectionSummaryCard(
    icon: ImageVector,
    title: String,
    countLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.CallMade,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = countLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

@Composable
private fun LocalWeatherPill(
    weather: WeatherPreset,
    weatherState: WeatherUiState,
    onRequestOrRefreshGps: () -> Unit,
    onSelectManualWeather: (WeatherPreset) -> Unit,
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }
    val reading = weatherState.liveReading
    val showingLive = weatherState.useGpsWeather && reading != null

    val pillLabel = when {
        showingLive -> stringResource(
            R.string.weather_live_pill_format,
            reading.roundedTempC,
            stringResource(reading.condition.labelRes),
        )
        weatherState.isSyncing -> stringResource(R.string.weather_syncing_short)
        else -> stringResource(weather.labelRes)
    }

    val pillIcon = if (showingLive) {
        reading.condition.toIcon()
    } else {
        weather.toIcon()
    }

    Box {
        Surface(
            onClick = { menuExpanded = true },
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                if (weatherState.isSyncing) {
                    CircularProgressIndicator(
                        strokeWidth = 1.6.dp,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp),
                    )
                } else {
                    Icon(
                        imageVector = pillIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Spacer(Modifier.width(5.dp))
                Text(
                    text = pillLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            val hasPermission = LocalWeatherService.hasLocationPermission(context)
            val gpsTitle = if (reading != null) {
                reading.locationName?.let { city ->
                    stringResource(R.string.weather_menu_gps_city, city)
                } ?: stringResource(R.string.weather_menu_gps_live)
            } else {
                stringResource(R.string.weather_menu_sync_now)
            }

            val gpsSubtitle = when {
                !hasPermission || weatherState.error == WeatherSyncError.PERMISSION_DENIED ->
                    stringResource(R.string.weather_menu_need_permission)
                weatherState.error == WeatherSyncError.LOCATION_OFF ->
                    stringResource(R.string.weather_menu_location_off)
                weatherState.error == WeatherSyncError.UNAVAILABLE && reading == null ->
                    stringResource(R.string.weather_menu_sync_failed)
                reading != null -> {
                    val liveSummary = stringResource(
                        R.string.weather_live_pill_format,
                        reading.roundedTempC,
                        stringResource(reading.condition.labelRes),
                    )
                    val details = stringResource(
                        R.string.weather_menu_gps_details,
                        reading.roundedFeelsLikeC,
                        reading.humidityPercent,
                    )
                    "$liveSummary · $details"
                }
                else -> stringResource(R.string.weather_menu_refresh_gps)
            }

            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.MyLocation,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                },
                text = {
                    Column {
                        Text(
                            text = gpsTitle,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (weatherState.useGpsWeather) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        Text(
                            text = gpsSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                trailingIcon = {
                    Icon(
                        imageVector = if (showingLive) Icons.Outlined.Refresh else Icons.Outlined.Check,
                        contentDescription = stringResource(R.string.weather_menu_refresh_gps),
                        tint = if (weatherState.useGpsWeather) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        },
                        modifier = Modifier.size(17.dp),
                    )
                },
                onClick = {
                    menuExpanded = false
                    onRequestOrRefreshGps()
                },
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Text(
                text = stringResource(R.string.weather_menu_presets_header),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )

            WeatherPreset.entries.forEach { preset ->
                val isSelectedManual = !weatherState.useGpsWeather && weather == preset
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = preset.toIcon(),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    text = {
                        Text(
                            text = stringResource(preset.labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isSelectedManual) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    trailingIcon = if (isSelectedManual) {
                        {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    } else null,
                    onClick = {
                        menuExpanded = false
                        onSelectManualWeather(preset)
                    },
                )
            }
        }
    }
}

private fun WeatherCondition.toIcon(): ImageVector = when (this) {
    WeatherCondition.SUNNY,
    WeatherCondition.HOT_HUMID,
    -> Icons.Outlined.WbSunny

    WeatherCondition.CLEAR_NIGHT -> Icons.Outlined.NightsStay

    WeatherCondition.PARTLY_CLOUDY,
    WeatherCondition.CLOUDY,
    WeatherCondition.FOGGY,
    -> Icons.Outlined.Cloud

    WeatherCondition.DRIZZLE,
    WeatherCondition.RAIN,
    -> Icons.Outlined.WaterDrop

    WeatherCondition.THUNDERSTORM -> Icons.Outlined.Thunderstorm

    WeatherCondition.SNOW,
    WeatherCondition.COLD,
    -> Icons.Outlined.AcUnit

    WeatherCondition.BREEZY,
    WeatherCondition.COOL,
    -> Icons.Outlined.Air
}

private fun WeatherPreset.toIcon(): ImageVector = when (this) {
    WeatherPreset.COOL_AC -> Icons.Outlined.WbSunny
    WeatherPreset.WARM_HUMID -> Icons.Outlined.WbSunny
    WeatherPreset.BREEZY_RAIN -> Icons.Outlined.WaterDrop
}

