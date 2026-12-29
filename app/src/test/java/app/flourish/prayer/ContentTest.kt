package app.flourish.prayer

import app.flourish.prayer.data.Journal
import app.flourish.prayer.domain.Content
import app.flourish.prayer.domain.ThanksgivingPolicy
import app.flourish.prayer.domain.Tradition
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class ContentTest {
    @Test fun `next step finishes a started journey before beginning a new one`() {
        val journeys = Content.guidedJourneys
        val started = journeys[2]
        val done = setOf(started.title to 0, started.title to 1)
        val (journey, day) = Content.nextStep(journeys) { title, index -> title to index in done }
        assertEquals(started.title, journey.title)
        assertEquals(2, day)
        assertEquals(journeys.first().title to 0, Content.nextStep(journeys) { _, _ -> false }.let { it.first.title to it.second })
    }

    @Test fun `streak counts consecutive practice days and survives an unpracticed today`() {
        val today = LocalDate.of(2026, 3, 10)
        assertEquals(0, Content.streak(emptySet(), today))
        assertEquals(3, Content.streak(setOf(today, today.minusDays(1), today.minusDays(2), today.minusDays(4)), today))
        assertEquals(2, Content.streak(setOf(today.minusDays(1), today.minusDays(2)), today))
        assertEquals(0, Content.streak(setOf(today.minusDays(2)), today))
    }

    @Test fun `journey days open one per calendar day and missed days stay open`() {
        val today = LocalDate.of(2026, 3, 10)
        val none = List(7) { false }
        assertEquals(1, Content.unlockedDays(null, today, none))
        assertEquals(1, Content.unlockedDays(today, today, none))
        assertEquals(4, Content.unlockedDays(today.minusDays(3), today, none))
        assertEquals(7, Content.unlockedDays(today.minusDays(30), today, none))
        assertEquals(1, Content.unlockedDays(today.plusDays(2), today, none))
        assertEquals(4, Content.unlockedDays(null, today, List(7) { it < 3 }))
        assertEquals(2, Content.unlockedDays(today, today, List(7) { it < 2 }))
    }

    @Test fun `suggestions follow tags and unanswered prayer text only`() {
        val entries = listOf(
            Journal("1", "Feeling anxious about tomorrow", "worry", false, 3),
            Journal("2", "My loss is lifting", "grief", true, 2),
            Journal("3", "Thankful for the job offer", "", true, 1)
        )
        assertEquals(listOf("Anxiety", "Grief"), Content.suggestionsFor(entries).map { it.title }.sorted())
        assertTrue(Content.suggestionsFor(emptyList()).isEmpty())
    }

    @Test fun `automatic prayer moments change at local time boundaries and have content`() {
        val moments = mapOf(
            "00:00" to "Bedtime", "04:59" to "Bedtime", "05:00" to "Morning",
            "11:59" to "Morning", "12:00" to "Afternoon", "19:59" to "Afternoon",
            "20:00" to "Bedtime", "23:59" to "Bedtime"
        )
        moments.forEach { (time, expected) ->
            val moment = Content.defaultMoment(LocalTime.parse(time))
            assertEquals(time, expected, moment)
            assertTrue(Content.moments.getValue(moment).isNotEmpty())
        }
    }

    @Test fun `two week window has a distinct deterministic devotional each day`() {
        val start = LocalDate.of(2026, 12, 6)
        val window = (0L..13L).map { Content.devotional(start.plusDays(it)) }
        assertEquals(14, window.toSet().size)
        assertEquals(window.first(), Content.devotional(start.plusDays(14)))
    }

    @Test fun `verse backgrounds cycle through three images on consecutive days for every moment`() {
        val start = LocalDate.of(2026, 12, 6)
        listOf("Morning", "Afternoon", "Bedtime").forEach { moment ->
            val images = (0L..5L).map { VerseHeroes.forMoment(moment, start.plusDays(it)).image }
            assertEquals(3, images.take(3).toSet().size)
            assertEquals(images.take(3), images.drop(3))
        }
    }

    @Test fun `explicit topic leads and text matches only whole words`() {
        assertEquals(listOf("Grief", "Anxiety"), Content.recommend("Grief", "I WORRY about my internship").map { it.title })
        assertTrue(Content.recommend(null, "painting and woodworking").isEmpty())
    }

    @Test fun `situation reflections rotate without repeating and expose related passages`() {
        Content.categories.forEach { topic ->
            val seen = (0..3).map { offset ->
                Content.recommend(topic, "", mapOf(topic to offset)).single()
            }
            assertEquals(4, seen.map { it.scripture }.toSet().size)
            assertEquals(4, seen.map { it.thought }.toSet().size)
            assertEquals(4, seen.map { it.prayer }.toSet().size)

            val first = seen.first()
            val related = Content.relatedPassages(first)
            assertTrue(related.size >= 4)
            assertFalse(first.scripture in related)
            assertEquals(related.size, related.toSet().size)
        }
    }

    @Test fun `guided journeys prioritize selected tradition while keeping all journeys available`() {
        val catholic = Content.journeysFor(Tradition.Catholic)
        val protestant = Content.journeysFor(Tradition.Protestant)
        val charismatic = Content.journeysFor(Tradition.Charismatic)
        assertEquals(Content.guidedJourneys.size, catholic.size)
        assertEquals(Tradition.Catholic, catholic.first().tradition)
        assertEquals(Tradition.Protestant, protestant.first().tradition)
        assertEquals(Tradition.Charismatic, charismatic.first().tradition)
        assertTrue(Content.guidedJourneys.any { it.title.startsWith("Lent:") })
        assertTrue(Content.guidedJourneys.any { it.title.startsWith("Advent:") })
        assertTrue(Content.guidedJourneys.any { it.title.startsWith("Household") })
    }

    @Test fun `faithfulness review summarizes local journal entries for a year`() {
        val march = LocalDate.of(2026, 3, 10).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val april = LocalDate.of(2026, 4, 5).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val prior = LocalDate.of(2025, 11, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val entries = listOf(
            Journal("1", "Peace for exam", "Peace, School", answered = true, updated = march),
            Journal("2", "Family health", "Family, Peace", answered = false, updated = march + 1000),
            Journal("3", "New job", "Work", answered = true, updated = april),
            Journal("4", "Old prayer", "Old", answered = true, updated = prior)
        )
        val review = Content.faithfulnessReview(entries, 2026, ZoneOffset.UTC)
        assertEquals(3, review.totalEntries)
        assertEquals(2, review.answeredCount)
        assertEquals(1, review.activeCount)
        assertEquals("Peace", review.topThemes.first().first)
        assertEquals(2, review.topThemes.first().second)
        assertEquals("March", review.busiestMonth)
        assertEquals(2, review.answeredHighlights.size)
        assertEquals(listOf(0, 0, 2, 1, 0, 0, 0, 0, 0, 0, 0, 0), review.monthlyCounts)
    }

    @Test fun `thanksgiving prompt skips first answered prayer and respects 90 day cooldown`() {
        val day = 24L * 60 * 60 * 1000
        val now = 200L * day
        assertFalse(ThanksgivingPolicy.shouldShow(1, 0L, false, now))
        assertTrue(ThanksgivingPolicy.shouldShow(2, 0L, false, now))
        assertFalse(ThanksgivingPolicy.shouldShow(3, now - 45 * day, false, now))
        assertTrue(ThanksgivingPolicy.shouldShow(3, now - 90 * day, false, now))
        assertFalse(ThanksgivingPolicy.shouldShow(5, 0L, true, now))
    }
}
