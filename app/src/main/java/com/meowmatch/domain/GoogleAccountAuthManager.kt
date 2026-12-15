package com.meowmatch.domain

import android.accounts.AccountManager
import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.MutableContextWrapper
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.meowmatch.BuildConfig
import com.meowmatch.data.AccountProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AuthenticatedAccount(
    val name: String,
    val email: String,
    val provider: AccountProvider,
    val avatarPath: String? = null,
    val uid: String = "",
)

sealed interface GoogleSignInOutcome {
    data class Success(val account: AuthenticatedAccount) : GoogleSignInOutcome
    data object LaunchSystemAccountPicker : GoogleSignInOutcome
    data object Cancelled : GoogleSignInOutcome
    data class Error(val message: String) : GoogleSignInOutcome
}

sealed interface EmailAuthOutcome {
    data class Success(val account: AuthenticatedAccount) : EmailAuthOutcome
    data class Error(val message: String) : EmailAuthOutcome
}

/**
 * Manages Google Account Sign-In and account sessions with a two-tier flow:
 * 1. **Jetpack Credential Manager (`GetSignInWithGoogleOption` / `GetGoogleIdOption`) + Firebase Auth**
 *    when an OAuth 2.0 Web Client ID (`default_web_client_id` from `google-services.json` or
 *    `BuildConfig.GOOGLE_WEB_CLIENT_ID`) is configured.
 * 2. **Android System Google Account Picker (`AccountManager.newChooseAccountIntent`)** fallback
 *    when running locally before OAuth client setup, letting the user pick any signed-in Google
 *    account on the device or add/sign into a Google account via Google Play Services.
 */
class GoogleAccountAuthManager(context: Context) {

    private val appContext = context.applicationContext
    private val credentialManager: CredentialManager by lazy {
        CredentialManager.create(appContext)
    }

    fun isFirebaseConfigured(): Boolean =
        runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false)

    @SuppressLint("DiscouragedApi")
    fun resolveWebClientId(): String {
        val resId = appContext.resources.getIdentifier(
            "default_web_client_id",
            "string",
            appContext.packageName,
        )
        val fromGoogleServices = if (resId != 0) {
            runCatching { appContext.getString(resId).trim() }.getOrDefault("")
        } else {
            ""
        }
        if (fromGoogleServices.isNotBlank()) return fromGoogleServices
        return BuildConfig.GOOGLE_WEB_CLIENT_ID.trim()
    }

    /**
     * Checks if Firebase Auth already holds an active signed-in user session.
     */
    suspend fun currentFirebaseAccount(): AuthenticatedAccount? {
        if (!isFirebaseConfigured()) return null
        val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull() ?: return null
        return user.toAuthenticatedAccount()
    }

    /**
     * Initiates Sign in with Google via Jetpack Credential Manager (`GetSignInWithGoogleOption`
     * with `GetGoogleIdOption` fallback), falling back to Android's native Google Account Picker
     * when no OAuth Web Client ID / SHA-1 has been provisioned yet.
     */
    suspend fun signInWithGoogle(activityContext: Context): GoogleSignInOutcome {
        val webClientId = resolveWebClientId()
        if (webClientId.isBlank()) {
            return GoogleSignInOutcome.LaunchSystemAccountPicker
        }

        val mutableActivityContext = MutableContextWrapper(activityContext)

        return try {
            val buttonOption = GetSignInWithGoogleOption.Builder(serverClientId = webClientId)
                .setNonce(generateSecureRandomNonce())
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(buttonOption)
                .build()

            val response = credentialManager.getCredential(
                context = mutableActivityContext,
                request = request,
            )
            handleCredentialResponse(response.credential)
        } catch (_: GetCredentialCancellationException) {
            GoogleSignInOutcome.Cancelled
        } catch (_: NoCredentialException) {
            tryUnfilteredGoogleIdOption(mutableActivityContext, webClientId)
        } catch (_: GetCredentialException) {
            // If OAuth SHA-1 or Web Client ID is not yet registered in GCP/Firebase,
            // fall back smoothly to Android's native Google Account Picker so the user
            // can still select or sign into their device's Google Account.
            GoogleSignInOutcome.LaunchSystemAccountPicker
        } catch (t: Throwable) {
            GoogleSignInOutcome.Error(t.localizedMessage ?: "Google sign-in failed")
        }
    }

    private suspend fun tryUnfilteredGoogleIdOption(
        mutableActivityContext: MutableContextWrapper,
        webClientId: String,
    ): GoogleSignInOutcome = try {
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(false)
            .setNonce(generateSecureRandomNonce())
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()
        val response = credentialManager.getCredential(
            context = mutableActivityContext,
            request = request,
        )
        handleCredentialResponse(response.credential)
    } catch (_: GetCredentialCancellationException) {
        GoogleSignInOutcome.Cancelled
    } catch (_: GetCredentialException) {
        GoogleSignInOutcome.LaunchSystemAccountPicker
    }

    private suspend fun handleCredentialResponse(credential: Credential): GoogleSignInOutcome {
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
            val idToken = googleCred.idToken

            if (isFirebaseConfigured()) {
                val firebaseAuthResult = runCatching {
                    val firebaseCred = GoogleAuthProvider.getCredential(idToken, null)
                    FirebaseAuth.getInstance().signInWithCredential(firebaseCred).awaitTask()
                }.getOrNull()

                val firebaseUser = firebaseAuthResult?.user
                if (firebaseUser != null) {
                    return GoogleSignInOutcome.Success(firebaseUser.toAuthenticatedAccount(AccountProvider.GOOGLE))
                }
            }

            val email = googleCred.id
            val displayName = googleCred.displayName?.takeIf { it.isNotBlank() }
                ?: listOfNotNull(googleCred.givenName, googleCred.familyName)
                    .joinToString(" ")
                    .trim()
                    .takeIf { it.isNotBlank() }
                ?: displayNameFromEmail(email)
            val cachedAvatar = googleCred.profilePictureUri?.toString()?.let { url ->
                downloadAvatarToLocalCache(url)
            }

            return GoogleSignInOutcome.Success(
                AuthenticatedAccount(
                    name = displayName,
                    email = email,
                    provider = AccountProvider.GOOGLE,
                    avatarPath = cachedAvatar,
                )
            )
        }
        return GoogleSignInOutcome.LaunchSystemAccountPicker
    }

    /**
     * Builds Android's official Google Play Services Account Picker intent for `"com.google"`.
     * Prompts the user to pick an existing Google Account on the device or sign into a new one.
     */
    fun createSystemGoogleAccountPickerIntent(): Intent =
        AccountManager.newChooseAccountIntent(
            null,
            null,
            arrayOf("com.google"),
            null,
            null,
            null,
            null,
        )

    /**
     * Parses the result returned from [createSystemGoogleAccountPickerIntent].
     */
    fun parseSystemAccountPickerResult(resultCode: Int, data: Intent?): GoogleSignInOutcome {
        if (resultCode != android.app.Activity.RESULT_OK || data == null) {
            return GoogleSignInOutcome.Cancelled
        }
        val email = data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.trim().orEmpty()
        if (email.isBlank()) {
            return GoogleSignInOutcome.Error("No Google account selected")
        }
        return GoogleSignInOutcome.Success(
            AuthenticatedAccount(
                name = displayNameFromEmail(email),
                email = email,
                provider = AccountProvider.GOOGLE,
                avatarPath = null,
            )
        )
    }

    /**
     * Signs in or registers an Email/Password user via Firebase Auth when configured,
     * or creates a local account session when running offline / without `google-services.json`.
     */
    suspend fun authenticateWithEmail(
        name: String,
        email: String,
        password: String,
        isSignUp: Boolean,
    ): EmailAuthOutcome {
        val cleanEmail = email.trim()
        val cleanName = name.trim()

        if (isFirebaseConfigured()) {
            return try {
                val auth = FirebaseAuth.getInstance()
                val result = if (isSignUp) {
                    auth.createUserWithEmailAndPassword(cleanEmail, password).awaitTask()
                } else {
                    auth.signInWithEmailAndPassword(cleanEmail, password).awaitTask()
                }
                val user = result.user
                if (isSignUp && user != null && cleanName.isNotBlank()) {
                    val profileUpdates = UserProfileChangeRequest.Builder()
                        .setDisplayName(cleanName)
                        .build()
                    runCatching { user.updateProfile(profileUpdates).awaitTask() }
                }
                val resolvedName = cleanName.ifBlank {
                    user?.displayName?.takeIf { it.isNotBlank() } ?: displayNameFromEmail(cleanEmail)
                }
                EmailAuthOutcome.Success(
                    AuthenticatedAccount(
                        name = resolvedName,
                        email = user?.email ?: cleanEmail,
                        provider = AccountProvider.EMAIL,
                        uid = user?.uid.orEmpty(),
                    )
                )
            } catch (t: Throwable) {
                EmailAuthOutcome.Error(t.localizedMessage ?: "Authentication failed")
            }
        }

        val resolvedName = cleanName.ifBlank { displayNameFromEmail(cleanEmail) }
        return EmailAuthOutcome.Success(
            AuthenticatedAccount(
                name = resolvedName,
                email = cleanEmail,
                provider = AccountProvider.EMAIL,
            )
        )
    }

    /**
     * Sends a Firebase password reset email when Firebase is configured.
     * Returns `true` if a live password reset email was dispatched.
     */
    suspend fun sendPasswordResetIfConfigured(email: String): Boolean {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !isFirebaseConfigured()) return false
        return runCatching {
            FirebaseAuth.getInstance().sendPasswordResetEmail(cleanEmail).awaitTask()
            true
        }.getOrDefault(false)
    }

    /**
     * Signs out from Firebase Auth, clears Jetpack Credential Manager session state so the user
     * can freely choose another Google Account next time, and removes cached avatar files.
     */
    suspend fun signOut() {
        if (isFirebaseConfigured()) {
            runCatching { FirebaseAuth.getInstance().signOut() }
        }
        runCatching {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        }
        withContext(Dispatchers.IO) {
            runCatching { avatarCacheFile().delete() }
        }
    }

    private suspend fun FirebaseUser.toAuthenticatedAccount(
        explicitProvider: AccountProvider? = null,
    ): AuthenticatedAccount {
        val isGoogle = explicitProvider == AccountProvider.GOOGLE ||
            providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }
        val resolvedEmail = email.orEmpty()
        val resolvedName = displayName?.takeIf { it.isNotBlank() }
            ?: displayNameFromEmail(resolvedEmail)
        val cachedAvatar = photoUrl?.toString()?.let { downloadAvatarToLocalCache(it) }
        return AuthenticatedAccount(
            name = resolvedName,
            email = resolvedEmail,
            provider = explicitProvider ?: if (isGoogle) AccountProvider.GOOGLE else AccountProvider.EMAIL,
            avatarPath = cachedAvatar,
            uid = uid,
        )
    }

    private fun avatarCacheFile(): File = File(appContext.filesDir, "account_google_avatar.jpg")

    private suspend fun downloadAvatarToLocalCache(photoUrl: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(photoUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6_000
                    readTimeout = 6_000
                }
                try {
                    if (conn.responseCode !in 200..299) return@runCatching null
                    val dest = avatarCacheFile()
                    conn.inputStream.use { input ->
                        dest.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    dest.takeIf { it.exists() && it.length() > 0L }?.absolutePath
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }

    companion object {
        fun generateSecureRandomNonce(byteLength: Int = 32): String {
            val randomBytes = ByteArray(byteLength)
            SecureRandom().nextBytes(randomBytes)
            return Base64.encodeToString(
                randomBytes,
                Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING,
            )
        }

        fun displayNameFromEmail(email: String): String =
            email.substringBefore('@')
                .split('.', '_', '-')
                .filter { it.isNotBlank() }
                .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
                .ifBlank { "Google User" }
    }
}

fun Context.findComponentActivity(): ComponentActivity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is ComponentActivity) return cur
        cur = cur.baseContext
    }
    return null
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        if (!cont.isActive) return@addOnCompleteListener
        val err = task.exception
        when {
            task.isCanceled -> cont.cancel()
            err != null -> cont.resumeWithException(err)
            else -> cont.resume(task.result)
        }
    }
}
