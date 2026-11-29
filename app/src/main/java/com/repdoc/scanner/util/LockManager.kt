package com.repdoc.scanner.util

import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.MessageDigest

/**
 * PIN/biometric lock for documents and folders.
 *
 * UI gate only: the PIN is stored as a SHA-256 hash (salted with the
 * document/folder id) in meta.json / folders.json. Files themselves are
 * NOT encrypted in this phase, so a wrong PIN only blocks opening the
 * document from the app UI.
 */
object LockManager {

    /** SHA-256 of "ownerId:pin" — the owner id acts as the salt. */
    fun hashPin(ownerId: String, pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$ownerId:$pin".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(ownerId: String, pin: String, hash: String): Boolean {
        if (pin.isEmpty()) return false
        return hashPin(ownerId, pin) == hash
    }

    /**
     * Show the system biometric prompt. Calls [onSuccess] when the user
     * authenticates, [onError] with a message otherwise.
     */
    fun authenticateBiometric(
        activity: FragmentActivity,
        title: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }

                override fun onAuthenticationFailed() {
                    onError("Authentication failed")
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle("Use your fingerprint to unlock")
            .setNegativeButtonText("Cancel")
            .build()
        prompt.authenticate(info)
    }
}
