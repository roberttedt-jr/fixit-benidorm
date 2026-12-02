package com.fixit.benidorm.core.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class PasswordHasher(private val iterations: Int = DEFAULT_ITERATIONS) {
    private val secureRandom = SecureRandom()
    private val encoder = Base64.getEncoder()
    private val decoder = Base64.getDecoder()

    fun hash(password: String): String {
        val salt = ByteArray(SALT_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        val hash = pbkdf2(password.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        return listOf(
            iterations.toString(),
            encoder.encodeToString(salt),
            encoder.encodeToString(hash)
        ).joinToString(SEPARATOR)
    }

    fun verify(password: String, storedHash: String): Boolean {
        val parts = storedHash.split(SEPARATOR)
        if (parts.size != 3) return false

        val storedIterations = parts[0].toIntOrNull() ?: return false
        val salt = runCatching { decoder.decode(parts[1]) }.getOrNull() ?: return false
        val expectedHash = runCatching { decoder.decode(parts[2]) }.getOrNull() ?: return false

        val actualHash = pbkdf2(password.toCharArray(), salt, storedIterations, expectedHash.size * 8)

        return MessageDigest.isEqual(expectedHash, actualHash)
    }

    private fun pbkdf2(password: CharArray, salt: ByteArray, iterations: Int, keyLengthBits: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, keyLengthBits)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        private const val ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val SALT_LENGTH_BYTES = 16
        private const val KEY_LENGTH_BITS = 256
        private const val SEPARATOR = ":"
        const val DEFAULT_ITERATIONS = 120_000
    }
}
