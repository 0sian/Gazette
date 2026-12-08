package dev.osianj.gazette.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalTime

enum class Appearance { SYSTEM, DAY, NIGHT }

/** Small user preferences, kept in SharedPreferences and exposed as flows. */
class GazettePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("gazette", Context.MODE_PRIVATE)

    private val _editionTime = MutableStateFlow(readEditionTime())
    /** When the overnight edition is put together. */
    val editionTime: StateFlow<LocalTime> = _editionTime.asStateFlow()

    private val _appearance = MutableStateFlow(
        runCatching { Appearance.valueOf(prefs.getString(KEY_APPEARANCE, null) ?: "") }.getOrDefault(Appearance.SYSTEM),
    )
    val appearance: StateFlow<Appearance> = _appearance.asStateFlow()

    fun setEditionTime(time: LocalTime) {
        prefs.edit { putInt(KEY_EDITION_MINUTES, time.hour * 60 + time.minute) }
        _editionTime.value = time
    }

    fun setAppearance(appearance: Appearance) {
        prefs.edit { putString(KEY_APPEARANCE, appearance.name) }
        _appearance.value = appearance
    }

    private fun readEditionTime(): LocalTime {
        val minutes = prefs.getInt(KEY_EDITION_MINUTES, DEFAULT_EDITION_TIME.hour * 60 + DEFAULT_EDITION_TIME.minute)
        return LocalTime.of(minutes / 60, minutes % 60)
    }

    companion object {
        val DEFAULT_EDITION_TIME: LocalTime = LocalTime.of(5, 30)
        private const val KEY_EDITION_MINUTES = "edition_minutes"
        private const val KEY_APPEARANCE = "appearance"
    }
}
