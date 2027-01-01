package app.flourish.prayer

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flourish.prayer.AppAlertDialog as AlertDialog
import app.flourish.prayer.PressTextButton as TextButton
import app.flourish.prayer.data.*
import kotlinx.coroutines.flow.flowOf

/** Notices whose id starts with this prefix are replies to feedback. The prayer wall does not show them. */
internal const val FEEDBACK_NOTICE_PREFIX = "feedback-"

private const val FEEDBACK_MIN = 10
private const val FEEDBACK_MAX = 1000
private const val REPLY_MIN = 2

/**
 * Feedback and rating rows for the end of More. Rating opens the Play listing for everyone. Sending feedback needs a verified
 * account so a reply can reach the sender, and the owner also gets the inbox.
 */
@Composable
internal fun FeedbackSection(
    app: FlourishApp,
    member: Member?,
    run: RunAction,
    notify: suspend (String) -> Unit,
    signIn: () -> Unit
) {
    val community = app.community
    val uid = rememberCommunityUid(community)
    val context = LocalContext.current
    val replies by remember(uid) { uid?.let { app.database.store().notices(it) } ?: flowOf(emptyList()) }
        .collectAsStateWithLifecycle(emptyList())
    var composing by remember { mutableStateOf(false) }
    var inbox by remember { mutableStateOf(false) }
    LaunchedEffect(uid) { uid?.let(community::scheduleIfStale) }

    replies.filter { it.id.startsWith(FEEDBACK_NOTICE_PREFIX) }.forEach { reply ->
        Panel("Reply from Flourish") {
            Text(reply.message, color = FlourishTokens.TextSecondary)
            TextButton({ run { community.dismissNotice(reply.id) } }) { ActionLabel("Dismiss", Icons.Filled.Close) }
        }
    }
    RowGroup {
        if (community.enabled) {
            IconRow(
                Icons.Filled.Feedback, "Send feedback",
                if (uid == null) "Sign in so we can reply to you" else "Share an idea or report a problem"
            ) { if (uid == null) signIn() else composing = true }
            if (member?.appOwner == true) IconRow(Icons.Filled.Inbox, "Feedback inbox", "Read and reply to feedback") { inbox = true }
        }
        IconRow(Icons.Filled.Star, "Rate Flourish", "Leave a review on Google Play") {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(STORE_LINK)))
            } catch (_: ActivityNotFoundException) {
                run { notify("Google Play is not available on this device.") }
            }
        }
    }
    if (composing) FeedbackDialog(community, run, notify) { composing = false }
    if (inbox) FeedbackInbox(community, run, notify) { inbox = false }
}

@Composable
private fun FeedbackDialog(community: Community, run: RunAction, notify: suspend (String) -> Unit, close: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = close, title = { Text("Send feedback") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
            Text(
                "This goes privately to the Flourish team. If we reply, you will see it here in More.",
                color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodyMedium
            )
            Field(
                text, { text = it }, "Your feedback", FEEDBACK_MAX, 4,
                error = if (tried && text.trim().length < FEEDBACK_MIN) "Write at least $FEEDBACK_MIN characters." else null
            )
        }
    }, confirmButton = {
        Action("Send", enabled = !busy, icon = Icons.AutoMirrored.Filled.Send) {
            if (text.trim().length < FEEDBACK_MIN) { tried = true; return@Action }
            run {
                busy = true
                try {
                    community.sendFeedback(text.trim())
                    close()
                    notify("Thank you. Your feedback was sent.")
                } finally {
                    busy = false
                }
            }
        }
    }, dismissButton = { TextButton(close) { ActionLabel("Cancel", Icons.Filled.Close) } })
}

@Composable
private fun FeedbackInbox(community: Community, run: RunAction, notify: suspend (String) -> Unit, close: () -> Unit) {
    var rows by remember { mutableStateOf<List<Map<*, *>>?>(null) }
    var replying by rememberSaveable { mutableStateOf<String?>(null) }
    var reply by rememberSaveable { mutableStateOf("") }
    val queue = remember { ServerQueue() }
    val now = remember { System.currentTimeMillis() }
    LaunchedEffect(Unit) { run { rows = community.feedbackInbox() } }
    // The item leaves the inbox at once and returns, with the draft reply, if the server refuses.
    fun answer(id: String, text: String?, message: String) {
        val before = rows ?: return
        rows = before.filterNot { it.string("id") == id }
        replying = null
        reply = ""
        run {
            queue.submit(
                send = { community.answerFeedback(id, text) },
                reload = { community.feedbackInbox() },
                onSynced = { rows = it },
                onFailed = {
                    rows = it ?: before
                    if (text != null) { replying = id; reply = text }
                }
            )
            notify(message)
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Feedback inbox") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
            ) {
                val listing = rows
                when {
                    listing == null -> Text("Loading feedback…", color = FlourishTokens.TextSecondary)
                    listing.isEmpty() -> Text("No feedback waiting for a reply.", color = FlourishTokens.TextSecondary)
                    else -> listing.forEachIndexed { index, row ->
                        if (index > 0) HairlineDivider()
                        val id = row.string("id")
                        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                            Text("${row.string("name")} · ${formatPostTime(row.number("created"), now)}", style = MaterialTheme.typography.labelLarge)
                            Text(row.string("text"), style = MaterialTheme.typography.bodyMedium)
                            if (replying == id) {
                                Field(reply, { reply = it }, "Your reply", FEEDBACK_MAX, 3)
                                Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                                    TextButton({ answer(id, reply.trim(), "Reply sent.") }, enabled = reply.trim().length >= REPLY_MIN) {
                                        ActionLabel("Send reply", Icons.AutoMirrored.Filled.Send)
                                    }
                                    TextButton({ replying = null; reply = "" }) { ActionLabel("Cancel", Icons.Filled.Close) }
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                                    TextButton({ replying = id; reply = "" }) { ActionLabel("Reply", Icons.AutoMirrored.Filled.Send) }
                                    TextButton({ answer(id, null, "Feedback dismissed.") }) {
                                        ActionLabel("Dismiss", Icons.Filled.Close, color = FlourishTokens.Danger)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { ActionLabel("Close", Icons.Filled.Close) } }
    )
}
