package com.mugiverse.community.keys

import android.app.Activity
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.coroutines.resume

/**
 * Android Keystore keys for Community, one set per local profile. The alias is a hash of the
 * opaque profile key, so the profile key itself is not stored in readable form.
 *
 * [activity] supplies the current Activity for the confirmation prompt (owner/moderator only).
 */
class AndroidCommunityKeysFactory(private val activity: () -> Activity?) : CommunityKeysFactory {
    override fun forProfile(profileKey: String): CommunityKeys = AndroidCommunityKeys(alias(profileKey), activity)

    private fun alias(profileKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("mugiverse-community:$profileKey".toByteArray())
        return "mugi_community_" + digest.take(12).joinToString("") { "%02x".format(it) }
    }
}

private const val KEYSTORE = "AndroidKeyStore"

private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

private class AndroidCommunityKeys(private val alias: String, private val activity: () -> Activity?) : CommunityKeys {

    private fun ensure(name: String, userAuth: Boolean) {
        if (keyStore().containsAlias(name)) return
        val builder = KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
        if (userAuth && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationRequired(true)
            // 0 = authentication for every single use.
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
            builder.setInvalidatedByBiometricEnrollment(false)
        }
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE).apply { initialize(builder.build()) }.generateKeyPair()
    }

    private fun publicKeyOf(name: String): String = b64(keyStore().getCertificate(name).publicKey.encoded)

    override suspend fun publicKey(): String = withContext(Dispatchers.IO) {
        ensure(alias, userAuth = false)
        publicKeyOf(alias)
    }

    override suspend fun sign(message: String): String = withContext(Dispatchers.IO) {
        ensure(alias, userAuth = false)
        val key = keyStore().getKey(alias, null) as PrivateKey
        val signature = Signature.getInstance("SHA256withECDSA")
        signature.initSign(key)
        signature.update(message.toByteArray(Charsets.UTF_8))
        b64(signature.sign())
    }

    override suspend fun reset() = withContext(Dispatchers.IO) {
        val store = keyStore()
        if (store.containsAlias(alias)) store.deleteEntry(alias)
    }

    override val stepUp: StepUpKeys? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) AndroidStepUpKeys("${alias}_confirm", activity) else null

    private inner class AndroidStepUpKeys(private val name: String, private val activity: () -> Activity?) : StepUpKeys {
        override suspend fun publicKey(): String = withContext(Dispatchers.IO) {
            ensure(name, userAuth = true)
            publicKeyOf(name)
        }

        override suspend fun sign(message: String, title: String, subtitle: String): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            val host = activity() ?: return null
            withContext(Dispatchers.IO) { ensure(name, userAuth = true) }
            val signature = Signature.getInstance("SHA256withECDSA").apply {
                initSign(keyStore().getKey(name, null) as PrivateKey)
            }
            val signed = suspendCancellableCoroutine<Signature?> { continuation ->
                val cancel = CancellationSignal()
                continuation.invokeOnCancellation { cancel.cancel() }
                BiometricPrompt.Builder(host)
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    .build()
                    .authenticate(
                        BiometricPrompt.CryptoObject(signature),
                        cancel,
                        host.mainExecutor,
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                if (continuation.isActive) continuation.resume(result.cryptoObject?.signature)
                            }

                            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                                if (continuation.isActive) continuation.resume(null)
                            }
                        },
                    )
            } ?: return null
            return withContext(Dispatchers.IO) {
                signed.update(message.toByteArray(Charsets.UTF_8))
                b64(signed.sign())
            }
        }
    }
}
