package com.autosync.app.auth

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manager for Google Sign-In authentication.
 * Handles sign-in, sign-out, and account state management.
 */
@Singleton
class GoogleAuthManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        private const val TAG = "GoogleAuthManager"
        // Full Google Drive scope (required to browse and access all Drive folders)
        private const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive"
    }

    private val signInOptions: GoogleSignInOptions = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
        .requestEmail()
        .requestScopes(Scope(DRIVE_SCOPE))
        .build()

    private val signInClient: GoogleSignInClient = GoogleSignIn.getClient(context, signInOptions)

    /**
     * Returns the intent to launch Google Sign-In.
     */
    fun getSignInIntent(): Intent = signInClient.signInIntent

    /**
     * Returns the last signed-in account, if any.
     */
    fun getLastSignedInAccount(): GoogleSignInAccount? = GoogleSignIn.getLastSignedInAccount(context)

    /**
     * Signs out the current user.
     */
    fun signOut(onComplete: () -> Unit = {}) {
        signInClient.signOut().addOnCompleteListener { onComplete() }
    }

    /**
     * Revokes access and signs out.
     */
    fun revokeAccess(onComplete: () -> Unit = {}) {
        signInClient.revokeAccess().addOnCompleteListener { onComplete() }
    }

    /**
     * Parses the sign-in result from an activity result intent.
     * Returns a Result with either the account or an error message.
     */
    fun parseSignInResult(data: Intent?): SignInResult {
        return try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            val account = task.getResult(ApiException::class.java)
            Log.d(TAG, "Sign-in successful: ${account?.email}")
            SignInResult.Success(account)
        } catch (e: ApiException) {
            val errorMessage = when (e.statusCode) {
                10 -> "Developer error: SHA-1 fingerprint not configured in Google Cloud Console"
                12500 -> "Sign-in cancelled by user"
                12501 -> "Sign-in already in progress"
                12502 -> "Sign-in failed"
                else -> "Sign-in error: ${e.statusCode} - ${e.message}"
            }
            Log.e(TAG, "Sign-in failed with code ${e.statusCode}: $errorMessage", e)
            SignInResult.Error(errorMessage, e.statusCode)
        } catch (e: Exception) {
            Log.e(TAG, "Sign-in failed with unexpected error", e)
            SignInResult.Error("Unexpected error: ${e.message}", -1)
        }
    }

    /**
     * Checks if the user is currently signed in.
     */
    fun isSignedIn(): Boolean = getLastSignedInAccount() != null
}

/**
 * Result of a sign-in attempt.
 */
sealed class SignInResult {
    data class Success(val account: GoogleSignInAccount?) : SignInResult()
    data class Error(val message: String, val code: Int) : SignInResult()
}
