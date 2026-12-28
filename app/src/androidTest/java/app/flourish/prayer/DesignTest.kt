package app.flourish.prayer

import android.appwidget.AppWidgetHost
import android.content.Context
import android.os.Parcel
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.graphics.Rect
import android.os.SystemClock
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DesignTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun bibleBookAndChapterAreOnOneRowAndBothCanBeChanged() {
        ActivityScenario.launch(MainActivity::class.java).use {
            click("Bible")
            val bookBounds = Rect()
            val chapterBounds = Rect()
            requireNotNull(waitFor("John")).getBoundsInScreen(bookBounds)
            requireNotNull(waitFor("Chapter 1")).getBoundsInScreen(chapterBounds)
            assertTrue("Book and chapter should be side by side", bookBounds.centerY() == chapterBounds.centerY())
            click("Chapter 1")
            click("2")
            assertNotNull(waitFor("Chapter 2"))
            click("John")
            click("Genesis")
            assertNotNull(waitFor("Genesis"))
            assertNotNull(waitFor("Chapter 1"))
        }
    }

    @Test fun appearanceChangesPageColorAndSurvivesRecreation() {
        val prefs = instrumentation.targetContext.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        val previous = prefs.getString("appearance", null)
        prefs.edit().putString("appearance", "Light").commit()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                click("More")
                assertEquals(0xFFF4F4F5.toInt(), morePageColor())
                click("Light")
                click("Dark")
                assertNotNull(waitFor("Dark"))
                assertEquals(0xFF09090B.toInt(), morePageColor())
                scenario.recreate()
                assertNotNull(waitFor("Dark"))
                assertEquals(0xFF09090B.toInt(), morePageColor())
            }
        } finally {
            prefs.edit().putString("appearance", previous).commit()
        }
    }

    @Test fun verseWidgetRendersSavedFontAndOpacityPerInstance() {
        val context = instrumentation.targetContext
        val host = AppWidgetHost(context, 7313)
        val first = host.allocateAppWidgetId()
        val second = host.allocateAppWidgetId()
        val ids = intArrayOf(first, second)
        try {
            DailyVerseWidgetSettings(WidgetFont.Serif, WidgetBackground.Translucent).save(context, first)
            DailyVerseWidgetSettings(WidgetFont.Monospace, WidgetBackground.Soft).save(context, second)
            instrumentation.runOnMainSync {
                assertWidgetAppearance(context, first, R.id.widget_verse_serif, 179)
                assertWidgetAppearance(context, second, R.id.widget_verse_monospace, 217)
                DailyVerseWidgetProvider().onDeleted(context, intArrayOf(first))
                assertWidgetAppearance(context, first, R.id.widget_verse_sans_serif, 255)
                assertWidgetAppearance(context, second, R.id.widget_verse_monospace, 217)
            }
        } finally {
            DailyVerseWidgetSettings.remove(context, ids)
            ids.forEach(host::deleteAppWidgetId)
        }
    }

    private fun assertWidgetAppearance(context: Context, id: Int, verseView: Int, alpha: Int) {
        val settings = DailyVerseWidgetSettings.read(context, id)
        val views = DailyVerseWidgetProvider.verseWidgetViews(context, settings, WidgetSize.Standard, "Wed", "Verse text", "Reference")
        val parcel = Parcel.obtain()
        try {
            views.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val widget = RemoteViews.CREATOR.createFromParcel(parcel).apply(context, FrameLayout(context))
            WidgetFont.entries.filterNot { it.bundled }.forEach {
                val visible = widget.findViewById<TextView>(it.viewId).visibility == View.VISIBLE
                assertEquals(it.viewId == verseView, visible)
            }
            assertEquals(View.GONE, widget.findViewById<ImageView>(R.id.widget_verse_image).visibility)
            assertEquals("Verse text", widget.findViewById<TextView>(verseView).text.toString())
            assertEquals(alpha, widget.findViewById<ImageView>(R.id.widget_bg).imageAlpha)
        } finally {
            parcel.recycle()
        }
    }

    @Test fun bundledFontsAreDrawnAsAnImageBecauseLaunchersCannotLoadThem() {
        val context = instrumentation.targetContext
        instrumentation.runOnMainSync {
            val settings = DailyVerseWidgetSettings(WidgetFont.GreatVibes)
            val views = DailyVerseWidgetProvider.verseWidgetViews(context, settings, WidgetSize.Standard, "Wed", "Verse text", "Reference")
            val widget = views.apply(context, FrameLayout(context))
            val image = widget.findViewById<ImageView>(R.id.widget_verse_image)
            assertEquals(View.VISIBLE, image.visibility)
            assertNotNull(image.drawable)
            WidgetFont.entries.filterNot { it.bundled }.forEach {
                assertEquals(View.GONE, widget.findViewById<TextView>(it.viewId).visibility)
            }
        }
    }

    private fun morePageColor(): Int {
        val title = Rect()
        requireNotNull(waitFor("Appearance")).getBoundsInScreen(title)
        instrumentation.waitForIdleSync()
        val image = instrumentation.uiAutomation.takeScreenshot()
        try {
            return image.getPixel(2, title.centerY())
        } finally {
            image.recycle()
        }
    }

    @Test fun journalDialogCanCloseAndReopen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            click("Journal")
            click("New entry")
            assertNotNull(waitFor("New prayer"))
            click("Cancel")
            assertNull(waitFor("New prayer", present = false))

            click("New entry")
            assertNotNull(waitFor("New prayer"))
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            assertNull(waitFor("New prayer", present = false))
        }
    }

    @Test fun findingScriptureScrollsTheOpenedSectionIntoView() {
        ActivityScenario.launch(MainActivity::class.java).use {
            scrollTo("Choose a topic")
            click("Choose a topic")
            click("Anxiety")
            scrollTo("Find Scripture and prayer")
            click("Find Scripture and prayer")
            val deadline = System.currentTimeMillis() + 10_000
            var visible = false
            while (!visible && System.currentTimeMillis() < deadline) {
                visible = waitFor("Another reflection")?.isVisibleToUser == true
                if (!visible) Thread.sleep(100)
            }
            assertTrue("The new reflection should scroll into view", visible)
        }
    }

    private fun scrollTo(text: String) {
        repeat(10) {
            if (find(instrumentation.uiAutomation.rootInActiveWindow, text)?.isVisibleToUser == true) return
            val size = instrumentation.targetContext.resources.displayMetrics
            val x = size.widthPixels / 2f
            val start = size.heightPixels * 0.7f
            val end = size.heightPixels * 0.3f
            val time = SystemClock.uptimeMillis()
            instrumentation.sendPointerSync(MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, x, start, 0))
            for (step in 1..10) {
                instrumentation.sendPointerSync(MotionEvent.obtain(time, time + step * 20L, MotionEvent.ACTION_MOVE,
                    x, start + (end - start) * step / 10f, 0))
            }
            instrumentation.sendPointerSync(MotionEvent.obtain(time, time + 220, MotionEvent.ACTION_UP, x, end, 0))
            instrumentation.waitForIdleSync()
            Thread.sleep(500)
        }
    }

    @Test fun largeTitleShrinksAndRemainsVisibleWhenScrolled() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val expanded = Rect()
            requireNotNull(waitFor("Flourish")).getBoundsInScreen(expanded)
            val size = instrumentation.targetContext.resources.displayMetrics
            val x = size.widthPixels / 2f
            val start = size.heightPixels * 0.7f
            val end = size.heightPixels * 0.35f
            val time = SystemClock.uptimeMillis()
            instrumentation.sendPointerSync(MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, x, start, 0))
            for (step in 1..10) {
                instrumentation.sendPointerSync(MotionEvent.obtain(time, time + step * 20L, MotionEvent.ACTION_MOVE,
                    x, start + (end - start) * step / 10f, 0))
            }
            instrumentation.sendPointerSync(MotionEvent.obtain(time, time + 220, MotionEvent.ACTION_UP, x, end, 0))
            Thread.sleep(500)
            val collapsed = Rect()
            requireNotNull(waitFor("Flourish")).getBoundsInScreen(collapsed)
            assertTrue("The title should shrink when scrolled", collapsed.height() < expanded.height())
        }
    }

    @Test fun buttonPressRespectsReducedMotion() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (reduced in listOf(false, true)) {
                scenario.onActivity { activity ->
                    activity.setContent {
                        MaterialTheme {
                            CompositionLocalProvider(LocalReduceMotion provides reduced) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Action("Press test button") {}
                                }
                            }
                        }
                    }
                }
                val before = Rect()
                requireNotNull(waitFor("Press test button")).getBoundsInScreen(before)
                val x = before.exactCenterX()
                val y = before.exactCenterY()
                val originalWidth = buttonWidth(y.toInt())
                val time = SystemClock.uptimeMillis()
                instrumentation.sendPointerSync(MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, x, y, 0))
                try {
                    Thread.sleep(500)
                    val ratio = buttonWidth(y.toInt()).toFloat() / originalWidth
                    val expected = if (reduced) 1f else 0.95f
                    assertTrue("Expected scale $expected but found $ratio", kotlin.math.abs(ratio - expected) < 0.02f)
                } finally {
                    instrumentation.sendPointerSync(MotionEvent.obtain(time, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0))
                }
                Thread.sleep(1000)
                val releasedWidth = buttonWidth(y.toInt())
                assertTrue("The button should return to its original size: $originalWidth to $releasedWidth",
                    kotlin.math.abs(releasedWidth.toFloat() / originalWidth - 1f) < 0.02f)
            }
        }
    }

    private fun buttonWidth(y: Int): Int {
        val image = instrumentation.uiAutomation.takeScreenshot()
        try {
            val background = image.getPixel(0, y)
            val xValues = (0 until image.width).filter { x ->
                val color = image.getPixel(x, y)
                kotlin.math.abs(android.graphics.Color.red(color) - android.graphics.Color.red(background)) +
                    kotlin.math.abs(android.graphics.Color.green(color) - android.graphics.Color.green(background)) +
                    kotlin.math.abs(android.graphics.Color.blue(color) - android.graphics.Color.blue(background)) > 60
            }
            assertTrue("Button was not visible", xValues.isNotEmpty())
            return xValues.last() - xValues.first() + 1
        } finally {
            image.recycle()
        }
    }

    private fun click(text: String) {
        var node = waitFor(text)
        assertNotNull("Could not find $text", node)
        while (node != null && !node.isClickable) node = node.parent
        assertNotNull("Could not click $text", node)
        assertTrue("Click failed for $text", node!!.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

    private fun waitFor(text: String, present: Boolean = true): AccessibilityNodeInfo? {
        val deadline = System.currentTimeMillis() + 10_000
        var node: AccessibilityNodeInfo?
        do {
            instrumentation.waitForIdleSync()
            node = find(instrumentation.uiAutomation.rootInActiveWindow, text)
            if ((node != null) == present) return node
            Thread.sleep(100)
        } while (System.currentTimeMillis() < deadline)
        return node
    }

    private fun find(node: AccessibilityNodeInfo?, text: String): AccessibilityNodeInfo? {
        node ?: return null
        if (node.text?.toString() == text || node.contentDescription?.toString() == text) return node
        for (index in 0 until node.childCount) {
            find(node.getChild(index), text)?.let { return it }
        }
        return null
    }
}
