package app.flourish.prayer

import app.flourish.prayer.data.BibleVersion
import org.junit.Assert.assertEquals
import org.junit.Test

class BibleVersionTest {
    @Test fun `unknown saved selection defaults to BSB`() {
        assertEquals(BibleVersion.BSB, BibleVersion.fromId(null))
        assertEquals(BibleVersion.BSB, BibleVersion.fromId("unknown"))
        assertEquals(BibleVersion.WEB, BibleVersion.fromId("web"))
        assertEquals(BibleVersion.KJV, BibleVersion.fromId("kjv"))
        assertEquals(BibleVersion.BSB, BibleVersion.fromId("bsb"))
    }

    @Test fun `existing WEB marks remain compatible and other version marks stay distinct`() {
        val reference = "JHN:3:16"
        val webKey = BibleVersion.WEB.markKey(reference)
        val kjvKey = BibleVersion.KJV.markKey(reference)
        val bsbKey = BibleVersion.BSB.markKey(reference)

        assertEquals(reference, webKey)
        assertEquals(BibleVersion.WEB, BibleVersion.fromMarkKey(webKey))
        assertEquals(reference, BibleVersion.referenceKey(webKey))
        assertEquals("kjv|$reference", kjvKey)
        assertEquals(BibleVersion.KJV, BibleVersion.fromMarkKey(kjvKey))
        assertEquals(reference, BibleVersion.referenceKey(kjvKey))
        assertEquals("bsb|$reference", bsbKey)
        assertEquals(BibleVersion.BSB, BibleVersion.fromMarkKey(bsbKey))
        assertEquals(reference, BibleVersion.referenceKey(bsbKey))
    }
}
