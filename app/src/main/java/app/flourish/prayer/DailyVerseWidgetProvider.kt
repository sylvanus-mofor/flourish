package app.flourish.prayer

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.TypefaceSpan
import android.util.Log
import android.widget.RemoteViews
import app.flourish.prayer.data.BibleVersion
import app.flourish.prayer.data.Scripture
import app.flourish.prayer.domain.Content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class DailyVerseWidgetProvider : AppWidgetProvider() {
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        DailyVerseWidgetSettings.remove(context, appWidgetIds)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                renderWidgets(context.applicationContext, appWidgetManager, appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action
        if (action == Intent.ACTION_DATE_CHANGED || action == Intent.ACTION_TIMEZONE_CHANGED) {
            updateAll(context)
        }
    }

    companion object {
        private val shortDateFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

        fun updateAll(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(ComponentName(appContext, DailyVerseWidgetProvider::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(Dispatchers.IO).launch {
                renderWidgets(appContext, manager, ids)
            }
        }

        internal fun requestPin(context: Context, settings: DailyVerseWidgetSettings): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            if (!manager.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, DailyVerseWidgetProvider::class.java)
            val callback = DailyVerseWidgetPinReceiver.callback(context, settings)
            val preview = verseWidgetViews(
                context, settings, "", "Make room to be still.", context.getString(R.string.widget_pin_preview_hint)
            )
            val options = Bundle().apply { putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, preview) }
            val requested = manager.requestPinAppWidget(provider, options, callback)
            if (!requested) callback.cancel()
            return requested
        }

        internal suspend fun configure(context: Context, id: Int, settings: DailyVerseWidgetSettings) {
            val appContext = context.applicationContext
            withContext(Dispatchers.IO) {
                settings.save(appContext, id)
                renderWidgets(appContext, AppWidgetManager.getInstance(appContext), intArrayOf(id))
            }
        }

        private suspend fun renderWidgets(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val today = LocalDate.now()
            val reflection = Content.devotional(today)
            val prefs = context.getSharedPreferences("preferences", 0)
            val version = BibleVersion.fromId(prefs.getString("bibleVersion", null))
            val scripture = (context as? FlourishApp)?.scripture ?: Scripture(context)
            val verses = try {
                scripture.read(reflection.scripture, version)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Flourish", "Couldn't load Scripture for the widget", e)
                emptyList()
            }

            val verseText = if (verses.isNotEmpty()) verses.joinToString(" ") { it.text } else reflection.thought
            val referenceText = if (verses.isNotEmpty()) {
                val first = verses.first()
                val last = verses.last()
                val ref = if (first == last) first.reference else "${first.name} ${first.chapter}:${first.first}-${last.last}"
                "$ref (${version.abbreviation})"
            } else {
                reflection.title
            }
            val dateText = today.format(shortDateFormatter)

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val clickIntent = PendingIntent.getActivity(
                context, 0, launchIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            ids.forEach { widgetId ->
                val settings = DailyVerseWidgetSettings.read(context, widgetId)
                val views = verseWidgetViews(context, settings, dateText, verseText, referenceText)
                views.setOnClickPendingIntent(R.id.widget_root, clickIntent)
                manager.updateAppWidget(widgetId, views)
            }
        }

        internal fun verseWidgetViews(
            context: Context, settings: DailyVerseWidgetSettings, date: String, verse: String, reference: String
        ): RemoteViews {
            val formattedVerse = SpannableString(verse).apply {
                if (isNotEmpty()) setSpan(TypefaceSpan(settings.font.family), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return RemoteViews(context.packageName, R.layout.widget_daily_verse).apply {
                setInt(R.id.widget_root, "setBackgroundResource", settings.background.drawable)
                setTextViewText(R.id.widget_date, date)
                setTextViewText(R.id.widget_verse_text, formattedVerse)
                setTextViewText(R.id.widget_reference, reference)
            }
        }
    }
}
