package com.meowmatch.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.meowmatch.R
import com.meowmatch.data.AccountProvider
import com.meowmatch.data.AppSettings
import com.meowmatch.data.Appearance
import com.meowmatch.data.BodyMeasurement
import com.meowmatch.data.Fit
import com.meowmatch.data.MeasurementType
import com.meowmatch.data.StylePreference
import com.meowmatch.data.TextSize
import com.meowmatch.data.Undertone
import com.meowmatch.data.Units
import com.meowmatch.domain.AppLanguage
import com.meowmatch.domain.OutfitEngine
import com.meowmatch.ui.AuthUiState
import com.meowmatch.ui.components.GoogleBrandMark
import com.meowmatch.ui.components.GoogleSignInPillButton
import com.meowmatch.ui.components.MeasurementStepperRow
import com.meowmatch.ui.components.MeowFilterChip
import com.meowmatch.ui.components.PrimaryPillButton
import com.meowmatch.ui.components.UserAvatarContent
import kotlinx.coroutines.launch

/**
 * Profile, Body & Skin Undertone, Accessibility Text Size, Bilingual Language Picker,
 * and Privacy settings screen (Figma Pages 16, 22 + Phase 3 Fixes #1, #2, #3, #5).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    contentPadding: PaddingValues,
    settings: AppSettings,
    authState: AuthUiState,
    currentLanguage: AppLanguage,
    onBack: () -> Unit,
    onUpdateProfile: (String, String) -> Unit,
    onSelectStyle: (StylePreference) -> Unit,
    onSelectUnits: (Units) -> Unit,
    onSelectAppearance: (Appearance) -> Unit,
    onSelectTextSize: (TextSize) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSaveBodyProfile: (Map<BodyMeasurement, Double>, Undertone?, Fit?) -> Unit,
    onDetectUndertone: suspend (android.net.Uri) -> Undertone,
    onOpenUserManual: () -> Unit,
    onReplayWalkthrough: () -> Unit,
    onResetDemo: () -> Unit,
    onClearWardrobe: () -> Unit,
    onGoogleSignIn: () -> Unit,
    onOpenLogin: () -> Unit,
    onSignOut: () -> Unit,
) {
    var showEditProfile by rememberSaveable { mutableStateOf(false) }
    var showBodySheet by rememberSaveable { mutableStateOf(false) }
    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
    var showPrivacySheet by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                top = contentPadding.calculateTopPadding() + 4.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            )
            .consumeWindowInsets(contentPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        TextButton(
            onClick = onBack,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.nav_home),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
            )
        }

        Text(
            text = stringResource(R.string.profile_title),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.profile_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(16.dp))

        // Profile summary card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.profile_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    if (settings.loggedIn && settings.accountProvider != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                if (settings.accountProvider == AccountProvider.GOOGLE) {
                                    GoogleBrandMark(modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(5.dp))
                                }
                                Text(
                                    text = stringResource(settings.accountProvider.badgeRes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(54.dp),
                    ) {
                        UserAvatarContent(
                            isLoggedIn = settings.loggedIn,
                            initials = settings.initials,
                            avatarPath = settings.avatarPath,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            iconSize = 26.dp,
                            useLargeInitials = true,
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        if (settings.loggedIn) {
                            Text(
                                text = settings.name.ifBlank { stringResource(R.string.profile_guest_name) },
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            if (settings.email.isNotBlank()) {
                                Text(
                                    text = settings.email,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            Text(
                                text = stringResource(R.string.profile_tagline),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.profile_guest_name),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.profile_guest_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                if (settings.loggedIn) {
                    OutlinedButton(
                        onClick = { showEditProfile = true },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                    ) {
                        Text(
                            text = stringResource(R.string.profile_edit),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                } else {
                    GoogleSignInPillButton(
                        isLoading = authState.isGoogleBusy,
                        onClick = onGoogleSignIn,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onOpenLogin,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 46.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.profile_other_login_cta),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                if (authState.errorMessage != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = authState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        // ACCOUNT
        SectionEyebrow(stringResource(R.string.profile_section_account))
        Spacer(Modifier.height(8.dp))
        SettingsGroupCard {
            if (settings.loggedIn) {
                SettingsRow(
                    icon = Icons.Outlined.PersonOutline,
                    title = stringResource(R.string.profile_personal_details),
                    subtitle = stringResource(R.string.profile_personal_details_sub),
                    onClick = { showEditProfile = true },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                GoogleAccountRow(
                    title = if (settings.accountProvider == AccountProvider.GOOGLE) {
                        stringResource(R.string.profile_switch_google_title)
                    } else {
                        stringResource(R.string.profile_google_row_title)
                    },
                    subtitle = if (settings.accountProvider == AccountProvider.GOOGLE && settings.email.isNotBlank()) {
                        stringResource(R.string.profile_switch_google_sub, settings.email)
                    } else {
                        stringResource(R.string.profile_google_row_sub)
                    },
                    onClick = onGoogleSignIn,
                )
            } else {
                GoogleAccountRow(
                    title = stringResource(R.string.profile_google_row_title),
                    subtitle = stringResource(R.string.profile_google_row_sub),
                    onClick = onGoogleSignIn,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                SettingsRow(
                    icon = Icons.Outlined.PersonOutline,
                    title = stringResource(R.string.profile_login_cta),
                    subtitle = stringResource(R.string.profile_login_row_sub),
                    onClick = onOpenLogin,
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // YOUR WARDROBE
        SectionEyebrow(stringResource(R.string.profile_section_wardrobe))
        Spacer(Modifier.height(8.dp))
        SettingsGroupCard {
            val undertoneSummary = settings.undertone?.let { stringResource(it.label) }
                ?: stringResource(R.string.style_not_chosen)
            SettingsRow(
                icon = Icons.Outlined.Straighten,
                title = stringResource(R.string.profile_my_measurements),
                subtitle = "${stringResource(R.string.profile_my_measurements_sub)} · $undertoneSummary",
                onClick = { showBodySheet = true },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.profile_style_pref),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StylePreference.entries.forEach { st ->
                        MeowFilterChip(
                            label = stringResource(st.label),
                            selected = settings.style == st,
                            onClick = { onSelectStyle(st) },
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.profile_units),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Units.entries.forEach { u ->
                        MeowFilterChip(
                            label = stringResource(u.label),
                            selected = settings.units == u,
                            onClick = { onSelectUnits(u) },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        // APP PREFERENCES & ACCESSIBILITY (Phase 3 Fixes #1 & #3)
        SectionEyebrow(stringResource(R.string.profile_section_app))
        Spacer(Modifier.height(8.dp))
        SettingsGroupCard {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.LightMode,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.profile_appearance),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    Appearance.entries.forEach { ap ->
                        MeowFilterChip(
                            label = stringResource(ap.label),
                            selected = settings.appearance == ap,
                            onClick = { onSelectAppearance(ap) },
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.FormatSize,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.profile_text_size),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    TextSize.entries.forEach { ts ->
                        MeowFilterChip(
                            label = stringResource(ts.label),
                            selected = settings.textSize == ts,
                            onClick = { onSelectTextSize(ts) },
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            SettingsRow(
                icon = Icons.Outlined.Language,
                title = stringResource(R.string.profile_language),
                subtitle = stringResource(R.string.lang_current_name),
                onClick = { showLanguageDialog = true },
            )
        }

        Spacer(Modifier.height(20.dp))

        // HELP & PRIVACY (Phase 3 Fix #2)
        SectionEyebrow(stringResource(R.string.profile_section_help))
        Spacer(Modifier.height(8.dp))
        SettingsGroupCard {
            SettingsRow(
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                title = stringResource(R.string.profile_user_manual),
                subtitle = stringResource(R.string.profile_user_manual_sub),
                onClick = onOpenUserManual,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            SettingsRow(
                icon = Icons.Outlined.PlayCircleOutline,
                title = stringResource(R.string.profile_replay_tutorial),
                subtitle = stringResource(R.string.profile_replay_tutorial_sub),
                onClick = onReplayWalkthrough,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            SettingsRow(
                icon = Icons.Outlined.Shield,
                title = stringResource(R.string.profile_privacy),
                subtitle = stringResource(R.string.profile_privacy_sub),
                onClick = { showPrivacySheet = true },
            )
        }

        if (settings.loggedIn) {
            Spacer(Modifier.height(20.dp))

            OutlinedButton(
                onClick = onSignOut,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Logout,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.profile_sign_out),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.profile_footer_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (showEditProfile) {
        var editName by rememberSaveable { mutableStateOf(settings.name) }
        var editEmail by rememberSaveable { mutableStateOf(settings.email) }
        AlertDialog(
            onDismissRequest = { showEditProfile = false },
            title = { Text(stringResource(R.string.profile_edit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text(stringResource(R.string.auth_name_label)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = editEmail,
                        onValueChange = { editEmail = it },
                        label = { Text(stringResource(R.string.auth_email_label)) },
                        singleLine = true,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfile = false }) {
                    Text(stringResource(R.string.edit_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUpdateProfile(editName, editEmail)
                        showEditProfile = false
                    },
                ) {
                    Text(stringResource(R.string.edit_save))
                }
            },
        )
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(stringResource(R.string.lang_title)) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.lang_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    val options = listOf(
                        AppLanguage.ENGLISH to stringResource(R.string.lang_english),
                        AppLanguage.MALAY to stringResource(R.string.lang_malay),
                        AppLanguage.CHINESE to stringResource(R.string.lang_chinese),
                    )
                    options.forEach { (lang, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showLanguageDialog = false
                                    onSelectLanguage(lang)
                                }
                                .padding(vertical = 8.dp),
                        ) {
                            RadioButton(
                                selected = currentLanguage == lang,
                                onClick = {
                                    showLanguageDialog = false
                                    onSelectLanguage(lang)
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(text = label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) {
                    Text(stringResource(R.string.saved_close))
                }
            },
        )
    }

    if (showBodySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showBodySheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            BodyAndUndertoneSheetContent(
                settings = settings,
                onDetectUndertone = onDetectUndertone,
                onDismiss = { showBodySheet = false },
                onSave = { body, undertone, fit ->
                    onSaveBodyProfile(body, undertone, fit)
                    showBodySheet = false
                },
            )
        }
    }

    if (showPrivacySheet) {
        ModalBottomSheet(
            onDismissRequest = { showPrivacySheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.privacy_title),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.privacy_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(18.dp))
                PrimaryPillButton(
                    text = stringResource(R.string.privacy_reset_demo),
                    onClick = {
                        onResetDemo()
                        showPrivacySheet = false
                    },
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        onClearWardrobe()
                        showPrivacySheet = false
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    Text(stringResource(R.string.privacy_clear_wardrobe))
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun BodyAndUndertoneSheetContent(
    settings: AppSettings,
    onDetectUndertone: suspend (android.net.Uri) -> Undertone,
    onDismiss: () -> Unit,
    onSave: (Map<BodyMeasurement, Double>, Undertone?, Fit?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var undertone by rememberSaveable { mutableStateOf(settings.undertone) }
    var fit by rememberSaveable { mutableStateOf(settings.fit) }
    var detectedFromPhoto by rememberSaveable { mutableStateOf(false) }
    val bodyMap = remember {
        mutableStateMapOf<BodyMeasurement, Double>().apply { putAll(settings.body) }
    }

    val skinPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                undertone = onDetectUndertone(uri)
                detectedFromPhoto = true
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Text(
            text = stringResource(R.string.body_sheet_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.body_sheet_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(16.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.body_undertone_header),
                style = MaterialTheme.typography.titleMedium,
            )
            OutlinedButton(
                onClick = {
                    skinPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.body_scan_undertone),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }

        if (detectedFromPhoto && undertone != null) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            R.string.body_undertone_detected,
                            stringResource(undertone!!.label),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Undertone.entries.forEach { ut ->
                val selected = undertone == ut
                Surface(
                    onClick = { undertone = ut },
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = stringResource(ut.label),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(ut.hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Text(
            text = stringResource(R.string.body_fit_header),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Fit.entries.forEach { f ->
                MeowFilterChip(
                    label = stringResource(f.label),
                    selected = fit == f,
                    onClick = { fit = f },
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        Text(
            text = stringResource(R.string.body_measurements_header),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            BodyMeasurement.entries.forEach { bm ->
                MeasurementStepperRow(
                    label = stringResource(bm.label),
                    valueCm = bodyMap[bm],
                    startCm = bm.start,
                    isLength = true,
                    units = settings.units,
                    stepCm = OutfitEngine.stepCm(MeasurementType.CHEST, settings.units),
                    onChange = { next ->
                        if (next == null) bodyMap.remove(bm) else bodyMap[bm] = next
                    },
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .weight(0.9f)
                    .height(52.dp),
            ) {
                Text(stringResource(R.string.edit_cancel))
            }
            PrimaryPillButton(
                text = stringResource(R.string.edit_save),
                onClick = { onSave(bodyMap.toMap(), undertone, fit) },
                modifier = Modifier.weight(1.3f),
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * Interactive 3-section User Manual screen accessible from Profile and the top-bar Help (?) icon
 * (Figma Page 17 + Phase 3 Fix #2).
 */
@Composable
fun UserManualScreen(
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onOpenAdd: () -> Unit,
    onOpenHome: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                top = contentPadding.calculateTopPadding() + 4.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            )
            .consumeWindowInsets(contentPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        TextButton(
            onClick = onBack,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.manual_back),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
            )
        }

        Text(
            text = stringResource(R.string.manual_title),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.manual_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(14.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            val tabs = listOf(
                stringResource(R.string.manual_tab_add),
                stringResource(R.string.manual_tab_around),
                stringResource(R.string.manual_tab_profile),
            )
            tabs.forEachIndexed { idx, label ->
                MeowFilterChip(
                    label = label,
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // Section 01: Add clothes
        if (selectedTab == 0 || selectedTab == -1) {
            ManualCard(
                eyebrow = stringResource(R.string.manual_s1_eyebrow),
                title = stringResource(R.string.manual_s1_title),
                paragraphs = listOf(
                    stringResource(R.string.manual_s1_step1),
                    stringResource(R.string.manual_s1_step2),
                    stringResource(R.string.manual_s1_step3),
                ),
                ctaLabel = stringResource(R.string.manual_open_add),
                onCta = onOpenAdd,
            )
        }

        if (selectedTab == 1) {
            ManualCard(
                eyebrow = stringResource(R.string.manual_s2_eyebrow),
                title = stringResource(R.string.manual_s2_title),
                paragraphs = listOf(
                    stringResource(R.string.manual_s2_home),
                    stringResource(R.string.manual_s2_wardrobe),
                    stringResource(R.string.manual_s2_discover),
                ),
                ctaLabel = stringResource(R.string.manual_open_home),
                onCta = onOpenHome,
            )
        }

        if (selectedTab == 2) {
            ManualCard(
                eyebrow = stringResource(R.string.manual_s3_eyebrow),
                title = stringResource(R.string.manual_s3_title),
                paragraphs = listOf(
                    stringResource(R.string.manual_s3_body),
                    "${stringResource(R.string.profile_language)}: ${stringResource(R.string.lang_current_name)}",
                ),
                ctaLabel = stringResource(R.string.manual_back),
                onCta = onBack,
            )
        }
    }
}

@Composable
private fun ManualCard(
    eyebrow: String,
    title: String,
    paragraphs: List<String>,
    ctaLabel: String,
    onCta: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = eyebrow,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(12.dp))
            paragraphs.forEach { p ->
                Text(
                    text = p,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            PrimaryPillButton(text = ctaLabel, onClick = onCta)
        }
    }
}

@Composable
private fun SectionEyebrow(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SettingsGroupCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column { content() }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GoogleAccountRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                GoogleBrandMark(modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
