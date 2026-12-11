package app.flourish.prayer

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal enum class WidgetFont(val title: String, val family: String, val preview: FontFamily) {
    SansSerif("Sans serif", "sans-serif", FontFamily.SansSerif),
    Serif("Serif", "serif", FontFamily.Serif),
    Monospace("Monospace", "monospace", FontFamily.Monospace)
}

internal enum class WidgetBackground(val percent: Int, val drawable: Int) {
    Solid(100, R.drawable.widget_bg),
    Soft(85, R.drawable.widget_bg_soft),
    Translucent(70, R.drawable.widget_bg_translucent)
}

internal data class DailyVerseWidgetSettings(
    val font: WidgetFont = WidgetFont.SansSerif,
    val background: WidgetBackground = WidgetBackground.Solid
) {
    fun save(context: Context, id: Int) {
        preferences(context).edit().putString("${id}_font", font.name)
            .putString("${id}_background", background.name).apply()
    }

    companion object {
        private fun preferences(context: Context) = context.getSharedPreferences("dailyVerseWidgets", Context.MODE_PRIVATE)

        fun read(context: Context, id: Int): DailyVerseWidgetSettings {
            val prefs = preferences(context)
            return fromNames(prefs.getString("${id}_font", null), prefs.getString("${id}_background", null))
        }

        fun fromNames(font: String?, background: String?): DailyVerseWidgetSettings {
            return DailyVerseWidgetSettings(
                WidgetFont.entries.firstOrNull { it.name == font } ?: WidgetFont.SansSerif,
                WidgetBackground.entries.firstOrNull { it.name == background } ?: WidgetBackground.Solid
            )
        }

        fun remove(context: Context, ids: IntArray) {
            val editor = preferences(context).edit()
            ids.forEach { id -> editor.remove("${id}_font").remove("${id}_background") }
            editor.apply()
        }
    }
}

internal fun Context.ownsVerseWidget(id: Int): Boolean =
    id != AppWidgetManager.INVALID_APPWIDGET_ID &&
        AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider ==
        ComponentName(this, DailyVerseWidgetProvider::class.java)

class DailyVerseWidgetConfiguration : ComponentActivity() {
    companion object {
        private const val ACTION_CUSTOMIZE_AND_PIN = "app.flourish.prayer.CUSTOMIZE_AND_PIN"

        internal fun pinIntent(context: Context) =
            Intent(context, DailyVerseWidgetConfiguration::class.java).setAction(ACTION_CUSTOMIZE_AND_PIN)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val pinFromApp = intent.action == ACTION_CUSTOMIZE_AND_PIN
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (!pinFromApp && !ownsVerseWidget(id)) {
            Log.w("Flourish", "Widget configuration opened without a valid verse widget")
            finish()
            return
        }
        val saved = if (pinFromApp) DailyVerseWidgetSettings() else DailyVerseWidgetSettings.read(this, id)
        val pinSupported = AppWidgetManager.getInstance(this).isRequestPinAppWidgetSupported
        setContent {
            FlourishTheme(savedAppearance()) {
                var font by rememberSaveable { mutableStateOf(saved.font) }
                var background by rememberSaveable { mutableStateOf(saved.background) }
                var saving by remember { mutableStateOf(false) }
                var error by rememberSaveable { mutableStateOf<String?>(null) }
                val scope = rememberCoroutineScope()
                Page("Today's verse") {
                    Panel("Verse font") {
                        Picker(font.title, WidgetFont.entries, WidgetFont::title, showChevron = true) { font = it }
                    }
                    Panel("Background opacity") {
                        Picker("${background.percent}%", WidgetBackground.entries, { "${it.percent}%" }, showChevron = true) {
                            background = it
                        }
                    }
                    Panel("Preview") {
                        val shape = RoundedCornerShape(FlourishTokens.Radius.Medium)
                        Box(
                            Modifier.fillMaxWidth().background(FlourishTokens.PrimaryIndicator, shape)
                                .padding(FlourishTokens.Spacing.Small)
                        ) {
                            Text(
                                "Make room to be still.",
                                Modifier.fillMaxWidth()
                                    .background(Color.White.copy(alpha = background.percent / 100f), shape)
                                    .padding(FlourishTokens.Spacing.Medium),
                                color = FlourishPalette.Light.textPrimary,
                                fontFamily = font.preview,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    if (pinFromApp) {
                        Text(
                            if (pinSupported) "On Pixel Launcher, tap the widget preview, then tap + Add. Other launchers may show a different confirmation."
                            else "This launcher doesn't support adding widgets from Flourish. Add Today's verse from the home screen Widgets menu to customize it."
                        )
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Action(
                        when {
                            saving -> "Saving..."
                            pinFromApp -> "Continue to launcher"
                            else -> "Save widget"
                        },
                        !saving && (!pinFromApp || pinSupported)
                    ) {
                        val settings = DailyVerseWidgetSettings(font, background)
                        saving = true
                        error = null
                        scope.launch {
                            try {
                                if (pinFromApp) {
                                    if (DailyVerseWidgetProvider.requestPin(this@DailyVerseWidgetConfiguration, settings)) finish()
                                    else error = "Couldn't open the launcher prompt. Add Today's verse from the home screen Widgets menu."
                                } else {
                                    DailyVerseWidgetProvider.configure(this@DailyVerseWidgetConfiguration, id, settings)
                                    setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                                    finish()
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w("Flourish", "Couldn't update the verse widget", e)
                                error = "Couldn't update the widget. Try again."
                            } finally {
                                saving = false
                            }
                        }
                    }
                    PressTextButton(::finish, enabled = !saving) { Text("Cancel") }
                }
            }
        }
    }
}
