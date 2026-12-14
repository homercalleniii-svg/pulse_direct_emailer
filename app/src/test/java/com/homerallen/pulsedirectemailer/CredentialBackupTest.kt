package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
class CredentialBackupTest {
    private val pass = "test-only-long-passphrase".toCharArray()
    private val text = "{\"sender\":\"test@example.com\",\"password\":\"fake-test-value\"}"
    @Test fun roundTrip() = assertEquals(text,CredentialBackup.decryptText(CredentialBackup.encrypt(text,pass),pass))
    @Test fun randomized() = assertFalse(CredentialBackup.encrypt(text,pass).contentEquals(CredentialBackup.encrypt(text,pass)))
    @Test fun wrongPassword() {
        try { CredentialBackup.decryptText(CredentialBackup.encrypt(text,pass),"wrong-passphrase".toCharArray()); fail("Accepted wrong password") }
        catch (_: javax.crypto.AEADBadTagException) {}
    }
    @Test fun tampering() {
        val bytes = CredentialBackup.encrypt(text,pass)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        try { CredentialBackup.decryptText(bytes,pass); fail("Accepted tampering") }
        catch (_: javax.crypto.AEADBadTagException) {}
    }
    @Test fun malformed() {
        try { CredentialBackup.decryptText(ByteArray(100),pass); fail("Accepted bad header") }
        catch (_: IllegalArgumentException) {}
    }
}
