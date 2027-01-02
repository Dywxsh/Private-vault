package com.example.privatevault.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Only remove the old store after a successful synchronous write and read-back.
 * A separate commit marks the destination authoritative before source removal.
 * No application writes to either store until this migration has returned. */
internal object PrivateMetadata {
    private const val READY = "__astra_private_v1_ready"
    private val stores = mutableMapOf<String, SharedPreferences>()

    @Synchronized fun open(context: Context, legacyName: String, master: MasterKey): SharedPreferences {
        stores[legacyName]?.let { return it }
        val legacy = context.getSharedPreferences(legacyName, Context.MODE_PRIVATE)
        val sealed = EncryptedSharedPreferences.create(context, "${legacyName}_private_v1", master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
        val source = legacy.all
        if (!sealed.getBoolean(READY, false)) {
            // Retry interrupted copies from the original snapshot. AndroidX reserves
            // its own keyset entries, which are hidden from getAll().
            val edit = sealed.edit()
            for ((key, value) in source) {
                require(key != READY)
                when (value) {
                    is String -> edit.putString(key, value)
                    is Long -> edit.putLong(key, value)
                    is Int -> edit.putInt(key, value)
                    is Float -> edit.putFloat(key, value)
                    is Boolean -> edit.putBoolean(key, value)
                    is Set<*> -> edit.putStringSet(key, value.map { it as String }.toSet())
                    else -> error("Unsupported metadata type")
                }
            }
            check(edit.commit())
            check(verified(source, sealed.all))
            // A failed SharedPreferences commit can still update in-memory state.
            if (!sealed.edit().putBoolean(READY, true).commit()) {
                sealed.edit().remove(READY).commit()
                error("Metadata commit failed")
            }
        }
        // Never replay old favorites or trash entries over edits after cutover.
        if (source.isNotEmpty()) legacy.edit().clear().commit()
        stores[legacyName] = sealed
        return sealed
    }

    internal fun verified(source: Map<String, *>, copy: Map<String, *>): Boolean =
        source.keys == copy.keys && source.all { (key, value) ->
            value == copy[key] || (value is Set<*> && value.isEmpty() && copy[key] == null)
        }
}
