package app.flourish.prayer

import app.flourish.prayer.data.Journal
import app.flourish.prayer.data.WallPost
import app.flourish.prayer.domain.Content
import app.flourish.prayer.domain.DailyDevotionals
import app.flourish.prayer.domain.Streak
import app.flourish.prayer.domain.ThanksgivingPolicy
import app.flourish.prayer.domain.Tradition
import java.io.File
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
        assertEquals(3, Content.streak(setOf(today, today.minusDays(1), today.minusDays(2), today.minusDays(5)), today))
        assertEquals(2, Content.streak(setOf(today.minusDays(1), today.minusDays(2)), today))
        assertEquals(0, Content.streak(setOf(today.minusDays(3)), today))
    }

    @Test fun `one missed day per week is forgiven without counting as practice`() {
        val today = LocalDate.of(2026, 3, 15)
        val gap = setOf(today, today.minusDays(2), today.minusDays(3))
        assertEquals(Streak(3), Content.streakState(gap, today))
        val twoGapsInOneWeek = setOf(today, today.minusDays(2), today.minusDays(4))
        assertEquals(Streak(2), Content.streakState(twoGapsInOneWeek, today))
        val missedYesterday = setOf(today.minusDays(2), today.minusDays(3))
        assertEquals(Streak(2, restDay = true), Content.streakState(missedYesterday, today))
        assertEquals(Streak(3), Content.streakState(missedYesterday + today, today))
        assertEquals(0, Content.streak(setOf(today.minusDays(2)), today.plusDays(1)))
        assertEquals(3, Content.longestStreak(gap))
        assertEquals(2, Content.longestStreak(twoGapsInOneWeek))
    }

    @Test fun `milestones are celebrated once and only for the highest one reached`() {
        assertNull(Content.milestoneReached(6, 0))
        assertEquals(7, Content.milestoneReached(7, 0))
        assertNull(Content.milestoneReached(8, 7))
        assertEquals(30, Content.milestoneReached(31, 7))
        assertEquals(30, Content.milestoneReached(45, 0))
        assertEquals(100, Content.milestoneReached(100, 30))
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

    @Test fun `every moment has a two week pool per tradition that rotates daily without repeats`() {
        val start = LocalDate.of(2026, 12, 6)
        assertEquals(listOf("Morning", "Afternoon", "Before meals", "After meals", "Bedtime"), Content.moments.keys.toList())
        Content.moments.forEach { (moment, pools) ->
            assertEquals(Tradition.entries.toSet(), pools.keys)
            pools.forEach { (tradition, pool) ->
                assertEquals("$moment $tradition", 14, pool.size)
                assertEquals("$moment $tradition titles", 14, pool.map { it.title }.toSet().size)
                assertEquals("$moment $tradition texts", 14, pool.map { it.text }.toSet().size)
                val window = (0L..13L).map { Content.prayer(moment, tradition, start.plusDays(it)) }
                assertEquals(pool.toSet(), window.toSet())
                assertEquals(window.first(), Content.prayer(moment, tradition, start.plusDays(14)))
            }
        }
    }

    @Test fun `daily devotionals give every calendar date its own passage and a prayer for each tradition`() {
        val devotionals = DailyDevotionals.parse(File("src/main/assets/devotionals.json").readText())
        assertEquals(366, devotionals.size)
        val leapYear = LocalDate.of(2024, 1, 1)
        val year = (0L..365L).map { devotionals[leapYear.plusDays(it)] }
        assertEquals(366, year.map { it.scripture }.toSet().size)
        assertEquals(366, year.map { it.title }.toSet().size)
        year.forEach { devotional ->
            assertEquals(devotional.title, Tradition.entries.toSet(), devotional.prayers.keys)
            assertEquals(devotional.title, 4, devotional.prayers.values.toSet().size)
        }
        assertEquals(devotionals[LocalDate.of(2024, 12, 25)], devotionals[LocalDate.of(2027, 12, 25)])
    }

    @Test fun `prayer content follows the house style`() {
        Content.moments.values.flatMap { it.values }.flatten().forEach { prayer ->
            val text = prayer.title + " " + prayer.text
            assertTrue(text, '\u2014' !in text && '\u2013' !in text)
            assertTrue(text, prayer.text.trimEnd().endsWith("amen.", ignoreCase = true))
            assertTrue(text, prayer.text.split(" ").size >= 40)
        }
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

    @Test fun `situation text matches word forms phrases and accents with longer matches first`() {
        fun topics(text: String) = Content.recommend(null, text).map { it.title }
        assertEquals(listOf("Anxiety"), topics("I have been worried and can't sleep"))
        assertEquals(listOf("Finances"), topics("We are struggling with debts and bills"))
        assertEquals(listOf("Wedding", "Marriage"), topics("My fiancé and I are getting married"))
        assertEquals(listOf("Job search", "Work stress"), topics("I lost my job"))
        assertEquals(listOf("Grief"), topics("I feel hopeless since the funeral"))
        assertEquals(listOf("Healing"), topics("Waiting on my diagnosis after surgery"))
        assertEquals(listOf("Grief"), topics("We had a breakup"))
        assertEquals(listOf("Temptation", "Healing"), topics("I struggle with a porn addiction"))
        assertTrue(Content.needsCrisisSupport("Some days I just want to die"))
        assertTrue(Content.needsCrisisSupport("thinking about Suicide"))
        assertFalse(Content.needsCrisisSupport("I need a prayer for my exam"))
        assertTrue(Content.recommend(null, "houseplants and gardening").isEmpty())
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

    @Test fun `review dates entries by creation and adds consistency journey and community figures`() {
        val zone = ZoneOffset.UTC
        fun millis(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val entries = listOf(Journal("1", "Old prayer edited later", "", false, updated = millis(LocalDate.of(2026, 2, 1)), created = millis(LocalDate.of(2025, 12, 20))))
        val today = LocalDate.of(2026, 3, 10)
        val practiced = setOf(today, today.minusDays(1), today.minusDays(5), today.minusDays(6), today.minusDays(7), LocalDate.of(2025, 12, 31))
        fun post(kind: String, status: String = "Published", mine: Boolean = true, created: LocalDate = today) =
            WallPost("o", kind + created + status + mine, "me", "text", millis(created), status, mine, prayerCount = 4, kind = kind)
        val wall = listOf(post("prayer"), post("testimony"), post("prayer", status = "Pending"), post("prayer", mine = false), post("prayer", created = LocalDate.of(2025, 5, 1)))
        val review = Content.faithfulnessReview(
            entries, 2026, zone, practiced, listOf(listOf(true, true), listOf(true, false), emptyList()), wall, today
        )
        assertEquals(0, review.totalEntries)
        assertEquals(1, Content.faithfulnessReview(entries, 2025, zone).totalEntries)
        assertEquals(5, review.daysPracticed)
        assertEquals(3, review.longestStreak)
        assertEquals(2, review.currentStreak)
        assertNull(Content.faithfulnessReview(entries, 2025, zone, practiced, today = today).currentStreak)
        assertEquals(1, review.journeysFinished)
        assertEquals(3, review.journeyDaysDone)
        assertEquals(1, review.requestsShared)
        assertEquals(4, review.prayersReceived)
        assertEquals(1, review.testimoniesShared)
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
