package com.mugiverse.community.keys

import android.app.Activity
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * Android Keystore sign-in keys for Community, one per local profile, plus passkeys for staff
 * through Credential Manager. The alias is a hash of the opaque profile key, so the profile key
 * itself is not stored in readable form.
 *
 * [activity] supplies the current Activity for the passkey dialogs (owner/moderators only).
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

    private fun ensure() {
        if (keyStore().containsAlias(alias)) return
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .build()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE).apply { initialize(spec) }.generateKeyPair()
    }

    override suspend fun publicKey(): String = withContext(Dispatchers.IO) {
        ensure()
        b64(keyStore().getCertificate(alias).publicKey.encoded)
    }

    override suspend fun sign(message: String): String = withContext(Dispatchers.IO) {
        ensure()
        val signature = Signature.getInstance("SHA256withECDSA")
        signature.initSign(keyStore().getKey(alias, null) as PrivateKey)
        signature.update(message.toByteArray(Charsets.UTF_8))
        b64(signature.sign())
    }

    override suspend fun reset() = withContext(Dispatchers.IO) {
        val store = keyStore()
        if (store.containsAlias(alias)) store.deleteEntry(alias)
    }

    override val passkeys: Passkeys = AndroidPasskeys(activity)
}

/** Credential Manager passkeys (Android 9+ via Google Play services; built in from Android 14). */
private class AndroidPasskeys(private val activity: () -> Activity?) : Passkeys {
    override suspend fun create(requestJson: String): String? {
        val host = activity() ?: return null
        return try {
            val response = CredentialManager.create(host).createCredential(host, CreatePublicKeyCredentialRequest(requestJson))
            (response as? CreatePublicKeyCredentialResponse)?.registrationResponseJson
        } catch (e: CreateCredentialCancellationException) {
            null
        }
    }

    override suspend fun get(requestJson: String): String? {
        val host = activity() ?: return null
        return try {
            val request = GetCredentialRequest(listOf(GetPublicKeyCredentialOption(requestJson)))
            val credential = CredentialManager.create(host).getCredential(host, request).credential
            (credential as? PublicKeyCredential)?.authenticationResponseJson
        } catch (e: GetCredentialCancellationException) {
            null
        }
    }
}
