package com.mremotedroid.app.data.backup

import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The encrypted container of a backup file: JSON with the key derivation parameters and
 * the content under AES-256/GCM. Key = PBKDF2-HMAC-SHA256(password, salt, iterations).
 */
object BackupCrypto {
    class WrongPasswordException : Exception()
    class NotABackupException : Exception()

    private const val FORMAT = "mremotedroid-backup"
    private const val VERSION = 1
    private const val ITERATIONS = 600_000
    /** A crafted file must not keep the phone busy forever. */
    private const val MAX_ITERATIONS = 5_000_000
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val TAG_BITS = 128

    fun encrypt(content: String, password: String, iterations: Int = ITERATIONS): String {
        val random = SecureRandom()
        val salt = ByteArray(SALT_LEN).also(random::nextBytes)
        val iv = ByteArray(IV_LEN).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
        val encoder = Base64.getEncoder()
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("iterations", iterations)
            .put("salt", encoder.encodeToString(salt))
            .put("iv", encoder.encodeToString(iv))
            .put("data", encoder.encodeToString(cipher.doFinal(content.toByteArray(Charsets.UTF_8))))
            .toString()
    }

    fun decrypt(file: String, password: String): String {
        val iterations: Int
        val salt: ByteArray
        val iv: ByteArray
        val data: ByteArray
        try {
            val json = JSONObject(file)
            if (json.getString("format") != FORMAT || json.getInt("version") > VERSION) throw NotABackupException()
            iterations = json.getInt("iterations")
            if (iterations !in 1..MAX_ITERATIONS) throw NotABackupException()
            val decoder = Base64.getDecoder()
            salt = decoder.decode(json.getString("salt"))
            iv = decoder.decode(json.getString("iv"))
            data = decoder.decode(json.getString("data"))
        } catch (_: Exception) {
            throw NotABackupException()
        }
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (_: Exception) {
            throw WrongPasswordException()
        }
    }

    private fun key(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    }
}
