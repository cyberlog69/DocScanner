package com.example.docscanner.service

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Result status of biometric hardware / credential enrollment on the device.
 */
sealed interface BiometricStatus {
    object Available : BiometricStatus
    object NotEnrolled : BiometricStatus
    object NoHardware : BiometricStatus
    object SecurityUpdateRequired : BiometricStatus
    data class Unavailable(val reason: String) : BiometricStatus

    val isAvailable: Boolean get() = this is Available
}

/**
 * Result of an individual biometric / credential authentication session.
 */
sealed interface BiometricAuthResult {
    object Success : BiometricAuthResult
    object Failed : BiometricAuthResult
    data class Canceled(val byUser: Boolean) : BiometricAuthResult
    data class Error(val errorCode: Int, val message: String) : BiometricAuthResult

    val isSuccess: Boolean get() = this is Success
}

/**
 * Production-ready Biometric and Device Credential Authentication Manager.
 *
 * Strong biometrics are verified through a Keystore cipher (CryptoObject), so success
 * requires a real authenticated key operation. Weak (Class 2) biometrics and device
 * credentials cannot be combined with a CryptoObject — Android rejects both — so those
 * devices use a plain system prompt.
 */
class BiometricAuthManager(private val context: Context) {

    private val isPromptActive = AtomicBoolean(false)

    companion object {
        // Broad authenticators: Strong biometrics, weak biometrics (2D Face), and Device PIN/Pattern
        private const val AUTHENTICATORS_ALL =
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

        private const val AUTHENTICATORS_STRONG =
            BiometricManager.Authenticators.BIOMETRIC_STRONG

        private const val AUTHENTICATORS_WEAK =
            BiometricManager.Authenticators.BIOMETRIC_WEAK

        private const val ERROR_NO_AUTHENTICATOR = -5

        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "docscanner_biometric_auth_key"
        private const val TRANSFORMATION =
            "${KeyProperties.KEY_ALGORITHM_AES}/${KeyProperties.BLOCK_MODE_CBC}/${KeyProperties.ENCRYPTION_PADDING_PKCS7}"
        private val AUTH_CHALLENGE = "docscanner-auth-challenge".toByteArray(Charsets.UTF_8)
    }

    /**
     * Checks if biometric hardware or secure device credentials (PIN/Pattern/Password) are available and enrolled.
     */
    fun canAuthenticate(): BiometricStatus {
        val biometricManager = BiometricManager.from(context)

        return when (val code = biometricManager.canAuthenticate(AUTHENTICATORS_ALL)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricStatus.Available
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricStatus.NotEnrolled
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricStatus.NoHardware
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> BiometricStatus.SecurityUpdateRequired
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> {
                // Check if device credentials (PIN) might still be usable
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    if (biometricManager.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS) {
                        BiometricStatus.Available
                    } else {
                        BiometricStatus.Unavailable("Biometric hardware temporarily unavailable")
                    }
                } else {
                    BiometricStatus.Unavailable("Biometric hardware temporarily unavailable")
                }
            }
            else -> BiometricStatus.Unavailable("Authentication not supported (code: $code)")
        }
    }

    /**
     * Prompts the user to authenticate using biometrics or the device PIN/Pattern.
     * Prevents duplicate dialogs via atomic state tracking.
     */
    fun authenticate(
        activity: FragmentActivity,
        title: String = "Unlock DocScanner",
        subtitle: String = "Scan biometric or enter PIN to access documents",
        onResult: (BiometricAuthResult) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) {
            onResult(BiometricAuthResult.Error(-1, "Activity is no longer valid"))
            return
        }

        if (isPromptActive.get()) {
            // A prompt is already in flight, prevent duplicate dialogs
            return
        }

        val biometricManager = BiometricManager.from(context)
        val canUseStrongBiometrics =
            biometricManager.canAuthenticate(AUTHENTICATORS_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
        val canUseWeakBiometrics =
            biometricManager.canAuthenticate(AUTHENTICATORS_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        val canUseCredential = biometricManager.canAuthenticate(
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        ) == BiometricManager.BIOMETRIC_SUCCESS

        if (!canUseWeakBiometrics && !canUseCredential) {
            onResult(
                BiometricAuthResult.Error(
                    ERROR_NO_AUTHENTICATOR,
                    "Set a screen lock or enroll biometrics to use the vault"
                )
            )
            return
        }

        // Only strong biometrics support a CryptoObject; weak biometrics and device
        // credentials reject it, so those paths authenticate without a cipher.
        val requiresCrypto = canUseStrongBiometrics
        val executor = ContextCompat.getMainExecutor(activity)

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                isPromptActive.set(false)

                if (!requiresCrypto) {
                    onResult(BiometricAuthResult.Success)
                    return
                }

                val cipher = result.cryptoObject?.cipher
                if (cipher == null) {
                    onResult(BiometricAuthResult.Error(-3, "Missing authenticated crypto context"))
                    return
                }

                try {
                    cipher.doFinal(AUTH_CHALLENGE)
                    onResult(BiometricAuthResult.Success)
                } catch (e: Exception) {
                    onResult(
                        BiometricAuthResult.Error(
                            -4,
                            e.localizedMessage ?: "Cryptographic verification failed"
                        )
                    )
                }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                isPromptActive.set(false)

                when (errorCode) {
                    BiometricPrompt.ERROR_USER_CANCELED,
                    BiometricPrompt.ERROR_NEGATIVE_BUTTON -> {
                        onResult(BiometricAuthResult.Canceled(byUser = true))
                    }
                    BiometricPrompt.ERROR_CANCELED -> {
                        onResult(BiometricAuthResult.Canceled(byUser = false))
                    }
                    else -> {
                        onResult(BiometricAuthResult.Error(errorCode, errString.toString()))
                    }
                }
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                onResult(BiometricAuthResult.Failed)
            }
        }

        val biometricPrompt = BiometricPrompt(activity, executor, callback)
        val promptInfoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)

        when {
            requiresCrypto -> {
                promptInfoBuilder.setAllowedAuthenticators(AUTHENTICATORS_STRONG)
                promptInfoBuilder.setNegativeButtonText("Cancel")
            }
            canUseCredential && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                promptInfoBuilder.setAllowedAuthenticators(
                    AUTHENTICATORS_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            }
            canUseCredential -> {
                @Suppress("DEPRECATION")
                promptInfoBuilder.setDeviceCredentialAllowed(true)
            }
            else -> {
                promptInfoBuilder.setAllowedAuthenticators(AUTHENTICATORS_WEAK)
                promptInfoBuilder.setNegativeButtonText("Cancel")
            }
        }

        try {
            isPromptActive.set(true)
            if (requiresCrypto) {
                biometricPrompt.authenticate(
                    promptInfoBuilder.build(),
                    BiometricPrompt.CryptoObject(createCipher())
                )
            } else {
                biometricPrompt.authenticate(promptInfoBuilder.build())
            }
        } catch (e: Exception) {
            isPromptActive.set(false)
            onResult(BiometricAuthResult.Error(-2, e.localizedMessage ?: "Failed to launch authentication"))
        }
    }

    private fun createCipher(): Cipher {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        val cipher = Cipher.getInstance(TRANSFORMATION)

        val existingKey = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existingKey != null) {
            try {
                cipher.init(Cipher.ENCRYPT_MODE, existingKey)
                return cipher
            } catch (_: KeyPermanentlyInvalidatedException) {
                keyStore.deleteEntry(KEY_ALIAS)
            }
        }

        cipher.init(Cipher.ENCRYPT_MODE, generateKey())
        return cipher
    }

    private fun generateKey(): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_CBC)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_PKCS7)
            .setUserAuthenticationRequired(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                } else {
                    @Suppress("DEPRECATION")
                    setUserAuthenticationValidityDurationSeconds(-1)
                }
            }
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }
}
