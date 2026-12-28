package app.flourish.prayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import kotlin.math.roundToInt

// Draws the verse with the largest of the font's text sizes that fits, centered vertically in the given dp area.
internal fun renderVerseBitmap(
    context: Context,
    text: String,
    font: WidgetFont,
    color: Int,
    alignment: WidgetAlignment,
    widthDp: Float,
    heightDp: Float
): Bitmap {
    val metrics = context.resources.displayMetrics
    val width = (widthDp * metrics.density).roundToInt().coerceAtLeast(1)
    val height = (heightDp * metrics.density).roundToInt().coerceAtLeast(1)
    // Script fonts have swashes that reach past the text box, so they get a little room at each side.
    val inset = (FlourishTokens.Spacing.XSmall.value * metrics.density).roundToInt().coerceAtMost(width / 4)
    val textWidth = width - inset * 2
    val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        typeface = context.resources.getFont(font.fontRes)
        this.color = color
    }
    val layoutAlignment = if (alignment == WidgetAlignment.Center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL

    fun layoutAt(sp: Int, maxLines: Int = Int.MAX_VALUE): StaticLayout {
        paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp.toFloat(), metrics)
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, textWidth)
            .setAlignment(layoutAlignment)
            .setLineSpacing(2 * metrics.density, 1f)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
    }

    var layout = font.textSizes.sortedDescending().firstNotNullOfOrNull { sp ->
        layoutAt(sp).takeIf { it.height <= height }
    }
    if (layout == null) {
        val smallest = layoutAt(font.textSizes.min())
        layout = layoutAt(font.textSizes.min(), (height / (smallest.height / smallest.lineCount.coerceAtLeast(1))).coerceAtLeast(1))
    }
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        val canvas = Canvas(it)
        canvas.translate(inset.toFloat(), ((height - layout.height) / 2f).coerceAtLeast(0f))
        layout.draw(canvas)
    }
}
