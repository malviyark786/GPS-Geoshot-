package com.example.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

object FirebaseAuthHelper {
    private const val TAG = "Auth"

    fun authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
        val auth = Firebase.auth
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        trySend(auth.currentUser)
        awaitClose {
            auth.removeAuthStateListener(listener)
        }
    }

    /**
     * Silent auto sign-in using a single GetGoogleIdOption request for previously authorized accounts.
     */
    suspend fun attemptAutoSignIn(context: Context): FirebaseUser? {
        Firebase.auth.currentUser?.let { return it }
        val webClientId = context.getString(R.string.default_web_client_id)
        if (webClientId.isBlank()) return null

        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(true)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        return try {
            val activity = context.findActivity() ?: return null
            val credentialManager = CredentialManager.create(activity)
            val result = credentialManager.getCredential(context = activity, request = request)
            signInWithGoogleCredential(result.credential)
        } catch (_: NoCredentialException) {
            null
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Silent Google Sign-In was cancelled: ${e.message}", e)
            null
        } catch (e: GetCredentialException) {
            Log.w(TAG, "Silent Google Sign-In unavailable: ${e.message}", e)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Silent Google Sign-In failed: ${e.message}", e)
            null
        }
    }

    /**
     * Interactive Google Sign-In button flow using exclusively GetSignInWithGoogleOption.
     */
    suspend fun onGoogleSignInClicked(context: Context): Result<FirebaseUser> {
        val webClientId = context.getString(R.string.default_web_client_id)
        if (webClientId.isBlank()) {
            return Result.failure(IllegalStateException("Google Sign-In client ID is not configured."))
        }

        val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(webClientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInWithGoogleOption)
            .build()

        return try {
            val activity = context.findActivity()
                ?: return Result.failure(IllegalStateException("Unable to launch Google Sign-In without an active screen."))
            val credentialManager = CredentialManager.create(activity)
            val result = credentialManager.getCredential(context = activity, request = request)
            val user = signInWithGoogleCredential(result.credential)
                ?: return Result.failure(IllegalStateException("Google Sign-In returned an empty user."))
            Result.success(user)
        } catch (e: GetCredentialCancellationException) {
            Log.w(
                TAG,
                "Google Sign-In was cancelled (check account selection and registered SHA-1 fingerprint): ${e.message}",
                e,
            )
            Result.failure(
                IllegalStateException("Sign-in was cancelled. Please select a Google account to continue."),
            )
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google accounts available on this device: ${e.message}", e)
            Result.failure(
                IllegalStateException("No Google account found on this device. Please add one in Settings."),
            )
        } catch (e: GetCredentialException) {
            Log.e(TAG, "Google Sign-In credential error: ${e.message}", e)
            Result.failure(
                IllegalStateException(e.localizedMessage ?: "Google Sign-In failed. Please try again."),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected Google Sign-In error: ${e.message}", e)
            Result.failure(
                IllegalStateException(e.localizedMessage ?: "Unable to complete Google Sign-In."),
            )
        }
    }

    /**
     * Signs out cleanly inside NonCancellable so listener teardown finishes before auth state clears.
     */
    suspend fun signOut(
        context: Context,
        onBeforeSignOut: suspend () -> Unit = {},
    ) {
        withContext(NonCancellable) {
            runCatching { onBeforeSignOut() }
            runCatching { Firebase.auth.signOut() }
            runCatching {
                CredentialManager.create(context)
                    .clearCredentialState(ClearCredentialStateRequest())
            }
        }
    }

    /**
     * Permanently deletes the user's cloud data and Firebase Auth account.
     * Automatically re-authenticates via Google Sign-In if Firebase requires a recent login.
     */
    suspend fun deleteAccount(
        context: Context,
        onBeforeDelete: suspend () -> Unit = {},
        onDeleteCloudData: suspend (uid: String) -> Result<Unit>,
    ): Result<Unit> {
        val user = Firebase.auth.currentUser
            ?: return Result.failure(IllegalStateException("No signed-in account found."))
        val uid = user.uid

        return try {
            withContext(NonCancellable) {
                runCatching { onBeforeDelete() }

                val cloudResult = onDeleteCloudData(uid)
                if (cloudResult.isFailure) {
                    return@withContext Result.failure(
                        cloudResult.exceptionOrNull()
                            ?: IllegalStateException("Unable to delete cloud data. Please check your connection and try again."),
                    )
                }

                try {
                    user.delete().await()
                } catch (_: FirebaseAuthRecentLoginRequiredException) {
                    val reauthResult = reauthenticateWithGoogle(context, user)
                    if (reauthResult.isFailure) {
                        return@withContext Result.failure(
                            IllegalStateException(
                                "Your cloud data was deleted. Please sign in again and tap Delete Cloud Account to finish removing your login.",
                            ),
                        )
                    }
                    user.delete().await()
                }

                runCatching {
                    CredentialManager.create(context)
                        .clearCredentialState(ClearCredentialStateRequest())
                }
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Account deletion failed: ${e.message}", e)
            Result.failure(
                IllegalStateException(e.localizedMessage ?: "Unable to delete account right now. Please try again."),
            )
        }
    }

    private suspend fun reauthenticateWithGoogle(
        context: Context,
        user: FirebaseUser,
    ): Result<Unit> {
        val webClientId = context.getString(R.string.default_web_client_id)
        if (webClientId.isBlank()) {
            return Result.failure(IllegalStateException("Google Sign-In client ID is not configured."))
        }
        val activity = context.findActivity()
            ?: return Result.failure(IllegalStateException("Unable to verify Google account without an active screen."))
        return try {
            val option = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
            val response = CredentialManager.create(activity).getCredential(context = activity, request = request)
            val credential = response.credential
            if (credential !is CustomCredential ||
                credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                return Result.failure(IllegalStateException("Unexpected Google credential."))
            }
            val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
            user.reauthenticate(GoogleAuthProvider.getCredential(token, null)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Re-authentication for account deletion failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    private suspend fun signInWithGoogleCredential(
        credential: androidx.credentials.Credential,
    ): FirebaseUser? {
        if (credential !is CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            throw IllegalStateException("Unexpected credential type received from Google Sign-In.")
        }

        val googleIdTokenCredential = try {
            GoogleIdTokenCredential.createFrom(credential.data)
        } catch (e: GoogleIdTokenParsingException) {
            throw IllegalStateException("Unable to parse Google ID token.", e)
        }

        val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
        val authResult = Firebase.auth.signInWithCredential(firebaseCredential).await()
        return authResult.user
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
