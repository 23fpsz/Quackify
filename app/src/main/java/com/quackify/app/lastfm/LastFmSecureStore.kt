package com.quackify.app.lastfm

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import com.quackify.backend.core.util.runSuspendCatching

/**
 * Encrypted storage for the Last.fm session key.
 *
 * The AES key is generated and retained by Android Keystore.
 * Only the encrypted session key and its IV are stored in preferences.
 */
object LastFmSecureStore {

    private const val KEY_ALIAS = "quackify_lastfm_session"
    private const val PREFS_NAME = "lastfm_secure"
    private const val PREF_CIPHERTEXT = "session_ciphertext"
    private const val PREF_IV = "session_iv"

    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_LENGTH_BITS = 128

    private var cachedSessionKey: String? = null
    private var sessionKeyLoaded = false
    private var cachedSecretKey: SecretKey? = null

    @Synchronized
    fun saveSessionKey(context: Context, sessionKey: String) {
        require(sessionKey.isNotBlank()) { "Session key must not be blank" }

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())

        val encrypted = cipher.doFinal(sessionKey.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv

        preferences(context).edit()
            .putString(PREF_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(PREF_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
            .apply()
        cachedSessionKey = sessionKey
        sessionKeyLoaded = true
    }

    @Synchronized
    fun getSessionKey(context: Context): String? {
        if (sessionKeyLoaded) return cachedSessionKey
        val prefs = preferences(context)
        val encryptedText = prefs.getString(PREF_CIPHERTEXT, null)
        if (encryptedText == null) {
            sessionKeyLoaded = true
            return null
        }
        val ivText = prefs.getString(PREF_IV, null)
        if (ivText == null) {
            sessionKeyLoaded = true
            return null
        }

        val decrypted = try {
            val encrypted = Base64.decode(encryptedText, Base64.NO_WRAP)
            val iv = Base64.decode(ivText, Base64.NO_WRAP)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateSecretKey(),
                GCMParameterSpec(TAG_LENGTH_BITS, iv)
            )

            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (unreadable: Exception) {
            // A failed read used to delete the session outright, so a
            // keystore that hiccuped — busy, locked, momentarily unresponsive
            // — signed the listener out for good. Only a ciphertext no key
            // can ever open again is dropped; anything else keeps both the
            // session and the question open, and latching the empty answer
            // here would remember the hiccup for the life of the process.
            if (unreadable is AEADBadTagException ||
                unreadable is KeyPermanentlyInvalidatedException
            ) {
                prefs.edit()
                    .remove(PREF_CIPHERTEXT)
                    .remove(PREF_IV)
                    .apply()
                cachedSessionKey = null
                sessionKeyLoaded = true
            }
            return null
        }
        cachedSessionKey = decrypted
        sessionKeyLoaded = true
        return decrypted
    }

    @Synchronized
    fun clearSessionKey(context: Context) {
        preferences(context).edit()
            .remove(PREF_CIPHERTEXT)
            .remove(PREF_IV)
            .apply()
        cachedSessionKey = null
        sessionKeyLoaded = true
        cachedSecretKey = null

        runSuspendCatching {
            val keyStore = KeyStore.getInstance("AndroidKeyStore")
            keyStore.load(null)
            keyStore.deleteEntry(KEY_ALIAS)
        }
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE
        )

    private fun getOrCreateSecretKey(): SecretKey {
        cachedSecretKey?.let { return it }

        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)

        val existingKey = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existingKey != null) {
            cachedSecretKey = existingKey
            return existingKey
        }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )

        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )

        val generated = generator.generateKey()
        cachedSecretKey = generated
        return generated
    }
}
