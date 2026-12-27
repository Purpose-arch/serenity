package com.serenity.vpn.core.backup

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts and decrypts portable backup payloads (e.g. for WebDAV sync) using
 * PBKDF2WithHmacSHA256 + AES-256-GCM before leaving the device (`P3-01`).
 *
 * Format: `serenity-backup-v1:<saltB64>:<ivB64>:<ciphertextWithTagB64>`
 */
object EncryptedBackupCrypto {
    private const val HEADER = "serenity-backup-v1"
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val TAG_BYTES = TAG_BITS / 8
    private const val KEY_BITS = 256
    private const val ITERATIONS = 100_000
    private val secureRandom = SecureRandom()

    fun encrypt(plaintext: String, password: String): String {
        require(password.length >= 6) { "backup password must be at least 6 characters" }
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val encoder = Base64.getEncoder()
        return listOf(
            HEADER,
            encoder.encodeToString(salt),
            encoder.encodeToString(iv),
            encoder.encodeToString(ciphertext),
        ).joinToString(":")
    }

    fun decrypt(envelope: String, password: String): Result<String> = runCatching {
        val parts = envelope.trim().split(":")
        require(parts.size == 4 && parts[0] == HEADER) { "invalid backup envelope" }
        val decoder = Base64.getDecoder()
        val salt = decoder.decode(parts[1])
        val iv = decoder.decode(parts[2])
        val ciphertext = decoder.decode(parts[3])
        require(salt.size == SALT_BYTES) { "invalid backup salt length" }
        require(iv.size == IV_BYTES) { "invalid backup iv length" }
        require(ciphertext.size >= TAG_BYTES) { "invalid backup ciphertext length" }
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return try {
            SecretKeySpec(bytes, "AES")
        } finally {
            bytes.fill(0)
        }
    }
}
