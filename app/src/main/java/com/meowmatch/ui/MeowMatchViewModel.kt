package com.meowmatch.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.meowmatch.R
import com.meowmatch.data.AccountProvider
import com.meowmatch.data.AppSettings
import com.meowmatch.data.Appearance
import com.meowmatch.data.BodyMeasurement
import com.meowmatch.data.Category
import com.meowmatch.data.CommunityLook
import com.meowmatch.data.Fit
import com.meowmatch.data.Garment
import com.meowmatch.data.GarmentColor
import com.meowmatch.data.MeasurementType
import com.meowmatch.data.Occasion
import com.meowmatch.data.SavedLook
import com.meowmatch.data.SettingsRepository
import com.meowmatch.data.StylePreference
import com.meowmatch.data.TextSize
import com.meowmatch.data.Undertone
import com.meowmatch.data.Units
import com.meowmatch.data.WardrobeData
import com.meowmatch.data.WardrobeRepository
import com.meowmatch.domain.AuthenticatedAccount
import com.meowmatch.domain.DailyMix
import com.meowmatch.domain.DailyMixSlot
import com.meowmatch.domain.EmailAuthOutcome
import com.meowmatch.domain.GeminiBackendStatus
import com.meowmatch.domain.GeminiChatMessage
import com.meowmatch.domain.GeminiWardrobeBot
import com.meowmatch.domain.GoogleAccountAuthManager
import com.meowmatch.domain.GoogleSignInOutcome
import com.meowmatch.domain.LocalWeatherService
import com.meowmatch.domain.OutfitEngine
import com.meowmatch.domain.PhotoAnalyzer
import com.meowmatch.domain.ScannedGarmentAnalysis
import com.meowmatch.domain.WardrobeToolHost
import com.meowmatch.domain.WeatherPreset
import com.meowmatch.domain.WeatherSyncError
import com.meowmatch.domain.WeatherSyncResult
import com.meowmatch.domain.WeatherUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class MixControlState(
    val occasion: Occasion? = null,
    val weather: WeatherPreset = WeatherPreset.COOL_AC,
    val variationSeed: Int = 0,
    val customGarmentIds: List<String>? = null,
    val seenCombinations: Set<List<String>> = emptySet(),
)

data class GeminiBotUiState(
    val isOpen: Boolean = false,
    val isBusy: Boolean = false,
    val backendStatus: GeminiBackendStatus = GeminiBackendStatus.SMART_LOCAL,
    val activeScanPhotoPath: String? = null,
    val messages: List<GeminiChatMessage> = emptyList(),
)

data class AuthUiState(
    val isGoogleBusy: Boolean = false,
    val isEmailBusy: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
)

class MeowMatchViewModel(application: Application) : AndroidViewModel(application), WardrobeToolHost {

    private val settingsRepo = SettingsRepository(application)
    val wardrobeRepo = WardrobeRepository(application, viewModelScope)
    private val geminiBot = GeminiWardrobeBot(application)
    private val localWeatherService = LocalWeatherService(application)
    private val googleAuthManager = GoogleAccountAuthManager(application)
    private var weatherSyncJob: Job? = null

    val settings: StateFlow<AppSettings?> = settingsRepo.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val wardrobe: StateFlow<WardrobeData?> = wardrobeRepo.data

    private val _mixControl = MutableStateFlow(MixControlState())
    val mixControl: StateFlow<MixControlState> = _mixControl.asStateFlow()

    private val _weatherState = MutableStateFlow(WeatherUiState())
    val weatherState: StateFlow<WeatherUiState> = _weatherState.asStateFlow()

    private val _authState = MutableStateFlow(AuthUiState())
    val authState: StateFlow<AuthUiState> = _authState.asStateFlow()

    private val _botState = MutableStateFlow(
        GeminiBotUiState(
            messages = listOf(
                GeminiChatMessage(
                    id = "welcome",
                    isUser = false,
                    text = application.getString(R.string.gemini_welcome_message),
                )
            ),
        )
    )
    val botState: StateFlow<GeminiBotUiState> = _botState.asStateFlow()

    init {
        viewModelScope.launch {
            settings.collect { s ->
                val status = geminiBot.detectBackendStatus(s?.geminiApiKey.orEmpty())
                _botState.update { it.copy(backendStatus = status) }
            }
        }
        viewModelScope.launch {
            val currentSettings = settingsRepo.settings.first()
            if (!currentSettings.loggedIn) {
                val firebaseAccount = googleAuthManager.currentFirebaseAccount()
                if (firebaseAccount != null) {
                    persistAuthenticatedAccount(firebaseAccount)
                }
            }
        }
        viewModelScope.launch {
            val cached = settingsRepo.weatherPreference.first()
            _weatherState.update {
                it.copy(
                    useGpsWeather = cached.useGpsWeather,
                    liveReading = cached.lastReading,
                )
            }
            if (cached.useGpsWeather && cached.lastReading != null) {
                _mixControl.update { it.copy(weather = cached.lastReading.mappedPreset) }
            }
            if (cached.useGpsWeather && localWeatherService.hasLocationPermission()) {
                syncLocalWeather(forceFreshLocation = false)
            }
        }
    }

    val dailyMix: StateFlow<DailyMix?> = combine(
        wardrobeRepo.data,
        settings,
        _mixControl,
    ) { wData, appSettings, ctrl ->
        val garments = wData?.garments ?: return@combine null
        if (garments.size < 2) return@combine null

        // If user or Gemini swapped/curated specific pieces, keep that custom arrangement while all
        // items exist. It is re-organized into the canonical 3 boxes (Shirts + Combo, Footwear, Pants).
        val custom = ctrl.customGarmentIds?.mapNotNull { id -> garments.firstOrNull { it.id == id } }
        if (custom != null && custom.size == ctrl.customGarmentIds.size && custom.size >= 2) {
            return@combine OutfitEngine.organizeIntoDailyMix(
                pieces = custom,
                occasion = ctrl.occasion,
            )
        }

        OutfitEngine.buildDailyMix(
            wardrobe = garments,
            occasion = ctrl.occasion,
            weather = ctrl.weather,
            undertone = appSettings?.undertone,
            variationSeed = ctrl.variationSeed,
            avoidIds = ctrl.seenCombinations,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    override fun onCleared() {
        super.onCleared()
        geminiBot.close()
    }

    // --- WardrobeToolHost callbacks for Gemini Built-in Function Calling ---

    override fun currentWardrobe(): List<Garment> = wardrobe.value?.garments.orEmpty()

    override fun currentUndertone(): Undertone? = settings.value?.undertone

    override fun currentWeather(): WeatherPreset = _mixControl.value.weather

    override fun currentWeatherDescription(): String {
        val state = _weatherState.value
        val reading = state.liveReading
        return if (state.useGpsWeather && reading != null) {
            val place = reading.locationName?.let { " in $it" }.orEmpty()
            "${reading.roundedTempC}°C (${reading.condition.name}, feels like ${reading.roundedFeelsLikeC}°C, " +
                "humidity ${reading.humidityPercent}%$place; preset=${reading.mappedPreset.name})"
        } else {
            _mixControl.value.weather.name
        }
    }

    override fun createPhotoFile(): File = wardrobeRepo.newPhotoFile()

    override fun saveScannedGarmentFromTool(
        name: String,
        category: Category,
        color: GarmentColor,
        occasions: Set<Occasion>,
        photoPath: String?,
    ): Garment {
        val copiedPath = photoPath?.let { srcPath ->
            val src = File(srcPath)
            if (src.exists()) {
                val dest = wardrobeRepo.newPhotoFile()
                runCatching { src.copyTo(dest, overwrite = true); dest.absolutePath }.getOrNull() ?: srcPath
            } else null
        }
        val garment = Garment(
            id = "garment-${UUID.randomUUID()}",
            name = name.trim(),
            category = category,
            color = color,
            occasions = occasions,
            photoPath = copiedPath,
            addedAt = System.currentTimeMillis(),
        )
        wardrobeRepo.addGarment(garment)
        return garment
    }

    override fun applyOutfitMixFromTool(
        garmentIds: List<String>,
        occasion: Occasion?,
    ): List<Garment> {
        val garments = currentWardrobe()
        val valid = garmentIds.mapNotNull { id -> garments.firstOrNull { it.id == id } }
        if (valid.size >= 2) {
            _mixControl.update { state ->
                state.copy(
                    occasion = occasion ?: state.occasion,
                    customGarmentIds = valid.map { it.id },
                )
            }
        }
        return valid
    }

    override fun saveOutfitLookFromTool(
        title: String,
        garmentIds: List<String>,
    ): Boolean {
        if (garmentIds.size < 2) return false
        val looks = wardrobe.value?.savedLooks.orEmpty()
        val targetSet = garmentIds.toSet()
        val alreadyExists = looks.any {
            it.communityLookId == null && it.garmentIds.size == garmentIds.size && it.garmentIds.toSet() == targetSet
        }
        if (!alreadyExists) {
            wardrobeRepo.saveLook(
                SavedLook(
                    id = "look-${UUID.randomUUID()}",
                    name = title.trim().ifBlank { "Gemini Curated Mix" },
                    garmentIds = garmentIds,
                    savedAt = System.currentTimeMillis(),
                )
            )
        }
        return true
    }

    // --- Gemini Camera Scanner, Nano Banana & Conversational Bot Actions ---

    fun openGeminiBot(scannedPhotoPath: String? = null, initialAutoPrompt: String? = null) {
        _botState.update { state ->
            state.copy(
                isOpen = true,
                activeScanPhotoPath = scannedPhotoPath ?: state.activeScanPhotoPath,
            )
        }
        if (!initialAutoPrompt.isNullOrBlank()) {
            sendGeminiBotMessage(initialAutoPrompt)
        }
    }

    fun closeGeminiBot() {
        _botState.update { it.copy(isOpen = false) }
    }

    fun clearBotScanAttachment() {
        _botState.update { it.copy(activeScanPhotoPath = null) }
    }

    fun attachScanPhotoToBot(uri: Uri) {
        viewModelScope.launch {
            val dest = wardrobeRepo.newPhotoFile()
            if (PhotoAnalyzer.copyUriToFile(getApplication(), uri, dest)) {
                _botState.update { it.copy(activeScanPhotoPath = dest.absolutePath) }
            } else {
                dest.delete()
            }
        }
    }

    fun sendGeminiBotMessage(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty() || _botState.value.isBusy) return

        val currentScan = _botState.value.activeScanPhotoPath
        val userMsg = GeminiChatMessage(
            isUser = true,
            text = trimmed,
            attachedPhotoPath = currentScan,
        )
        val historySnapshot = _botState.value.messages
        _botState.update {
            it.copy(
                isBusy = true,
                messages = it.messages + userMsg,
            )
        }

        viewModelScope.launch {
            val apiKey = settings.value?.geminiApiKey.orEmpty()
            val reply = geminiBot.sendChatTurn(
                userPrompt = trimmed,
                priorMessages = historySnapshot,
                activeScanPhotoPath = currentScan,
                userApiKey = apiKey,
                host = this@MeowMatchViewModel,
            )
            val refreshedStatus = geminiBot.detectBackendStatus(apiKey)
            _botState.update {
                it.copy(
                    isBusy = false,
                    backendStatus = refreshedStatus,
                    messages = it.messages + reply,
                )
            }
        }
    }

    fun saveGeminiApiKey(apiKey: String) {
        viewModelScope.launch {
            settingsRepo.setGeminiApiKey(apiKey)
            val status = geminiBot.detectBackendStatus(apiKey)
            _botState.update { it.copy(backendStatus = status) }
        }
    }

    suspend fun importAndAnalyzePhotoWithGemini(
        uri: Uri,
        categoryHint: Category? = null,
    ): Pair<String, ScannedGarmentAnalysis>? {
        val dest = wardrobeRepo.newPhotoFile()
        if (!PhotoAnalyzer.copyUriToFile(getApplication(), uri, dest)) {
            dest.delete()
            return null
        }
        val analysis = geminiBot.identifyScannedGarment(
            photoPath = dest.absolutePath,
            userApiKey = settings.value?.geminiApiKey.orEmpty(),
            categoryHint = categoryHint,
        )
        return dest.absolutePath to analysis
    }

    suspend fun analyzeCapturedPhotoWithGemini(
        path: String,
        categoryHint: Category? = null,
    ): ScannedGarmentAnalysis =
        geminiBot.identifyScannedGarment(
            photoPath = path,
            userApiKey = settings.value?.geminiApiKey.orEmpty(),
            categoryHint = categoryHint,
        )

    suspend fun enhanceScannedGarmentWithNanoBanana(
        photoPath: String,
        name: String,
        category: Category,
        color: GarmentColor,
    ): Pair<String, Boolean> {
        val dest = wardrobeRepo.newPhotoFile()
        return geminiBot.generateNanoBananaGarmentStudio(
            sourcePhotoPath = photoPath,
            garmentName = name,
            category = category,
            color = color,
            destFile = dest,
            userApiKey = settings.value?.geminiApiKey.orEmpty(),
        )
    }

    // --- Authentication & Onboarding ---

    fun clearAuthMessages() {
        _authState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    suspend fun beginGoogleSignIn(activityContext: Context): GoogleSignInOutcome {
        _authState.update { it.copy(isGoogleBusy = true, errorMessage = null, infoMessage = null) }
        val outcome = googleAuthManager.signInWithGoogle(activityContext)
        when (outcome) {
            is GoogleSignInOutcome.Success -> {
                persistAuthenticatedAccount(outcome.account)
                _authState.update { it.copy(isGoogleBusy = false, errorMessage = null) }
            }
            GoogleSignInOutcome.LaunchSystemAccountPicker -> {
                // Keep isGoogleBusy = true until system Google Account Picker returns
            }
            GoogleSignInOutcome.Cancelled -> {
                _authState.update { it.copy(isGoogleBusy = false) }
            }
            is GoogleSignInOutcome.Error -> {
                _authState.update {
                    it.copy(
                        isGoogleBusy = false,
                        errorMessage = getApplication<Application>().getString(R.string.auth_google_failed),
                    )
                }
            }
        }
        return outcome
    }

    fun createSystemGoogleAccountPickerIntent(): Intent =
        googleAuthManager.createSystemGoogleAccountPickerIntent()

    fun handleSystemGoogleAccountPickerResult(
        resultCode: Int,
        data: Intent?,
        onSignedIn: () -> Unit = {},
    ) {
        viewModelScope.launch {
            when (val outcome = googleAuthManager.parseSystemAccountPickerResult(resultCode, data)) {
                is GoogleSignInOutcome.Success -> {
                    persistAuthenticatedAccount(outcome.account)
                    _authState.update { it.copy(isGoogleBusy = false, errorMessage = null) }
                    onSignedIn()
                }
                GoogleSignInOutcome.Cancelled -> {
                    _authState.update { it.copy(isGoogleBusy = false) }
                }
                else -> {
                    _authState.update {
                        it.copy(
                            isGoogleBusy = false,
                            errorMessage = getApplication<Application>().getString(R.string.auth_google_failed),
                        )
                    }
                }
            }
        }
    }

    fun authenticateWithEmail(
        name: String,
        email: String,
        password: String,
        isSignUp: Boolean,
        onSignedIn: () -> Unit,
    ) {
        viewModelScope.launch {
            _authState.update { it.copy(isEmailBusy = true, errorMessage = null, infoMessage = null) }
            when (val res = googleAuthManager.authenticateWithEmail(name, email, password, isSignUp)) {
                is EmailAuthOutcome.Success -> {
                    persistAuthenticatedAccount(res.account)
                    _authState.update { it.copy(isEmailBusy = false, errorMessage = null) }
                    onSignedIn()
                }
                is EmailAuthOutcome.Error -> {
                    _authState.update {
                        it.copy(
                            isEmailBusy = false,
                            errorMessage = getApplication<Application>().getString(
                                R.string.auth_email_failed,
                                res.message,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun requestPasswordReset(email: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val sent = googleAuthManager.sendPasswordResetIfConfigured(email)
            if (sent) {
                _authState.update {
                    it.copy(
                        infoMessage = getApplication<Application>().getString(
                            R.string.auth_reset_sent,
                            email.trim(),
                        )
                    )
                }
            }
            onResult(sent)
        }
    }

    private suspend fun persistAuthenticatedAccount(account: AuthenticatedAccount) {
        settingsRepo.logIn(
            name = account.name,
            email = account.email,
            provider = account.provider,
            avatarPath = account.avatarPath,
            uid = account.uid,
        )
    }

    fun logInDemo() {
        viewModelScope.launch {
            _authState.update { it.copy(errorMessage = null, infoMessage = null) }
            settingsRepo.logIn(
                name = "Maya Lewis",
                email = "maya.lewis@example.com",
                provider = AccountProvider.DEMO,
            )
        }
    }

    fun signOut() {
        viewModelScope.launch {
            googleAuthManager.signOut()
            settingsRepo.signOut()
        }
    }

    fun selectStyle(style: StylePreference) {
        viewModelScope.launch { settingsRepo.setStyle(style) }
    }

    fun completeOnboarding() {
        viewModelScope.launch { settingsRepo.setOnboardingDone() }
    }

    // --- Daily Mix Controls ---

    fun setOccasionFilter(occasion: Occasion?) {
        _mixControl.update {
            it.copy(occasion = occasion, customGarmentIds = null, variationSeed = 0, seenCombinations = emptySet())
        }
    }

    fun selectManualWeather(preset: WeatherPreset) {
        weatherSyncJob?.cancel()
        _weatherState.update {
            it.copy(useGpsWeather = false, isSyncing = false, error = null)
        }
        _mixControl.update {
            it.copy(weather = preset, customGarmentIds = null)
        }
        viewModelScope.launch {
            settingsRepo.setUseGpsWeather(false)
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        if (granted) {
            syncLocalWeather(forceFreshLocation = true)
        } else {
            _weatherState.update {
                it.copy(isSyncing = false, error = WeatherSyncError.PERMISSION_DENIED)
            }
        }
    }

    fun syncLocalWeather(forceFreshLocation: Boolean = true) {
        if (_weatherState.value.isSyncing && !forceFreshLocation) return
        weatherSyncJob?.cancel()
        weatherSyncJob = viewModelScope.launch {
            _weatherState.update {
                it.copy(useGpsWeather = true, isSyncing = true, error = null)
            }
            settingsRepo.setUseGpsWeather(true)
            when (val result = localWeatherService.fetchCurrentWeather(forceFreshLocation)) {
                is WeatherSyncResult.Success -> {
                    val reading = result.reading
                    _weatherState.update {
                        it.copy(
                            useGpsWeather = true,
                            isSyncing = false,
                            liveReading = reading,
                            error = null,
                        )
                    }
                    _mixControl.update { prev ->
                        val clearCustom = forceFreshLocation || prev.weather != reading.mappedPreset
                        prev.copy(
                            weather = reading.mappedPreset,
                            customGarmentIds = if (clearCustom) null else prev.customGarmentIds,
                        )
                    }
                    settingsRepo.saveCachedWeather(reading)
                }

                WeatherSyncResult.PermissionMissing -> {
                    _weatherState.update {
                        it.copy(isSyncing = false, error = WeatherSyncError.PERMISSION_DENIED)
                    }
                }

                WeatherSyncResult.LocationDisabled -> {
                    _weatherState.update {
                        it.copy(isSyncing = false, error = WeatherSyncError.LOCATION_OFF)
                    }
                }

                is WeatherSyncResult.Failure -> {
                    _weatherState.update {
                        it.copy(isSyncing = false, error = WeatherSyncError.UNAVAILABLE)
                    }
                }
            }
        }
    }

    fun mixAnotherOutfit() {
        val currentIds = dailyMix.value?.garmentIds
        _mixControl.update { state ->
            val updatedSeen = if (currentIds != null) state.seenCombinations + listOf(currentIds) else state.seenCombinations
            val maxHistory = if (updatedSeen.size > 5) setOf(currentIds.orEmpty()) else updatedSeen
            state.copy(
                variationSeed = state.variationSeed + 1,
                customGarmentIds = null,
                seenCombinations = maxHistory,
            )
        }
    }

    /**
     * Swaps the piece held by a single Daily Mix box (Shirts primary, Shirts combo layer, Footwear,
     * or Pants) while every other box stays locked in place.
     */
    fun swapDailyMixSlot(slot: DailyMixSlot) {
        val current = dailyMix.value ?: return
        val allGarments = wardrobe.value?.garments ?: return
        val swapped = OutfitEngine.swapSlot(
            current = current,
            slot = slot,
            wardrobe = allGarments,
            occasion = _mixControl.value.occasion,
            undertone = settings.value?.undertone,
        )
        applyCustomMix(swapped)
    }

    /**
     * Combos the Shirt box with a second topwear piece (e.g. an Everyday blazer over a white Cotton
     * shirt), or returns the shirt to solo wear. Footwear and Pants stay untouched.
     */
    fun toggleShirtCombo() {
        val current = dailyMix.value ?: return
        val allGarments = wardrobe.value?.garments ?: return
        val updated = OutfitEngine.toggleShirtCombo(
            current = current,
            wardrobe = allGarments,
            occasion = _mixControl.value.occasion,
            undertone = settings.value?.undertone,
        )
        applyCustomMix(updated)
    }

    /** True when the wardrobe holds another topwear piece that can layer over [mix]'s shirt. */
    fun canComboShirt(mix: DailyMix?): Boolean {
        if (mix == null) return false
        return OutfitEngine.canComboShirt(mix, wardrobe.value?.garments.orEmpty())
    }

    private fun applyCustomMix(mix: DailyMix) {
        val ids = mix.garmentIds
        if (ids.size < 2) return
        _mixControl.update { it.copy(customGarmentIds = ids) }
    }

    fun toggleBookmarkMix(mix: DailyMix, titleText: String) {
        val looks = wardrobe.value?.savedLooks.orEmpty()
        val targetSet = mix.garmentIds.toSet()
        val existing = looks.firstOrNull {
            it.communityLookId == null && it.garmentIds.toSet() == targetSet && it.garmentIds.size == mix.garmentIds.size
        }
        if (existing != null) {
            wardrobeRepo.removeLook(existing.id)
        } else {
            wardrobeRepo.saveLook(
                SavedLook(
                    id = "look-${UUID.randomUUID()}",
                    name = titleText,
                    garmentIds = mix.garmentIds,
                    savedAt = System.currentTimeMillis(),
                )
            )
        }
    }

    fun isMixSaved(mix: DailyMix?): Boolean {
        if (mix == null) return false
        val targetSet = mix.garmentIds.toSet()
        return wardrobe.value?.savedLooks.orEmpty().any {
            it.communityLookId == null && it.garmentIds.size == mix.garmentIds.size && it.garmentIds.toSet() == targetSet
        }
    }

    fun isGarmentIdsSaved(garmentIds: List<String>): Boolean {
        if (garmentIds.size < 2) return false
        val targetSet = garmentIds.toSet()
        return wardrobe.value?.savedLooks.orEmpty().any {
            it.communityLookId == null && it.garmentIds.size == garmentIds.size && it.garmentIds.toSet() == targetSet
        }
    }

    // --- Community Discover Bookmarks ---

    fun isCommunityLookSaved(communityId: String): Boolean =
        wardrobe.value?.savedLooks.orEmpty().any { it.communityLookId == communityId }

    fun toggleCommunityBookmark(look: CommunityLook) {
        val existing = wardrobe.value?.savedLooks.orEmpty()
            .firstOrNull { it.communityLookId == look.id }
        if (existing != null) {
            wardrobeRepo.removeLook(existing.id)
        } else {
            wardrobeRepo.saveLook(
                SavedLook(
                    id = "look-c-${UUID.randomUUID()}",
                    name = "",
                    communityLookId = look.id,
                    savedAt = System.currentTimeMillis(),
                )
            )
        }
    }

    fun removeSavedLook(lookId: String) {
        wardrobeRepo.removeLook(lookId)
    }

    // --- Garment CRUD & Photo Capture/Import ---

    fun newPhotoFile(): File = wardrobeRepo.newPhotoFile()

    fun addGarment(
        name: String,
        category: Category,
        color: GarmentColor,
        occasions: Set<Occasion>,
        measurements: Map<MeasurementType, Double>,
        photoPath: String?,
    ): String {
        val id = "garment-${UUID.randomUUID()}"
        wardrobeRepo.addGarment(
            Garment(
                id = id,
                name = name.trim(),
                category = category,
                color = color,
                measurements = measurements,
                occasions = occasions,
                photoPath = photoPath,
                addedAt = System.currentTimeMillis(),
            )
        )
        return id
    }

    fun updateGarment(garment: Garment) {
        wardrobeRepo.updateGarment(garment)
    }

    fun deleteGarment(id: String) {
        wardrobeRepo.deleteGarment(id)
    }

    // --- Profile, Preferences & Accessibility ---

    fun updateProfile(name: String, email: String) {
        viewModelScope.launch { settingsRepo.updateProfile(name.trim(), email.trim()) }
    }

    fun setUnits(units: Units) {
        viewModelScope.launch { settingsRepo.setUnits(units) }
    }

    fun setAppearance(appearance: Appearance) {
        viewModelScope.launch { settingsRepo.setAppearance(appearance) }
    }

    fun setTextSize(textSize: TextSize) {
        viewModelScope.launch { settingsRepo.setTextSize(textSize) }
    }

    fun saveBodyProfile(
        body: Map<BodyMeasurement, Double>,
        undertone: Undertone?,
        fit: Fit?,
    ) {
        viewModelScope.launch { settingsRepo.saveBodyProfile(body, undertone, fit) }
    }

    suspend fun detectSkinUndertone(uri: Uri): Undertone =
        PhotoAnalyzer.detectSkinUndertone(getApplication(), uri)

    fun resetToDemoWardrobe() {
        wardrobeRepo.resetToDemo()
        _mixControl.value = MixControlState()
    }

    fun clearWardrobe() {
        wardrobeRepo.clearAll()
        _mixControl.value = MixControlState()
    }
}
