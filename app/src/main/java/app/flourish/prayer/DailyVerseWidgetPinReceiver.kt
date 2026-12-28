package app.flourish.prayer

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID

class DailyVerseWidgetPinReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (!context.ownsVerseWidget(id)) {
            Log.w("Flourish", "Launcher did not return a valid pinned verse widget")
            return
        }
        val settings = DailyVerseWidgetSettings.fromNames { intent.getStringExtra(EXTRA_PREFIX + it) }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                DailyVerseWidgetProvider.configure(context, id, settings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Flourish", "Couldn't refresh the pinned verse widget", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val EXTRA_PREFIX = "app.flourish.prayer.WIDGET_"

        internal fun callback(context: Context, settings: DailyVerseWidgetSettings): PendingIntent {
            val intent = Intent(context, DailyVerseWidgetPinReceiver::class.java)
                .setData(Uri.fromParts("flourish-widget", UUID.randomUUID().toString(), null))
            settings.names().forEach { (key, value) -> intent.putExtra(EXTRA_PREFIX + key, value) }
            // The launcher supplies the assigned widget ID when invoking this one-shot callback.
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_ONE_SHOT or flags)
        }
    }
}
