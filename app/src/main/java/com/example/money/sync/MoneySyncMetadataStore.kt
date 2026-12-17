package com.example.money.sync

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.ConcurrentHashMap

/**
 * Persists per-user, per-table `updated_at` pull cursors and last-sync timestamps cleanly outside
 * Room so `DexCalcDatabase` stays at version 11 and different accounts remain strictly isolated.
 */
class MoneySyncMetadataStore(context: Context? = null) {

    private val prefs: SharedPreferences? = context?.applicationContext?.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val memoryFallback = ConcurrentHashMap<String, String>()

    fun getTableCursor(userId: String, tableName: String): String? {
        if (userId.isBlank()) return null
        val key = cursorKey(userId, tableName)
        return prefs?.getString(key, null) ?: memoryFallback[key]
    }

    fun setTableCursor(userId: String, tableName: String, cursorIso: String) {
        if (userId.isBlank() || cursorIso.isBlank()) return
        val key = cursorKey(userId, tableName)
        memoryFallback[key] = cursorIso
        prefs?.edit()?.putString(key, cursorIso)?.apply()
    }

    fun getLastSyncedAt(userId: String): String? {
        if (userId.isBlank()) return null
        val key = lastSyncedKey(userId)
        return prefs?.getString(key, null) ?: memoryFallback[key]
    }

    fun setLastSyncedAt(userId: String, isoTimestamp: String) {
        if (userId.isBlank() || isoTimestamp.isBlank()) return
        val key = lastSyncedKey(userId)
        memoryFallback[key] = isoTimestamp
        prefs?.edit()?.putString(key, isoTimestamp)?.apply()
    }

    fun clearUser(userId: String) {
        if (userId.isBlank()) return
        val prefixCursor = "cursor_${userId}_"
        val lastKey = lastSyncedKey(userId)
        memoryFallback.keys.removeAll { it.startsWith(prefixCursor) || it == lastKey }
        val storage = prefs ?: return
        val editor = storage.edit()
        storage.all.keys.filter { it.startsWith(prefixCursor) || it == lastKey }.forEach {
            editor.remove(it)
        }
        editor.apply()
    }

    private fun cursorKey(userId: String, tableName: String): String =
        "cursor_${userId}_$tableName"

    private fun lastSyncedKey(userId: String): String =
        "last_synced_at_$userId"

    companion object {
        const val PREFS_NAME = "dexcalc_money_sync_prefs"
    }
}
