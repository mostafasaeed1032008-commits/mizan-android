package com.mizan.screenguard.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores sync tokens encrypted with a key held by Android Keystore.
 * No token is written to plain SharedPreferences.
 */
class SecureTokenStore(context: Context) {
    private val prefs = context.getSharedPreferences("mizan_secure", Context.MODE_PRIVATE)
    private val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    init {
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            generator.init(spec)
            generator.generateKey()
        }
    }

    fun put(key: String, value: String) {
        val cipher = cipher(Cipher.ENCRYPT_MODE)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val packed = Base64.encodeToString(iv, Base64.DEFAULT) + "." +
            Base64.encodeToString(encrypted, Base64.DEFAULT)
        prefs.edit().putString(key, packed).apply()
    }

    fun get(key: String): String? {
        val packed = prefs.getString(key, null) ?: return null
        val parts = packed.split(".", limit = 2)
        if (parts.size != 2) return null
        return try {
            val iv = Base64.decode(parts[0], Base64.DEFAULT)
            val encrypted = Base64.decode(parts[1], Base64.DEFAULT)
            val decrypt = cipher(Cipher.DECRYPT_MODE, iv)
            String(decrypt.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    private fun cipher(mode: Int, iv: ByteArray? = null): Cipher {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val secretKey = keyStore.getKey(KEY_ALIAS, null)
        if (iv == null) {
            cipher.init(mode, secretKey)
        } else {
            cipher.init(mode, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        }
        return cipher
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "mizan_sync_key"
        private const val GCM_TAG_BITS = 128

        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        const val KEY_DEVICE_ID = "device_id"
        // Runtime override for the /api/v1 root. Falls back to BuildConfig.SYNC_BASE_URL when absent.
        const val KEY_SYNC_BASE_URL = "sync_base_url"
    }
}
