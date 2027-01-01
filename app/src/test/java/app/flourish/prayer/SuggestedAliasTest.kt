package app.flourish.prayer

import app.flourish.prayer.data.suggestedAlias
import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestedAliasTest {
    @Test fun `account names become first name and last initial`() {
        assertEquals("Anna K.", suggestedAlias("Anna Kowalski"))
        assertEquals("Mary S.", suggestedAlias("  Mary  Ann   smith "))
    }

    @Test fun `names without a surname leave the field blank`() {
        assertEquals("", suggestedAlias(null))
        assertEquals("", suggestedAlias("Anna"))
        assertEquals("", suggestedAlias("Anna 7"))
    }
}
