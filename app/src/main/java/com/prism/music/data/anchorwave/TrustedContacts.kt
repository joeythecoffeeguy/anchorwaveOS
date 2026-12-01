package com.prism.music.data.anchorwave

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Someone you trust: a name, a short note ("Sponsor") and a phone number. */
@Serializable
data class TrustedPerson(val id: String, val name: String, val note: String = "", val number: String)

/** The people to call in a hard moment. Kept only in the app's private storage on this phone; never sent anywhere. */
class TrustedContacts(context: Context) {
    private val prefs = context.getSharedPreferences("anchorwave_people", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _people = MutableStateFlow(load())
    val people: StateFlow<List<TrustedPerson>> = _people

    private fun load(): List<TrustedPerson> = runCatching { json.decodeFromString<List<TrustedPerson>>(prefs.getString("people", "[]") ?: "[]") }.getOrDefault(emptyList())
    private fun save(list: List<TrustedPerson>) { _people.value = list; prefs.edit().putString("people", json.encodeToString(list)).apply() }

    /** False when the list is full. */
    fun add(name: String, note: String, number: String): Boolean {
        if (_people.value.size >= MAX) return false
        save(_people.value + TrustedPerson(java.util.UUID.randomUUID().toString(), name.trim().take(30), note.trim().take(30), dialable(number)))
        return true
    }

    fun remove(id: String) = save(_people.value.filterNot { it.id == id })

    companion object {
        const val MAX = 8
        /** Digits and a leading plus only. */
        fun dialable(raw: String): String = raw.trim().let { s -> (if (s.startsWith("+")) "+" else "") + s.filter { it.isDigit() } }
        fun valid(raw: String) = dialable(raw).count { it.isDigit() } in 5..15
    }
}
