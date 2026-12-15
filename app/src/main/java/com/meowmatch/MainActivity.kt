package com.meowmatch

import android.app.Activity
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.meowmatch.data.Appearance
import com.meowmatch.data.TextSize
import com.meowmatch.domain.AppLanguage
import com.meowmatch.domain.GoogleSignInOutcome
import com.meowmatch.domain.findComponentActivity
import kotlinx.coroutines.launch
import com.meowmatch.ui.MeowMatchViewModel
import com.meowmatch.ui.components.MainTab
import com.meowmatch.ui.components.MeowBottomBar
import com.meowmatch.ui.components.MeowTopBar
import com.meowmatch.ui.screens.AddGarmentScreen
import com.meowmatch.ui.screens.DiscoverScreen
import com.meowmatch.ui.screens.GeminiBotModalSheet
import com.meowmatch.ui.screens.HomeScreen
import com.meowmatch.ui.screens.ItemDetailScreen
import com.meowmatch.ui.screens.LoginScreen
import com.meowmatch.ui.screens.OnboardingWalkthroughScreen
import com.meowmatch.ui.screens.ProfileScreen
import com.meowmatch.ui.screens.SavedLooksScreen
import com.meowmatch.ui.screens.StylePreferenceScreen
import com.meowmatch.ui.screens.UserManualScreen
import com.meowmatch.ui.screens.WardrobeScreen
import com.meowmatch.ui.theme.MeowMatchTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false

        setContent {
            val vm: MeowMatchViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()

            val appearance = settings?.appearance ?: Appearance.SYSTEM
            val textSize = settings?.textSize ?: TextSize.MEDIUM

            MeowMatchTheme(
                appearance = appearance,
                textSize = textSize,
            ) {
                SyncSystemBarIcons(appearance = appearance)
                MeowMatchRoot(vm = vm)
            }
        }
    }
}

@Composable
private fun SyncSystemBarIcons(appearance: Appearance) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (appearance) {
        Appearance.SYSTEM -> systemDark
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
    }
}

private object Routes {
    const val HOME = "home"
    const val ADD = "add"
    const val DISCOVER = "discover"
    const val WARDROBE = "wardrobe"
    const val ITEM_DETAIL = "item/{garmentId}"
    const val SAVED = "saved"
    const val PROFILE = "profile"
    const val MANUAL = "manual"

    fun itemDetail(id: String) = "item/$id"
}

@Composable
fun MeowMatchRoot(vm: MeowMatchViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val wardrobeData by vm.wardrobe.collectAsStateWithLifecycle()
    val dailyMix by vm.dailyMix.collectAsStateWithLifecycle()
    val mixControl by vm.mixControl.collectAsStateWithLifecycle()
    val weatherState by vm.weatherState.collectAsStateWithLifecycle()
    val authState by vm.authState.collectAsStateWithLifecycle()
    val botState by vm.botState.collectAsStateWithLifecycle()

    var replayingWalkthrough by rememberSaveable { mutableStateOf(false) }
    var showLoginPopup by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    val authScope = rememberCoroutineScope()
    val systemGoogleAccountPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        vm.handleSystemGoogleAccountPickerResult(
            resultCode = result.resultCode,
            data = result.data,
            onSignedIn = { showLoginPopup = false },
        )
    }

    val launchGoogleSignIn: () -> Unit = {
        authScope.launch {
            val activityContext = context.findComponentActivity() ?: context
            when (vm.beginGoogleSignIn(activityContext)) {
                is GoogleSignInOutcome.Success -> {
                    showLoginPopup = false
                }
                GoogleSignInOutcome.LaunchSystemAccountPicker -> {
                    runCatching {
                        systemGoogleAccountPicker.launch(vm.createSystemGoogleAccountPickerIntent())
                    }.onFailure {
                        vm.handleSystemGoogleAccountPickerResult(Activity.RESULT_CANCELED, null)
                    }
                }
                GoogleSignInOutcome.Cancelled,
                is GoogleSignInOutcome.Error,
                -> Unit
            }
        }
    }

    val activeSettings = settings
    val activeWardrobe = wardrobeData

    if (activeSettings == null || activeWardrobe == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    val activeLang = AppLanguage.current()

    // First-run flow: Style Preference is the very first thing a new user sees,
    // followed by the 4-slide Onboarding Walkthrough, then straight into the app.
    // Login only pops up when the user explicitly seeks it in Profile / Account.
    if (activeSettings.style == null) {
        StylePreferenceScreen(
            initialStyle = null,
            currentLanguage = activeLang,
            onSelectLanguage = { AppLanguage.apply(it) },
            onContinue = { style -> vm.selectStyle(style) },
        )
        return
    }

    if (!activeSettings.onboardingDone || replayingWalkthrough) {
        OnboardingWalkthroughScreen(
            onFinish = {
                replayingWalkthrough = false
                vm.completeOnboarding()
            },
        )
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.HOME

    val currentTab = when (currentRoute) {
        Routes.HOME, Routes.WARDROBE, Routes.ITEM_DETAIL, Routes.SAVED -> MainTab.HOME
        Routes.ADD -> MainTab.ADD
        Routes.DISCOVER -> MainTab.DISCOVER
        else -> null
    }

    fun navigateTopTab(tab: MainTab) {
        val route = when (tab) {
            MainTab.HOME -> Routes.HOME
            MainTab.ADD -> Routes.ADD
            MainTab.DISCOVER -> Routes.DISCOVER
        }
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = false
            }
            launchSingleTop = true
        }
    }

    val showTopBar = currentRoute != Routes.PROFILE && currentRoute != Routes.MANUAL
    val topAppBarState = key(currentRoute) { rememberTopAppBarState() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(topAppBarState)

    Scaffold(
        modifier = if (showTopBar) {
            Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
        } else {
            Modifier
        },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (showTopBar) {
                MeowTopBar(
                    initials = activeSettings.initials,
                    isLoggedIn = activeSettings.loggedIn,
                    avatarPath = activeSettings.avatarPath,
                    onOpenHelp = {
                        navController.navigate(Routes.MANUAL) { launchSingleTop = true }
                    },
                    onOpenProfile = {
                        navController.navigate(Routes.PROFILE) { launchSingleTop = true }
                    },
                    onOpenGeminiBot = { vm.openGeminiBot() },
                    scrollBehavior = scrollBehavior,
                )
            }
        },
        bottomBar = {
            MeowBottomBar(
                currentTab = currentTab,
                onSelectTab = ::navigateTopTab,
            )
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.fillMaxSize(),
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    contentPadding = innerPadding,
                    settings = activeSettings,
                    garmentCount = activeWardrobe.garments.size,
                    savedLooksCount = activeWardrobe.savedLooks.size,
                    dailyMix = dailyMix,
                    selectedOccasion = mixControl.occasion,
                    weather = mixControl.weather,
                    weatherState = weatherState,
                    isMixSaved = vm.isMixSaved(dailyMix),
                    canComboShirt = vm.canComboShirt(dailyMix),
                    onSelectOccasion = vm::setOccasionFilter,
                    onSyncLocalWeather = vm::syncLocalWeather,
                    onLocationPermissionResult = vm::onLocationPermissionResult,
                    onSelectManualWeather = vm::selectManualWeather,
                    onSwapSlot = vm::swapDailyMixSlot,
                    onToggleShirtCombo = vm::toggleShirtCombo,
                    onMixAnother = vm::mixAnotherOutfit,
                    onToggleSaveMix = vm::toggleBookmarkMix,
                    onOpenGarment = { g -> navController.navigate(Routes.itemDetail(g.id)) },
                    onOpenWardrobe = { navController.navigate(Routes.WARDROBE) },
                    onOpenSavedLooks = { navController.navigate(Routes.SAVED) },
                    onOpenAdd = { navigateTopTab(MainTab.ADD) },
                    onOpenGeminiBot = { vm.openGeminiBot() },
                )
            }

            composable(Routes.ADD) {
                AddGarmentScreen(
                    contentPadding = innerPadding,
                    units = activeSettings.units,
                    onCreatePhotoFile = vm::newPhotoFile,
                    onImportPhoto = vm::importAndAnalyzePhotoWithGemini,
                    onAnalyzeCaptured = vm::analyzeCapturedPhotoWithGemini,
                    onEnhanceNanoBanana = vm::enhanceScannedGarmentWithNanoBanana,
                    onOpenGeminiBot = vm::openGeminiBot,
                    onSaveGarment = { name, cat, color, occs, meas, photo ->
                        val newId = vm.addGarment(name, cat, color, occs, meas, photo)
                        navController.navigate(Routes.itemDetail(newId))
                    },
                )
            }

            composable(Routes.DISCOVER) {
                DiscoverScreen(
                    contentPadding = innerPadding,
                    userStyle = activeSettings.style,
                    wardrobe = activeWardrobe.garments,
                    savedLooks = activeWardrobe.savedLooks,
                    onToggleCommunitySave = vm::toggleCommunityBookmark,
                    onOpenSavedLooks = { navController.navigate(Routes.SAVED) },
                    onOpenWardrobe = { navController.navigate(Routes.WARDROBE) },
                )
            }

            composable(Routes.WARDROBE) {
                WardrobeScreen(
                    contentPadding = innerPadding,
                    garments = activeWardrobe.garments,
                    onOpenGarment = { g -> navController.navigate(Routes.itemDetail(g.id)) },
                    onAddClick = { navigateTopTab(MainTab.ADD) },
                )
            }

            composable(
                route = Routes.ITEM_DETAIL,
                arguments = listOf(navArgument("garmentId") { type = NavType.StringType }),
            ) { entry ->
                val garmentId = entry.arguments?.getString("garmentId")
                val item = activeWardrobe.garments.firstOrNull { it.id == garmentId }
                if (item != null) {
                    ItemDetailScreen(
                        contentPadding = innerPadding,
                        garment = item,
                        allGarments = activeWardrobe.garments,
                        units = activeSettings.units,
                        undertone = activeSettings.undertone,
                        onBack = { navController.popBackStack() },
                        onSelectOtherGarment = { other ->
                            navController.navigate(Routes.itemDetail(other.id))
                        },
                        onSaveGarment = vm::updateGarment,
                        onDeleteGarment = { id ->
                            vm.deleteGarment(id)
                            navController.popBackStack()
                        },
                    )
                } else {
                    SideEffect { navController.popBackStack() }
                }
            }

            composable(Routes.SAVED) {
                SavedLooksScreen(
                    contentPadding = innerPadding,
                    savedLooks = activeWardrobe.savedLooks,
                    wardrobe = activeWardrobe.garments,
                    onBack = { navController.popBackStack() },
                    onRemoveLook = vm::removeSavedLook,
                    onOpenWardrobe = { navController.navigate(Routes.WARDROBE) },
                    onOpenGarment = { g -> navController.navigate(Routes.itemDetail(g.id)) },
                )
            }

            composable(Routes.PROFILE) {
                ProfileScreen(
                    contentPadding = innerPadding,
                    settings = activeSettings,
                    authState = authState,
                    currentLanguage = activeLang,
                    onBack = { navController.popBackStack() },
                    onUpdateProfile = vm::updateProfile,
                    onSelectStyle = vm::selectStyle,
                    onSelectUnits = vm::setUnits,
                    onSelectAppearance = vm::setAppearance,
                    onSelectTextSize = vm::setTextSize,
                    onSelectLanguage = { AppLanguage.apply(it) },
                    onSaveBodyProfile = vm::saveBodyProfile,
                    onDetectUndertone = vm::detectSkinUndertone,
                    onOpenUserManual = { navController.navigate(Routes.MANUAL) },
                    onReplayWalkthrough = { replayingWalkthrough = true },
                    onResetDemo = vm::resetToDemoWardrobe,
                    onClearWardrobe = vm::clearWardrobe,
                    onGoogleSignIn = launchGoogleSignIn,
                    onOpenLogin = {
                        vm.clearAuthMessages()
                        showLoginPopup = true
                    },
                    onSignOut = vm::signOut,
                )
            }

            composable(Routes.MANUAL) {
                UserManualScreen(
                    contentPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onOpenAdd = { navigateTopTab(MainTab.ADD) },
                    onOpenHome = { navigateTopTab(MainTab.HOME) },
                )
            }
        }
    }

    if (showLoginPopup) {
        Dialog(
            onDismissRequest = {
                vm.clearAuthMessages()
                showLoginPopup = false
            },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            LoginScreen(
                currentLanguage = activeLang,
                authState = authState,
                onSelectLanguage = { AppLanguage.apply(it) },
                onGoogleSignIn = launchGoogleSignIn,
                onEmailAuth = { name, email, password, isSignUp ->
                    vm.authenticateWithEmail(
                        name = name,
                        email = email,
                        password = password,
                        isSignUp = isSignUp,
                        onSignedIn = { showLoginPopup = false },
                    )
                },
                onRequestPasswordReset = vm::requestPasswordReset,
                onClearAuthMessages = vm::clearAuthMessages,
                onDemoLogin = {
                    vm.logInDemo()
                    showLoginPopup = false
                },
                onDismiss = {
                    vm.clearAuthMessages()
                    showLoginPopup = false
                },
            )
        }
    }

    GeminiBotModalSheet(
        botState = botState,
        wardrobe = activeWardrobe.garments,
        currentApiKey = activeSettings.geminiApiKey,
        isLookSaved = vm::isGarmentIdsSaved,
        onDismiss = vm::closeGeminiBot,
        onSendMessage = vm::sendGeminiBotMessage,
        onAttachPhoto = vm::attachScanPhotoToBot,
        onClearAttachedPhoto = vm::clearBotScanAttachment,
        onSaveApiKey = vm::saveGeminiApiKey,
        onApplyMixToHome = { ids ->
            vm.applyOutfitMixFromTool(ids, null)
            navigateTopTab(MainTab.HOME)
        },
        onSaveLook = { title, ids ->
            vm.saveOutfitLookFromTool(title, ids)
        },
        onOpenGarment = { g ->
            navController.navigate(Routes.itemDetail(g.id))
        },
    )
}
