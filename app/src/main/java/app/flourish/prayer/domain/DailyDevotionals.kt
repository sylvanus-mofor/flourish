package app.flourish.prayer.domain

import org.json.JSONArray
import java.time.LocalDate
import java.time.MonthDay

/** One devotional per calendar date, with a prayer for each [Tradition]. */
data class DailyDevotional(
    val title: String,
    val scripture: Passage,
    val thought: String,
    val prayers: Map<Tradition, String>
) {
    fun reflection(tradition: Tradition) = Reflection(title, scripture, thought, prayers.getValue(tradition))
}

/** Every calendar date has its own entry (Feb 29 included), so nothing repeats within a year. */
class DailyDevotionals private constructor(private val byDate: Map<MonthDay, DailyDevotional>) {
    val size get() = byDate.size

    operator fun get(day: LocalDate): DailyDevotional = byDate.getValue(MonthDay.from(day))

    companion object {
        fun parse(json: String): DailyDevotionals {
            val rows = JSONArray(json)
            return DailyDevotionals((0 until rows.length()).associate { index ->
                val row = rows.getJSONObject(index)
                val first = row.getInt("first")
                MonthDay.parse("--${row.getString("date")}") to DailyDevotional(
                    title = row.getString("title"),
                    scripture = Passage(row.getString("book"), row.getInt("chapter"), first, row.optInt("last", first)),
                    thought = row.getString("thought"),
                    prayers = Tradition.entries.associateWith { row.getString(it.name.lowercase()) }
                )
            })
        }
    }
}
