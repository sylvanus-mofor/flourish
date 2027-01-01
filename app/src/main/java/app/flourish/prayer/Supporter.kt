package app.flourish.prayer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flourish.prayer.data.BibleVersion
import app.flourish.prayer.data.Journal
import app.flourish.prayer.data.Member
import app.flourish.prayer.data.WallPost
import app.flourish.prayer.domain.Content
import app.flourish.prayer.domain.FaithfulnessReview
import app.flourish.prayer.domain.GuidedJourney
import app.flourish.prayer.domain.Reflection
import app.flourish.prayer.domain.Tradition
import kotlinx.coroutines.flow.flowOf
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

// The owner's free access is stored with an expiry far in the future (see functions/index.js).
private const val INCLUDED_ACCESS_FROM = 4_000_000_000_000L

internal suspend fun FlourishApp.isSupporter(): Boolean {
    val owner = community.uid ?: return false
    return (database.store().currentMember(owner)?.plusUntil ?: 0) > System.currentTimeMillis()
}

internal enum class SupporterSection { Journey, Suggested, Circle, Review, Mentorship }

/** The section the Supporter page should scroll to when it opens, or null to start at the top. */
internal val LocalSupporterSection = staticCompositionLocalOf<SupporterSection?> { null }

internal fun supporterStatus(plusUntil: Long): String {
    if (plusUntil >= INCLUDED_ACCESS_FROM) return "Included with your account"
    val renewal = Instant.ofEpochMilli(plusUntil).atZone(ZoneId.systemDefault()).toLocalDate()
        .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    return "Active through $renewal"
}

/** The signed-in member read from the local database (no network), or null when signed out or not yet set up. */
@Composable
internal fun rememberSignedInMember(app: FlourishApp): Member? {
    val uid = rememberCommunityUid(app.community)
    val member by remember(uid) { uid?.let { app.database.store().member(it) } ?: flowOf(null) }
        .collectAsStateWithLifecycle(null)
    return member
}

/** The signed-in member while their Supporter access is active, otherwise null. */
internal fun Member?.activeSupporter(now: Long): Member? = this?.takeIf { it.plusUntil > now }

internal data class JourneyNext(val journey: GuidedJourney, val day: Int, val finished: Int, val daysUntilOpen: Int = 0) {
    val complete get() = finished == journey.steps.size
    val locked get() = daysUntilOpen > 0
}

/** Polite message for a journey day that has not opened yet, given how many days away it is. */
internal fun dayOpensText(day: Int, daysAway: Int) =
    "Day ${day + 1} opens " + if (daysAway == 1) "tomorrow" else "in $daysAway days"

internal fun FlourishApp.nextJourney(uid: String, tradition: Tradition): JourneyNext {
    val prefs = getSharedPreferences("plans", 0)
    fun done(title: String, day: Int) = prefs.getBoolean("$uid:$title:$day", false)
    val (journey, day) = Content.nextStep(Content.journeysFor(tradition)) { title, index -> done(title, index) }
    val doneDays = journey.steps.indices.map { done(journey.title, it) }
    val start = prefs.getString("$uid:${journey.title}:start", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val finished = doneDays.count { it }
    val daysUntilOpen = if (finished == doneDays.size) 0 else
        (day - Content.unlockedDays(start, LocalDate.now(), doneDays) + 1).coerceAtLeast(0)
    return JourneyNext(journey, day, finished, daysUntilOpen)
}

@Composable
internal fun ContinueJourneyCard(app: FlourishApp, member: Member, tradition: Tradition, onOpen: () -> Unit) {
    val next = remember(member.uid, tradition) { app.nextJourney(member.uid, tradition) }
    Panel(if (next.locked) "See your journey" else "Continue your journey") {
        Text(next.journey.title, style = MaterialTheme.typography.titleMedium)
        Text(
            when {
                next.complete -> "Journey complete. Well done."
                next.locked -> dayOpensText(next.day, next.daysUntilOpen) + "."
                else -> "Day ${next.day + 1}: ${next.journey.steps[next.day].title}"
            },
            color = FlourishTokens.TextSecondary
        )
        ProgressBar(next.finished / next.journey.steps.size.coerceAtLeast(1).toFloat())
        Action(
            when {
                next.complete -> "Review journey"
                next.locked -> "View journey"
                next.finished == 0 -> "Begin"
                else -> "Continue"
            },
            icon = Icons.Filled.PlayArrow,
            click = onOpen
        )
    }
}

@Composable
internal fun SupporterHub(app: FlourishApp, member: Member, tradition: Tradition, open: (SupporterSection?) -> Unit) {
    val next = remember(member.uid, tradition) { app.nextJourney(member.uid, tradition) }
    RowGroup {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = FlourishTokens.Spacing.Medium, vertical = FlourishTokens.Spacing.Small),
            horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(CrownIcon, null, Modifier.size(FlourishTokens.IconSize.Medium), tint = FlourishTokens.Secondary)
            Column {
                Text(
                    "Your Supporter benefits", Modifier.semantics { heading() },
                    color = FlourishTokens.Primary, style = MaterialTheme.typography.titleMedium
                )
                Text(supporterStatus(member.plusUntil), color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodyMedium)
            }
        }
        IconRow(
            Icons.Filled.Explore, "Guided journeys",
            when {
                next.complete -> "${next.journey.title} complete"
                next.locked -> "See ${next.journey.title}, ${dayOpensText(next.day, next.daysUntilOpen).replaceFirstChar { it.lowercase() }}"
                next.finished == 0 -> "Begin ${next.journey.title}"
                else -> "Continue ${next.journey.title}, day ${next.day + 1}"
            },
            gold = true
        ) { open(SupporterSection.Journey) }
        IconRow(Icons.Filled.Lightbulb, "Suggested for you", "Reflections from your journal themes", gold = true) { open(SupporterSection.Suggested) }
        IconRow(Icons.Filled.Group, "Prayer circle", "See who prayed for your requests", gold = true) { open(SupporterSection.Circle) }
        IconRow(Icons.Filled.Insights, "Faithfulness Review", "Look back on your year in prayer", gold = true) { open(SupporterSection.Review) }
        IconRow(Icons.Filled.Handshake, "Spiritual mentorship", "Request a verified mentor", gold = true) { open(SupporterSection.Mentorship) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SupporterBenefits(tradition: Tradition) {
    val journeys = Content.guidedJourneys
    val days = journeys.sumOf { it.steps.size }
    Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)) {
        BenefitRow(
            Icons.Filled.Explore, "Guided journeys",
            "${journeys.size} seasonal and tradition-aware journeys with $days daily reflections, ordered for your prayer preference."
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
                verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
            ) {
                Content.journeysFor(tradition).take(3).forEach { journey ->
                    Surface(shape = CircleShape, color = FlourishTokens.PrimaryTint) {
                        Text(
                            "${journey.title} · ${journey.steps.size} days",
                            Modifier.padding(horizontal = FlourishTokens.Spacing.Medium, vertical = FlourishTokens.Spacing.XSmall),
                            color = FlourishTokens.Primary,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
        BenefitRow(
            Icons.Filled.Lightbulb, "Suggested for you",
            "Reflections picked from the themes in your own journal. The matching happens on your device."
        )
        BenefitRow(
            Icons.Filled.Insights, "Faithfulness Review",
            "Look back on your year in prayer: themes, monthly rhythm, streaks, journeys, community impact and answered prayers."
        ) { ExamplePreview { MonthlyBars(listOf(2, 3, 2, 5, 4, 6, 3, 4, 7, 5, 4, 6)) } }
        BenefitRow(
            Icons.Filled.Group, "Prayer circle",
            "See who prayed, with their photos, on the wall and on every request of your own."
        ) {
            ExamplePreview {
                AvatarStack(listOf(AvatarPerson("Grace M"), AvatarPerson("David K"), AvatarPerson("Ruth A")), 3)
            }
        }
        BenefitRow(
            Icons.Filled.Widgets, "Widgets your way",
            "Calligraphy widget fonts and extra widget themes."
        )
        BenefitRow(
            Icons.Filled.AddAPhoto, "Your own photo",
            "Upload a profile photo so friends recognize you on the wall."
        )
        BenefitRow(
            Icons.Filled.Handshake, "Spiritual mentorship",
            "Request a match with a verified mentor for one-to-one encouragement."
        )
    }
}

@Composable
private fun ExamplePreview(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(FlourishTokens.Radius.Small), color = FlourishTokens.SurfacePage) {
        Column(Modifier.fillMaxWidth().padding(FlourishTokens.Spacing.Small), verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
            Text("Example", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
            content()
        }
    }
}

@Composable
private fun BenefitRow(icon: ImageVector, title: String, body: String, preview: (@Composable () -> Unit)? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)) {
        Box(
            Modifier.size(FlourishTokens.IconSize.Large).clip(CircleShape).background(FlourishTokens.SecondaryTint),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(FlourishTokens.IconSize.Small), tint = FlourishTokens.Secondary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodyMedium)
            preview?.invoke()
        }
    }
}

@Composable
internal fun SupporterPitch(tradition: Tradition) {
    Panel("Go deeper with Flourish Supporter") {
        Text("Prayer, Scripture, your private journal and the prayer wall stay free for everyone, with no annoying ads. Supporters make that possible and unlock:")
        SupporterBenefits(tradition)
    }
}

@Composable
private fun StatTile(count: Int, label: String, modifier: Modifier = Modifier, gold: Boolean = false) {
    Surface(modifier, shape = RoundedCornerShape(FlourishTokens.Radius.Small), color = FlourishTokens.SurfacePage) {
        Column(Modifier.padding(FlourishTokens.Spacing.Small), verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
            CompositionLocalProvider(LocalContentColor provides if (gold) FlourishTokens.Secondary else FlourishTokens.Primary) {
                ProvideTextStyle(MaterialTheme.typography.titleLarge) { RollingCount(count) }
            }
            Text(label, color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun SupporterWelcome(member: Member, streak: Int, daysDone: Int, prayersReceived: Int) {
    Panel("Flourish Supporter") {
        Row(
            horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PrayerAvatar(member.alias, member.photo)
            Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                Text("Welcome back, ${member.alias.substringBefore(' ')}", style = MaterialTheme.typography.titleMedium)
                Text(supporterStatus(member.plusUntil), color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
            StatTile(streak, "Day streak", Modifier.weight(1f), gold = true)
            StatTile(daysDone, "Days done", Modifier.weight(1f))
            StatTile(prayersReceived, "Prayers received", Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JourneyPanel(
    journey: GuidedJourney,
    tradition: Tradition,
    day: Int,
    done: List<Boolean>,
    onDay: (Int) -> Unit,
    onToggle: (Boolean) -> Unit
) {
    val finished = done.count { it }
    Panel("Your guided journey") {
        Text(journey.title, style = MaterialTheme.typography.titleMedium)
        Text(journey.subtitle, color = FlourishTokens.TextSecondary)
        if (tradition != Tradition.Shared && journey.tradition == tradition) {
            Text("Matched to your ${tradition.title} preference", color = FlourishTokens.Secondary, style = MaterialTheme.typography.labelLarge)
        }
        ProgressBar(finished / done.size.coerceAtLeast(1).toFloat())
        Text(
            if (finished == done.size) "Journey complete. Well done." else "$finished of ${done.size} days complete",
            color = if (finished == done.size) FlourishTokens.Secondary else FlourishTokens.TextSecondary,
            style = MaterialTheme.typography.bodyMedium
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
            done.forEachIndexed { index, complete -> DayChip(index, complete, index == day) { onDay(index) } }
        }
        val dayDone = done.getOrElse(day) { false }
        Check(if (dayDone) "Mark day ${day + 1} incomplete" else "Mark day ${day + 1} complete", dayDone, success = true, set = onToggle)
    }
}

@Composable
internal fun ProgressBar(fraction: Float) {
    LinearProgressIndicator(
        progress = { fraction },
        modifier = Modifier.fillMaxWidth().height(FlourishTokens.Spacing.Small).clip(CircleShape),
        color = FlourishTokens.Primary,
        trackColor = FlourishTokens.PrimaryIndicator,
        gapSize = 0.dp,
        drawStopIndicator = {}
    )
}

@Composable
private fun DayChip(index: Int, complete: Boolean, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val primary = FlourishTokens.Primary
    Box(
        Modifier.minimumInteractiveComponentSize().then(pressScale(interaction)).clickable(
            interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick
        ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(FlourishTokens.IconSize.Large).clip(CircleShape)
                .background(if (complete) FlourishTokens.PrimaryTint else FlourishTokens.SurfacePage)
                .then(if (selected) Modifier.border(2.dp, primary, CircleShape) else Modifier.buttonBorder(CircleShape))
                .clearAndSetSemantics {
                    contentDescription = "Day ${index + 1}" + if (complete) ", complete" else ""
                },
            contentAlignment = Alignment.Center
        ) {
            if (complete) Icon(Icons.Filled.Check, null, Modifier.size(FlourishTokens.IconSize.Small), tint = primary)
            else Text("${index + 1}", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun JourneyList(
    journeys: List<GuidedJourney>,
    doneCounts: List<Int>,
    selected: String,
    onSelect: (GuidedJourney) -> Unit
) {
    Panel("All journeys") {
        journeys.forEachIndexed { index, journey ->
            val interaction = remember { MutableInteractionSource() }
            val isSelected = journey.title == selected
            Surface(
                onClick = { onSelect(journey) },
                modifier = pressScale(interaction),
                shape = RoundedCornerShape(FlourishTokens.Radius.Small),
                color = if (isSelected) FlourishTokens.PrimaryTint else FlourishTokens.SurfacePage,
                border = if (isSelected) BorderStroke(1.dp, FlourishTokens.Primary) else null,
                interactionSource = interaction
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(FlourishTokens.Spacing.Medium),
                    horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                        Text(journey.title, style = MaterialTheme.typography.titleMedium)
                        Text(journey.subtitle, color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            when {
                                doneCounts[index] == journey.steps.size -> "Complete"
                                doneCounts[index] == 0 -> "${journey.steps.size} days"
                                else -> "${doneCounts[index]} of ${journey.steps.size} days"
                            },
                            color = if (doneCounts[index] == journey.steps.size) FlourishTokens.Secondary else FlourishTokens.Primary,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    if (doneCounts[index] == journey.steps.size) {
                        Icon(Icons.Filled.CheckCircle, null, Modifier.size(FlourishTokens.IconSize.Medium), tint = FlourishTokens.Secondary)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SuggestedForYou(
    app: FlourishApp,
    entries: List<Journal>,
    bibleVersion: BibleVersion,
    run: RunAction
) {
    val suggestions = remember(entries) { Content.suggestionsFor(entries) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    if (suggestions.isEmpty()) {
        Panel("Suggested for you") {
            Text(
                "Tag your journal entries, for example work, grief or healing. Flourish then picks reflections to match, privately on your device.",
                color = FlourishTokens.TextSecondary
            )
        }
        return
    }
    val reflection: Reflection = suggestions[index.coerceIn(0, suggestions.lastIndex)]
    Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
        Text("Suggested for you", Modifier.padding(horizontal = FlourishTokens.Spacing.Small), color = FlourishTokens.Primary, style = MaterialTheme.typography.titleMedium)
        Text(
            "Chosen from your journal tags and unanswered prayers. Nothing leaves this device.",
            Modifier.padding(horizontal = FlourishTokens.Spacing.Small),
            color = FlourishTokens.TextSecondary,
            style = MaterialTheme.typography.bodyMedium
        )
        ReflectionCard(
            app = app,
            reflection = reflection,
            bibleVersion = bibleVersion,
            run = run,
            relatedPassages = Content.relatedPassages(reflection),
            onAnotherReflection = if (suggestions.size > 1) ({ index = (index + 1) % suggestions.size }) else null
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FaithfulnessPanel(
    review: FaithfulnessReview,
    years: List<Int>,
    selectedYear: Int,
    onYear: (Int) -> Unit
) {
    Panel("Faithfulness Review") {
        Text("Private to this device. Computed from your local prayer journal.", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
        if (years.size > 1) Picker("Year $selectedYear", years, { it.toString() }, onYear)
        Text(review.reflectionPrompt)
        Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
            StatTile(review.totalEntries, "Prayers", Modifier.weight(1f))
            StatTile(review.answeredCount, "Answered", Modifier.weight(1f), gold = true)
            StatTile(review.activeCount, "Still praying", Modifier.weight(1f))
        }
        if (review.totalEntries > 0) {
            Text("Your rhythm in $selectedYear", style = MaterialTheme.typography.labelLarge)
            MonthlyBars(review.monthlyCounts)
        }
        if (review.daysPracticed > 0) {
            Text("Consistency in $selectedYear", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                StatTile(review.daysPracticed, "Days practiced", Modifier.weight(1f))
                StatTile(review.longestStreak, "Longest streak", Modifier.weight(1f))
                review.currentStreak?.let { StatTile(it, "Current streak", Modifier.weight(1f), gold = true) }
            }
        }
        if (review.journeyDaysDone > 0) {
            Text("Guided journeys, all time", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                StatTile(review.journeysFinished, "Journeys finished", Modifier.weight(1f), gold = true)
                StatTile(review.journeyDaysDone, "Days completed", Modifier.weight(1f))
            }
        }
        if (review.requestsShared + review.testimoniesShared > 0) {
            Text("Community in $selectedYear", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                StatTile(review.requestsShared, "Requests shared", Modifier.weight(1f))
                StatTile(review.prayersReceived, "Prayers received", Modifier.weight(1f), gold = true)
                StatTile(review.testimoniesShared, "Testimonies", Modifier.weight(1f))
            }
        }
        if (review.topThemes.isNotEmpty()) {
            Text("Themes you return to", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
                verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
            ) {
                review.topThemes.forEach { (theme, count) ->
                    Surface(shape = CircleShape, color = FlourishTokens.PrimaryTint) {
                        Text(
                            "$theme  $count",
                            Modifier.padding(horizontal = FlourishTokens.Spacing.Medium, vertical = FlourishTokens.Spacing.XSmall),
                            color = FlourishTokens.Primary,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
        if (review.answeredHighlights.isNotEmpty()) {
            Text("Answered prayers", style = MaterialTheme.typography.labelLarge)
            review.answeredHighlights.forEach { entry ->
                Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                    Icon(Icons.Filled.CheckCircle, null, Modifier.size(FlourishTokens.IconSize.Small), tint = FlourishTokens.Secondary)
                    Text(entry.body, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun MonthlyBars(counts: List<Int>) {
    val max = counts.maxOrNull()?.coerceAtLeast(1) ?: 1
    val busiest = counts.indices.maxByOrNull { counts[it] }?.takeIf { counts[it] > 0 }
    val summary = counts.indices.joinToString(", ") {
        "${Month.of(it + 1).getDisplayName(TextStyle.FULL, Locale.getDefault())} ${counts[it]}"
    }
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Prayers by month: $summary" },
        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)
    ) {
        counts.forEachIndexed { index, count ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                Box(Modifier.fillMaxWidth().height(FlourishTokens.Spacing.Large + FlourishTokens.Spacing.Large), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier.fillMaxWidth()
                            .height(if (count == 0) FlourishTokens.Spacing.XSmall else (FlourishTokens.Spacing.Large + FlourishTokens.Spacing.Large) * (count / max.toFloat()))
                            .clip(RoundedCornerShape(FlourishTokens.Spacing.XSmall))
                            .background(
                                when {
                                    count == 0 -> FlourishTokens.PrimaryTint
                                    index == busiest -> FlourishTokens.Secondary
                                    else -> FlourishTokens.Primary
                                }
                            )
                    )
                }
                Text(
                    Month.of(index + 1).getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    color = FlourishTokens.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
internal fun PrayerCirclePanel(
    posts: List<WallPost>,
    testimonies: List<WallPost>,
    people: Map<String, List<AvatarPerson>>,
    onOpen: (String) -> Unit
) {
    val total = posts.sumOf { it.prayerCount }
    Panel("Prayer circle") {
        if (posts.isEmpty() && testimonies.isEmpty()) {
            Text(
                "Share a request on the Wall. Once it is published and others pray, you will see who prayed for you here.",
                color = FlourishTokens.TextSecondary
            )
            return@Panel
        }
        if (posts.isEmpty()) {
            Text("You have not shared a prayer request yet. Share one on the Wall and you will see who prayed for you here.", color = FlourishTokens.TextSecondary)
        } else {
            Text(
                if (total == 0) "No one has prayed for your requests yet. They are still held in the circle."
                else "$total ${if (total == 1) "prayer" else "prayers"} across ${posts.size} ${if (posts.size == 1) "request" else "requests"}.",
                color = FlourishTokens.TextSecondary
            )
            val names = posts.flatMap { people[it.id].orEmpty() }.map { it.name }.distinct().take(3)
            if (names.isNotEmpty()) {
                Text("Including ${names.joinToString(", ")}.", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodyMedium)
            }
            posts.take(5).forEach { post ->
                Surface(shape = RoundedCornerShape(FlourishTokens.Radius.Small), color = FlourishTokens.SurfacePage) {
                    Column(Modifier.fillMaxWidth().padding(FlourishTokens.Spacing.Small), verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                        Text(post.text, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = FlourishTokens.Spacing.Small))
                        PrayerCount(post.prayerCount, people[post.id].orEmpty(), { onOpen(post.id) }.takeIf { post.prayerCount > 0 })
                    }
                }
            }
        }
        if (testimonies.isNotEmpty()) {
            Text("Your testimonies", style = MaterialTheme.typography.labelLarge)
            testimonies.take(5).forEach { post ->
                Surface(shape = RoundedCornerShape(FlourishTokens.Radius.Small), color = FlourishTokens.SurfacePage) {
                    Column(Modifier.fillMaxWidth().padding(FlourishTokens.Spacing.Small), verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                        Text(post.text, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = FlourishTokens.Spacing.Small))
                        Row(
                            Modifier.padding(horizontal = FlourishTokens.Spacing.Small),
                            horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.ThumbUp, null, Modifier.size(FlourishTokens.IconSize.Small), tint = FlourishTokens.Secondary)
                            Text(
                                "${post.likeCount} ${if (post.likeCount == 1) "like" else "likes"} and ${post.commentCount} ${if (post.commentCount == 1) "comment" else "comments"}",
                                color = FlourishTokens.TextSecondary,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }
}
