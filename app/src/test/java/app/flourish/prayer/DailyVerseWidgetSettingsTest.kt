package app.flourish.prayer

import org.junit.Assert.assertEquals
import org.junit.Test

class DailyVerseWidgetSettingsTest {
    private val premium = DailyVerseWidgetSettings(
        WidgetFont.GreatVibes, WidgetBackground.Soft, WidgetTheme.Night, WidgetAlignment.Center, showDate = false
    )

    @Test fun nonSupportersFallBackToFreeFontAndThemeButKeepTheRest() {
        assertEquals(
            DailyVerseWidgetSettings(background = WidgetBackground.Soft, alignment = WidgetAlignment.Center, showDate = false),
            premium.forAccess(supporter = false)
        )
    }

    @Test fun supportersKeepEveryChoice() {
        assertEquals(premium, premium.forAccess(supporter = true))
    }

    @Test fun savedNamesRoundTripAndUnknownValuesUseDefaults() {
        assertEquals(premium, DailyVerseWidgetSettings.fromNames(premium.names()::get))
        assertEquals(DailyVerseWidgetSettings(), DailyVerseWidgetSettings.fromNames { "unknown" })
    }
}
