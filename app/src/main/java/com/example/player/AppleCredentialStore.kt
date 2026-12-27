package com.example.player

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class SavedAppleCredentials(
    val appleId: String,
    val password: String,
)

/**
 * Pure URL/error guards ensuring Apple ID auto-fill ONLY runs when an actual Apple login page
 * or expired session is detected, never on ordinary playback failures or 2FA verification prompts.
 */
object AppleLoginPageDetector {
    private val LOGIN_HOSTS = setOf(
        "idmsa.apple.com",
        "appleid.apple.com",
        "signin.apple.com",
        "iforgot.apple.com",
    )

    private val LOGIN_PATH_KEYWORDS = listOf(
        "/auth",
        "/login",
        "/signin",
        "/sign-in",
        "/account/sign-in",
    )

    private val TWO_FACTOR_KEYWORDS = listOf(
        "two-factor",
        "verification code",
        "verify your identity",
        "security code",
        "验证码",
        "双重认证",
        "二次验证",
        "信任此浏览器",
    )

    private val ORDINARY_PLAYBACK_ERROR_KEYWORDS = listOf(
        "timeout",
        "network",
        "offline",
        "buffer",
        "unavailable",
        "not found",
        "catalog",
        "geo",
        "region",
        "30 秒",
        "初始化超时",
        "无法加载该曲目",
    )

    fun isAppleLoginUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host.orEmpty().lowercase()
        val path = uri.path.orEmpty().lowercase()
        if (host in LOGIN_HOSTS || host.endsWith(".idmsa.apple.com")) return true
        if ((host == "music.apple.com" || host.endsWith(".apple.com")) &&
            LOGIN_PATH_KEYWORDS.any { path.contains(it) }
        ) {
            return true
        }
        return false
    }

    fun isTwoFactorText(pageText: String?): Boolean {
        if (pageText.isNullOrBlank()) return false
        val lower = pageText.lowercase()
        return TWO_FACTOR_KEYWORDS.any { lower.contains(it) }
    }

    fun isOrdinaryPlaybackFailure(reason: String?): Boolean {
        if (reason.isNullOrBlank()) return false
        val lower = reason.lowercase()
        return ORDINARY_PLAYBACK_ERROR_KEYWORDS.any { lower.contains(it) }
    }
}

/**
 * Rate limiter preventing auto-fill loops on wrong passwords, captchas, or expired sessions.
 */
class AppleAutoFillRateLimiter(
    private val cooldownMs: Long = 60_000L,
    private val maxAttemptsPerSession: Int = 2,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private var lastAttemptAtMs: Long = 0L
    private var attemptsInSession: Int = 0

    @Synchronized
    fun tryAcquire(): Boolean {
        val now = clockMs()
        if (attemptsInSession >= maxAttemptsPerSession) return false
        if (lastAttemptAtMs > 0L && now - lastAttemptAtMs < cooldownMs) return false
        lastAttemptAtMs = now
        attemptsInSession++
        return true
    }

    @Synchronized
    fun reset() {
        lastAttemptAtMs = 0L
        attemptsInSession = 0
    }

    @Synchronized
    fun attemptCount(): Int = attemptsInSession
}

/**
 * Encrypts optional user-provided Apple ID credentials using Android Keystore (AES-256-GCM).
 * Never persists plaintext passwords to SharedPreferences or logs.
 */
class AppleCredentialStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val rateLimiter = AppleAutoFillRateLimiter()

    fun hasCredentials(): Boolean {
        return !prefs.getString(KEY_EMAIL_ENC, null).isNullOrBlank() &&
            !prefs.getString(KEY_PASSWORD_ENC, null).isNullOrBlank()
    }

    fun getMaskedAppleId(): String? {
        val creds = load() ?: return null
        val id = creds.appleId.trim()
        val atIdx = id.indexOf('@')
        if (atIdx > 2) {
            return id.substring(0, 2) + "***" + id.substring(atIdx)
        }
        return if (id.length > 3) id.take(2) + "***" else "***"
    }

    fun save(appleId: String, password: String): Boolean {
        val cleanId = appleId.trim()
        if (cleanId.isBlank() || password.isEmpty()) return false
        val encId = encrypt(cleanId) ?: return false
        val encPwd = encrypt(password) ?: return false
        prefs.edit()
            .putString(KEY_EMAIL_ENC, encId)
            .putString(KEY_PASSWORD_ENC, encPwd)
            .apply()
        rateLimiter.reset()
        return true
    }

    fun load(): SavedAppleCredentials? {
        val encId = prefs.getString(KEY_EMAIL_ENC, null) ?: return null
        val encPwd = prefs.getString(KEY_PASSWORD_ENC, null) ?: return null
        val id = decrypt(encId) ?: return null
        val pwd = decrypt(encPwd) ?: return null
        if (id.isBlank() || pwd.isEmpty()) return null
        return SavedAppleCredentials(appleId = id, password = pwd)
    }

    fun clear() {
        prefs.edit()
            .remove(KEY_EMAIL_ENC)
            .remove(KEY_PASSWORD_ENC)
            .apply()
        rateLimiter.reset()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(false)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plainText: String): String? {
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val dataB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            "$ivB64:$dataB64"
        }.getOrNull()
    }

    private fun decrypt(payload: String): String? {
        return runCatching {
            val sep = payload.indexOf(':')
            if (sep <= 0) return null
            val iv = Base64.decode(payload.substring(0, sep), Base64.NO_WRAP)
            val ciphertext = Base64.decode(payload.substring(sep + 1), Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        private const val PREFS_NAME = "apple_music_secure_creds"
        private const val KEY_EMAIL_ENC = "enc_apple_id"
        private const val KEY_PASSWORD_ENC = "enc_apple_password"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "apple_music_autofill_aes_gcm_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
