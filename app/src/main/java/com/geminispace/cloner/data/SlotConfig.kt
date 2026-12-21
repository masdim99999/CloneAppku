package com.geminispace.cloner.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class GeminiSlot(
    val id: Int,
    val name: String,
    val autoFreeze: Boolean = true,
    val freezeDelaySec: Int = 15,
    val requireLock: Boolean = false
)

class SlotRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSlots(): MutableList<GeminiSlot> {
        val raw = prefs.getString(KEY_SLOTS, null)
        if (raw.isNullOrBlank()) {
            val defaults = mutableListOf(
                GeminiSlot(id = 1, name = "Gemini Utama"),
                GeminiSlot(id = 2, name = "Gemini Kerja")
            )
            saveSlots(defaults)
            return defaults
        }

        val list = mutableListOf<GeminiSlot>()
        val array = JSONArray(raw)
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            list.add(
                GeminiSlot(
                    id = obj.getInt("id"),
                    name = obj.getString("name"),
                    autoFreeze = obj.optBoolean("autoFreeze", true),
                    freezeDelaySec = obj.optInt("freezeDelaySec", 15),
                    requireLock = obj.optBoolean("requireLock", false)
                )
            )
        }
        return list.sortedBy { it.id }.toMutableList()
    }

    fun saveSlots(slots: List<GeminiSlot>) {
        val array = JSONArray()
        slots.forEach { slot ->
            val obj = JSONObject().apply {
                put("id", slot.id)
                put("name", slot.name)
                put("autoFreeze", slot.autoFreeze)
                put("freezeDelaySec", slot.freezeDelaySec)
                put("requireLock", slot.requireLock)
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_SLOTS, array.toString()).apply()
    }

    fun getNextAvailableSlotId(): Int? {
        val usedIds = getSlots().map { it.id }.toSet()
        return (1..MAX_SLOTS).firstOrNull { it !in usedIds }
    }

    var isGlobalAppLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_GLOBAL_LOCK, false)
        set(value) = prefs.edit().putBoolean(KEY_GLOBAL_LOCK, value).apply()

    companion object {
        const val MAX_SLOTS = 8
        private const val PREFS_NAME = "gemini_space_prefs"
        private const val KEY_SLOTS = "slots_json"
        private const val KEY_GLOBAL_LOCK = "global_app_lock"
    }
}
