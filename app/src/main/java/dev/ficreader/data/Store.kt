package dev.ficreader.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

enum class AppTheme(val title: String) { SYSTEM("Как в системе"), LIGHT("Светлая"), DARK("Тёмная"), BLACK("Чёрная (AMOLED)") }

enum class ReaderTheme(val title: String) { APP("Как приложение"), PAPER("Бумага"), SEPIA("Сепия"), NIGHT("Ночь"), BLACK("Чёрная") }

enum class ReaderFont(val title: String) { SERIF("С засечками"), SANS("Без засечек"), MONO("Моноширинный") }

data class Settings(
    val appTheme: AppTheme = AppTheme.SYSTEM,
    val dynamicColor: Boolean = false,
    val readerTheme: ReaderTheme = ReaderTheme.APP,
    val font: ReaderFont = ReaderFont.SERIF,
    val fontSize: Float = 18f,
    val lineHeight: Float = 1.5f,
    val paragraphIndent: Boolean = true,
    val justify: Boolean = true,
    val keepScreenOn: Boolean = true,
    val volumeKeys: Boolean = false,
    val hidePromoted: Boolean = true,
    val hideSpoilerTags: Boolean = true,
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class Store(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    private object K {
        val appTheme = stringPreferencesKey("app_theme")
        val dynamic = booleanPreferencesKey("dynamic_color")
        val readerTheme = stringPreferencesKey("reader_theme")
        val font = stringPreferencesKey("font")
        val fontSize = floatPreferencesKey("font_size")
        val lineHeight = floatPreferencesKey("line_height")
        val indent = booleanPreferencesKey("indent")
        val justify = booleanPreferencesKey("justify")
        val keepOn = booleanPreferencesKey("keep_screen_on")
        val volume = booleanPreferencesKey("volume_keys")
        val hidePromo = booleanPreferencesKey("hide_promoted")
        val hideSpoilers = booleanPreferencesKey("hide_spoilers")
        val history = stringPreferencesKey("history")
        val searches = stringPreferencesKey("recent_searches")
    }

    private inline fun <reified E : Enum<E>> Preferences.enum(key: Preferences.Key<String>, def: E): E =
        this[key]?.let { v -> enumValues<E>().firstOrNull { it.name == v } } ?: def

    // The reading position is saved to the same file very often: distinctUntilChanged keeps
    // those writes from waking settings subscribers and re-parsing the history.
    val settings: Flow<Settings> = context.dataStore.data.map { read(it) }.distinctUntilChanged()

    private fun read(p: Preferences): Settings {
        val d = Settings()
        return Settings(
            appTheme = p.enum(K.appTheme, d.appTheme),
            dynamicColor = p[K.dynamic] ?: d.dynamicColor,
            readerTheme = p.enum(K.readerTheme, d.readerTheme),
            font = p.enum(K.font, d.font),
            fontSize = p[K.fontSize] ?: d.fontSize,
            lineHeight = p[K.lineHeight] ?: d.lineHeight,
            paragraphIndent = p[K.indent] ?: d.paragraphIndent,
            justify = p[K.justify] ?: d.justify,
            keepScreenOn = p[K.keepOn] ?: d.keepScreenOn,
            volumeKeys = p[K.volume] ?: d.volumeKeys,
            hidePromoted = p[K.hidePromo] ?: d.hidePromoted,
            hideSpoilerTags = p[K.hideSpoilers] ?: d.hideSpoilerTags,
        )
    }

    suspend fun update(transform: (Settings) -> Settings) {
        context.dataStore.edit { p ->
            val n = transform(read(p))
            p[K.appTheme] = n.appTheme.name
            p[K.dynamic] = n.dynamicColor
            p[K.readerTheme] = n.readerTheme.name
            p[K.font] = n.font.name
            p[K.fontSize] = n.fontSize
            p[K.lineHeight] = n.lineHeight
            p[K.indent] = n.paragraphIndent
            p[K.justify] = n.justify
            p[K.keepOn] = n.keepScreenOn
            p[K.volume] = n.volumeKeys
            p[K.hidePromo] = n.hidePromoted
            p[K.hideSpoilers] = n.hideSpoilerTags
        }
    }

    // ------------------------------------------------------------ history

    private fun decodeHistory(raw: String?): List<HistoryEntry> =
        raw?.let { runCatching { json.decodeFromString<List<HistoryEntry>>(it) }.getOrNull() }.orEmpty()

    val history: Flow<List<HistoryEntry>> = context.dataStore.data.map { it[K.history] }.distinctUntilChanged()
        .map { raw -> decodeHistory(raw).sortedByDescending { it.updatedAt } }

    suspend fun saveProgress(entry: HistoryEntry) {
        context.dataStore.edit { p ->
            val list = decodeHistory(p[K.history])
            val updated = (listOf(entry) + list.filter { it.ficId != entry.ficId }).take(300)
            p[K.history] = json.encodeToString(updated)
        }
    }

    suspend fun removeHistory(ficId: String) {
        context.dataStore.edit { p ->
            val list = decodeHistory(p[K.history])
            p[K.history] = json.encodeToString(list.filter { it.ficId != ficId })
        }
    }

    // ---------------------------------------------------- recent searches

    private fun decodeSearches(raw: String?): List<String> =
        raw?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() }.orEmpty()

    val recentSearches: Flow<List<String>> = context.dataStore.data.map { it[K.searches] }.distinctUntilChanged()
        .map { decodeSearches(it) }

    suspend fun addSearch(q: String) {
        context.dataStore.edit { p ->
            val list = decodeSearches(p[K.searches])
            p[K.searches] = json.encodeToString((listOf(q) + list.filter { !it.equals(q, true) }).take(10))
        }
    }

    suspend fun clearSearches() {
        context.dataStore.edit { it.remove(K.searches) }
    }
}
