package app.flourish.prayer.data

import android.content.Context
import app.flourish.prayer.domain.DailyDevotionals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Loads the bundled devotionals once and keeps them in memory. */
class DevotionalStore(private val context: Context) {
    private val devotionals by lazy {
        DailyDevotionals.parse(context.assets.open(ASSET).bufferedReader().use { it.readText() })
    }

    suspend fun load(): DailyDevotionals = withContext(Dispatchers.IO) { devotionals }

    private companion object {
        const val ASSET = "devotionals.json"
    }
}
