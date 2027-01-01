package app.flourish.prayer

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import app.flourish.prayer.data.BibleVersion
import app.flourish.prayer.data.DevotionalStore
import app.flourish.prayer.data.Scripture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

class DailyVerseCompactWidgetProvider : DailyVerseWidgetProvider()
class DailyVerseStripWidgetProvider : DailyVerseWidgetProvider()
class DailyVerseLargeWidgetProvider : DailyVerseWidgetProvider()

open class DailyVerseWidgetProvider : AppWidgetProvider() {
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

    override fun onAppWidgetOptionsChanged(
        context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle
    ) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                renderWidgets(context.applicationContext, appWidgetManager, intArrayOf(appWidgetId))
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
            val ids = WidgetSize.entries.flatMap {
                manager.getAppWidgetIds(ComponentName(appContext, it.provider)).toList()
            }.toIntArray()
            if (ids.isEmpty()) return
            CoroutineScope(Dispatchers.IO).launch {
                renderWidgets(appContext, manager, ids)
            }
        }

        internal fun requestPin(context: Context, settings: DailyVerseWidgetSettings, size: WidgetSize): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            if (!manager.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, size.provider)
            val callback = DailyVerseWidgetPinReceiver.callback(context, settings)
            val preview = verseWidgetViews(
                context, settings, size, "", "Make room to be still.", context.getString(R.string.widget_pin_preview_hint)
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
            val devotional = ((context as? FlourishApp)?.devotionals ?: DevotionalStore(context)).load()[today]
            val prefs = context.getSharedPreferences("preferences", 0)
            val version = BibleVersion.fromId(prefs.getString("bibleVersion", null))
            val scripture = (context as? FlourishApp)?.scripture ?: Scripture(context)
            val verses = try {
                scripture.read(devotional.scripture, version)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Flourish", "Couldn't load Scripture for the widget", e)
                emptyList()
            }

            val verseText = if (verses.isNotEmpty()) verses.joinToString(" ") { it.text } else devotional.thought
            val referenceText = if (verses.isNotEmpty()) {
                val first = verses.first()
                val last = verses.last()
                val ref = if (first == last) first.reference else "${first.name} ${first.chapter}:${first.first}-${last.last}"
                "$ref (${version.abbreviation})"
            } else {
                devotional.title
            }
            val dateText = today.format(shortDateFormatter)

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val clickIntent = PendingIntent.getActivity(
                context, 0, launchIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val supporter = (context as? FlourishApp)?.isSupporter() ?: false
            ids.forEach { widgetId ->
                val size = WidgetSize.of(manager.getAppWidgetInfo(widgetId)?.provider)
                val settings = DailyVerseWidgetSettings.read(context, widgetId).forAccess(supporter)
                val options = manager.getAppWidgetOptions(widgetId)
                val views = verseWidgetViews(
                    context, settings, size, dateText, verseText, referenceText,
                    options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: size.widthDp,
                    options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: size.heightDp
                )
                views.setOnClickPendingIntent(R.id.widget_root, clickIntent)
                manager.updateAppWidget(widgetId, views)
            }
        }

        // Auto-sizing stops at the smallest size and clips a line that does not fit, so when even that size is too big the lines are capped to let the text end with an ellipsis.
        private fun maxVerseLines(context: Context, font: WidgetFont, text: String, widthDp: Float, heightDp: Float): Int {
            val metrics = context.resources.displayMetrics
            val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { typeface = font.systemTypeface }
            val height = heightDp * metrics.density
            // Launchers give the text a little less room than the widget size they report, so it is measured narrower to stay on the safe side.
            val width = ((widthDp - FlourishTokens.Spacing.Medium.value) * metrics.density).roundToInt().coerceAtLeast(1)
            var visibleLines = 0
            for (sp in font.textSizes.sortedDescending()) {
                paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp.toFloat(), metrics)
                // The extra 2dp per line matches lineSpacingExtra in the FlourishWidgetVerse style.
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                    .setLineSpacing(2 * metrics.density, 1f)
                    .build()
                visibleLines = (0 until layout.lineCount).count { layout.getLineBaseline(it) + paint.descent() <= height }
                if (visibleLines == layout.lineCount) return Int.MAX_VALUE
            }
            return visibleLines.coerceAtLeast(1)
        }

        // Launchers inflate widgets outside this app, which blocks bundled fonts in layouts, so those fonts are drawn here.
        internal fun verseWidgetViews(
            context: Context, settings: DailyVerseWidgetSettings, size: WidgetSize,
            date: String, verse: String, reference: String,
            widthDp: Int = size.widthDp, heightDp: Int = size.heightDp
        ): RemoteViews {
            val density = context.resources.displayMetrics.density
            val theme = settings.theme
            val font = settings.font
            val horizontal = settings.alignment.horizontal
            val sidePadding = FlourishTokens.Spacing.Medium.value
            val verticalPadding = size.verticalPadding.value
            // Fixed heights of the header and reference lines plus the two verse margins, in dp.
            val lineHeight = 16
            val margins = FlourishTokens.Spacing.Small.value * 2
            val verseWidth = widthDp - sidePadding * 2
            val verseHeight = heightDp - verticalPadding * 2 - margins - lineHeight - if (size.showHeader) lineHeight else 0
            return RemoteViews(context.packageName, R.layout.widget_daily_verse).apply {
                setInt(R.id.widget_bg, "setColorFilter", theme.background)
                setInt(R.id.widget_bg, "setImageAlpha", settings.background.alpha)
                setViewPadding(
                    R.id.widget_content, (sidePadding * density).roundToInt(), (verticalPadding * density).roundToInt(),
                    (sidePadding * density).roundToInt(), (verticalPadding * density).roundToInt()
                )
                setViewVisibility(R.id.widget_header, if (size.showHeader) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.widget_date, if (settings.showDate) View.VISIBLE else View.GONE)
                setTextViewText(R.id.widget_date, date)
                setTextColor(R.id.widget_label, theme.label)
                setTextColor(R.id.widget_date, theme.date)
                WidgetFont.entries.filterNot { it.bundled }.forEach {
                    setViewVisibility(it.viewId, if (it == font) View.VISIBLE else View.GONE)
                }
                setViewVisibility(R.id.widget_verse_image, if (font.bundled) View.VISIBLE else View.GONE)
                if (font.bundled) {
                    setImageViewBitmap(
                        R.id.widget_verse_image,
                        renderVerseBitmap(
                            context, verse, font, theme.verse, settings.alignment,
                            verseWidth.coerceAtLeast(1f), verseHeight.coerceAtLeast(1f)
                        )
                    )
                    setContentDescription(R.id.widget_verse_image, verse)
                } else {
                    setTextViewText(font.viewId, verse)
                    setTextColor(font.viewId, theme.verse)
                    setInt(font.viewId, "setGravity", horizontal or Gravity.CENTER_VERTICAL)
                    setInt(font.viewId, "setMaxLines", maxVerseLines(context, font, verse, verseWidth, verseHeight))
                }
                setTextViewText(R.id.widget_reference, reference)
                setTextColor(R.id.widget_reference, theme.reference)
                setInt(R.id.widget_reference, "setGravity", horizontal)
            }
        }
    }
}
