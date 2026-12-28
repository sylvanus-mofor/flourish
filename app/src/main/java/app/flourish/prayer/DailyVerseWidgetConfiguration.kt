package app.flourish.prayer

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SUPPORTER_NOTICE = "This option is for Flourish Supporters. You can find Supporter under More."
private const val FONT_PREVIEW_NOTICE = "Supporter fonts are preview only. Choose another font to add the widget, or find Supporter under More."

@Composable
private fun <T> OptionPanel(
    title: String,
    selected: T,
    options: List<T>,
    name: (T) -> String,
    locked: (T) -> Boolean,
    supporter: Boolean,
    onLocked: () -> Unit,
    selectLocked: Boolean = false,
    onSelect: (T) -> Unit
) {
    Panel(title) {
        Picker(
            name(selected), options, name, showChevron = true,
            premium = { locked(it) && !supporter }
        ) { if (locked(it) && !supporter && !selectLocked) onLocked() else onSelect(it) }
    }
}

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
        val app = application as FlourishApp
        val saved = if (pinFromApp) DailyVerseWidgetSettings() else DailyVerseWidgetSettings.read(this, id)
        val fixedSize = if (pinFromApp) null
        else WidgetSize.of(AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider)
        val pinSupported = AppWidgetManager.getInstance(this).isRequestPinAppWidgetSupported
        setContent {
            FlourishTheme(savedAppearance()) {
                var supporterState by remember { mutableStateOf<Boolean?>(null) }
                LaunchedEffect(Unit) { supporterState = withContext(Dispatchers.IO) { app.isSupporter() } }
                val supporter = supporterState
                when {
                    supporter == null -> Page("Today's verse") {}
                    else -> Editor(id, pinFromApp, pinSupported, fixedSize, saved, supporter)
                }
            }
        }
    }

    @Composable
    private fun Editor(
        id: Int,
        pinFromApp: Boolean,
        pinSupported: Boolean,
        fixedSize: WidgetSize?,
        saved: DailyVerseWidgetSettings,
        supporter: Boolean
    ) {
        var size by rememberSaveable { mutableStateOf(fixedSize ?: WidgetSize.Standard) }
        var font by rememberSaveable { mutableStateOf(saved.font) }
        var theme by rememberSaveable { mutableStateOf(saved.theme) }
        var alignment by rememberSaveable { mutableStateOf(saved.alignment) }
        var showDate by rememberSaveable { mutableStateOf(saved.showDate) }
        var background by rememberSaveable { mutableStateOf(saved.background) }
        var saving by remember { mutableStateOf(false) }
        var error by rememberSaveable { mutableStateOf<String?>(null) }
        var notice by rememberSaveable { mutableStateOf<String?>(null) }
        val scope = rememberCoroutineScope()
        val locked = { notice = SUPPORTER_NOTICE }
        Page("Today's verse") {
            if (pinFromApp) OptionPanel("Widget size", size, WidgetSize.entries, WidgetSize::title, { false }, supporter, locked) {
                notice = null
                size = it
            }
            OptionPanel("Verse font", font, WidgetFont.entries, WidgetFont::title, { it.supporter }, supporter, locked, selectLocked = true) {
                error = null
                notice = if (it.supporter && !supporter) FONT_PREVIEW_NOTICE else null
                font = it
            }
            OptionPanel("Theme", theme, WidgetTheme.entries, WidgetTheme::title, { it.supporter }, supporter, locked) {
                notice = null
                theme = it
            }
            OptionPanel("Text alignment", alignment, WidgetAlignment.entries, WidgetAlignment::title, { false }, supporter, locked) {
                notice = null
                alignment = it
            }
            // Compact and Strip widgets have no header row, so there is no date to show or hide.
            if (size.showHeader) OptionPanel("Date", showDate, listOf(true, false), { if (it) "Show date" else "Hide date" }, { false }, supporter, locked) {
                notice = null
                showDate = it
            }
            OptionPanel("Background opacity", background, WidgetBackground.entries, { "${it.percent}%" }, { false }, supporter, locked) {
                background = it
            }
            Panel("Preview") {
                val shape = RoundedCornerShape(FlourishTokens.Radius.Medium)
                Box(
                    Modifier.fillMaxWidth().background(FlourishTokens.PrimaryIndicator, shape)
                        .padding(FlourishTokens.Spacing.Small)
                ) {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Color(theme.background).copy(alpha = background.alpha / 255f), shape)
                            .padding(FlourishTokens.Spacing.Medium),
                        verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
                    ) {
                        if (showDate && size.showHeader) {
                            Text(
                                LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())),
                                Modifier.fillMaxWidth(),
                                color = Color(theme.date),
                                textAlign = TextAlign.End,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Text(
                            "Make room to be still.",
                            Modifier.fillMaxWidth(),
                            color = Color(theme.verse),
                            fontFamily = font.preview,
                            textAlign = alignment.textAlign,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
            notice?.let { Text(it, color = FlourishTokens.TextSecondary) }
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
                if (font.supporter && !supporter) {
                    notice = null
                    error = FONT_PREVIEW_NOTICE
                    return@Action
                }
                val settings = DailyVerseWidgetSettings(font, background, theme, alignment, showDate)
                saving = true
                error = null
                scope.launch {
                    try {
                        if (pinFromApp) {
                            if (DailyVerseWidgetProvider.requestPin(this@DailyVerseWidgetConfiguration, settings, size)) finish()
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
