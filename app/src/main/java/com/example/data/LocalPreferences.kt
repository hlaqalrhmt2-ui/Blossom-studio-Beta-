package com.example.data

import android.content.Context
import android.view.KeyEvent
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ShortcutAction
import com.example.ui.theme.StudioThemeVariant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "blossom_studio_prefs")

val DEFAULT_SHORTCUTS: Map<ShortcutAction, Int> = mapOf(
    ShortcutAction.PLAY_PAUSE to KeyEvent.KEYCODE_SPACE,
    ShortcutAction.STOP to KeyEvent.KEYCODE_ESCAPE,
    ShortcutAction.RECORD to KeyEvent.KEYCODE_R,
    ShortcutAction.METRONOME to KeyEvent.KEYCODE_M,
    ShortcutAction.UNDO to KeyEvent.KEYCODE_Z,
    ShortcutAction.REDO to KeyEvent.KEYCODE_Y,
    ShortcutAction.SAVE_BACKUP to KeyEvent.KEYCODE_S,
    ShortcutAction.TAB_RACK to KeyEvent.KEYCODE_1,
    ShortcutAction.TAB_PIANO to KeyEvent.KEYCODE_2,
    ShortcutAction.TAB_MIXER to KeyEvent.KEYCODE_3,
    ShortcutAction.TAB_PLAYLIST to KeyEvent.KEYCODE_4,
    ShortcutAction.EXPORT to KeyEvent.KEYCODE_E
)

class LocalPreferences(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme_variant")
    private val shortcutsKey = stringPreferencesKey("keyboard_shortcuts_json")
    private val lastProjectKey = stringPreferencesKey("last_project_id")
    private val guestModeKey = androidx.datastore.preferences.core.booleanPreferencesKey("guest_mode_enabled")
    private val localGeminiKey = stringPreferencesKey("local_gemini_history_json")

    val themeVariant: Flow<StudioThemeVariant> = context.studioDataStore.data.map { prefs ->
        val raw = prefs[themeKey]
        StudioThemeVariant.entries.firstOrNull { it.name == raw } ?: StudioThemeVariant.OBSIDIAN_PRISM
    }

    val guestMode: Flow<Boolean> = context.studioDataStore.data.map { it[guestModeKey] ?: false }

    val localGeminiHistoryJson: Flow<String> = context.studioDataStore.data.map { it[localGeminiKey] ?: "[]" }

    val shortcuts: Flow<Map<ShortcutAction, Int>> = context.studioDataStore.data.map { prefs ->
        val raw = prefs[shortcutsKey] ?: return@map DEFAULT_SHORTCUTS
        try {
            val json = JSONObject(raw)
            val map = DEFAULT_SHORTCUTS.toMutableMap()
            for (action in ShortcutAction.entries) {
                if (json.has(action.name)) {
                    map[action] = json.getInt(action.name)
                }
            }
            map
        } catch (_: Exception) {
            DEFAULT_SHORTCUTS
        }
    }

    val lastProjectId: Flow<String?> = context.studioDataStore.data.map { it[lastProjectKey] }

    suspend fun setThemeVariant(variant: StudioThemeVariant) {
        context.studioDataStore.edit { it[themeKey] = variant.name }
    }

    suspend fun setGuestMode(enabled: Boolean) {
        context.studioDataStore.edit { it[guestModeKey] = enabled }
    }

    suspend fun setLocalGeminiHistoryJson(json: String) {
        context.studioDataStore.edit { it[localGeminiKey] = json }
    }

    suspend fun setShortcut(action: ShortcutAction, keyCode: Int, current: Map<ShortcutAction, Int>) {
        val updated = current.toMutableMap().apply { put(action, keyCode) }
        val json = JSONObject().apply {
            updated.forEach { (k, v) -> put(k.name, v) }
        }
        context.studioDataStore.edit { it[shortcutsKey] = json.toString() }
    }

    suspend fun resetShortcuts() {
        context.studioDataStore.edit { it.remove(shortcutsKey) }
    }

    suspend fun setLastProjectId(id: String) {
        context.studioDataStore.edit { it[lastProjectKey] = id }
    }
}

fun keyCodeToDisplayLabel(keyCode: Int): String = when (keyCode) {
    KeyEvent.KEYCODE_SPACE -> "SPACE"
    KeyEvent.KEYCODE_ESCAPE -> "ESC"
    KeyEvent.KEYCODE_ENTER -> "ENTER"
    else -> KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
}
