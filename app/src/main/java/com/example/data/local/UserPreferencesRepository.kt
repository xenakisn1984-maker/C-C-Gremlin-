package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.components.CustomAiPersona
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "comfychair_prefs")

data class AppPreferences(
    val hasCompletedOnboarding: Boolean = false,
    val themePreference: ThemePreference = ThemePreference.DARK,
    val dynamicColor: Boolean = false,
    val cacheMediaOffline: Boolean = true,
    val clientId: String = "",
    val activeSystemPrompt: String? = null,
    val activeTemperature: Float? = null,
    val activeMaxTokens: Int? = null,
    val activeTopP: Float? = null,
    val savedSystemPrompts: List<CustomAiPersona> = emptyList()
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val CACHE_MEDIA_OFFLINE = booleanPreferencesKey("cache_media_offline")
        val CLIENT_ID = stringPreferencesKey("client_id")
        val ACTIVE_SYSTEM_PROMPT = stringPreferencesKey("active_system_prompt")
        val ACTIVE_TEMPERATURE = floatPreferencesKey("active_temperature")
        val ACTIVE_MAX_TOKENS = intPreferencesKey("active_max_tokens")
        val ACTIVE_TOP_P = floatPreferencesKey("active_top_p")
        val SAVED_SYSTEM_PROMPTS_JSON = stringPreferencesKey("saved_system_prompts_json")
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_PREFERENCE] ?: ThemePreference.DARK.name
        val theme = runCatching { ThemePreference.valueOf(themeStr) }.getOrDefault(ThemePreference.DARK)
        val cid = prefs[Keys.CLIENT_ID] ?: UUID.randomUUID().toString()
        AppPreferences(
            hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false,
            themePreference = theme,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            cacheMediaOffline = prefs[Keys.CACHE_MEDIA_OFFLINE] ?: true,
            clientId = cid,
            activeSystemPrompt = prefs[Keys.ACTIVE_SYSTEM_PROMPT],
            activeTemperature = prefs[Keys.ACTIVE_TEMPERATURE],
            activeMaxTokens = prefs[Keys.ACTIVE_MAX_TOKENS],
            activeTopP = prefs[Keys.ACTIVE_TOP_P],
            savedSystemPrompts = decodeSavedSystemPrompts(prefs[Keys.SAVED_SYSTEM_PROMPTS_JSON])
        )
    }

    suspend fun ensureClientId(): String {
        var resolved = ""
        context.dataStore.edit { prefs ->
            val existing = prefs[Keys.CLIENT_ID]
            if (existing.isNullOrBlank()) {
                resolved = UUID.randomUUID().toString()
                prefs[Keys.CLIENT_ID] = resolved
            } else {
                resolved = existing
            }
        }
        return resolved
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.HAS_COMPLETED_ONBOARDING] = completed }
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        context.dataStore.edit { it[Keys.THEME_PREFERENCE] = theme.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setCacheMediaOffline(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CACHE_MEDIA_OFFLINE] = enabled }
    }

    suspend fun setChatTuning(
        systemPrompt: String,
        temperature: Float,
        maxTokens: Int,
        topP: Float
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_SYSTEM_PROMPT] = systemPrompt
            prefs[Keys.ACTIVE_TEMPERATURE] = temperature
            prefs[Keys.ACTIVE_MAX_TOKENS] = maxTokens
            prefs[Keys.ACTIVE_TOP_P] = topP
        }
    }

    suspend fun setSavedSystemPrompts(prompts: List<CustomAiPersona>) {
        val encoded = encodeSavedSystemPrompts(prompts)
        context.dataStore.edit { prefs ->
            prefs[Keys.SAVED_SYSTEM_PROMPTS_JSON] = encoded
        }
    }

    companion object {
        fun encodeSavedSystemPrompts(prompts: List<CustomAiPersona>): String {
            val arr = JSONArray()
            prompts.forEach { p ->
                arr.put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("title", p.title)
                        put("badge", p.badge)
                        put("systemPrompt", p.systemPrompt)
                        put("temperature", p.temperature.toDouble())
                    }
                )
            }
            return arr.toString()
        }

        fun decodeSavedSystemPrompts(rawJson: String?): List<CustomAiPersona> {
            if (rawJson.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(rawJson)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id", "").trim()
                        val title = obj.optString("title", "").trim()
                        val prompt = obj.optString("systemPrompt", "")
                        if (id.isNotBlank() && title.isNotBlank()) {
                            add(
                                CustomAiPersona(
                                    id = id,
                                    title = title,
                                    badge = obj.optString("badge", "Saved").ifBlank { "Saved" },
                                    systemPrompt = prompt,
                                    temperature = obj.optDouble("temperature", 0.7).toFloat().coerceIn(0f, 2f)
                                )
                            )
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}
