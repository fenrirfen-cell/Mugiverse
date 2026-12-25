package com.mugiverse.community.push

import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.spec.PKCS8EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Reads a notification that only this phone can read (Web Push, RFC 8291). The Friends server encrypts it for [Keys];
 * Google carries it without being able to open it. Plain Java, so it's tested against the server's own code.
 */
object PushMail {
    /** [private] never leaves this phone; [public] and [auth] go to the Friends server. */
    class Keys(val private: ByteArray, val public: ByteArray, val auth: ByteArray)

    fun newKeys(): Keys {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val point = (pair.public as ECPublicKey).w
        val auth = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return Keys(pair.private.encoded, byteArrayOf(4) + fixed(point.affineX) + fixed(point.affineY), auth)
    }

    /** The text, or null when it isn't for this phone or was changed on the way. */
    fun open(mail: ByteArray, keys: Keys): String? = runCatching {
        // salt 16, record size 4, key length 1, the sender's one-time key 65, then the text
        require(mail.size > 86 + 17 && mail[20].toInt() == 65)
        val salt = mail.copyOfRange(0, 16)
        val sender = mail.copyOfRange(21, 86)
        val factory = KeyFactory.getInstance("EC")
        val mine: PrivateKey = factory.generatePrivate(PKCS8EncodedKeySpec(keys.private))
        val curve = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java)
        val theirs = factory.generatePublic(ECPublicKeySpec(ECPoint(BigInteger(1, sender.copyOfRange(1, 33)), BigInteger(1, sender.copyOfRange(33, 65))), curve))
        val shared = KeyAgreement.getInstance("ECDH").run { init(mine); doPhase(theirs, true); generateSecret() }
        val seed = derive(keys.auth, shared, "WebPush: info\u0000".toByteArray() + keys.public + sender, 32)
        val key = derive(salt, seed, "Content-Encoding: aes128gcm\u0000".toByteArray(), 16)
        val nonce = derive(salt, seed, "Content-Encoding: nonce\u0000".toByteArray(), 12)
        val text = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            doFinal(mail, 86, mail.size - 86)
        }
        // the text ends with a 2 and perhaps empty bytes
        val end = text.indexOfLast { it.toInt() != 0 }
        require(end >= 0 && text[end].toInt() == 2)
        String(text, 0, end, Charsets.UTF_8)
    }.getOrNull()

    private fun derive(salt: ByteArray, secret: ByteArray, info: ByteArray, size: Int): ByteArray {
        fun mac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }
        return mac(mac(salt, secret), info + byteArrayOf(1)).copyOf(size)
    }

    private fun fixed(n: BigInteger): ByteArray {
        val raw = n.toByteArray()
        return if (raw.size >= 32) raw.copyOfRange(raw.size - 32, raw.size) else ByteArray(32 - raw.size) + raw
    }
}
