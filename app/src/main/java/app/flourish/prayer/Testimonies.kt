package app.flourish.prayer

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flourish.prayer.AppAlertDialog as AlertDialog
import app.flourish.prayer.PressTextButton as TextButton
import app.flourish.prayer.data.*

internal const val PRAYERS_SECTION = "Prayers"
internal const val TESTIMONIES_SECTION = "Testimonies"

@Composable
internal fun WallSwitch(selected: String, select: (String) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val options = listOf(PRAYERS_SECTION, TESTIMONIES_SECTION)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            val interaction = remember { MutableInteractionSource() }
            SegmentedButton(
                selected = option == selected,
                onClick = {
                    if (option != selected) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    select(option)
                },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                modifier = pressScale(interaction),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = FlourishTokens.PrimaryTint,
                    activeContentColor = FlourishTokens.Primary,
                    activeBorderColor = FlourishTokens.Primary,
                    inactiveContainerColor = FlourishTokens.SurfaceGroup,
                    inactiveContentColor = FlourishTokens.TextSecondary,
                    inactiveBorderColor = FlourishTokens.BorderInput
                ),
                interactionSource = interaction,
                label = { Text(option, style = MaterialTheme.typography.labelLarge) }
            )
        }
    }
}

@Composable
private fun LikeButton(liked: Boolean, count: Int, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val reduced = LocalReduceMotion.current
    val pop = remember { Animatable(1f) }
    var wasLiked by remember { mutableStateOf(liked) }
    LaunchedEffect(liked) {
        if (liked && !wasLiked && !reduced) {
            pop.animateTo(1.3f, tween(90, easing = LinearOutSlowInEasing))
            pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
        wasLiked = liked
    }
    val tint by animateColorAsState(
        if (liked) FlourishTokens.Primary else FlourishTokens.TextSecondary,
        tween(if (reduced) 0 else 150),
        label = "like tint"
    )
    Row(
        modifier = Modifier.clip(RoundedCornerShape(FlourishTokens.Radius.Small))
            .minimumInteractiveComponentSize()
            .then(pressScale(interaction))
            .buttonBorder()
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = if (liked) "Remove your like" else "Like this testimony"
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .semantics(mergeDescendants = true) { stateDescription = if (liked) "Liked" else "Not liked" }
            .padding(FlourishTokens.Spacing.Small),
        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Crossfade(liked, animationSpec = tween(if (reduced) 0 else 120), label = "like icon") { on ->
            Icon(
                if (on) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                contentDescription = null,
                modifier = Modifier.size(FlourishTokens.IconSize.Small).graphicsLayer { scaleX = pop.value; scaleY = pop.value },
                tint = tint
            )
        }
        CompositionLocalProvider(LocalContentColor provides tint) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                if (count > 0) RollingCount(count) else Text("Like")
            }
        }
    }
}

@Composable
private fun LikeCount(count: Int) {
    Row(
        modifier = Modifier.minimumInteractiveComponentSize(),
        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Outlined.ThumbUp,
            contentDescription = null,
            modifier = Modifier.size(FlourishTokens.IconSize.Small),
            tint = FlourishTokens.TextSecondary
        )
        CompositionLocalProvider(LocalContentColor provides FlourishTokens.TextSecondary) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                Row {
                    RollingCount(count)
                    Text(if (count == 1) " like" else " likes")
                }
            }
        }
    }
}

@Composable
private fun PostAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier.clip(RoundedCornerShape(FlourishTokens.Radius.Small))
            .minimumInteractiveComponentSize()
            .then(pressScale(interaction))
            .buttonBorder()
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .padding(FlourishTokens.Spacing.Small),
        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(FlourishTokens.IconSize.Small), tint = FlourishTokens.TextSecondary)
        Text(label, color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

private fun commentLabel(count: Int, mine: Boolean) = when {
    count == 1 -> "1 comment"
    count > 1 -> "$count comments"
    mine -> "Comments"
    else -> "Comment"
}

@Composable
internal fun TestimonyCard(
    post: WallPost,
    now: Long,
    liked: Boolean,
    like: () -> Unit,
    unlike: () -> Unit,
    report: () -> Unit,
    onDelete: (() -> Unit)?,
    openComments: () -> Unit,
    supporter: Boolean = true
) {
    var menuOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(FlourishTokens.Radius.Medium),
        colors = CardDefaults.cardColors(containerColor = FlourishTokens.SurfaceGroup),
        elevation = CardDefaults.cardElevation(defaultElevation = FlourishTokens.Elevation.None)
    ) {
        Column(
            modifier = Modifier.padding(FlourishTokens.Spacing.Medium),
            verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
        ) {
            if (post.mine) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PrayerStatus(post.status)
                    Text(formatPostTime(post.created, now), color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PrayerAvatar(post.author, post.authorPhoto)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)
                    ) {
                        Text(post.author, color = FlourishTokens.Primary, style = MaterialTheme.typography.titleMedium)
                        Text(formatPostTime(post.created, now), color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More options", tint = FlourishTokens.TextSecondary)
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = FlourishTokens.SurfaceGroup
                        ) {
                            DropdownMenuItem(
                                text = { Text("Report testimony") },
                                leadingIcon = { Icon(Icons.Filled.Flag, null, Modifier.size(FlourishTokens.IconSize.Small)) },
                                onClick = { menuOpen = false; report() }
                            )
                            if (onDelete != null) DropdownMenuItem(
                                text = { Text("Delete testimony", color = FlourishTokens.Danger) },
                                leadingIcon = {
                                    Icon(Icons.Filled.Delete, null, Modifier.size(FlourishTokens.IconSize.Small), tint = FlourishTokens.Danger)
                                },
                                onClick = { menuOpen = false; onDelete() }
                            )
                        }
                    }
                }
            }
            Text(post.text, style = MaterialTheme.typography.bodyLarge)
            if (post.status == "Published") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (post.mine) LikeCount(post.likeCount)
                    else LikeButton(liked, post.likeCount) { if (liked) unlike() else like() }
                    PostAction(Icons.Outlined.ChatBubbleOutline, commentLabel(post.commentCount, post.mine), openComments)
                    PostAction(Icons.Filled.Share, "Share") {
                        sendShare(context, "\"${post.text}\"\n\nA testimony shared on Flourish by ${post.author}\n\n$STORE_LINK")
                    }
                }
                if (!post.mine && !supporter) {
                    SupporterNudge(
                        if (post.commentCount > 0) "Read ${commentLabel(post.commentCount, false)} with Supporter"
                        else "Supporters can comment on testimonies"
                    )
                }
            }
            if (post.mine) {
                TextButton({ onDelete?.invoke() }) { ActionLabel("Delete testimony", Icons.Filled.Delete, color = FlourishTokens.Danger) }
            }
        }
    }
}

@Composable
private fun CommentItem(name: String, photo: String, text: String, time: String, mine: Boolean, report: (() -> Unit)?) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
        verticalAlignment = Alignment.Top
    ) {
        PrayerAvatar(name, photo)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
            Text(if (mine) "You" else name, color = FlourishTokens.Primary, style = MaterialTheme.typography.titleMedium)
            if (time.isNotEmpty()) Text(time, color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
        if (report != null) IconButton(onClick = report) {
            Icon(Icons.Filled.Flag, contentDescription = "Report comment", tint = FlourishTokens.TextSecondary)
        }
    }
}

@Composable
private fun QueuedNote(error: String, modifier: Modifier = Modifier) {
    Text(
        if (error.isEmpty()) "Sending… it goes out as soon as you are online." else "Not sent: $error Close this to retry or discard.",
        modifier = modifier,
        color = if (error.isEmpty()) FlourishTokens.TextSecondary else FlourishTokens.Danger,
        style = MaterialTheme.typography.bodySmall
    )
}

@Composable
internal fun TestimonyCommentsDialog(
    app: FlourishApp,
    post: WallPost,
    now: Long,
    supporter: Boolean,
    run: RunAction,
    notify: suspend (String) -> Unit,
    close: () -> Unit
) {
    val community = app.community
    val store = app.database.store()
    val owner = post.owner
    val openSupporter = LocalOpenSupporter.current
    val canRead = post.mine || supporter
    val cached by remember(owner, post.id) { store.comments(owner, post.id) }.collectAsStateWithLifecycle(emptyList())
    val outbox by remember(owner) { store.outbox(owner) }.collectAsStateWithLifecycle(emptyList())
    val member by remember(owner) { store.member(owner) }.collectAsStateWithLifecycle(null)
    val queued = remember(outbox, post.id) {
        outbox.filter { (it.kind == "comment" || it.kind == "reply") && it.target.substringBefore("/") == post.id }
    }
    val pendingComment = queued.firstOrNull { it.kind == "comment" }
    var loaded by remember(post.id) { mutableStateOf(false) }
    var error by remember(post.id) { mutableStateOf<String?>(null) }
    var draft by rememberSaveable(post.id) { mutableStateOf("") }
    var replying by remember(post.id) { mutableStateOf<String?>(null) }
    var replyDraft by remember(replying) { mutableStateOf("") }
    var reporting by remember(post.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(post.id, canRead) {
        if (!canRead) return@LaunchedEffect
        try {
            community.refreshComments(post.id)
            error = null
        } catch (e: CommunityException) {
            android.util.Log.w("Flourish", "Comments unavailable: ${e.code}")
            error = e.message
        } finally { loaded = true }
    }

    AlertDialog(
        onDismissRequest = close,
        title = { Text("Comments") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)
            ) {
                if (!canRead) {
                    Icon(Icons.Filled.Star, null, Modifier.size(FlourishTokens.IconSize.Medium), tint = FlourishTokens.Secondary)
                    Text("Join the conversation", color = FlourishTokens.Primary, style = MaterialTheme.typography.titleMedium)
                    Text(
                        (if (post.commentCount > 0) "${post.commentCount} ${if (post.commentCount == 1) "person has" else "people have"} commented on this testimony. " else "") +
                            "Flourish Supporters can read comments and add their own encouragement.",
                        color = FlourishTokens.TextSecondary
                    )
                    openSupporter?.let { open -> Action("Become a Supporter", icon = Icons.Filled.Star) { close(); open() } }
                } else if (!loaded && cached.isEmpty()) {
                    Text("Checking…", color = FlourishTokens.TextSecondary)
                } else {
                    if (error != null) {
                        Text(
                            if (cached.isEmpty()) error.orEmpty() else "Showing saved comments. Connect to see the latest.",
                            color = FlourishTokens.TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (cached.isEmpty() && pendingComment == null && error == null) {
                        Text(
                            if (post.mine) "No comments yet. You can reply once to each comment." else "No comments yet. Be the first to encourage them.",
                            color = FlourishTokens.TextSecondary
                        )
                    }
                    pendingComment?.let {
                        CommentItem(member?.alias ?: "You", member?.photo.orEmpty(), it.body, "", true, null)
                        QueuedNote(it.error, Modifier.padding(start = FlourishTokens.IconSize.Large + FlourishTokens.Spacing.Small))
                    }
                    cached.forEach { comment ->
                        val pendingReply = queued.firstOrNull { it.kind == "reply" && it.target.substringAfter("/") == comment.id }
                        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                            CommentItem(
                                comment.name, comment.photo, comment.text, formatPostTime(comment.created, now), comment.mine,
                                if (comment.mine) null else ({ reporting = comment.id })
                            )
                            if (comment.reply.isNotBlank() || pendingReply != null) {
                                Column(
                                    modifier = Modifier.padding(start = FlourishTokens.Spacing.Large),
                                    verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)
                                ) {
                                    Text(
                                        if (post.mine) "Your reply" else "Reply from ${post.author}",
                                        color = LocalFlourishPalette.current.secondaryText,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Text(comment.reply.ifBlank { pendingReply?.body.orEmpty() }, style = MaterialTheme.typography.bodyMedium)
                                    if (comment.reply.isBlank() && pendingReply != null) QueuedNote(pendingReply.error)
                                }
                            } else if (post.mine) {
                                Column(
                                    modifier = Modifier.padding(start = FlourishTokens.Spacing.Large),
                                    verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
                                ) {
                                    if (replying == comment.id) {
                                        Field(replyDraft, { replyDraft = it }, "Your reply", 500, 3)
                                        Text(
                                            "You can reply once to each comment. Replies sent offline go out when you reconnect.",
                                            color = FlourishTokens.TextSecondary,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        TextButton({
                                            val text = replyDraft.trim()
                                            replying = null
                                            run {
                                                community.reply(post.id, comment.id, text)
                                                notify("Reply saved. It sends when you are online.")
                                            }
                                        }, enabled = replyDraft.trim().length >= 2) {
                                            ActionLabel("Send reply", Icons.AutoMirrored.Filled.Send)
                                        }
                                    } else TextButton({ replying = comment.id }) {
                                        ActionLabel("Reply", Icons.Outlined.ChatBubbleOutline)
                                    }
                                }
                            }
                        }
                    }
                    if (!post.mine && post.status == "Published" && pendingComment == null && cached.none { it.mine }) {
                        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                            Field(draft, { draft = it }, "Add a comment", 500, 3)
                            Text(
                                "You can comment once on each testimony. Comments sent offline go out when you reconnect.",
                                color = FlourishTokens.TextSecondary,
                                style = MaterialTheme.typography.bodySmall
                            )
                            TextButton({
                                val text = draft.trim()
                                run {
                                    community.comment(post.id, text)
                                    draft = ""
                                    notify("Comment saved. It sends when you are online.")
                                }
                            }, enabled = draft.trim().length >= 2) {
                                ActionLabel("Post comment", Icons.AutoMirrored.Filled.Send)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { ActionLabel("Close", Icons.Filled.Close) } }
    )

    AnimatedDialog(reporting) { id ->
        MessageDialog(
            title = "Report this comment",
            label = "Reason",
            max = 300,
            action = "Send report",
            close = { reporting = null }
        ) {
            run {
                community.reportComment(post.id, id, it)
                reporting = null
                notify("Report sent.")
            }
        }
    }
}
