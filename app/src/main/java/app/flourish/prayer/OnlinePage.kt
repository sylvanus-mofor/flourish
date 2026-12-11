package app.flourish.prayer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import app.flourish.prayer.AppAlertDialog as AlertDialog
import app.flourish.prayer.PressFilterChip as FilterChip
import app.flourish.prayer.PressOutlinedButton as OutlinedButton
import app.flourish.prayer.PressTextButton as TextButton
import app.flourish.prayer.data.*
import app.flourish.prayer.domain.Content
import app.flourish.prayer.domain.Tradition
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun OnlinePage(
    app: FlourishApp,
    plus: Boolean,
    now: Long,
    bibleVersion: BibleVersion,
    run: RunAction,
    notify: suspend (String) -> Unit,
    tradition: Tradition = Tradition.Shared,
    back: (() -> Unit)? = null
) {
    val community = app.community
    var uid by remember(community) { mutableStateOf(community.uid) }
    DisposableEffect(community) {
        val listener = FirebaseAuth.AuthStateListener { uid = community.uid }
        community.auth?.addAuthStateListener(listener)
        onDispose { community.auth?.removeAuthStateListener(listener) }
    }
    if (!community.enabled) Page(if (plus) "Flourish Supporter" else "Prayer wall") {
        back?.let { TextButton(it) { Text("Back") } }
        Text("This build is not connected to Firebase. Offline prayer, Scripture and your journal are still available.")
    } else {
        val owner = uid
        if (owner == null) Account(community, plus, run, notify, back)
        else key(owner, plus) { MemberPage(app, owner, plus, now, bibleVersion, tradition, run, notify, back) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Account(community: Community, plus: Boolean, run: RunAction, notify: suspend (String) -> Unit, back: (() -> Unit)?) {
    val activity = LocalActivity.current
    val googleClientId = remember(activity) {
        activity?.let {
            val id = it.resources.getIdentifier("default_web_client_id", "string", it.packageName)
            if (!BuildConfig.USE_EMULATORS && id != 0) it.getString(id) else null
        }
    }
    var showEmail by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val hasGoogle = activity != null && !googleClientId.isNullOrBlank()
    val reducedMotion = LocalReduceMotion.current
    val signIn: (Boolean) -> Unit = { register ->
        run {
            busy = true
            try { notify(community.account(email.trim(), password, register)) }
            finally { busy = false }
        }
    }
    val resetPassword: () -> Unit = {
        run {
            busy = true
            try {
                requireNotNull(community.auth).sendPasswordResetEmail(email.trim()).await()
                notify("If an account exists, check your email for a reset link.")
            } finally {
                busy = false
            }
        }
    }
    val signInWithGoogle: () -> Unit = {
        run {
            busy = true
            try {
                val accountActivity = requireNotNull(activity)
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(GetSignInWithGoogleOption.Builder(requireNotNull(googleClientId)).build())
                    .build()
                val credential = CredentialManager.create(accountActivity)
                    .getCredential(accountActivity, request).credential
                check(credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    "Google sign-in returned an unexpected credential."
                }
                community.googleAccount(GoogleIdTokenCredential.createFrom(credential.data).idToken)
            } catch (_: GetCredentialCancellationException) {
                // The account picker was dismissed without signing in.
            } catch (_: NoCredentialException) {
                showEmail = true
                notify("No Google account is available for sign-in. You can sign in with email instead.")
            } finally {
                busy = false
            }
        }
    }
    val ready = email.contains('@') && password.length >= 8 && !busy
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Column(Modifier.fillMaxSize().background(FlourishTokens.SurfacePage).nestedScroll(behavior.nestedScrollConnection)) {
        LargeTopAppBar(
            title = { Text(if (plus) "Flourish Supporter" else "Prayer wall", Modifier.semantics { heading() }) },
            navigationIcon = {
                back?.let {
                    IconButton(onClick = it) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            },
            scrollBehavior = behavior,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = FlourishTokens.SurfacePage,
                scrolledContainerColor = FlourishTokens.SurfacePage
            )
        )
        LazyColumn(
            contentPadding = PaddingValues(FlourishTokens.Spacing.Medium),
            verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                    Text(
                        if (plus) "Guided growth and mentorship." else "A place to pray together.",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        if (plus) "Sign in to access multi-day growth plans and request a verified spiritual mentor."
                        else "Sign in to share a request, pray for others and stay connected.",
                        color = FlourishTokens.TextSecondary,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
            if (hasGoogle && !showEmail) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                        GoogleSignInButton(enabled = !busy, click = signInWithGoogle)
                        TextButton({ showEmail = true }, enabled = !busy) {
                            Icon(Icons.Filled.MailOutline, contentDescription = null)
                            Spacer(Modifier.width(FlourishTokens.Spacing.Small))
                            Text("Use email instead")
                        }
                    }
                }
            }
            item {
                AnimatedVisibility(
                    visible = showEmail || !hasGoogle,
                    enter = fadeIn(tween(if (reducedMotion) 0 else 200)) +
                        expandVertically(tween(if (reducedMotion) 0 else 350)),
                    exit = fadeOut(tween(if (reducedMotion) 0 else 120)) +
                        shrinkVertically(tween(if (reducedMotion) 0 else 200))
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                        if (hasGoogle) {
                            TextButton({ showEmail = false }, enabled = !busy) {
                                GoogleMark(Modifier.size(FlourishTokens.IconSize.Small))
                                Spacer(Modifier.width(FlourishTokens.Spacing.Small))
                                Text("Use Google instead")
                            }
                        }
                        Panel("Sign in with email") {
                            Field(email, { email = it }, "Email", 254, leadingIcon = Icons.Filled.MailOutline)
                            OutlinedTextField(
                                value = password,
                                onValueChange = { if (it.length <= 128) password = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Password") },
                                leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            contentDescription = if (showPassword) "Hide password" else "Show password"
                                        )
                                    }
                                },
                                supportingText = if (password.isNotEmpty() && password.length < 8) {
                                    { Text("Use at least 8 characters.") }
                                } else null,
                                singleLine = true,
                                shape = RoundedCornerShape(FlourishTokens.Radius.Small),
                                colors = OutlinedTextFieldDefaults.colors(
                                    unfocusedBorderColor = FlourishTokens.BorderInput,
                                    focusedBorderColor = FlourishTokens.Primary
                                ),
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation()
                            )
                            Action("Sign in", ready, icon = Icons.Filled.Lock) { signIn(false) }
                            Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                                TextButton({ signIn(true) }, enabled = ready) {
                                    Icon(Icons.Filled.PersonAdd, contentDescription = null)
                                    Spacer(Modifier.width(FlourishTokens.Spacing.XSmall))
                                    Text("Create account")
                                }
                                TextButton(resetPassword, enabled = email.contains('@') && !busy) {
                                    Text("Reset password")
                                }
                            }
                        }
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.padding(top = FlourishTokens.Spacing.Small),
                    horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Security,
                        contentDescription = null,
                        tint = FlourishTokens.Secondary,
                        modifier = Modifier.size(FlourishTokens.IconSize.Small)
                    )
                    Text(
                        "Share only what feels right. Requests are reviewed before they appear on the wall.",
                        color = FlourishTokens.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun GoogleSignInButton(enabled: Boolean, click: () -> Unit) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Button(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            click()
        },
        modifier = Modifier.fillMaxWidth().then(pressScale(interaction)),
        enabled = enabled,
        shape = RoundedCornerShape(FlourishTokens.Radius.Medium),
        colors = ButtonDefaults.buttonColors(
            containerColor = FlourishTokens.SurfaceGroup,
            contentColor = FlourishTokens.TextPrimary,
            disabledContainerColor = FlourishTokens.SurfaceGroup,
            disabledContentColor = FlourishTokens.TextSecondary
        ),
        border = BorderStroke(1.dp, FlourishTokens.BorderInput),
        contentPadding = PaddingValues(
            horizontal = FlourishTokens.Spacing.Medium,
            vertical = FlourishTokens.Spacing.Small
        ),
        interactionSource = interaction
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            GoogleMark(
                Modifier
                    .align(Alignment.CenterStart)
                    .size(FlourishTokens.IconSize.Medium)
            )
            Text("Sign in with Google", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun GoogleMark(modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(R.drawable.ic_google_logo),
        contentDescription = null,
        modifier = modifier,
        tint = Color.Unspecified
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemberPage(
    app: FlourishApp,
    owner: String,
    plus: Boolean,
    now: Long,
    bibleVersion: BibleVersion,
    tradition: Tradition,
    run: RunAction,
    notify: suspend (String) -> Unit,
    back: (() -> Unit)?
) {
    val store = app.database.store()
    val community = app.community
    val member by remember(owner) { store.member(owner) }.collectAsStateWithLifecycle(null)
    val outbox by remember(owner) { store.outbox(owner) }.collectAsStateWithLifecycle(emptyList())
    var showAccount by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var moderation by remember { mutableStateOf(false) }
    var moderatorRequest by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var applicationStatus by remember(owner) { mutableStateOf("Checking") }
    var canApply by remember(owner) { mutableStateOf(false) }
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    fun refreshApplicationStatus() {
        run {
            try {
                val state = community.moderatorApplicationStatus()
                applicationStatus = state.status
                canApply = state.canApply
            } catch (e: CommunityException) {
                applicationStatus = "Unavailable"
                throw e
            }
        }
    }

    val refreshNow: () -> Unit = {
        if (!refreshing) {
            run {
                refreshing = true
                try {
                    community.sync(owner)
                    community.refresh(owner)
                } finally {
                    refreshing = false
                }
            }
        }
    }

    LaunchedEffect(owner) { community.schedule(owner) }
    LaunchedEffect(showAccount, owner, member?.moderator) {
        if (showAccount && !plus && member != null && member?.moderator != true) {
            refreshApplicationStatus()
        }
    }

    Column(Modifier.fillMaxSize().background(FlourishTokens.SurfacePage).nestedScroll(behavior.nestedScrollConnection)) {
        LargeTopAppBar(
            title = { Text(if (plus) "Flourish Supporter" else "Prayer wall", Modifier.semantics { heading() }) },
            navigationIcon = {
                back?.let {
                    IconButton(onClick = it) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            },
            actions = {
                if (!plus && member?.moderator == true) {
                    IconButton(onClick = { moderation = true }) {
                        Icon(
                            Icons.Filled.Security,
                            contentDescription = "Moderation tools",
                            tint = FlourishTokens.Primary
                        )
                    }
                }
                IconButton(onClick = { showAccount = true }) {
                    val activeMember = member
                    if (activeMember != null) {
                        PrayerAvatar(activeMember.alias)
                    } else {
                        Icon(
                            Icons.Filled.AccountCircle,
                            contentDescription = "Account and settings",
                            tint = FlourishTokens.Primary,
                            modifier = Modifier.size(FlourishTokens.IconSize.Medium)
                        )
                    }
                }
            },
            scrollBehavior = behavior,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = FlourishTokens.SurfacePage,
                scrolledContainerColor = FlourishTokens.SurfacePage
            )
        )
        PullToRefreshContainer(refreshing = refreshing, onRefresh = refreshNow, modifier = Modifier.weight(1f)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(FlourishTokens.Spacing.Medium),
                verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)) {
                        val queued = outbox.count { it.error.isEmpty() }
                        var queuedDigits by remember { mutableIntStateOf(1) }
                        if (queued > 0) queuedDigits = queued.toString().length
                        AnimatedVisibility(
                            visible = queued > 0,
                            exit = fadeOut(tween(100, delayMillis = 200 + (queuedDigits - 1) * 60))
                        ) {
                            Surface(
                                color = FlourishTokens.PrimaryTint,
                                shape = RoundedCornerShape(FlourishTokens.Radius.Medium),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(
                                        horizontal = FlourishTokens.Spacing.Medium,
                                        vertical = FlourishTokens.Spacing.Small
                                    ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)
                                ) {
                                    Icon(
                                        Icons.Filled.Schedule,
                                        contentDescription = null,
                                        modifier = Modifier.size(FlourishTokens.IconSize.Small),
                                        tint = FlourishTokens.Primary
                                    )
                                    Text("Syncing ", color = FlourishTokens.Primary, style = MaterialTheme.typography.labelLarge)
                                    RollingCount(queued)
                                }
                            }
                        }

                        outbox.filter { it.error.isNotEmpty() }.forEach { action ->
                            val actionLabel = when (action.kind) {
                                "post" -> "prayer request"
                                "pray" -> "prayer"
                                "report" -> "report"
                                "mentor" -> "mentorship request"
                                else -> action.kind
                            }
                            Panel("Could not send $actionLabel") {
                                Text(action.error, color = FlourishTokens.TextSecondary)
                                Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                                    TextButton({
                                        run {
                                            app.database.withTransaction {
                                                if (action.kind == "post") store.postStatus(owner, action.id, "Queued")
                                                if (action.kind == "mentor") store.mentorStatus(owner, action.id, "Queued")
                                                if (action.kind == "pray") store.save(Prayed(owner, action.target))
                                                store.error(action.id, "")
                                            }
                                            community.schedule(owner, periodic = false)
                                        }
                                    }) { Text("Retry") }
                                    TextButton({
                                        run {
                                            app.database.withTransaction {
                                                if (action.kind == "post") store.deletePost(owner, action.id)
                                                if (action.kind == "mentor") store.deleteMentorRequest(owner, action.id)
                                                store.finish(action.id)
                                            }
                                        }
                                    }) { Text("Discard", color = FlourishTokens.Danger) }
                                }
                            }
                        }

                        val activeMember = member
                        if (activeMember == null) {
                            InlineProfileSetup { alias, city, country ->
                                run {
                                    community.profile(alias, city, country)
                                    notify("Profile saved.")
                                }
                            }
                        } else if (plus) {
                            Plus(app, activeMember, now, bibleVersion, tradition, run, notify)
                        } else {
                            Wall(app, owner, now, run, notify)
                        }
                    }
                }
            }
        }
    }

    AnimatedDialog(showAccount.takeIf { it }) {
        AccountSettingsDialog(
            member = member,
            plus = plus,
            applicationStatus = applicationStatus,
            canApply = canApply,
            onRefreshStatus = ::refreshApplicationStatus,
            onEditProfile = { showAccount = false; editing = true },
            onShowGuidelines = { showAccount = false; showRules = true },
            onOpenModeration = { showAccount = false; moderation = true },
            onRequestModerator = { showAccount = false; moderatorRequest = true },
            onSignOut = { showAccount = false; requireNotNull(community.auth).signOut() },
            onDeleteAccount = { showAccount = false; delete = true },
            onDismiss = { showAccount = false }
        )
    }

    AnimatedDialog(editing.takeIf { it }) {
        ProfileDialog(member, { editing = false }) { alias, city, country ->
            run { community.profile(alias, city, country); editing = false; notify("Profile updated.") }
        }
    }

    AnimatedDialog(delete.takeIf { it }) {
        AlertDialog(
            onDismissRequest = { delete = false },
            title = { Text("Delete your online account?") },
            text = { Text("This removes your community profile, prayer wall activity and mentorship requests. Your private journal and Bible notes stay on this device. Cancel any Play subscription separately in Google Play.") },
            confirmButton = {
                TextButton({ run { community.deleteAccount(); delete = false; notify("Account deleted.") } }) {
                    Text("Delete account", color = FlourishTokens.Danger)
                }
            },
            dismissButton = { TextButton({ delete = false }) { Text("Cancel") } }
        )
    }

    AnimatedDialog(showRules.takeIf { it }) {
        AlertDialog(
            onDismissRequest = { showRules = false },
            title = { Text("Community guidelines") },
            text = { Text("Offer prayer with kindness. Do not harass, solicit or share identifying details or medical advice. Moderators review requests before publication. Report posts that break these guidelines. If you are in immediate danger, contact local emergency services.") },
            confirmButton = { TextButton({ showRules = false }) { Text("Close") } }
        )
    }

    AnimatedDialog(moderatorRequest.takeIf { it }) {
        MessageDialog(
            title = "Request moderator access",
            label = "Why would you like to help moderate?",
            max = 1000,
            action = "Send request",
            close = { moderatorRequest = false },
            minimum = 20,
            lines = 4
        ) { reason ->
            run {
                applicationStatus = community.requestModerator(reason)
                canApply = false
                moderatorRequest = false
                notify("Request submitted. An existing moderator will review it.")
            }
        }
    }

    AnimatedDialog(moderation.takeIf { it }) {
        Moderation(community, run, notify, { moderation = false }) { community.schedule(owner, false) }
    }
}

@Composable
private fun InlineProfileSetup(save: (String, String, String) -> Unit) {
    var alias by rememberSaveable { mutableStateOf("") }
    var city by rememberSaveable { mutableStateOf("") }
    var country by rememberSaveable { mutableStateOf("") }
    var share by rememberSaveable { mutableStateOf(false) }
    Panel("Choose your community name") {
        Text(
            "Use your first name and last initial. Your location stays private unless you choose to share it.",
            color = FlourishTokens.TextSecondary
        )
        Field(alias, { alias = it }, "First name and last initial", 34)
        Check("Share my location when I pray", share) { share = it }
        if (share) {
            Field(country, { country = it }, "Country", 60)
            Field(city, { city = it }, "Town or city (optional)", 60)
        }
        Action("Continue", alias.isNotBlank() && (!share || country.isNotBlank()), icon = Icons.Filled.PersonAdd) {
            save(alias.trim(), if (share) city.trim() else "", if (share) country.trim() else "")
        }
    }
}

@Composable
private fun AccountSettingsDialog(
    member: Member?,
    plus: Boolean,
    applicationStatus: String,
    canApply: Boolean,
    onRefreshStatus: () -> Unit,
    onEditProfile: () -> Unit,
    onShowGuidelines: () -> Unit,
    onOpenModeration: () -> Unit,
    onRequestModerator: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onDismiss: () -> Unit
) {
    val place = listOfNotNull(
        member?.city?.takeIf { it.isNotBlank() },
        member?.country?.takeIf { it.isNotBlank() }
    ).joinToString(", ")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Account") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
            ) {
                if (member != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PrayerAvatar(member.alias)
                        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                            Text(member.alias, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (place.isNotBlank()) "Location: $place" else "Location hidden",
                                color = FlourishTokens.TextSecondary,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    HairlineDivider()
                    TextButton(onEditProfile) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(FlourishTokens.IconSize.Small))
                        Spacer(Modifier.width(FlourishTokens.Spacing.Small))
                        Text("Edit profile and location")
                    }
                }
                TextButton(onShowGuidelines) {
                    Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(FlourishTokens.IconSize.Small))
                    Spacer(Modifier.width(FlourishTokens.Spacing.Small))
                    Text("Community guidelines")
                }
                if (!plus && member != null) {
                    if (member.moderator) {
                        TextButton(onOpenModeration) {
                            Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(FlourishTokens.IconSize.Small))
                            Spacer(Modifier.width(FlourishTokens.Spacing.Small))
                            Text("Moderation tools")
                        }
                    } else {
                        HairlineDivider()
                        when (applicationStatus) {
                            "Not requested" -> {
                                Text("Want to help moderate?", style = MaterialTheme.typography.labelLarge)
                                TextButton(onRequestModerator) { Text("Request moderator access") }
                            }
                            "Pending" -> {
                                Text("Moderator request in review.", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                                TextButton(onRefreshStatus) { Text("Check status") }
                            }
                            "Approving" -> {
                                Text("Moderator access is being prepared.", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                                TextButton(onRefreshStatus) { Text("Check status") }
                            }
                            "Approved" -> {
                                Text("Moderator access approved. Sign out and sign back in to enable tools.", color = FlourishTokens.Primary, style = MaterialTheme.typography.bodySmall)
                            }
                            "Rejected" -> {
                                if (canApply) TextButton(onRequestModerator) { Text("Request moderator access again") }
                                else Text("Moderator request declined. You can apply again after 30 days.", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            }
                            "Unavailable" -> {
                                TextButton(onRefreshStatus) { Text("Retry moderator status") }
                            }
                            else -> {
                                Text("Checking moderator status…", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                HairlineDivider()
                TextButton(onSignOut) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(FlourishTokens.IconSize.Small))
                    Spacer(Modifier.width(FlourishTokens.Spacing.Small))
                    Text("Sign out")
                }
                TextButton(onDeleteAccount) {
                    Text("Delete online account", color = FlourishTokens.Danger)
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Close") } }
    )
}

@Composable
private fun ProfileDialog(member: Member?, close: () -> Unit, save: (String, String, String) -> Unit) {
    var alias by remember { mutableStateOf(member?.alias.orEmpty()) }
    var city by remember { mutableStateOf(member?.city.orEmpty()) }
    var country by remember { mutableStateOf(member?.country.orEmpty()) }
    var share by remember { mutableStateOf(country.isNotBlank()) }
    AlertDialog(onDismissRequest = close, title = { Text("Community profile") }, text = {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
        ) {
            Field(alias, { alias = it }, "First name and last initial", 34)
            Check("Share my location with the author when I pray", share) { share = it }
            if (share) {
                Field(country, { country = it }, "Country", 60)
                Field(city, { city = it }, "Town or city (optional)", 60)
            }
        }
    }, confirmButton = {
        Action("Save", alias.isNotBlank() && (!share || country.isNotBlank())) {
            save(alias.trim(), if (share) city.trim() else "", if (share) country.trim() else "")
        }
    }, dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
private fun Wall(
    app: FlourishApp,
    owner: String,
    now: Long,
    run: RunAction,
    notify: suspend (String) -> Unit
) {
    val store = app.database.store()
    val community = app.community
    val posts by remember(owner) { store.wall(owner) }.collectAsStateWithLifecycle(emptyList())
    val prayed by remember(owner) { store.prayed(owner) }.collectAsStateWithLifecycle(emptyList())
    var filter by rememberSaveable { mutableStateOf("All") }
    var create by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<String?>(null) }
    var people by remember { mutableStateOf<String?>(null) }

    val ownPosts = remember(posts) { posts.filter { it.mine } }
    val communityPosts = remember(posts) { posts.filterNot { it.mine } }
    val prayedIds = remember(prayed) { prayed.toSet() }

    Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
        Action("Request prayer", icon = Icons.Filled.Add) { create = true }
        Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
            FilterChip(filter == "All", { filter = "All" }, label = { Text("All") })
            FilterChip(
                selected = filter == "Community",
                onClick = { filter = "Community" },
                label = { Text(if (communityPosts.isNotEmpty()) "Community (${communityPosts.size})" else "Community") }
            )
            FilterChip(
                selected = filter == "Yours",
                onClick = { filter = "Yours" },
                label = { Text(if (ownPosts.isNotEmpty()) "Yours (${ownPosts.size})" else "Yours") }
            )
        }
    }

    when (filter) {
        "Community" -> {
            if (communityPosts.isEmpty()) {
                Panel("A quiet moment") {
                    Text(
                        "No community requests right now. Pull down to refresh or share your own request.",
                        color = FlourishTokens.TextSecondary
                    )
                }
            } else {
                communityPosts.forEach { post ->
                    CommunityPrayerCard(
                        post = post,
                        now = now,
                        prayed = post.id in prayedIds,
                        pray = { run { community.pray(post.id) } },
                        report = { report = post.id }
                    )
                }
            }
        }
        "Yours" -> {
            if (ownPosts.isEmpty()) {
                Panel("No requests yet") {
                    Text(
                        "Requests you share appear here with their review status.",
                        color = FlourishTokens.TextSecondary
                    )
                }
            } else {
                ownPosts.forEach { post ->
                    OwnPrayerCard(post = post, now = now, onSeePrayers = { people = post.id })
                }
            }
        }
        else -> {
            if (posts.isEmpty()) {
                Panel("A quiet moment") {
                    Text(
                        "There are no requests on the wall right now. Share what is on your heart to get started.",
                        color = FlourishTokens.TextSecondary
                    )
                }
            } else {
                if (communityPosts.isNotEmpty()) {
                    WallSectionTitle("Community requests")
                    communityPosts.forEach { post ->
                        CommunityPrayerCard(
                            post = post,
                            now = now,
                            prayed = post.id in prayedIds,
                            pray = { run { community.pray(post.id) } },
                            report = { report = post.id }
                        )
                    }
                }
                if (ownPosts.isNotEmpty()) {
                    WallSectionTitle("Your requests")
                    ownPosts.forEach { post ->
                        OwnPrayerCard(post = post, now = now, onSeePrayers = { people = post.id })
                    }
                }
                if (communityPosts.isEmpty()) {
                    Text(
                        "No other community requests right now. Pull down to check for updates.",
                        color = FlourishTokens.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }

    AnimatedDialog(create.takeIf { it }) {
        MessageDialog(
            title = "Request prayer",
            label = "What can we pray for?",
            max = 1000,
            action = "Share request",
            close = { create = false },
            supportingText = "Moderators review requests before they appear on the wall."
        ) {
            run {
                community.post(it)
                create = false
                notify("Request shared for review.")
            }
        }
    }

    AnimatedDialog(report) { id ->
        MessageDialog(
            title = "Report this request",
            label = "Reason",
            max = 300,
            action = "Send report",
            close = { report = null }
        ) {
            run {
                community.report(id, it)
                report = null
                notify("Report sent.")
            }
        }
    }

    AnimatedDialog(people) { id ->
        var receiptError by remember(id) { mutableStateOf(false) }
        var loading by remember(id) { mutableStateOf(true) }
        val receipts by remember(owner, id) { store.receipts(owner, id) }.collectAsStateWithLifecycle(emptyList())
        LaunchedEffect(id) {
            try { community.receipts(id) }
            catch (e: CommunityException) {
                android.util.Log.w("Flourish", "Prayer supporters unavailable: ${e.code}")
                receiptError = true
            } finally { loading = false }
        }
        AlertDialog(
            onDismissRequest = { people = null },
            title = { Text("Who prayed for you") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
                ) {
                    if (receiptError) Text("Connect to see the latest members and any changes to location sharing.")
                    else if (loading) Text("Checking…", color = FlourishTokens.TextSecondary)
                    else if (receipts.isEmpty()) Text("No prayers recorded yet.", color = FlourishTokens.TextSecondary)
                    else receipts.forEach { receipt ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PrayerAvatar(receipt.name)
                            Column {
                                Text(receipt.name, style = MaterialTheme.typography.titleMedium)
                                if (receipt.place.isNotBlank()) {
                                    Text(receipt.place, color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ people = null }) { Text("Close") } }
        )
    }
}

@Composable
private fun OwnPrayerCard(post: WallPost, now: Long, onSeePrayers: () -> Unit) {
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PrayerStatus(post.status)
                Text(
                    formatPostTime(post.created, now),
                    color = FlourishTokens.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text(post.text, style = MaterialTheme.typography.bodyLarge)
            if (post.status == "Published") {
                TextButton(onSeePrayers) {
                    Icon(Icons.Filled.Group, contentDescription = null, modifier = Modifier.size(FlourishTokens.IconSize.Small))
                    Spacer(Modifier.width(FlourishTokens.Spacing.Small))
                    Text("See who prayed")
                }
            }
        }
    }
}

@Composable
private fun WallSectionTitle(title: String) {
    Text(title, color = FlourishTokens.Primary, style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun PrayerStatus(status: String) {
    val published = status == "Published"
    val notSent = status == "Not sent" || status == "Removed"
    val label = when (status) {
        "Queued" -> "Waiting to send"
        "Pending", "Awaiting review" -> "In review"
        else -> status
    }
    val container = when {
        published -> FlourishTokens.PrimaryTint
        notSent -> FlourishTokens.SecondaryTint
        else -> FlourishTokens.SurfacePage
    }
    val content = when {
        published -> FlourishTokens.Primary
        notSent -> LocalFlourishPalette.current.secondaryText
        else -> FlourishTokens.TextSecondary
    }
    Surface(color = container, shape = RoundedCornerShape(FlourishTokens.Radius.Large)) {
        Row(
            modifier = Modifier.padding(horizontal = FlourishTokens.Spacing.Small, vertical = FlourishTokens.Spacing.XSmall),
            horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (published) Icons.Filled.CheckCircle else Icons.Filled.Schedule,
                contentDescription = null,
                modifier = Modifier.size(FlourishTokens.IconSize.Small),
                tint = content
            )
            Text(label, color = content, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun CommunityPrayerCard(post: WallPost, now: Long, prayed: Boolean, pray: () -> Unit, report: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PrayerAvatar(post.author)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)
                ) {
                    Text(post.author, color = FlourishTokens.Primary, style = MaterialTheme.typography.titleMedium)
                    Text(
                        formatPostTime(post.created, now),
                        color = FlourishTokens.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = "More options",
                            tint = FlourishTokens.TextSecondary
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = FlourishTokens.SurfaceGroup
                    ) {
                        DropdownMenuItem(
                            text = { Text("Report request") },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Flag,
                                    contentDescription = null,
                                    modifier = Modifier.size(FlourishTokens.IconSize.Small)
                                )
                            },
                            onClick = {
                                menuOpen = false
                                report()
                            }
                        )
                    }
                }
            }
            Text(post.text, style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(onClick = pray, enabled = !prayed) {
                Icon(
                    if (prayed) Icons.Filled.CheckCircle else Icons.Filled.FavoriteBorder,
                    contentDescription = null,
                    modifier = Modifier.size(FlourishTokens.IconSize.Small),
                    tint = if (prayed) FlourishTokens.Primary else FlourishTokens.Secondary
                )
                Spacer(Modifier.width(FlourishTokens.Spacing.Small))
                Text(if (prayed) "Prayed" else "I prayed for this")
            }
        }
    }
}

private fun formatPostTime(created: Long, now: Long): String {
    if (created <= 0L) return ""
    val zone = ZoneId.systemDefault()
    val createdDate = Instant.ofEpochMilli(created).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val diffMillis = (now - created).coerceAtLeast(0L)
    val diffMinutes = diffMillis / 60_000L
    return when {
        diffMinutes < 1L -> "Just now"
        diffMinutes < 60L -> "${diffMinutes}m ago"
        createdDate == today -> "${diffMinutes / 60L}h ago"
        createdDate == today.minusDays(1) -> "Yesterday"
        else -> createdDate.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))
    }
}

@Composable
private fun PrayerAvatar(name: String) {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    val initials = when (parts.size) {
        0 -> "?"
        1 -> parts.first().take(1)
        else -> "${parts.first().first()}${parts.last().first()}"
    }.uppercase()
    val dark = LocalFlourishPalette.current == FlourishPalette.Dark
    val bucket = Math.floorMod(name.trim().lowercase(Locale.ROOT).hashCode(), 4)
    val (background, foreground) = if (dark) {
        when (bucket) {
            0 -> Color(0xFF2A3664) to Color(0xFFD8DEF0)
            1 -> Color(0xFF423113) to Color(0xFFF4E7C3)
            2 -> Color(0xFF3B4A8A) to Color(0xFFF1F3F9)
            else -> Color(0xFF624719) to Color(0xFFFCF8EE)
        }
    } else {
        when (bucket) {
            0 -> Color(0xFFD8DEF0) to Color(0xFF222C52)
            1 -> Color(0xFFF4E7C3) to Color(0xFF423113)
            2 -> Color(0xFF3B4A8A) to Color.White
            else -> Color(0xFF845F1F) to Color.White
        }
    }
    Box(
        modifier = Modifier
            .size(FlourishTokens.IconSize.Large)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        Text(
            initials,
            color = foreground,
            style = MaterialTheme.typography.labelMedium
        )
    }
}

@Composable
private fun Moderation(
    community: Community,
    run: RunAction,
    notify: suspend (String) -> Unit,
    close: () -> Unit,
    refresh: () -> Unit
) {
    var rows by remember { mutableStateOf<Map<*, *>?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { run { rows = community.call("moderation") } }
    fun update(kind: String, id: String, message: String, mentor: String = "") {
        if (busy) return
        run {
            busy = true
            try {
                community.call("moderationAction", mapOf("kind" to kind, "id" to id, "mentor" to mentor))
                rows = community.call("moderation")
                refresh()
                notify(message)
            } finally {
                busy = false
            }
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Moderation") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
            ) {
                val listing = rows
                if (listing == null) {
                    Text("Loading moderation queue…", color = FlourishTokens.TextSecondary)
                } else {
                    val pending = listing.rows("pending")
                    Text("Pending requests (${pending.size})", style = MaterialTheme.typography.titleMedium, color = FlourishTokens.Primary)
                    if (pending.isEmpty()) Text("No requests awaiting review.", color = FlourishTokens.TextSecondary)
                    pending.forEachIndexed { index, row ->
                        if (index > 0) HairlineDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                            Text(row.string("author"), style = MaterialTheme.typography.labelLarge)
                            Text(row.string("text"), style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                                TextButton({ update("publish", row.string("id"), "Request published.") }, enabled = !busy) { Text("Publish") }
                                TextButton({ update("hide", row.string("id"), "Request rejected.") }, enabled = !busy) {
                                    Text("Reject", color = FlourishTokens.Danger)
                                }
                            }
                        }
                    }

                    HairlineDivider()
                    val applications = listing.rows("applications")
                    Text("Moderator applications (${applications.size})", style = MaterialTheme.typography.titleMedium, color = FlourishTokens.Primary)
                    if (applications.isEmpty()) Text("No applications awaiting review.", color = FlourishTokens.TextSecondary)
                    applications.forEachIndexed { index, row ->
                        if (index > 0) HairlineDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                            Text(row.string("alias"), style = MaterialTheme.typography.labelLarge)
                            Text(row.string("reason"), style = MaterialTheme.typography.bodyMedium)
                            if (row.string("status") == "Pending") {
                                Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                                    TextButton({ update("approveModerator", row.string("id"), "Moderator approved.") }, enabled = !busy) { Text("Approve") }
                                    TextButton({ update("rejectModerator", row.string("id"), "Application declined.") }, enabled = !busy) {
                                        Text("Decline", color = FlourishTokens.Danger)
                                    }
                                }
                            } else {
                                Text("Approval is in progress. Complete it to finish granting access.", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                                TextButton({ update("approveModerator", row.string("id"), "Moderator approval completed.") }, enabled = !busy) { Text("Complete approval") }
                            }
                        }
                    }

                    HairlineDivider()
                    val reports = listing.rows("reports")
                    Text("Reports (${reports.size})", style = MaterialTheme.typography.titleMedium, color = FlourishTokens.Primary)
                    if (reports.isEmpty()) Text("No open reports.", color = FlourishTokens.TextSecondary)
                    reports.forEachIndexed { index, row ->
                        if (index > 0) HairlineDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                            Text(row.string("text"), style = MaterialTheme.typography.bodyMedium)
                            Text("Reason: ${row.string("reason")}", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                                TextButton({ update("hide", row.string("post"), "Post hidden.") }, enabled = !busy) {
                                    Text("Hide post", color = FlourishTokens.Danger)
                                }
                                TextButton({ update("resolve", row.string("id"), "Report resolved.") }, enabled = !busy) { Text("Resolve") }
                            }
                        }
                    }

                    HairlineDivider()
                    val matches = listing.rows("matches")
                    Text("Mentorship matches (${matches.size})", style = MaterialTheme.typography.titleMedium, color = FlourishTokens.Primary)
                    if (matches.isEmpty()) Text("No requests awaiting a match.", color = FlourishTokens.TextSecondary)
                    matches.forEachIndexed { index, row ->
                        if (index > 0) HairlineDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                            Text(row.string("text"), style = MaterialTheme.typography.bodyMedium)
                            val mentors = listing.rows("mentors")
                            if (mentors.isEmpty()) Text("No verified mentors available.", color = FlourishTokens.TextSecondary)
                            else Picker("Match verified mentor", mentors, { it.string("alias") }) {
                                update("match", row.string("id"), "Mentor matched.", it.string("id"))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { Text("Close") } }
    )
}

@Composable
private fun Plus(
    app: FlourishApp,
    member: Member,
    now: Long,
    bibleVersion: BibleVersion,
    tradition: Tradition,
    run: RunAction,
    notify: suspend (String) -> Unit
) {
    val activity = LocalContext.current as Activity
    val community = app.community
    val active = member.plusUntil > now
    val requests by remember(member.uid) { app.database.store().mentorship(member.uid) }.collectAsStateWithLifecycle(emptyList())
    val journalEntries by remember { app.database.store().journal() }.collectAsStateWithLifecycle(emptyList())
    var request by remember { mutableStateOf(false) }
    var showSponsoredDialog by remember { mutableStateOf(false) }
    var offer by remember { mutableStateOf<ProductDetails?>(null) }
    var selectedOfferToken by rememberSaveable { mutableStateOf<String?>(null) }
    var offerError by remember { mutableStateOf<String?>(null) }
    var billingBusy by remember { mutableStateOf(false) }
    var poolStatus by remember { mutableStateOf<SponsoredPoolStatus?>(null) }
    var poolBusy by remember { mutableStateOf(false) }
    val orderedJourneys = remember(tradition) { Content.journeysFor(tradition) }
    var journeyTitle by rememberSaveable { mutableStateOf(orderedJourneys.first().title) }
    val selectedJourney = remember(journeyTitle, orderedJourneys) {
        orderedJourneys.find { it.title == journeyTitle } ?: orderedJourneys.first()
    }
    var planDay by rememberSaveable { mutableIntStateOf(0) }
    val planPrefs = remember(member.uid) { app.getSharedPreferences("plans", 0) }
    val completeKey = "${member.uid}:${selectedJourney.title}:$planDay"
    var complete by remember(completeKey) { mutableStateOf(planPrefs.getBoolean(completeKey, false)) }
    val currentYear = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).year }
    val reviewYears = remember(journalEntries, currentYear) {
        (journalEntries.map { Instant.ofEpochMilli(it.updated).atZone(ZoneId.systemDefault()).year } + currentYear)
            .distinct()
            .sortedDescending()
    }
    var selectedYear by rememberSaveable { mutableIntStateOf(currentYear) }
    val review = remember(journalEntries, selectedYear) { Content.faithfulnessReview(journalEntries, selectedYear) }

    suspend fun process(purchases: List<Purchase>) {
        val owned = purchases.filter { Play.PRODUCT in it.products }
        owned.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }.forEach {
            community.verifyPurchase(it.purchaseToken)
        }
        if (owned.any { it.purchaseState == Purchase.PurchaseState.PENDING }) notify("Purchase pending in Google Play.")
        if (owned.isEmpty()) notify("No Flourish Supporter subscription found in Google Play.")
    }
    val play = remember(member.uid) {
        Play(activity) { result, purchases ->
            when {
                result.isOk() -> run { process(purchases) }
                result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED -> run { notify("Google Play could not complete checkout.") }
            }
        }
    }
    DisposableEffect(play) { onDispose { play.close() } }

    suspend fun loadOffer() {
        billingBusy = true
        offerError = null
        try {
            val loaded = play.offer()
            offer = loaded
            val offers = loaded.baseOffers()
            if (selectedOfferToken == null || offers.none { it.offerToken == selectedOfferToken }) {
                selectedOfferToken = offers.firstOrNull {
                    it.pricingPhases.pricingPhaseList.lastOrNull()?.billingPeriod == "P1Y"
                }?.offerToken ?: offers.firstOrNull()?.offerToken
            }
        } catch (e: Exception) {
            offerError = e.message ?: "Could not load Google Play pricing right now."
        } finally {
            billingBusy = false
        }
    }

    LaunchedEffect(member.uid, active) {
        if (!active) {
            loadOffer()
            try { poolStatus = community.sponsoredPoolStatus() } catch (_: Exception) {}
        }
    }

    if (!active) {
        Panel("Flourish Supporter") {
            Text("Prayer, Scripture, your private journal and the Prayer Wall stay free for everyone. Become a Supporter to go deeper:")
            Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                Text("• Guided seasonal and tradition-aware journeys (Advent, Lent, novenas, Protestant, Charismatic and household prayers)", style = MaterialTheme.typography.bodyMedium)
                Text("• On-device Faithfulness Review to look back on your prayers, themes and answered prayers privately", style = MaterialTheme.typography.bodyMedium)
                Text("• Optional 1:1 mentorship request with a verified spiritual mentor", style = MaterialTheme.typography.bodyMedium)
            }
            val item = offer
            val offers = remember(item) { item?.baseOffers().orEmpty() }
            when {
                billingBusy && item == null -> Text("Loading plans from Google Play...", color = FlourishTokens.TextSecondary)
                offers.isNotEmpty() -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
                    ) {
                        offers.forEach { planOffer ->
                            val pricing = planOffer.pricingPhases.pricingPhaseList.lastOrNull()
                            val period = billingPeriod(pricing?.billingPeriod.orEmpty())
                            val selected = planOffer.offerToken == selectedOfferToken
                            Surface(
                                onClick = { selectedOfferToken = planOffer.offerToken },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(FlourishTokens.Radius.Medium),
                                color = FlourishTokens.SurfacePage,
                                border = BorderStroke(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) FlourishTokens.Primary else FlourishTokens.BorderInput
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(FlourishTokens.Spacing.Small),
                                    verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)
                                ) {
                                    Text(
                                        if (period == "year") "Annual" else "Monthly",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) FlourishTokens.Primary else FlourishTokens.TextPrimary
                                    )
                                    Text(
                                        pricing?.formattedPrice.orEmpty(),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        "per $period",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FlourishTokens.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        "Renews automatically through Google Play until canceled.",
                        color = FlourishTokens.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Action("Become a Supporter", !billingBusy && selectedOfferToken != null) {
                        run { play.purchase(activity, requireNotNull(item), member.uid, selectedOfferToken) }
                    }
                }
                else -> {
                    Text(
                        offerError ?: "Google Play plans are unavailable right now.",
                        color = FlourishTokens.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton({ run { loadOffer() } }, enabled = !billingBusy) { Text("Retry pricing") }
                }
            }
            TextButton({ showSponsoredDialog = true }) {
                Text("Need Supporter but cannot afford it right now? Request a sponsored month.")
            }
        }
        SupportFlourishCard(
            app = app,
            run = run,
            notify = notify,
            title = "Prefer a one-time gift?",
            subtitle = "You do not need a subscription to help keep Flourish free or sponsor a month for someone else."
        )
    } else {
        val renewalDate = remember(member.plusUntil) {
            Instant.ofEpochMilli(member.plusUntil).atZone(ZoneId.systemDefault()).toLocalDate()
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        }
        Panel("Supporter active") {
            Text("Thank you for supporting Flourish. Access is active through $renewalDate.", color = FlourishTokens.TextSecondary)
        }
        Panel("Guided journeys") {
            Text(selectedJourney.subtitle, color = FlourishTokens.TextSecondary)
            Picker(selectedJourney.title, orderedJourneys.map { it.title }, { it }) {
                journeyTitle = it
                planDay = 0
            }
            val steps = selectedJourney.steps
            val safeDay = planDay.coerceIn(0, (steps.size - 1).coerceAtLeast(0))
            Picker("Day ${safeDay + 1} of ${steps.size}", steps.indices.toList(), { "Day ${it + 1}" }) { planDay = it }
            Check("Mark day complete", complete, success = true) { complete = it; planPrefs.edit().putBoolean(completeKey, it).apply() }
        }
        ReflectionCard(app, selectedJourney.steps[planDay.coerceIn(0, selectedJourney.steps.lastIndex)], bibleVersion, run)
        Panel("Faithfulness Review") {
            Text("Private to this device. Computed from your local prayer journal.", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
            if (reviewYears.size > 1) {
                Picker("Year $selectedYear", reviewYears, { it.toString() }) { selectedYear = it }
            }
            Text(review.reflectionPrompt)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(FlourishTokens.Radius.Small),
                    color = FlourishTokens.SurfacePage
                ) {
                    Column(Modifier.padding(FlourishTokens.Spacing.Small)) {
                        Text("${review.totalEntries}", style = MaterialTheme.typography.titleMedium, color = FlourishTokens.Primary)
                        Text("Prayers", style = MaterialTheme.typography.bodySmall, color = FlourishTokens.TextSecondary)
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(FlourishTokens.Radius.Small),
                    color = FlourishTokens.SurfacePage
                ) {
                    Column(Modifier.padding(FlourishTokens.Spacing.Small)) {
                        Text("${review.answeredCount}", style = MaterialTheme.typography.titleMedium, color = FlourishTokens.Secondary)
                        Text("Answered", style = MaterialTheme.typography.bodySmall, color = FlourishTokens.TextSecondary)
                    }
                }
            }
            review.busiestMonth?.let { month ->
                Text("Most active month: $month", style = MaterialTheme.typography.bodySmall, color = FlourishTokens.TextSecondary)
            }
            if (review.topThemes.isNotEmpty()) {
                Text(
                    "Top themes: " + review.topThemes.joinToString(", ") { "${it.first} (${it.second})" },
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (review.answeredHighlights.isNotEmpty()) {
                Text("Answered highlights", style = MaterialTheme.typography.labelLarge)
                review.answeredHighlights.forEach { entry ->
                    Text("• ${entry.body}", style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
            }
        }
        Panel("Spiritual mentorship") {
            Text("Request a match with a verified mentor. This is not emergency or professional care.")
            OutlinedButton({ request = true }) { Text("Request a match") }
        }
        SupportFlourishCard(
            app = app,
            run = run,
            notify = notify,
            title = "Share the gift",
            subtitle = "Sponsor a month of Supporter for someone who cannot afford it, or send a one-time gift."
        )
    }
    TextButton({
        run { billingBusy = true; try { process(play.owned()) } finally { billingBusy = false } }
    }, enabled = !billingBusy) { Text("Restore purchase") }
    requests.forEach { row -> Panel(row.status) {
        Text(row.text)
        if (active && row.booking.startsWith("https://")) TextButton({
            run { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(row.booking))) }
        }) { Text("Open mentor booking") }
    } }
    TextButton({
        run { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/account/subscriptions?package=${activity.packageName}&sku=${Play.PRODUCT}"))) }
    }) { Text("Manage Google Play subscription") }
    AnimatedDialog(request.takeIf { it && active }) { MessageDialog("Request mentorship", "What support are you looking for?", 1000, "Queue request", { request = false }) {
        run { community.mentor(it); request = false; notify("Request saved. It will be sent when connected.") }
    } }
    AnimatedDialog(showSponsoredDialog.takeIf { it && !active }) {
        val status = poolStatus
        AlertDialog(
            onDismissRequest = { showSponsoredDialog = false },
            title = { Text("Sponsored Supporter access") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                    Text("Fellow Flourish users sponsor months in a shared community pool so anyone can access guided journeys and Faithfulness Review without financial stress.")
                    when {
                        status == null -> Text("Checking sponsored pool availability...", color = FlourishTokens.TextSecondary)
                        status.canRequest -> Text("${status.available} sponsored ${if (status.available == 1) "month is" else "months are"} available right now. Activating grants 30 days of Flourish Supporter.")
                        status.cooldownEndsAt > now -> {
                            val nextDate = Instant.ofEpochMilli(status.cooldownEndsAt).atZone(ZoneId.systemDefault()).toLocalDate()
                                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                            Text("You can request another sponsored month after $nextDate.")
                        }
                        else -> Text("No sponsored months are available in the pool right now. Please check back soon.")
                    }
                }
            },
            confirmButton = {
                if (status?.canRequest == true) {
                    Action("Activate sponsored month", !poolBusy) {
                        run {
                            poolBusy = true
                            try {
                                community.requestSponsoredMonth()
                                showSponsoredDialog = false
                                notify("Your sponsored month of Flourish Supporter is active.")
                            } finally {
                                poolBusy = false
                            }
                        }
                    }
                } else {
                    TextButton({
                        run {
                            poolBusy = true
                            try { poolStatus = community.sponsoredPoolStatus() }
                            finally { poolBusy = false }
                        }
                    }, enabled = !poolBusy) { Text("Refresh") }
                }
            },
            dismissButton = { TextButton({ showSponsoredDialog = false }) { Text("Close") } }
        )
    }
}

@Composable
internal fun SupportFlourishCard(
    app: FlourishApp,
    run: RunAction,
    notify: suspend (String) -> Unit,
    title: String = "Support Flourish",
    subtitle: String = "Help keep Flourish free for everyone with a one-time gift, or sponsor a month of Supporter for someone else.",
    onDismiss: (() -> Unit)? = null,
    onDismissForever: (() -> Unit)? = null
) {
    val activity = LocalActivity.current
    val community = app.community
    var gifts by remember { mutableStateOf<Map<String, ProductDetails>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }

    suspend fun processGifts(purchases: List<Purchase>, playClient: Play) {
        val relevant = purchases.filter {
            Play.SPONSOR_PRODUCT in it.products || Play.SUPPORT_PRODUCT in it.products
        }
        for (purchase in relevant) {
            if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
                notify("Gift purchase pending in Google Play.")
                continue
            }
            if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) continue
            val productId = purchase.products.firstOrNull {
                it == Play.SPONSOR_PRODUCT || it == Play.SUPPORT_PRODUCT
            } ?: continue
            if (community.uid != null) {
                val result = community.verifyGift(productId, purchase.purchaseToken)
                if (productId == Play.SPONSOR_PRODUCT) {
                    notify("Thank you. You sponsored a month of Supporter (${result.poolAvailable} now in the community pool).")
                } else {
                    notify("Thank you for supporting Flourish.")
                }
            } else if (productId == Play.SUPPORT_PRODUCT) {
                playClient.consume(purchase.purchaseToken)
                notify("Thank you for supporting Flourish.")
            } else {
                notify("Sign in on the Wall tab to finish adding your sponsored month to the pool.")
            }
        }
    }

    val play = remember(activity) {
        activity?.let { act ->
            lateinit var client: Play
            client = Play(act) { result, purchases ->
                when {
                    result.isOk() -> run { processGifts(purchases, client) }
                    result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED ->
                        run { notify("Google Play could not complete checkout.") }
                }
            }
            client
        }
    }
    DisposableEffect(play) { onDispose { play?.close() } }
    LaunchedEffect(play) {
        if (play != null) {
            try { gifts = play.giftOffers() } catch (_: Exception) {}
        }
    }

    val supportItem = gifts[Play.SUPPORT_PRODUCT]
    val sponsorItem = gifts[Play.SPONSOR_PRODUCT]
    val supportPrice = supportItem?.oneTimePurchaseOfferDetails?.formattedPrice
    val sponsorPrice = sponsorItem?.oneTimePurchaseOfferDetails?.formattedPrice

    Panel(title) {
        Text(subtitle, color = FlourishTokens.TextSecondary)
        Action(
            text = if (supportPrice != null) "Support Flourish ($supportPrice)" else "Support Flourish",
            enabled = !busy && activity != null && play != null
        ) {
            run {
                busy = true
                try {
                    val item = supportItem ?: play!!.giftOffers()[Play.SUPPORT_PRODUCT]
                        ?: error("One-time support gifts are not yet active in Google Play for this build.")
                    play!!.purchaseGift(activity!!, item, community.uid)
                } finally {
                    busy = false
                }
            }
        }
        OutlinedButton(
            onClick = {
                run {
                    if (community.uid == null) {
                        notify("Sign in on the Wall tab to sponsor a month in the community pool.")
                        return@run
                    }
                    busy = true
                    try {
                        val item = sponsorItem ?: play!!.giftOffers()[Play.SPONSOR_PRODUCT]
                            ?: error("Sponsored months are not yet active in Google Play for this build.")
                        play!!.purchaseGift(activity!!, item, community.uid)
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy && activity != null && play != null
        ) {
            Text(
                if (sponsorPrice != null) "Sponsor a month for someone else ($sponsorPrice)"
                else "Sponsor a month for someone else"
            )
        }
        Text(
            "Processed as a one-time Google Play purchase. Not a tax-deductible charitable donation.",
            color = FlourishTokens.TextSecondary,
            style = MaterialTheme.typography.bodySmall
        )
        if (onDismiss != null || onDismissForever != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                onDismiss?.let { TextButton(it) { Text("Not now") } }
                onDismissForever?.let { TextButton(it) { Text("Do not show again") } }
            }
        }
    }
}

private fun billingPeriod(period: String): String = when (period) {
    "P1M" -> "month"
    "P1Y" -> "year"
    "P1W" -> "week"
    else -> period
}

@Composable
private fun MessageDialog(
    title: String,
    label: String,
    max: Int,
    action: String,
    close: () -> Unit,
    minimum: Int = 3,
    lines: Int = 3,
    supportingText: String? = null,
    send: (String) -> Unit
) {
    var text by rememberSaveable { mutableStateOf("") }
    val trimmedLength = text.trim().length
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                supportingText?.let {
                    Text(it, color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                Field(text, { text = it }, label, max, lines)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (trimmedLength in 1 until minimum) "At least $minimum characters" else "",
                        color = FlourishTokens.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "${text.length} / $max",
                        color = FlourishTokens.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = { Action(action, trimmedLength >= minimum) { send(text.trim()) } },
        dismissButton = { TextButton(close) { Text("Cancel") } }
    )
}
