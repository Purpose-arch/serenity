package com.serenity.vpn.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Minimal encryption-at-rest abstraction so [SerenityStore] encrypts secrets on Android
 * via Android Keystore (AES-256-GCM) with zero extra dependencies, while staying pure-JVM
 * testable with [NoOpCipher].
 */
interface CryptoCipher {
    fun encryptToString(plaintext: String): String
    fun decryptFromString(payload: String): String
}

object NoOpCipher : CryptoCipher {
    override fun encryptToString(plaintext: String): String = plaintext
    override fun decryptFromString(payload: String): String = payload
}

/**
 * Android Keystore backed AES/GCM/NoPadding cipher with transparent legacy plaintext migration.
 * Encrypted blobs are prefixed with [PREFIX] so callers can read pre-encryption JSON seamlessly.
 */
object AndroidKeystoreCipher : CryptoCipher {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "serenity_store_aes_gcm_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_LENGTH_BYTES = 12
    const val PREFIX = "ENC1:"

    @Volatile
    private var cachedKey: SecretKey? = null

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        cachedKey?.let { return it }
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) {
            cachedKey = existing
            return existing
        }
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey().also { cachedKey = it }
    }

    override fun encryptToString(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    override fun decryptFromString(payload: String): String {
        if (!payload.startsWith(PREFIX)) {
            // Transparently accept legacy plaintext JSON so upgrades never lose user state.
            return payload
        }
        val combined = Base64.decode(payload.removePrefix(PREFIX), Base64.NO_WRAP)
        require(combined.size > IV_LENGTH_BYTES) { "invalid encrypted payload" }
        val iv = combined.copyOfRange(0, IV_LENGTH_BYTES)
        val ciphertext = combined.copyOfRange(IV_LENGTH_BYTES, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }
}
