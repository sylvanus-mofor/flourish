package app.flourish.prayer

import app.flourish.prayer.data.BibleVersion
import org.junit.Assert.assertEquals
import org.junit.Test

class BibleVersionTest {
    @Test fun `unknown saved selection defaults to WEB`() {
        assertEquals(BibleVersion.WEB, BibleVersion.fromId(null))
        assertEquals(BibleVersion.WEB, BibleVersion.fromId("unknown"))
        assertEquals(BibleVersion.KJV, BibleVersion.fromId("kjv"))
    }

    @Test fun `existing WEB marks remain compatible and KJV marks stay distinct`() {
        val reference = "JHN:3:16"
        val webKey = BibleVersion.WEB.markKey(reference)
        val kjvKey = BibleVersion.KJV.markKey(reference)

        assertEquals(reference, webKey)
        assertEquals(BibleVersion.WEB, BibleVersion.fromMarkKey(webKey))
        assertEquals(reference, BibleVersion.referenceKey(webKey))
        assertEquals("kjv|$reference", kjvKey)
        assertEquals(BibleVersion.KJV, BibleVersion.fromMarkKey(kjvKey))
        assertEquals(reference, BibleVersion.referenceKey(kjvKey))
    }
}
