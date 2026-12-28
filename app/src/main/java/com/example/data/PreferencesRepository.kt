package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.i18n.AppLanguage
import com.example.pdf.RecentPdfItem
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.fastPdfDataStore by preferencesDataStore(name = "fastpdf_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val RECENT_PDFS = stringPreferencesKey("recent_pdfs_json")
        val LAST_SELECTED_FONT_ID = stringPreferencesKey("last_selected_font_id")
    }

    val themeModeFlow: Flow<ThemeMode> = context.fastPdfDataStore.data.map { prefs ->
        when (prefs[Keys.THEME_MODE]) {
            ThemeMode.LIGHT.name -> ThemeMode.LIGHT
            ThemeMode.DARK.name -> ThemeMode.DARK
            else -> ThemeMode.SYSTEM
        }
    }

    val appLanguageFlow: Flow<AppLanguage> = context.fastPdfDataStore.data.map { prefs ->
        AppLanguage.fromCode(prefs[Keys.APP_LANGUAGE])
    }

    val recentPdfsFlow: Flow<List<RecentPdfItem>> = context.fastPdfDataStore.data.map { prefs ->
        val raw = prefs[Keys.RECENT_PDFS].orEmpty()
        decodeRecentList(raw)
    }

    val lastFontIdFlow: Flow<String?> = context.fastPdfDataStore.data.map { prefs ->
        prefs[Keys.LAST_SELECTED_FONT_ID]
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.fastPdfDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        context.fastPdfDataStore.edit { prefs ->
            prefs[Keys.APP_LANGUAGE] = language.code
        }
    }

    suspend fun setLastSelectedFontId(fontId: String) {
        context.fastPdfDataStore.edit { prefs ->
            prefs[Keys.LAST_SELECTED_FONT_ID] = fontId
        }
    }

    suspend fun addRecentPdf(item: RecentPdfItem) {
        context.fastPdfDataStore.edit { prefs ->
            val current = decodeRecentList(prefs[Keys.RECENT_PDFS].orEmpty())
                .filterNot { it.uriString == item.uriString }
            val updated = (listOf(item) + current).take(12)
            prefs[Keys.RECENT_PDFS] = encodeRecentList(updated)
        }
    }

    suspend fun removeRecentPdf(uriString: String) {
        context.fastPdfDataStore.edit { prefs ->
            val updated = decodeRecentList(prefs[Keys.RECENT_PDFS].orEmpty())
                .filterNot { it.uriString == uriString }
            prefs[Keys.RECENT_PDFS] = encodeRecentList(updated)
        }
    }

    suspend fun clearRecentPdfs() {
        context.fastPdfDataStore.edit { prefs ->
            prefs[Keys.RECENT_PDFS] = "[]"
        }
    }

    private fun encodeRecentList(items: List<RecentPdfItem>): String {
        val arr = JSONArray()
        items.forEach { item ->
            val obj = JSONObject().apply {
                put("uri", item.uriString)
                put("name", item.fileName)
                put("pages", item.pageCount)
                put("time", item.lastOpenedMillis)
                put("size", item.fileSizeBytes)
                put("sample", item.isSample)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeRecentList(raw: String): List<RecentPdfItem> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        RecentPdfItem(
                            uriString = obj.getString("uri"),
                            fileName = obj.getString("name"),
                            pageCount = obj.optInt("pages", 1),
                            lastOpenedMillis = obj.optLong("time", 0L),
                            fileSizeBytes = obj.optLong("size", 0L),
                            isSample = obj.optBoolean("sample", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
