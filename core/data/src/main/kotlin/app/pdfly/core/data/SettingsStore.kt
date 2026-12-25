package app.pdfly.core.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode { SYSTEM, LIGHT, DARK }
data class Settings(val theme: ThemeMode = ThemeMode.SYSTEM, val wallpaperColors: Boolean = false, val trashDays: Int = 30, val pinned: Set<String> = emptySet())

private val Context.store by preferencesDataStore("settings")

@Singleton
class SettingsStore @Inject constructor(@ApplicationContext private val context: Context) {
    val settings: Flow<Settings> = context.store.data.map { p ->
        Settings(ThemeMode.entries.find { it.name == p[THEME] } ?: ThemeMode.SYSTEM, p[WALLPAPER] ?: false, p[TRASH] ?: 30, p[PINNED].orEmpty())
    }
    suspend fun theme(value: ThemeMode) { context.store.edit { it[THEME] = value.name } }
    suspend fun wallpaperColors(value: Boolean) { context.store.edit { it[WALLPAPER] = value } }
    suspend fun trashDays(value: Int) { context.store.edit { it[TRASH] = value } }
    suspend fun togglePin(tool: String) { context.store.edit { val now = it[PINNED].orEmpty(); it[PINNED] = if (tool in now) now - tool else now + tool } }

    private companion object {
        val THEME = stringPreferencesKey("theme"); val WALLPAPER = booleanPreferencesKey("wallpaper")
        val TRASH = intPreferencesKey("trash_days"); val PINNED = stringSetPreferencesKey("pinned")
    }
}
