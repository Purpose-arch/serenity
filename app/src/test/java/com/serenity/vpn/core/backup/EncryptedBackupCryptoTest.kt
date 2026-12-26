package com.serenity.vpn.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EncryptedBackupCryptoTest {
    @Test
    fun roundTripsPayloadWithAesGcmAndRejectsWrongPassword() {
        val secretPayload = "{\"subs\":[\"sub-1\"],\"groups\":2}"
        val encrypted = EncryptedBackupCrypto.encrypt(secretPayload, "strong-pass-123")
        assertTrue(encrypted.startsWith("serenity-backup-v1:"))

        val ok = EncryptedBackupCrypto.decrypt(encrypted, "strong-pass-123")
        assertEquals(secretPayload, ok.getOrThrow())

        val wrong = EncryptedBackupCrypto.decrypt(encrypted, "wrong-pass-999")
        assertTrue(wrong.isFailure)
    }
}
