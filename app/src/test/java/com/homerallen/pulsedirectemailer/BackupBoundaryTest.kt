package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
class BackupBoundaryTest {
    private val pass="test-phrase-for-qa-only".toCharArray()
    private val text="{\"recipient\":\"example@example.com\",\"label\":\"SpO₂ 🌙\"}"
    private fun rejected(block:()->Unit):Boolean=try{block();false}catch(e:Exception){true}
    @Test fun unicode() = assertEquals(text,CredentialBackup.decryptText(CredentialBackup.encrypt(text,pass),pass))
    @Test fun everySectionTamper() {
        val bytes=CredentialBackup.encrypt(text,pass)
        for(index in listOf(0,8,24,36,bytes.lastIndex)) {
            val b=bytes.clone();b[index]=(b[index].toInt() xor 1).toByte()
            assertTrue("tampered index $index",rejected{CredentialBackup.decryptText(b,pass)})
        }
    }
    @Test fun truncated() { val b=CredentialBackup.encrypt(text,pass);assertTrue(rejected{CredentialBackup.decryptText(b.copyOf(b.size-1),pass)}) }
    @Test fun trailingGarbage() { val b=CredentialBackup.encrypt(text,pass);assertTrue(rejected{CredentialBackup.decryptText(b+byteArrayOf(1),pass)}) }
    @Test fun shortPassword() = assertTrue(rejected{CredentialBackup.encrypt(text,"short".toCharArray())})
    @Test fun oversized() = assertTrue(rejected{CredentialBackup.encrypt("x".repeat(CredentialBackup.MAX_BYTES),pass)})
    @Test fun maximumSize() { val v="x".repeat(CredentialBackup.MAX_BYTES-52);val b=CredentialBackup.encrypt(v,pass);assertEquals(CredentialBackup.MAX_BYTES,b.size);assertEquals(v,CredentialBackup.decryptText(b,pass)) }
}
