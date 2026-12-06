package com.unciv.app.server.online

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Passwords are kept as `pbkdf2$<rounds>$<salt hex>$<hash hex>`, never in clear */
object PasswordHash {
    private const val rounds = 120_000
    private const val bits = 256
    private val random = SecureRandom()

    fun hash(password: String): String {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        return "pbkdf2\$$rounds\$${salt.hex()}\$${derive(password, salt, rounds).hex()}"
    }

    fun matches(password: String, stored: String): Boolean {
        val parts = stored.split('$')
        if (parts.size != 4 || parts[0] != "pbkdf2") return false
        return MessageDigest.isEqual(parts[3].unhex(), derive(password, parts[2].unhex(), parts[1].toInt()))
    }

    private fun derive(password: String, salt: ByteArray, rounds: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, rounds, bits)).encoded

    internal fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    private fun String.unhex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
