package com.mugiverse.community.keys

/**
 * Per-profile device keys. The private keys never leave the phone's secure hardware
 * (Android Keystore); the server only ever sees the public key and signatures.
 */
interface CommunityKeys {
    /** X.509 SubjectPublicKeyInfo of this profile's sign-in key, base64. Created on first use. */
    suspend fun publicKey(): String

    /** ECDSA P-256 / SHA-256 signature over a server challenge message, base64 (DER). */
    suspend fun sign(message: String): String

    /** Forgets this profile's sign-in key (after account deletion, or before recovery on a new key). */
    suspend fun reset()

    /**
     * Owner/moderator confirmation key: needs the screen lock or a strong biometric for every
     * single use. Returns null where unsupported (moderation then stays unavailable).
     */
    val stepUp: StepUpKeys?
}

interface StepUpKeys {
    suspend fun publicKey(): String

    /** Shows the system confirmation prompt; returns null if cancelled. */
    suspend fun sign(message: String, title: String, subtitle: String): String?
}

/** Created by the platform (see androidMain AndroidCommunityKeys). */
fun interface CommunityKeysFactory {
    fun forProfile(profileKey: String): CommunityKeys
}
