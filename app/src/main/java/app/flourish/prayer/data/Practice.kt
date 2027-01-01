package app.flourish.prayer.data

import android.content.Context
import app.flourish.prayer.domain.Content
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

/** What the user marked on [day]: the devotional or any prayer moment. Only today's activity is kept. */
data class Activity(val day: LocalDate? = null, val done: Set<String> = emptySet())

/**
 * The on-device record of a spiritual rhythm: practice days (for streaks), today's activity,
 * chapters read and the last streak milestone celebrated. Nothing here leaves the device.
 */
class Practice(context: Context) {
    private val prefs = context.getSharedPreferences("practice", 0)

    private val _days = MutableStateFlow(readDays())
    val days: StateFlow<Set<LocalDate>> = _days

    private val _activity = MutableStateFlow(readActivity())
    val activity: StateFlow<Activity> = _activity

    private val _chaptersRead = MutableStateFlow(prefs.getStringSet(CHAPTERS, emptySet()).orEmpty().toSet())
    /** Chapters read in any translation, as "BOOK:chapter". */
    val chaptersRead: StateFlow<Set<String>> = _chaptersRead

    private val _showStreaks = MutableStateFlow(prefs.getBoolean(SHOW_STREAKS, true))
    val showStreaks: StateFlow<Boolean> = _showStreaks

    private val _celebrate = MutableStateFlow<Int?>(null)
    /** A streak milestone waiting to be shown, or null. */
    val celebrate: StateFlow<Int?> = _celebrate

    init {
        // Journey days were recorded per account in the plans file before streaks applied to everyone.
        if (!prefs.getBoolean(IMPORTED, false)) {
            val legacy = context.getSharedPreferences("plans", 0).all.keys.mapNotNull { key ->
                key.substringAfter(":practice:", "").takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            }
            if (legacy.isNotEmpty()) {
                _days.value = _days.value + legacy
                saveDays()
            }
            prefs.edit().putBoolean(IMPORTED, true).apply()
        }
    }

    /** Marks or unmarks one activity for [day]. Marking counts the day, unmarking never removes it. */
    fun mark(day: LocalDate, activity: String, on: Boolean) {
        val current = _activity.value.takeIf { it.day == day } ?: Activity(day)
        val updated = Activity(day, if (on) current.done + activity else current.done - activity)
        _activity.value = updated
        prefs.edit().putString(ACTIVITY_DAY, day.toString()).putStringSet(ACTIVITY, updated.done).apply()
        if (on) record(day)
    }

    fun markChapter(book: String, chapter: Int, day: LocalDate) {
        val key = "$book:$chapter"
        if (key !in _chaptersRead.value) {
            _chaptersRead.value = _chaptersRead.value + key
            prefs.edit().putStringSet(CHAPTERS, _chaptersRead.value).apply()
        }
        record(day)
    }

    fun record(day: LocalDate) {
        if (day in _days.value) return
        _days.value = _days.value + day
        saveDays()
        if (!_showStreaks.value) return
        val milestone = Content.milestoneReached(Content.streak(_days.value, day), prefs.getInt(CELEBRATED, 0)) ?: return
        prefs.edit().putInt(CELEBRATED, milestone).apply()
        _celebrate.value = milestone
    }

    fun dismissCelebration() { _celebrate.value = null }

    fun setShowStreaks(show: Boolean) {
        _showStreaks.value = show
        prefs.edit().putBoolean(SHOW_STREAKS, show).apply()
        if (!show) _celebrate.value = null
    }

    private fun saveDays() {
        prefs.edit().putStringSet(DAYS, _days.value.map(LocalDate::toString).toSet()).apply()
    }

    private fun readDays() = prefs.getStringSet(DAYS, emptySet()).orEmpty()
        .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()

    private fun readActivity() = Activity(
        prefs.getString(ACTIVITY_DAY, null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        prefs.getStringSet(ACTIVITY, emptySet()).orEmpty().toSet()
    )

    private companion object {
        const val DAYS = "days"
        const val ACTIVITY_DAY = "activityDay"
        const val ACTIVITY = "activity"
        const val CHAPTERS = "chapters"
        const val CELEBRATED = "celebrated"
        const val SHOW_STREAKS = "showStreaks"
        const val IMPORTED = "importedPlans"
    }
}
