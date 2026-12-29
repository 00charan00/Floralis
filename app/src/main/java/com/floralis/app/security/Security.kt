package com.floralis.app.security

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** PIN storage: a random salt + PBKDF2-HMAC-SHA256 hash. The PIN itself is never stored or logged. */
object PinHasher {
    private const val ITERATIONS = 120_000

    fun newSalt(): String = Base64.encodeToString(ByteArray(16).also { SecureRandom().nextBytes(it) }, Base64.NO_WRAP)

    fun hash(pin: String, salt: String): String {
        val spec = PBEKeySpec(pin.toCharArray(), Base64.decode(salt, Base64.NO_WRAP), ITERATIONS, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    fun verify(pin: String, salt: String?, expected: String?): Boolean {
        if (salt == null || expected == null) return false
        // constant-time comparison
        return MessageDigest.isEqual(hash(pin, salt).toByteArray(), expected.toByteArray())
    }
}
