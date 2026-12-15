package com.meowmatch.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.meowmatch.R
import com.meowmatch.data.Category
import com.meowmatch.data.GarmentColor
import com.meowmatch.data.StylePreference
import com.meowmatch.domain.AppLanguage
import com.meowmatch.ui.AuthUiState
import com.meowmatch.ui.components.GarmentSilhouetteCanvas
import com.meowmatch.ui.components.GoogleSignInPillButton
import com.meowmatch.ui.components.LanguageQuickToggle
import com.meowmatch.ui.components.MeowLogoBadge
import com.meowmatch.ui.components.PrimaryPillButton
import kotlinx.coroutines.launch

/**
 * Login & Sign-up screen with Sign in with Google, Email/Password, and Demo Profile.
 */
@Composable
fun LoginScreen(
    currentLanguage: AppLanguage,
    authState: AuthUiState,
    onSelectLanguage: (AppLanguage) -> Unit,
    onGoogleSignIn: () -> Unit,
    onEmailAuth: (name: String, email: String, password: String, isSignUp: Boolean) -> Unit,
    onRequestPasswordReset: (email: String, onResult: (Boolean) -> Unit) -> Unit,
    onClearAuthMessages: () -> Unit,
    onDemoLogin: () -> Unit,
    onDismiss: (() -> Unit)? = null,
) {
    var isSignUp by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var showError by rememberSaveable { mutableStateOf(false) }
    var showForgotDialog by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (onDismiss != null) {
                    Arrangement.SpaceBetween
                } else {
                    Arrangement.End
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onDismiss != null) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.saved_close),
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
                LanguageQuickToggle(
                    currentLanguage = currentLanguage,
                    onSelect = onSelectLanguage,
                )
            }

            Spacer(Modifier.height(16.dp))
            MeowLogoBadge(size = 120.dp)
            Spacer(Modifier.height(20.dp))

            Text(
                text = stringResource(
                    if (isSignUp) R.string.auth_create_account else R.string.auth_welcome_back
                ),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(24.dp))

            GoogleSignInPillButton(
                isLoading = authState.isGoogleBusy,
                onClick = {
                    showError = false
                    onClearAuthMessages()
                    onGoogleSignIn()
                },
            )

            Spacer(Modifier.height(18.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.auth_or_email_divider),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(18.dp))

            if (isSignUp) {
                FieldLabel(stringResource(R.string.auth_name_label))
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text(stringResource(R.string.auth_name_placeholder)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
            }

            FieldLabel(stringResource(R.string.auth_email_label))
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = email,
                onValueChange = {
                    email = it
                    showError = false
                    if (authState.errorMessage != null) onClearAuthMessages()
                },
                placeholder = { Text(stringResource(R.string.auth_email_placeholder)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(16.dp))

            FieldLabel(stringResource(R.string.auth_password_label))
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    showError = false
                    if (authState.errorMessage != null) onClearAuthMessages()
                },
                placeholder = { Text(stringResource(R.string.auth_password_placeholder)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                visualTransformation = if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) {
                                Icons.Outlined.VisibilityOff
                            } else {
                                Icons.Outlined.Visibility
                            },
                            contentDescription = stringResource(
                                if (passwordVisible) R.string.auth_hide_password else R.string.auth_show_password
                            ),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            val displayedError = when {
                showError -> stringResource(R.string.auth_error_empty)
                authState.errorMessage != null -> authState.errorMessage
                else -> null
            }
            if (displayedError != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = displayedError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (authState.infoMessage != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = authState.infoMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = {
                        onRequestPasswordReset(email) { sentViaFirebase ->
                            if (!sentViaFirebase) {
                                showForgotDialog = true
                            }
                        }
                    },
                ) {
                    Text(
                        text = stringResource(R.string.auth_forgot_password),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            PrimaryPillButton(
                text = stringResource(if (isSignUp) R.string.auth_signup_cta else R.string.auth_login_cta),
                trailingIcon = Icons.AutoMirrored.Outlined.ArrowForward,
                enabled = !authState.isEmailBusy && !authState.isGoogleBusy,
                onClick = {
                    if (email.isBlank() || password.isBlank()) {
                        showError = true
                    } else {
                        onEmailAuth(name, email, password, isSignUp)
                    }
                },
            )

            Spacer(Modifier.height(12.dp))

            OutlinedButton(
                onClick = onDemoLogin,
                enabled = !authState.isGoogleBusy && !authState.isEmailBusy,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.auth_demo_cta),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            if (onDismiss != null) {
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = onDismiss) {
                    Text(
                        text = stringResource(R.string.auth_continue_guest),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(
                        if (isSignUp) R.string.auth_have_account else R.string.auth_new_prompt
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = {
                        isSignUp = !isSignUp
                        showError = false
                        onClearAuthMessages()
                    },
                ) {
                    Text(
                        text = stringResource(
                            if (isSignUp) R.string.auth_login_cta else R.string.auth_sign_up_link
                        ),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = TextDecoration.Underline,
                        ),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }
    }

    if (showForgotDialog) {
        AlertDialog(
            onDismissRequest = { showForgotDialog = false },
            title = { Text(stringResource(R.string.auth_forgot_password)) },
            text = { Text(stringResource(R.string.auth_forgot_message)) },
            confirmButton = {
                TextButton(onClick = { showForgotDialog = false }) {
                    Text(stringResource(R.string.saved_close))
                }
            },
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Style Preference selection screen separating Feminine and Masculine categories
 * (Figma Page 23 + Phase 3 Fix #5 / Figure A.5).
 */
@Composable
fun StylePreferenceScreen(
    initialStyle: StylePreference?,
    currentLanguage: AppLanguage = AppLanguage.current(),
    onSelectLanguage: (AppLanguage) -> Unit = { AppLanguage.apply(it) },
    onBack: (() -> Unit)? = null,
    onContinue: (StylePreference) -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(initialStyle) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    TextButton(onClick = onBack) {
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
                } else {
                    Text(
                        text = stringResource(R.string.brand_wordmark),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                LanguageQuickToggle(
                    currentLanguage = currentLanguage,
                    onSelect = onSelectLanguage,
                )
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.style_eyebrow),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.style_heading),
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.style_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(24.dp))

            StyleCategoryCard(
                title = stringResource(R.string.style_feminine),
                description = stringResource(R.string.style_feminine_desc),
                isFemininePreview = true,
                selected = selected == StylePreference.FEMININE,
                onClick = { selected = StylePreference.FEMININE },
            )

            Spacer(Modifier.height(14.dp))

            StyleCategoryCard(
                title = stringResource(R.string.style_masculine),
                description = stringResource(R.string.style_masculine_desc),
                isFemininePreview = false,
                selected = selected == StylePreference.MASCULINE,
                onClick = { selected = StylePreference.MASCULINE },
            )

            Spacer(Modifier.weight(1f, fill = false))
            Spacer(Modifier.height(28.dp))

            Text(
                text = stringResource(R.string.style_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))

            PrimaryPillButton(
                text = stringResource(R.string.style_continue),
                enabled = selected != null,
                onClick = { selected?.let(onContinue) },
            )

            if (selected == null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.style_select_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun StyleCategoryCard(
    title: String,
    description: String,
    isFemininePreview: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 100.dp, height = 116.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFFE9E2D8))
                    .padding(10.dp),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    GarmentSilhouetteCanvas(
                        category = Category.TOPS,
                        garmentColor = if (isFemininePreview) GarmentColor.CREAM else GarmentColor.WHITE,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                    GarmentSilhouetteCanvas(
                        category = Category.BOTTOMS,
                        garmentColor = if (isFemininePreview) GarmentColor.CHOCOLATE else GarmentColor.CHARCOAL,
                        isSkirt = isFemininePreview,
                        modifier = Modifier
                            .weight(1.1f)
                            .fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RadioButton(
                selected = selected,
                onClick = onClick,
            )
        }
    }
}

private data class OnboardingSlide(
    val icon: ImageVector,
    val titleRes: Int,
    val bodyRes: Int,
)

/**
 * 4-slide Onboarding Walkthrough upon first login (Phase 3 Fix #2).
 */
@Composable
fun OnboardingWalkthroughScreen(
    onFinish: () -> Unit,
) {
    val slides = listOf(
        OnboardingSlide(Icons.Outlined.CameraAlt, R.string.onboard_1_title, R.string.onboard_1_body),
        OnboardingSlide(Icons.Outlined.Tune, R.string.onboard_2_title, R.string.onboard_2_body),
        OnboardingSlide(Icons.Outlined.AutoAwesome, R.string.onboard_3_title, R.string.onboard_3_body),
        OnboardingSlide(Icons.Outlined.Translate, R.string.onboard_4_title, R.string.onboard_4_body),
    )
    val pagerState = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.brand_wordmark),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                TextButton(onClick = onFinish) {
                    Text(
                        text = stringResource(R.string.onboard_skip),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { page ->
                val slide = slides[page]
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(112.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = slide.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                    Text(
                        text = "0${page + 1} / 0${slides.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(slide.titleRes),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(slide.bodyRes),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // Progress dots
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                slides.indices.forEach { idx ->
                    val active = idx == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(if (active) 24.dp else 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline
                            ),
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            val isLast = pagerState.currentPage == slides.lastIndex
            PrimaryPillButton(
                text = stringResource(if (isLast) R.string.onboard_start else R.string.onboard_next),
                trailingIcon = Icons.AutoMirrored.Outlined.ArrowForward,
                onClick = {
                    if (isLast) {
                        onFinish()
                    } else {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    }
                },
            )
        }
    }
}
