package com.example.planb.preferences

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Clé PRIM chiffrée (AES-GCM) dans les préférences privées de l'application (`shared_prefs/prim_key.xml`).
 *
 * - La clé de chiffrement est créée dans l'**Android Keystore** : elle ne quitte jamais le téléphone et ne peut pas
 *   être exportée. Le fichier seul (copié, sauvegardé) est donc illisible.
 * - Le fichier est en plus exclu des sauvegardes Google et des transferts entre téléphones
 *   (`res/xml/data_extraction_rules.xml`, `backup_rules.xml`).
 * - Si le déchiffrement échoue (Keystore réinitialisé, fichier venu d'ailleurs), la clé est considérée absente :
 *   l'onboarding la redemande.
 */
class KeystoreApiKeyStore(context: Context) : ApiKeyStore {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _apiKey = MutableStateFlow(read())
    override val apiKey: StateFlow<String?> = _apiKey.asStateFlow()

    override suspend fun save(key: String) {
        withContext(Dispatchers.IO) { prefs.edit().putString(ENTRY, encrypt(key)).commit() }
        _apiKey.value = key
    }

    override suspend fun clear() {
        withContext(Dispatchers.IO) { prefs.edit().remove(ENTRY).commit() }
        _apiKey.value = null
    }

    private fun read(): String? {
        val stored = prefs.getString(ENTRY, null) ?: return null
        return try {
            decrypt(stored)
        } catch (e: Exception) {
            null   // illisible ici : redemandée par l'onboarding
        }
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        return String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
    }

    /** Clé AES du Keystore, créée au premier enregistrement. */
    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        /** Nom du fichier de préférences, repris dans les règles d'exclusion des sauvegardes. */
        const val PREFS_NAME = "prim_key"
        const val ENTRY = "api_key"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "planb_prim_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
