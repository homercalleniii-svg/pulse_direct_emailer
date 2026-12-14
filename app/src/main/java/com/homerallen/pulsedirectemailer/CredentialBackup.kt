package com.homerallen.pulsedirectemailer

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.crypto.spec.GCMParameterSpec

object CredentialBackup {
    private val MAGIC = "PULSEBK1".toByteArray(Charsets.US_ASCII)
    const val MAX_BYTES = 65536
    private const val ITERATIONS = 600000
    private fun derive(pass: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(pass,salt,ITERATIONS,256)
        return try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            try { SecretKeySpec(bytes,"AES") } finally { bytes.fill(0) }
        } finally { spec.clearPassword() }
    }
    fun encrypt(json: String, pass: CharArray): ByteArray {
        require(pass.size >= 12 && json.toByteArray(Charsets.UTF_8).size <= MAX_BYTES - 52)
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,derive(pass,salt),GCMParameterSpec(128,iv))
        cipher.updateAAD(MAGIC)
        val plain = json.toByteArray(Charsets.UTF_8)
        return try { MAGIC + salt + iv + cipher.doFinal(plain) } finally { plain.fill(0) }
    }
    fun decryptText(bytes: ByteArray, pass: CharArray): String {
        require(bytes.size in 52..MAX_BYTES && bytes.copyOfRange(0,8).contentEquals(MAGIC))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,derive(pass,bytes.copyOfRange(8,24)),GCMParameterSpec(128,bytes.copyOfRange(24,36)))
        cipher.updateAAD(MAGIC)
        val plain = cipher.doFinal(bytes.copyOfRange(36,bytes.size))
        return try { plain.toString(Charsets.UTF_8) } finally { plain.fill(0) }
    }
}
