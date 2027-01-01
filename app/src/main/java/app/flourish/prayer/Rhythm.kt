package app.flourish.prayer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import app.flourish.prayer.data.BibleVersion
import app.flourish.prayer.data.Verse
import app.flourish.prayer.domain.Content

/** Quiet streak marker. Hidden at zero so a missed day never shows a failure. */
@Composable
internal fun StreakChip(days: Int) {
    Surface(
        Modifier.clearAndSetSemantics { contentDescription = "$days day streak" },
        shape = CircleShape,
        color = FlourishTokens.SecondaryTint
    ) {
        Row(
            Modifier.padding(horizontal = FlourishTokens.Spacing.Medium, vertical = FlourishTokens.Spacing.XSmall),
            horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val color = LocalFlourishPalette.current.secondaryText
            Icon(Icons.Filled.LocalFireDepartment, null, Modifier.size(FlourishTokens.IconSize.Small), tint = FlourishTokens.Secondary)
            CompositionLocalProvider(LocalContentColor provides color) {
                ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                    RollingCount(days)
                    Text(if (days == 1) " day" else " days")
                }
            }
        }
    }
}

@Composable
internal fun MilestoneDialog(app: FlourishApp, days: Int, bibleVersion: BibleVersion, run: RunAction, close: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var verses by remember(days, bibleVersion) { mutableStateOf(emptyList<Verse>()) }
    LaunchedEffect(days, bibleVersion) {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        run { verses = app.scripture.read(Content.milestoneVerse(days), bibleVersion) }
    }
    AppAlertDialog(
        onDismissRequest = close,
        title = {
            Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LocalFireDepartment, null, Modifier.size(FlourishTokens.IconSize.Medium), tint = FlourishTokens.Secondary)
                Text("$days days with God")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)) {
                Text("You have spent time with God $days days in a row. Rest when you need to. Grace is always there.")
                if (verses.isNotEmpty()) Surface(shape = RoundedCornerShape(FlourishTokens.Radius.Medium), color = FlourishTokens.SecondaryTint) {
                    Column(Modifier.fillMaxWidth().padding(FlourishTokens.Spacing.Medium), verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                        Text(verses.joinToString(" ") { it.text })
                        Text(passageReference(verses), color = LocalFlourishPalette.current.secondaryText, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        },
        confirmButton = { Action("Done", click = close) },
        dismissButton = {
            PressTextButton({
                val verse = if (verses.isEmpty()) "" else
                    "\n\n${passageReference(verses)} (${verses.first().version.abbreviation})\n${verses.joinToString(" ") { it.text }}"
                sendShare(context, "$days days of prayer and Scripture with Flourish.$verse\n\n$STORE_LINK")
            }) { ActionLabel("Share", Icons.Filled.Share) }
        }
    )
}

@Composable
internal fun MonthRecap(month: String, days: Int, longest: Int, openReview: () -> Unit, dismiss: () -> Unit) {
    Panel("Your $month") {
        Text(
            "You spent time with God on $days ${if (days == 1) "day" else "days"} in $month." +
                if (longest > 1) " Your longest run was $longest days." else ""
        )
        Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
            PressTextButton(openReview) { ActionLabel("See your year in prayer", Icons.Filled.Insights) }
            PressTextButton(dismiss) { ActionLabel("Close", Icons.Filled.Close) }
        }
    }
}

@Composable
internal fun PrayedForYou(total: Int, fresh: Int) {
    Panel("You are being prayed for") {
        Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Favorite, null, Modifier.size(FlourishTokens.IconSize.Small), tint = FlourishTokens.Secondary)
            ProvideTextStyle(MaterialTheme.typography.titleLarge) { RollingCount(total) }
            Text(if (total == 1) "prayer offered for your requests" else "prayers offered for your requests", color = FlourishTokens.TextSecondary)
        }
        if (fresh > 0) Text("+$fresh since your last visit", color = LocalFlourishPalette.current.secondaryText, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun ChapterProgress(book: String, read: Int, chapters: Int, booksBegun: Int, books: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
        ProgressBar(read / chapters.coerceAtLeast(1).toFloat())
        Text(
            "$book: $read of $chapters chapters read. $booksBegun of $books books begun.",
            color = FlourishTokens.TextSecondary,
            style = MaterialTheme.typography.bodySmall
        )
    }
}
