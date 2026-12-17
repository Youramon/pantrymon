package com.youramon.pantrymon.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.youramon.pantrymon.model.AiProvider

class ApiKeyStore(context: Context) {
    private val prefs: SharedPreferences = openOrRecover(context.applicationContext)

    fun apiKey(provider: AiProvider): String? =
        prefs.getString(PREFIX + provider.wireName, null)?.trim()?.takeIf { it.isNotEmpty() }

    fun setApiKey(provider: AiProvider, key: String?) {
        val trimmed = key?.trim().orEmpty()
        val storageKey = PREFIX + provider.wireName
        if (trimmed.isEmpty()) {
            prefs.edit().remove(storageKey).apply()
        } else {
            prefs.edit().putString(storageKey, trimmed).apply()
        }
    }

    fun householdCode(): String? = prefs.getString(HOUSEHOLD_CODE_KEY, null)?.takeIf { it.isNotBlank() }

    fun setHouseholdCode(code: String?) {
        val trimmed = code?.trim().orEmpty()
        if (trimmed.isEmpty()) prefs.edit().remove(HOUSEHOLD_CODE_KEY).apply()
        else prefs.edit().putString(HOUSEHOLD_CODE_KEY, trimmed).apply()
    }

    fun hasApiKey(provider: AiProvider): Boolean = apiKey(provider) != null

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val TAG = "PantrymonKeyStore"
        private const val FILE_NAME = "pantrymon_keychain"
        private const val PREFIX = "apikey_"
        private const val HOUSEHOLD_CODE_KEY = "sync_household_code"

        private fun openOrRecover(context: Context): SharedPreferences {
            return try {
                build(context)
            } catch (e: Exception) {
                Log.w(TAG, "EncryptedSharedPreferences open failed; recovering", e)
                runCatching { context.deleteSharedPreferences(FILE_NAME) }
                runCatching {
                    val ks = java.security.KeyStore.getInstance("AndroidKeyStore")
                    ks.load(null)
                    ks.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
                }
                build(context)
            }
        }

        private fun build(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
    }
}
