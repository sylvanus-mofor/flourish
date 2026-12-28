package app.flourish.prayer

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt

private val TextSizes = listOf(12, 14, 16, 20, 28)
private val ScriptTextSizes = listOf(14, 16, 20, 28)

// Fonts with a fontRes are bundled with the app and drawn as an image, because launchers cannot load them from a layout.
internal enum class WidgetFont(
    val title: String,
    val viewId: Int,
    val preview: FontFamily,
    val fontRes: Int = 0,
    val textSizes: List<Int> = TextSizes
) {
    SansSerif("Sans serif", R.id.widget_verse_sans_serif, FontFamily.SansSerif),
    Serif("Serif", R.id.widget_verse_serif, FontFamily.Serif),
    Monospace("Monospace", R.id.widget_verse_monospace, FontFamily.Monospace),
    GreatVibes("Great Vibes", R.id.widget_verse_image, FontFamily(Font(R.font.great_vibes)), R.font.great_vibes, ScriptTextSizes),
    DancingScript("Dancing Script", R.id.widget_verse_image, FontFamily(Font(R.font.dancing_script)), R.font.dancing_script, ScriptTextSizes),
    Allura("Allura", R.id.widget_verse_image, FontFamily(Font(R.font.allura)), R.font.allura, ScriptTextSizes),
    Parisienne("Parisienne", R.id.widget_verse_image, FontFamily(Font(R.font.parisienne)), R.font.parisienne, ScriptTextSizes),
    PlayfairDisplay("Playfair Display", R.id.widget_verse_image, FontFamily(Font(R.font.playfair_display)), R.font.playfair_display),
    Lora("Lora", R.id.widget_verse_image, FontFamily(Font(R.font.lora)), R.font.lora);

    val bundled get() = fontRes != 0
    val supporter get() = bundled
    val systemTypeface: Typeface get() = when (this) {
        Serif -> Typeface.SERIF
        Monospace -> Typeface.MONOSPACE
        else -> Typeface.SANS_SERIF
    }
}

internal enum class WidgetBackground(val percent: Int) {
    Solid(100),
    Soft(85),
    Translucent(70);

    val alpha get() = (percent * 255 / 100f).roundToInt()
}

internal enum class WidgetTheme(
    val title: String,
    val background: Int,
    val label: Int,
    val date: Int,
    val verse: Int,
    val reference: Int,
    val supporter: Boolean = true
) {
    Light("Light", 0xFFFFFFFF.toInt(), 0xFF423113.toInt(), 0xFF2E3440.toInt(), 0xFF171B22.toInt(), 0xFF2A3664.toInt(), false),
    IndigoMist("Indigo mist", 0xFFF1F3F9.toInt(), 0xFF423113.toInt(), 0xFF2E3440.toInt(), 0xFF171B22.toInt(), 0xFF2A3664.toInt()),
    WarmGold("Warm gold", 0xFFFCF8EE.toInt(), 0xFF624719.toInt(), 0xFF2E3440.toInt(), 0xFF171B22.toInt(), 0xFF624719.toInt()),
    Indigo("Indigo", 0xFF3B4A8A.toInt(), 0xFFE3C56F.toInt(), 0xFFD8DEF0.toInt(), 0xFFFFFFFF.toInt(), 0xFFF4E7C3.toInt()),
    Night("Night", 0xFF171B22.toInt(), 0xFFE3C56F.toInt(), 0xFFA7AFBD.toInt(), 0xFFF4F5F7.toInt(), 0xFFBEC9E6.toInt())
}

internal enum class WidgetAlignment(
    val title: String,
    val horizontal: Int,
    val textAlign: TextAlign
) {
    Start("Start", Gravity.START, TextAlign.Start),
    Center("Center", Gravity.CENTER_HORIZONTAL, TextAlign.Center)
}

internal enum class WidgetSize(
    val title: String,
    val provider: Class<out AppWidgetProvider>,
    val showHeader: Boolean = true,
    val verticalPadding: Dp = FlourishTokens.Spacing.Medium,
    val widthDp: Int,
    val heightDp: Int
) {
    Standard("Standard (4x2)", DailyVerseWidgetProvider::class.java, widthDp = 250, heightDp = 110),
    Compact("Compact (2x2)", DailyVerseCompactWidgetProvider::class.java, showHeader = false, verticalPadding = FlourishTokens.Spacing.Small, widthDp = 110, heightDp = 110),
    Strip("Strip (4x1)", DailyVerseStripWidgetProvider::class.java, showHeader = false, verticalPadding = FlourishTokens.Spacing.Small, widthDp = 250, heightDp = 70),
    Large("Large (4x4)", DailyVerseLargeWidgetProvider::class.java, widthDp = 250, heightDp = 250);

    companion object {
        fun of(provider: ComponentName?) = entries.firstOrNull { it.provider.name == provider?.className } ?: Standard
    }
}

internal data class DailyVerseWidgetSettings(
    val font: WidgetFont = WidgetFont.SansSerif,
    val background: WidgetBackground = WidgetBackground.Solid,
    val theme: WidgetTheme = WidgetTheme.Light,
    val alignment: WidgetAlignment = WidgetAlignment.Start,
    val showDate: Boolean = true
) {
    fun names() = mapOf(
        FONT to font.name, BACKGROUND to background.name, THEME to theme.name,
        ALIGNMENT to alignment.name, DATE to showDate.toString()
    )

    // Supporter-only choices fall back to the free defaults, so a lapsed Supporter keeps a working widget.
    fun forAccess(supporter: Boolean) = if (supporter) this else DailyVerseWidgetSettings(
        font.takeUnless { it.supporter } ?: WidgetFont.SansSerif,
        background,
        theme.takeUnless { it.supporter } ?: WidgetTheme.Light,
        alignment,
        showDate
    )

    fun save(context: Context, id: Int) {
        preferences(context).edit().apply { names().forEach { (key, value) -> putString("${id}_$key", value) } }.apply()
    }

    companion object {
        private const val FONT = "font"
        private const val BACKGROUND = "background"
        private const val THEME = "theme"
        private const val ALIGNMENT = "alignment"
        private const val DATE = "date"
        private val keys = listOf(FONT, BACKGROUND, THEME, ALIGNMENT, DATE)

        private fun preferences(context: Context) = context.getSharedPreferences("dailyVerseWidgets", Context.MODE_PRIVATE)

        fun read(context: Context, id: Int): DailyVerseWidgetSettings {
            val prefs = preferences(context)
            return fromNames { prefs.getString("${id}_$it", null) }
        }

        fun fromNames(name: (String) -> String?): DailyVerseWidgetSettings {
            val defaults = DailyVerseWidgetSettings()
            return DailyVerseWidgetSettings(
                WidgetFont.entries.firstOrNull { it.name == name(FONT) } ?: defaults.font,
                WidgetBackground.entries.firstOrNull { it.name == name(BACKGROUND) } ?: defaults.background,
                WidgetTheme.entries.firstOrNull { it.name == name(THEME) } ?: defaults.theme,
                WidgetAlignment.entries.firstOrNull { it.name == name(ALIGNMENT) } ?: defaults.alignment,
                name(DATE)?.toBooleanStrictOrNull() ?: defaults.showDate
            )
        }

        fun remove(context: Context, ids: IntArray) {
            val editor = preferences(context).edit()
            ids.forEach { id -> keys.forEach { editor.remove("${id}_$it") } }
            editor.apply()
        }
    }
}

internal fun Context.ownsVerseWidget(id: Int): Boolean {
    if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return false
    val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider ?: return false
    return WidgetSize.entries.any { provider == ComponentName(this, it.provider) }
}
