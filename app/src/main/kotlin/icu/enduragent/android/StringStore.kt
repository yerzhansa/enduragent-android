package icu.enduragent.android

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

internal interface StringStore {
    fun get(key: String): String?
    fun set(key: String, value: String)
    fun remove(key: String)
}

internal class MapStringStore : StringStore {
    val values = linkedMapOf<String, String>()

    override fun get(key: String): String? = values[key]

    override fun set(key: String, value: String) {
        values[key] = value
    }

    override fun remove(key: String) {
        values.remove(key)
    }
}

internal fun encryptedStringStore(context: Context, fileName: String): StringStore {
    val master = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()
    val prefs = EncryptedSharedPreferences.create(
        context,
        fileName,
        master,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
    return object : StringStore {
        override fun get(key: String): String? = prefs.getString(key, null)

        override fun set(key: String, value: String) {
            prefs.edit().putString(key, value).commit()
        }

        override fun remove(key: String) {
            prefs.edit().remove(key).commit()
        }
    }
}
