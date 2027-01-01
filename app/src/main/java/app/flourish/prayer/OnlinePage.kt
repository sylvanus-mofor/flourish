package app.flourish.prayer

import android.content.Intent
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.text.input.KeyboardType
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
internal fun rememberCommunityUid(community: Community): String? {
    var uid by remember(community) { mutableStateOf(community.uid) }
    DisposableEffect(community) {
        val listener = FirebaseAuth.AuthStateListener { uid = community.uid }
        community.auth?.addAuthStateListener(listener)
        onDispose { community.auth?.removeAuthStateListener(listener) }
    }
    return uid
}

internal val LocalSignedInMember = staticCompositionLocalOf<Member?> { null }
internal val LocalOpenAccount = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
private fun rememberIsOnline(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(ConnectivityManager::class.java) }
    var online by remember { mutableStateOf(manager.activeNetwork != null) }
    DisposableEffect(manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online = true }
            override fun onLost(network: Network) { online = manager.activeNetwork != null }
        }
        manager.registerDefaultNetworkCallback(callback)
        onDispose { manager.unregisterNetworkCallback(callback) }
    }
    return online
}

/** Top-right avatar for the main tabs. Shows nothing when signed out. */
@Composable
internal fun AccountAction() {
    val member = LocalSignedInMember.current ?: return
    val open = LocalOpenAccount.current ?: return
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    IconButton(
        onClick = open,
        modifier = pressScale(interaction).semantics { contentDescription = "Account and settings" },
        interactionSource = interaction
    ) {
        PrayerAvatar(member.alias, member.photo)
    }
}

@Composable
internal fun OnlinePage(
    app: FlourishApp,
    plus: Boolean,
    now: Long,
    bibleVersion: BibleVersion,
    run: RunAction,
    notify: suspend (String) -> Unit,
    tradition: Tradition = Tradition.Shared,
    back: (() -> Unit)? = null,
    openAccount: Boolean = false,
    onAccountOpened: () -> Unit = {}
) {
    val community = app.community
    val uid = rememberCommunityUid(community)
    if (!community.enabled) Page(if (plus) "Flourish Supporter" else "Prayer wall") {
        back?.let { TextButton(it) { ActionLabel("Back", Icons.AutoMirrored.Filled.ArrowBack) } }
        EmptyState(R.drawable.empty_offline, "Community is off", "Prayer, Scripture and your journal still work offline.")
    } else {
        val owner = uid
        // A plan picked before sign-in survives the account and profile steps.
        var subscribeIntent by rememberSaveable { mutableStateOf<String?>(null) }
        if (owner == null) Account(community, plus, tradition, run, notify, back, app, subscribeIntent) { subscribeIntent = it }
        else key(owner, plus) {
            MemberPage(
                app, owner, plus, now, bibleVersion, tradition, run, notify, back, openAccount, onAccountOpened,
                subscribeIntent
            ) { subscribeIntent = null }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Account(
    community: Community, plus: Boolean, tradition: Tradition, run: RunAction, notify: suspend (String) -> Unit, back: (() -> Unit)?,
    app: FlourishApp, subscribeIntent: String?, onSubscribeIntent: (String) -> Unit
) {
    val activity = LocalActivity.current
    val googleClientId = remember(activity) {
        activity?.let {
            val id = it.resources.getIdentifier("default_web_client_id", "string", it.packageName)
            if (!BuildConfig.USE_EMULATORS && id != 0) it.getString(id) else null
        }
    }
    var showEmail by rememberSaveable { mutableStateOf(false) }
    // The Supporter page leads with plans. Account fields appear once someone commits or says they already subscribe.
    var existingSupporter by rememberSaveable { mutableStateOf(false) }
    val signInVisible = !plus || existingSupporter || subscribeIntent != null
    var revealTick by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val hasGoogle = activity != null && !googleClientId.isNullOrBlank()
    val reducedMotion = LocalReduceMotion.current
    val autofill = LocalAutofillManager.current
    val signIn: (Boolean) -> Unit = { register ->
        run {
            busy = true
            try {
                val message = community.account(email.trim(), password, register)
                autofill?.commit()
                notify(message)
            }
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
    val ready = !busy
    var signInTried by remember { mutableStateOf(false) }
    var resetTried by remember { mutableStateOf(false) }
    val emailValid = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    val emailError = if ((signInTried || resetTried) && !emailValid) "Enter a valid email address." else null
    val passwordError = if (signInTried && password.length < 8) {
        if (password.isEmpty()) "Enter your password." else "Use at least 8 characters."
    } else null
    val attemptSignIn: (Boolean) -> Unit = { register ->
        signInTried = true
        if (emailValid && password.length >= 8) {
            signIn(register)
            signInTried = false
        }
    }
    val attemptReset: () -> Unit = {
        resetTried = true
        if (emailValid) {
            resetTried = false
            resetPassword()
        }
    }
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    LaunchedEffect(revealTick) {
        if (revealTick > 0) {
            withFrameNanos { }
            if (reducedMotion) listState.scrollToItem(SIGN_IN_ITEM) else listState.animateScrollToItem(SIGN_IN_ITEM)
        }
    }
    Column(Modifier.fillMaxSize().background(FlourishTokens.SurfacePage).nestedScroll(behavior.nestedScrollConnection)) {
        FlourishLargeTopBar(
            title = if (plus) "Flourish Supporter" else "Prayer wall",
            scrollBehavior = behavior,
            back = back
        )
        LazyColumn(
            state = listState,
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
                        if (plus) "Here is what Supporter adds. Choose a plan below to begin."
                        else "Sign in to share a request, pray for others and stay connected.",
                        color = FlourishTokens.TextSecondary,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    if (!plus) {
                        Text(
                            "Signing in is free. No subscription or payment required.",
                            color = FlourishTokens.TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            if (plus) {
                item { SupporterPitch(tradition) }
                item {
                    SignedOutPlans(
                        chosen = subscribeIntent != null,
                        onChoose = {
                            onSubscribeIntent(it)
                            revealTick++
                        },
                        onChange = onSubscribeIntent,
                        onExisting = {
                            existingSupporter = true
                            revealTick++
                        }
                    )
                }
            }
            if (plus && signInVisible) item {
                Text(
                    if (subscribeIntent != null) "Create your free account to finish. Google Play opens right after."
                    else "Sign in to restore your Supporter access.",
                    color = FlourishTokens.TextSecondary,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            if (signInVisible && hasGoogle && !showEmail) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                        GoogleSignInButton(if (plus) "Continue with Google" else "Sign in with Google", enabled = !busy, click = signInWithGoogle)
                        TextButton({ showEmail = true }, enabled = !busy) {
                            Icon(Icons.Filled.MailOutline, contentDescription = null)
                            Spacer(Modifier.width(FlourishTokens.Spacing.Small))
                            Text("Use email instead")
                        }
                    }
                }
            }
            if (signInVisible) item {
                AnimatedVisibility(
                    visible = signInVisible && (showEmail || !hasGoogle),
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
                            Field(
                                email, { email = it }, "Email", 254, leadingIcon = Icons.Filled.MailOutline,
                                error = emailError, keyboardType = KeyboardType.Email,
                                contentType = ContentType.EmailAddress + ContentType.Username
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { if (it.length <= 128) password = it },
                                modifier = Modifier.fillMaxWidth().semantics {
                                    contentType = ContentType.Password + ContentType.NewPassword
                                },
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
                                supportingText = (passwordError ?: "Use at least 8 characters.".takeIf { password.isNotEmpty() && password.length < 8 })
                                    ?.let { { Text(it) } },
                                isError = passwordError != null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                singleLine = true,
                                shape = RoundedCornerShape(FlourishTokens.Radius.Small),
                                colors = OutlinedTextFieldDefaults.colors(
                                    unfocusedBorderColor = FlourishTokens.BorderInput,
                                    focusedBorderColor = FlourishTokens.Primary
                                ),
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation()
                            )
                            Action("Sign in", ready, icon = Icons.Filled.Lock) { attemptSignIn(false) }
                            Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                                TextButton({ attemptSignIn(true) }, enabled = ready) {
                                    Icon(Icons.Filled.PersonAdd, contentDescription = null)
                                    Spacer(Modifier.width(FlourishTokens.Spacing.XSmall))
                                    Text("Create account")
                                }
                                TextButton(attemptReset, enabled = ready) {
                                    ActionLabel("Reset password", Icons.Filled.Key)
                                }
                            }
                        }
                    }
                }
            }
            if (plus) item {
                SupportFlourishCard(
                    app = app,
                    run = run,
                    notify = notify,
                    title = "Prefer a one-time gift?",
                    subtitle = "No account or subscription needed. A one-time gift keeps Flourish running with no annoying ads, or you can sponsor a month for someone else.",
                    primary = false
                )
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

private const val SIGN_IN_ITEM = 3

@Composable
private fun SignedOutPlans(chosen: Boolean, onChoose: (String) -> Unit, onChange: (String) -> Unit, onExisting: () -> Unit) {
    val context = LocalContext.current
    val play = remember { Play(context) { _, _ -> } }
    DisposableEffect(play) { onDispose { play.close() } }
    var offers by remember { mutableStateOf<List<ProductDetails.SubscriptionOfferDetails>?>(null) }
    var selectedToken by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(play) {
        offers = try { play.offer().baseOffers() } catch (_: Exception) { emptyList() }
    }
    val plans = offers.orEmpty()
    val selected = plans.preferred(selectedToken)
    // Plans are optional context here: without them the button still starts the account step.
    val period = selected?.period().orEmpty()
    LaunchedEffect(period, chosen) { if (chosen) onChange(period) }
    Panel("Choose your plan") {
        when {
            offers == null -> Text("Loading plans from Google Play...", color = FlourishTokens.TextSecondary)
            plans.isNotEmpty() -> PlanChoices(plans, selected?.offerToken) { selectedToken = it }
            else -> Text(
                "Plans appear here when Google Play is reachable.",
                color = FlourishTokens.TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Action("Become a Supporter", icon = Icons.Filled.Star) { onChoose(period) }
        TextButton(onExisting) { ActionLabel("Already a Supporter? Sign in", Icons.Filled.Lock) }
    }
}

@Composable
private fun GoogleSignInButton(label: String, enabled: Boolean, click: () -> Unit) {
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
            Text(label, style = MaterialTheme.typography.labelLarge)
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
    back: (() -> Unit)?,
    openAccount: Boolean,
    onAccountOpened: () -> Unit,
    subscribeIntent: String?,
    onIntentUsed: () -> Unit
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
    val openSupporter = LocalOpenSupporter.current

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

    LaunchedEffect(owner) { community.scheduleIfStale(owner) }
    LaunchedEffect(openAccount) {
        if (openAccount) {
            showAccount = true
            onAccountOpened()
        }
    }
    LaunchedEffect(showAccount, owner, member?.moderator) {
        if (showAccount && !plus && member != null && member?.moderator != true) {
            refreshApplicationStatus()
        }
    }

    Column(Modifier.fillMaxSize().background(FlourishTokens.SurfacePage).nestedScroll(behavior.nestedScrollConnection)) {
        FlourishLargeTopBar(
            title = if (plus) "Flourish Supporter" else "Prayer wall",
            scrollBehavior = behavior,
            back = back,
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
                        PrayerAvatar(activeMember.alias, activeMember.photo)
                    } else {
                        Icon(
                            Icons.Filled.AccountCircle,
                            contentDescription = "Account and settings",
                            tint = FlourishTokens.Primary,
                            modifier = Modifier.size(FlourishTokens.IconSize.Medium)
                        )
                    }
                }
            }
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
                                "testimony" -> "testimony"
                                "pray" -> "prayer"
                                "unpray" -> "prayer removal"
                                "like" -> "like"
                                "unlike" -> "like removal"
                                "comment" -> "comment"
                                "reply" -> "reply"
                                "report" -> "report"
                                "commentReport" -> "comment report"
                                "delete" -> "request deletion"
                                "mentor" -> "mentorship request"
                                else -> action.kind
                            }
                            Panel("Could not send $actionLabel") {
                                Text(action.error, color = FlourishTokens.TextSecondary)
                                Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                                    TextButton({
                                        run {
                                            app.database.withTransaction {
                                                if (action.kind == "post" || action.kind == "testimony") store.postStatus(owner, action.id, "Queued")
                                                if (action.kind == "mentor") store.mentorStatus(owner, action.id, "Queued")
                                                if (action.kind == "pray") store.save(Prayed(owner, action.target))
                                                if (action.kind == "unpray") store.unpray(owner, action.target)
                                                if (action.kind == "like") store.save(Liked(owner, action.target))
                                                if (action.kind == "unlike") store.unlike(owner, action.target)
                                                store.error(action.id, "")
                                            }
                                            community.schedule(owner, periodic = false)
                                        }
                                    }) { ActionLabel("Retry", Icons.Filled.Refresh) }
                                    TextButton({
                                        run {
                                            app.database.withTransaction {
                                                if (action.kind == "post" || action.kind == "testimony") store.deletePost(owner, action.id)
                                                if (action.kind == "mentor") store.deleteMentorRequest(owner, action.id)
                                                store.finish(action.id)
                                            }
                                        }
                                    }) { ActionLabel("Discard", Icons.Filled.Delete, color = FlourishTokens.Danger) }
                                }
                            }
                        }

                        val activeMember = member
                        if (activeMember == null) {
                            val actionLabel = if (plus && subscribeIntent != null) "Continue to Google Play" else "Continue"
                            InlineProfileSetup(community.accountPhoto, community.accountAlias, actionLabel, run) { alias, city, country, photo ->
                                run {
                                    community.profile(alias, city, country, photo)
                                    notify("Profile saved.")
                                }
                            }
                        } else if (plus) {
                            Plus(app, activeMember, now, bibleVersion, tradition, run, notify, subscribeIntent, onIntentUsed)
                        } else {
                            Wall(app, owner, now, activeMember.plusUntil > now, activeMember.moderator, run, notify)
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
            supporter = (member?.plusUntil ?: 0) > now,
            onBecomeSupporter = { showAccount = false; openSupporter?.invoke() },
            onSignOut = { showAccount = false; requireNotNull(community.auth).signOut() },
            onDeleteAccount = { showAccount = false; delete = true },
            onDismiss = { showAccount = false }
        )
    }

    AnimatedDialog(editing.takeIf { it }) {
        ProfileDialog(member, community.accountPhoto, (member?.plusUntil ?: 0) > now, run, { editing = false }) { alias, city, country, photo ->
            // A name or place change shows at once and the dialog closes. A photo change waits for the server to confirm it.
            if (photo == initialPhotoChoice(member, community.accountPhoto)) editing = false
            run { community.profile(alias, city, country, photo); editing = false; notify("Profile updated.") }
        }
    }

    AnimatedDialog(delete.takeIf { it }) {
        AlertDialog(
            onDismissRequest = { delete = false },
            title = { Text("Delete your online account?") },
            text = { Text("This removes your community profile, prayer wall activity and mentorship requests. Your private journal and Bible notes stay on this device. Cancel any Play subscription separately in Google Play.") },
            confirmButton = {
                TextButton({ run { community.deleteAccount(); delete = false; notify("Account deleted.") } }) {
                    ActionLabel("Delete account", Icons.Filled.Delete, color = FlourishTokens.Danger)
                }
            },
            dismissButton = { TextButton({ delete = false }) { ActionLabel("Cancel", Icons.Filled.Close) } }
        )
    }

    AnimatedDialog(showRules.takeIf { it }) {
        AlertDialog(
            onDismissRequest = { showRules = false },
            title = { Text("Community guidelines") },
            text = { Text("Offer prayer with kindness. Do not harass, solicit or share identifying details or medical advice. Moderators review requests before publication. Report posts that break these guidelines. If you are in immediate danger, contact local emergency services.") },
            confirmButton = { TextButton({ showRules = false }) { ActionLabel("Close", Icons.Filled.Close) } }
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

private fun initialPhotoChoice(member: Member?, accountPhoto: String?) = when {
    member == null -> if (accountPhoto != null) Community.PHOTO_ACCOUNT else Community.PHOTO_NONE
    member.photo.isBlank() -> Community.PHOTO_NONE
    member.photo.startsWith(INLINE_PHOTO_PREFIX) -> Community.PHOTO_KEEP
    else -> Community.PHOTO_ACCOUNT
}

@Composable
private fun PhotoChooser(
    name: String,
    choice: String,
    stored: String,
    accountPhoto: String?,
    supporter: Boolean,
    run: RunAction,
    set: (String) -> Unit
) {
    val context = LocalContext.current
    var cropping by remember { mutableStateOf<Bitmap?>(null) }
    var encoding by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) run { cropping = loadAvatarSource(context, uri) }
    }
    val shown = when (choice) {
        Community.PHOTO_NONE -> ""
        Community.PHOTO_ACCOUNT -> accountPhoto.orEmpty()
        Community.PHOTO_KEEP -> stored
        else -> choice
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PrayerAvatar(name.ifBlank { "?" }, shown, FlourishTokens.IconSize.Large)
        Column {
            if (accountPhoto != null && choice != Community.PHOTO_ACCOUNT) {
                TextButton({ set(Community.PHOTO_ACCOUNT) }) { ActionLabel("Use my Google photo", Icons.Filled.AccountCircle) }
            }
            if (supporter) {
                TextButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    ActionLabel("Upload a photo", Icons.Filled.AddAPhoto)
                }
            }
            if (choice != Community.PHOTO_NONE) {
                TextButton({ set(Community.PHOTO_NONE) }) { ActionLabel("Use my initials", Icons.Filled.Person) }
            }
        }
    }
    AnimatedDialog(cropping) { source ->
        PhotoCropDialog(source, encoding, { cropping = null }) { x, y, side ->
            run {
                encoding = true
                try {
                    set(encodeAvatar(source, x, y, side))
                    cropping = null
                } finally {
                    encoding = false
                }
            }
        }
    }
    if (!supporter) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Lock, null, Modifier.size(FlourishTokens.IconSize.Small), tint = FlourishTokens.Secondary)
            Text(
                "Uploading your own photo is part of Flourish Supporter.",
                color = FlourishTokens.TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun InlineProfileSetup(
    accountPhoto: String?, suggestedName: String, actionLabel: String, run: RunAction,
    save: (String, String, String, String) -> Unit
) {
    var alias by rememberSaveable { mutableStateOf(suggestedName) }
    var city by rememberSaveable { mutableStateOf("") }
    var country by rememberSaveable { mutableStateOf("") }
    var share by rememberSaveable { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    var photo by rememberSaveable { mutableStateOf(initialPhotoChoice(null, accountPhoto)) }
    Panel("Choose your community name") {
        Text(
            "Use your first name and last initial. Your town or city stays private unless you choose to share it.",
            color = FlourishTokens.TextSecondary
        )
        Field(alias, { alias = it }, "First name and last initial", 34, error = if (tried && alias.isBlank()) "Enter your first name and last initial." else null)
        PhotoChooser(alias, photo, "", accountPhoto, supporter = false, run = run) { photo = it }
        if (alias.isNotBlank()) Text("This is how others will see you.", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodyMedium)
        Check("Share my town or city when I pray", share) { share = it }
        if (share) {
            Field(country, { country = it }, "Country", 60, error = if (tried && country.isBlank()) "Enter your country." else null)
            Field(city, { city = it }, "Town or city (optional)", 60)
        }
        Action(actionLabel, icon = Icons.Filled.PersonAdd) {
            if (alias.isBlank() || (share && country.isBlank())) tried = true
            else save(alias.trim(), if (share) city.trim() else "", if (share) country.trim() else "", photo)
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
    supporter: Boolean,
    onBecomeSupporter: () -> Unit,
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
                        PrayerAvatar(member.alias, member.photo)
                        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                            Text(member.alias, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (place.isNotBlank()) "Town or city: $place" else "Town or city hidden",
                                color = FlourishTokens.TextSecondary,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    HairlineDivider()
                    TextButton(onEditProfile) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(FlourishTokens.IconSize.Small))
                        Spacer(Modifier.width(FlourishTokens.Spacing.Small))
                        Text("Edit profile and town or city")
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
                                ModeratorRequestButton("Request moderator access", supporter, onRequestModerator, onBecomeSupporter)
                            }
                            "Pending" -> {
                                Text("Moderator request in review.", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                                TextButton(onRefreshStatus) { ActionLabel("Check status", Icons.Filled.Refresh) }
                            }
                            "Approving" -> {
                                Text("Moderator access is being prepared.", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                                TextButton(onRefreshStatus) { ActionLabel("Check status", Icons.Filled.Refresh) }
                            }
                            "Approved" -> {
                                Text("Moderator access approved. Sign out and sign back in to enable tools.", color = FlourishTokens.Primary, style = MaterialTheme.typography.bodySmall)
                            }
                            "Rejected" -> {
                                if (canApply) ModeratorRequestButton("Request moderator access again", supporter, onRequestModerator, onBecomeSupporter)
                                else Text("Moderator request declined. You can apply again after 30 days.", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            }
                            "Unavailable" -> {
                                TextButton(onRefreshStatus) { ActionLabel("Retry moderator status", Icons.Filled.Refresh) }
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
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(FlourishTokens.IconSize.Small), tint = FlourishTokens.Danger)
                    Spacer(Modifier.width(FlourishTokens.Spacing.Small))
                    Text("Delete online account", color = FlourishTokens.Danger)
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { ActionLabel("Close", Icons.Filled.Close) } }
    )
}

@Composable
private fun ModeratorRequestButton(label: String, supporter: Boolean, request: () -> Unit, becomeSupporter: () -> Unit) {
    if (supporter) {
        TextButton(request) { ActionLabel(label, Icons.Filled.Security) }
        return
    }
    Text(
        "Moderators are Flourish Supporters. Become a Supporter first, then apply.",
        color = FlourishTokens.TextSecondary,
        style = MaterialTheme.typography.bodySmall
    )
    TextButton(becomeSupporter) { ActionLabel("Become a Supporter", Icons.Filled.Star) }
}

@Composable
private fun ProfileDialog(
    member: Member?,
    accountPhoto: String?,
    supporter: Boolean,
    run: RunAction,
    close: () -> Unit,
    save: (String, String, String, String) -> Unit
) {
    var alias by remember { mutableStateOf(member?.alias.orEmpty()) }
    var city by remember { mutableStateOf(member?.city.orEmpty()) }
    var country by remember { mutableStateOf(member?.country.orEmpty()) }
    var share by remember { mutableStateOf(country.isNotBlank()) }
    var photo by remember { mutableStateOf(initialPhotoChoice(member, accountPhoto)) }
    var tried by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = close, title = { Text("Community profile") }, text = {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
        ) {
            Field(alias, { alias = it }, "First name and last initial", 34, error = if (tried && alias.isBlank()) "Enter your first name and last initial." else null)
            PhotoChooser(alias, photo, member?.photo.orEmpty(), accountPhoto, supporter, run) { photo = it }
            Check("Share my town or city with the author when I pray", share) { share = it }
            if (share) {
                Field(country, { country = it }, "Country", 60, error = if (tried && country.isBlank()) "Enter your country." else null)
                Field(city, { city = it }, "Town or city (optional)", 60)
            }
        }
    }, confirmButton = {
        Action("Save", icon = Icons.Filled.Done) {
            if (alias.isBlank() || (share && country.isBlank())) tried = true
            else save(alias.trim(), if (share) city.trim() else "", if (share) country.trim() else "", photo)
        }
    }, dismissButton = { TextButton(close) { ActionLabel("Cancel", Icons.Filled.Close) } })
}

@Composable
private fun Wall(
    app: FlourishApp,
    owner: String,
    now: Long,
    supporter: Boolean,
    moderator: Boolean,
    run: RunAction,
    notify: suspend (String) -> Unit
) {
    val store = app.database.store()
    val community = app.community
    val allPosts by remember(owner) { store.wall(owner) }.collectAsStateWithLifecycle(emptyList())
    val prayed by remember(owner) { store.prayed(owner) }.collectAsStateWithLifecycle(emptyList())
    val liked by remember(owner) { store.liked(owner) }.collectAsStateWithLifecycle(emptyList())
    val previews by remember(owner) { store.previews(owner) }.collectAsStateWithLifecycle(emptyList())
    val notices by remember(owner) { store.notices(owner) }.collectAsStateWithLifecycle(emptyList())
    var section by rememberSaveable { mutableStateOf(PRAYERS_SECTION) }
    var filter by rememberSaveable { mutableStateOf("All") }
    var create by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<String?>(null) }
    var people by remember { mutableStateOf<String?>(null) }
    var commenting by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<DeleteRequest?>(null) }

    val testimonies = section == TESTIMONIES_SECTION
    val posts = remember(allPosts, testimonies) { allPosts.filter { (it.kind == "testimony") == testimonies } }
    val ownPosts = remember(posts) { posts.filter { it.mine } }
    val communityPosts = remember(posts) { posts.filterNot { it.mine } }
    val prayedIds = remember(prayed) { prayed.toSet() }
    val likedIds = remember(liked) { liked.toSet() }
    val online = rememberIsOnline()
    val noun = if (testimonies) "testimonies" else "requests"
    val peopleByPost = remember(previews, supporter) {
        if (supporter) previews.groupBy({ it.post }, { AvatarPerson(it.name, it.photo) }) else emptyMap()
    }
    val seenPrefs = remember(app) { app.getSharedPreferences("preferences", 0) }
    val seenKey = "prayersSeen:$owner"
    val prayerTotal = remember(allPosts) {
        allPosts.filter { it.mine && it.kind == "prayer" && it.status == "Published" }.sumOf { it.prayerCount }
    }
    val seenOnOpen = remember(owner) { seenPrefs.getInt(seenKey, -1) }
    val latestTotal by rememberUpdatedState(prayerTotal)
    // Posts load after the first frame, so a zero total is never saved as "seen".
    DisposableEffect(owner) { onDispose { if (latestTotal > 0) seenPrefs.edit().putInt(seenKey, latestTotal).apply() } }
    val communityCard: @Composable (WallPost) -> Unit = { post ->
        if (testimonies) TestimonyCard(
            post = post,
            now = now,
            liked = post.id in likedIds,
            like = { run { community.like(post.id) } },
            unlike = { run { community.unlike(post.id) } },
            report = { report = post.id },
            onDelete = if (moderator) ({ deleting = DeleteRequest(post.id, true) }) else null,
            openComments = { commenting = post.id },
            supporter = supporter
        ) else CommunityPrayerCard(
            post = post,
            now = now,
            prayed = post.id in prayedIds,
            people = peopleByPost[post.id].orEmpty(),
            supporter = supporter,
            pray = {
                run {
                    community.pray(post.id)
                    app.practice.record(LocalDate.now())
                    notify("Thank you for praying.")
                }
            },
            unpray = { run { community.unpray(post.id) } },
            report = { report = post.id },
            onDelete = if (moderator) ({ deleting = DeleteRequest(post.id, true) }) else null,
            onSeePrayers = { people = post.id }
        )
    }
    val ownCard: @Composable (WallPost) -> Unit = { post ->
        if (testimonies) TestimonyCard(
            post = post,
            now = now,
            liked = false,
            like = {},
            unlike = {},
            report = {},
            onDelete = { deleting = DeleteRequest(post.id, false) },
            openComments = { commenting = post.id }
        ) else OwnPrayerCard(post, now, peopleByPost[post.id].orEmpty(), { deleting = DeleteRequest(post.id, false) }) { people = post.id }
    }

    notices.filterNot { it.id.startsWith(FEEDBACK_NOTICE_PREFIX) }.forEach { notice ->
        Panel("Update from moderators") {
            Text(notice.message, color = FlourishTokens.TextSecondary)
            TextButton({ run { community.dismissNotice(notice.id) } }) { ActionLabel("Dismiss", Icons.Filled.Close) }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
        WallSwitch(section) { section = it; filter = "All" }
        if (!testimonies && prayerTotal > 0) PrayedForYou(prayerTotal, if (seenOnOpen < 0) 0 else (prayerTotal - seenOnOpen).coerceAtLeast(0))
        Action(if (testimonies) "Share testimony" else "Request prayer", icon = Icons.Filled.Add) { create = true }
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
                if (online) EmptyState(R.drawable.empty_prayer_wall, "A quiet moment", "No $noun right now. Pull down to refresh.")
                else EmptyState(R.drawable.empty_offline, "You are offline", "${noun.replaceFirstChar { it.uppercase() }} will appear when you reconnect.")
            } else {
                communityPosts.forEach { communityCard(it) }
            }
        }
        "Yours" -> {
            if (ownPosts.isEmpty()) {
                EmptyState(
                    R.drawable.empty_prayer_wall,
                    if (testimonies) "No testimonies yet" else "No requests yet",
                    "${noun.replaceFirstChar { it.uppercase() }} you share appear here with their status."
                )
            } else {
                ownPosts.forEach { ownCard(it) }
            }
        }
        else -> {
            if (posts.isEmpty()) {
                if (online) EmptyState(
                    R.drawable.empty_prayer_wall,
                    "A quiet moment",
                    if (testimonies) "Share what God has done in your life to encourage others." else "Share what is on your heart to get started."
                )
                else EmptyState(R.drawable.empty_offline, "You are offline", "${noun.replaceFirstChar { it.uppercase() }} will appear when you reconnect.")
            } else {
                if (communityPosts.isNotEmpty()) {
                    WallSectionTitle(if (testimonies) "Community testimonies" else "Community requests")
                    communityPosts.forEach { communityCard(it) }
                }
                if (ownPosts.isNotEmpty()) {
                    WallSectionTitle(if (testimonies) "Your testimonies" else "Your requests")
                    ownPosts.forEach { ownCard(it) }
                }
                if (communityPosts.isEmpty()) {
                    Text(
                        "No other community $noun right now. Pull down to check for updates.",
                        color = FlourishTokens.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }

    AnimatedDialog(create.takeIf { it }) {
        MessageDialog(
            title = if (testimonies) "Share testimony" else "Request prayer",
            label = if (testimonies) "What has God done for you?" else "What can we pray for?",
            max = 1000,
            action = if (testimonies) "Share testimony" else "Share request",
            close = { create = false },
            supportingText = if (testimonies) "Moderators review testimonies before they appear on the wall."
            else "Moderators review requests before they appear on the wall."
        ) {
            run {
                community.post(it, testimonies)
                create = false
                notify(if (testimonies) "Testimony shared for review." else "Request shared for review.")
            }
        }
    }

    AnimatedDialog(report) { id ->
        MessageDialog(
            title = if (testimonies) "Report this testimony" else "Report this request",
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

    AnimatedDialog(people) { id -> PrayerPeopleDialog(app, owner, id) { people = null } }

    AnimatedDialog(commenting) { id ->
        val post = allPosts.find { it.id == id }
        if (post != null) TestimonyCommentsDialog(app, post, now, supporter, run, notify) { commenting = null }
        else LaunchedEffect(Unit) { commenting = null }
    }

    AnimatedDialog(deleting) { request ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(if (testimonies) "Delete this testimony?" else "Delete this request?") },
            text = {
                Text(
                    when {
                        testimonies && request.moderator -> "This permanently removes the testimony for everyone. Anyone who reported it will be told it was removed."
                        testimonies -> "This permanently removes your testimony with its likes and comments for everyone. This cannot be undone."
                        request.moderator -> "This permanently removes the request for everyone. Anyone who reported it will be told it was removed."
                        else -> "This permanently removes your request and its prayer count for everyone. This cannot be undone."
                    }
                )
            },
            confirmButton = {
                TextButton({
                    deleting = null
                    run {
                        if (request.moderator) community.moderatorDelete(request.post) else community.deletePost(request.post)
                        notify(if (testimonies) "Testimony deleted." else "Request deleted.")
                    }
                }) { ActionLabel("Delete", Icons.Filled.Delete, color = FlourishTokens.Danger) }
            },
            dismissButton = { TextButton({ deleting = null }) { ActionLabel("Cancel", Icons.Filled.Close) } }
        )
    }
}

private data class DeleteRequest(val post: String, val moderator: Boolean)

@Composable
internal fun PrayerPeopleDialog(app: FlourishApp, owner: String, id: String, close: () -> Unit) {
    val store = app.database.store()
    val community = app.community
    var receiptError by remember(id) { mutableStateOf<String?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    val posts by remember(owner) { store.wall(owner) }.collectAsStateWithLifecycle(emptyList())
    val mine = posts.find { it.id == id }?.mine == true
    val receipts by remember(owner, id) { store.receipts(owner, id) }.collectAsStateWithLifecycle(emptyList())
    LaunchedEffect(id) {
        try { community.receipts(id) }
        catch (e: CommunityException) {
            android.util.Log.w("Flourish", "Prayer supporters unavailable: ${e.code}")
            receiptError = if (e.code.name == "PERMISSION_DENIED") "Seeing who prayed for other requests is part of Flourish Supporter."
            else "Connect to see the latest members and any changes to town or city sharing."
        } finally { loading = false }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (mine) "Who prayed for you" else "Who prayed") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
            ) {
                val error = receiptError
                if (error != null) Text(error)
                else if (loading && receipts.isEmpty()) Text("Checking…", color = FlourishTokens.TextSecondary)
                else if (receipts.isEmpty()) Text("No prayers recorded yet.", color = FlourishTokens.TextSecondary)
                else receipts.forEach { receipt ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PrayerAvatar(receipt.name, receipt.photo)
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
        confirmButton = { TextButton(close) { ActionLabel("Close", Icons.Filled.Close) } }
    )
}

internal val LocalOpenSupporter = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun SupporterNudge(label: String = "See who prayed and from where") {
    val open = LocalOpenSupporter.current ?: return
    Row(
        modifier = Modifier.clip(RoundedCornerShape(FlourishTokens.Radius.Small)).minimumInteractiveComponentSize()
            .clickable(role = Role.Button, onClickLabel = "Learn about Flourish Supporter", onClick = open),
        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Group, null, Modifier.size(FlourishTokens.IconSize.Small), tint = FlourishTokens.Secondary)
        Text(
            label,
            color = LocalFlourishPalette.current.secondaryText,
            style = MaterialTheme.typography.labelMedium
        )
        Icon(
            Icons.Filled.ChevronRight, null, Modifier.size(FlourishTokens.IconSize.Small),
            tint = FlourishTokens.TextSecondary
        )
    }
}

@Composable
internal fun PrayerCount(count: Int, people: List<AvatarPerson>, onClick: (() -> Unit)?) {
    val click = onClick?.let {
        Modifier.clip(RoundedCornerShape(FlourishTokens.Radius.Small))
            .clickable(role = Role.Button, onClickLabel = "See who prayed", onClick = it)
    } ?: Modifier
    Row(
        modifier = Modifier.fillMaxWidth().then(click).padding(vertical = FlourishTokens.Spacing.XSmall),
        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (people.isNotEmpty()) AvatarStack(people, count, Modifier.weight(1f, fill = false))
            else Icon(
                Icons.Filled.FavoriteBorder,
                contentDescription = null,
                modifier = Modifier.size(FlourishTokens.IconSize.Small),
                tint = FlourishTokens.Secondary
            )
            CompositionLocalProvider(LocalContentColor provides FlourishTokens.TextSecondary) {
                ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                    if (count == 0) Text("No prayers yet")
                    else Row {
                        RollingCount(count)
                        Text(if (count == 1) " person prayed" else " people prayed")
                    }
                }
            }
        }
        if (onClick != null) {
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(FlourishTokens.IconSize.Small),
                tint = FlourishTokens.TextSecondary
            )
        }
    }
}

@Composable
private fun OwnPrayerCard(post: WallPost, now: Long, people: List<AvatarPerson>, onDelete: () -> Unit, onSeePrayers: () -> Unit) {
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
                PrayerCount(post.prayerCount, people, onSeePrayers.takeIf { post.prayerCount > 0 })
            }
            TextButton(onDelete) { ActionLabel("Delete request", Icons.Filled.Delete, color = FlourishTokens.Danger) }
        }
    }
}

@Composable
private fun WallSectionTitle(title: String) {
    Text(title, color = FlourishTokens.Primary, style = MaterialTheme.typography.titleLarge)
}

@Composable
internal fun PrayerStatus(status: String) {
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
private fun CommunityPrayerCard(
    post: WallPost,
    now: Long,
    prayed: Boolean,
    people: List<AvatarPerson>,
    supporter: Boolean,
    pray: () -> Unit,
    unpray: () -> Unit,
    report: () -> Unit,
    onDelete: (() -> Unit)?,
    onSeePrayers: () -> Unit
) {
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
                PrayerAvatar(post.author, post.authorPhoto)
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
                        if (onDelete != null) DropdownMenuItem(
                            text = { Text("Delete request", color = FlourishTokens.Danger) },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(FlourishTokens.IconSize.Small),
                                    tint = FlourishTokens.Danger
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            }
                        )
                    }
                }
            }
            Text(post.text, style = MaterialTheme.typography.bodyLarge)
            PrayerCount(post.prayerCount, people, onSeePrayers.takeIf { supporter && post.prayerCount > 0 })
            if (!supporter && post.prayerCount > 0) SupporterNudge()
            OutlinedButton(onClick = if (prayed) unpray else pray) {
                Icon(
                    if (prayed) Icons.Filled.CheckCircle else Icons.Filled.FavoriteBorder,
                    contentDescription = null,
                    modifier = Modifier.size(FlourishTokens.IconSize.Small),
                    tint = if (prayed) FlourishTokens.Primary else FlourishTokens.Secondary
                )
                Spacer(Modifier.width(FlourishTokens.Spacing.Small))
                Text(if (prayed) "Prayed, tap to undo" else "I prayed for this")
            }
        }
    }
}

internal fun formatPostTime(created: Long, now: Long): String {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Moderation(
    community: Community,
    run: RunAction,
    notify: suspend (String) -> Unit,
    close: () -> Unit,
    refresh: () -> Unit
) {
    var rows by remember { mutableStateOf<Map<*, *>?>(null) }
    val queue = remember { ServerQueue() }
    LaunchedEffect(Unit) { run { rows = community.call("moderation") } }
    // The row leaves the list at once and returns if the server refuses.
    fun update(kind: String, id: String, message: String, mentor: String = "", comment: String = "") {
        val before = rows ?: return
        rows = before.without(kind, id, comment)
        run {
            queue.submit(
                send = { community.call("moderationAction", mapOf("kind" to kind, "id" to id, "mentor" to mentor, "comment" to comment)) },
                reload = { community.call("moderation") },
                onSynced = { rows = it },
                onFailed = { rows = it ?: before }
            )
            refresh()
            notify(message)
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
                    Text("Pending posts (${pending.size})", style = MaterialTheme.typography.titleMedium, color = FlourishTokens.Primary)
                    if (pending.isEmpty()) Text("No posts awaiting review.", color = FlourishTokens.TextSecondary)
                    pending.forEachIndexed { index, row ->
                        if (index > 0) HairlineDivider()
                        val testimony = row.optString("kind") == "testimony"
                        val noun = if (testimony) "Testimony" else "Request"
                        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                            Text(if (testimony) "${row.string("author")} (testimony)" else row.string("author"), style = MaterialTheme.typography.labelLarge)
                            Text(row.string("text"), style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                                TextButton({ update("publish", row.string("id"), "$noun published.") }) {
                                    ActionLabel("Publish", Icons.Filled.CheckCircle)
                                }
                                TextButton({ update("hide", row.string("id"), "$noun rejected.") }) {
                                    ActionLabel("Reject", Icons.Filled.Close, color = FlourishTokens.Danger)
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
                                    TextButton({ update("approveModerator", row.string("id"), "Moderator approved.") }) {
                                        ActionLabel("Approve", Icons.Filled.CheckCircle)
                                    }
                                    TextButton({ update("rejectModerator", row.string("id"), "Application declined.") }) {
                                        ActionLabel("Decline", Icons.Filled.Close, color = FlourishTokens.Danger)
                                    }
                                }
                            } else {
                                Text("Approval is in progress. Complete it to finish granting access.", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                                TextButton({ update("approveModerator", row.string("id"), "Moderator approval completed.") }) { ActionLabel("Complete approval", Icons.Filled.CheckCircle) }
                            }
                        }
                    }

                    HairlineDivider()
                    val reports = listing.rows("reports")
                    Text("Reports (${reports.size})", style = MaterialTheme.typography.titleMedium, color = FlourishTokens.Primary)
                    if (reports.isEmpty()) Text("No open reports.", color = FlourishTokens.TextSecondary)
                    reports.forEachIndexed { index, row ->
                        if (index > 0) HairlineDivider()
                        val commentId = row.optString("comment")
                        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                            Text(if (commentId.isNotEmpty()) "Comment: ${row.string("text")}" else row.string("text"), style = MaterialTheme.typography.bodyMedium)
                            Text("Reason: ${row.string("reason")}", color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                                if (commentId.isNotEmpty()) {
                                    TextButton({ update("deleteComment", row.string("post"), "Comment deleted.", comment = commentId) }) {
                                        ActionLabel("Delete comment", Icons.Filled.Delete, color = FlourishTokens.Danger)
                                    }
                                } else {
                                    TextButton({ update("hide", row.string("post"), "Post hidden.") }) {
                                        ActionLabel("Hide post", Icons.Filled.VisibilityOff, color = FlourishTokens.Danger)
                                    }
                                    TextButton({ update("delete", row.string("post"), "Post deleted. Reporters were notified.") }) {
                                        ActionLabel("Delete post", Icons.Filled.Delete, color = FlourishTokens.Danger)
                                    }
                                }
                                TextButton({ update("resolve", row.string("id"), "Report resolved.") }) { ActionLabel("Resolve", Icons.Filled.CheckCircle) }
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
        confirmButton = { TextButton(close) { ActionLabel("Close", Icons.Filled.Close) } }
    )
}

private fun Map<*, *>.without(kind: String, id: String, comment: String): Map<*, *> {
    fun drop(key: String, match: (Map<*, *>) -> Boolean) =
        key to (get(key) as? List<*>)?.filterNot { (it as? Map<*, *>)?.let(match) == true }
    val changed = when (kind) {
        "publish", "hide" -> listOf(drop("pending") { it.optString("id") == id })
        "delete" -> listOf(drop("pending") { it.optString("id") == id }, drop("reports") { it.optString("post") == id })
        "deleteComment" -> listOf(drop("reports") { it.optString("post") == id && it.optString("comment") == comment })
        "resolve" -> listOf(drop("reports") { it.optString("id") == id })
        "approveModerator", "rejectModerator" -> listOf(drop("applications") { it.optString("id") == id })
        "match" -> listOf(drop("matches") { it.optString("id") == id })
        else -> emptyList()
    }
    val source = this
    return buildMap<Any?, Any?> {
        putAll(source)
        changed.forEach { (key, list) -> if (list != null) put(key, list) }
    }
}

@Composable
private fun Plus(
    app: FlourishApp,
    member: Member,
    now: Long,
    bibleVersion: BibleVersion,
    tradition: Tradition,
    run: RunAction,
    notify: suspend (String) -> Unit,
    subscribeIntent: String?,
    onIntentUsed: () -> Unit
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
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
    val planPrefs = remember(member.uid) { app.getSharedPreferences("plans", 0) }
    var progressVersion by remember { mutableIntStateOf(0) }
    val today = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate() }
    val doneByJourney = remember(progressVersion, orderedJourneys, member.uid) {
        orderedJourneys.associate { journey ->
            journey.title to journey.steps.indices.map { planPrefs.getBoolean("${member.uid}:${journey.title}:$it", false) }
        }
    }
    val unlockedByJourney = remember(progressVersion, doneByJourney, today, member.uid) {
        doneByJourney.mapValues { (title, done) ->
            val startDate = planPrefs.getString("${member.uid}:$title:start", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            Content.unlockedDays(startDate, today, done)
        }
    }
    val start = remember(member.uid) {
        Content.nextStep(orderedJourneys) { title, day -> doneByJourney[title]?.getOrNull(day) == true }
    }
    var journeyTitle by rememberSaveable { mutableStateOf(start.first.title) }
    var planDay by rememberSaveable { mutableIntStateOf(start.second.coerceAtMost(unlockedByJourney.getValue(start.first.title) - 1)) }
    val selectedJourney = remember(journeyTitle, orderedJourneys) {
        orderedJourneys.find { it.title == journeyTitle } ?: orderedJourneys.first()
    }
    val practiceDays by app.practice.days.collectAsStateWithLifecycle()
    val wall by remember(member.uid) { app.database.store().wall(member.uid) }.collectAsStateWithLifecycle(emptyList())
    val previews by remember(member.uid) { app.database.store().previews(member.uid) }.collectAsStateWithLifecycle(emptyList())
    val circlePosts = remember(wall) { wall.filter { it.mine && it.status == "Published" && it.kind == "prayer" } }
    val circleTestimonies = remember(wall) { wall.filter { it.mine && it.status == "Published" && it.kind == "testimony" } }
    val circlePeople = remember(previews) { previews.groupBy({ it.post }, { AvatarPerson(it.name, it.photo) }) }
    var circleDialog by remember { mutableStateOf<String?>(null) }
    val currentYear = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).year }
    val reviewYears = remember(journalEntries, currentYear) {
        (journalEntries.map { Instant.ofEpochMilli(it.created).atZone(ZoneId.systemDefault()).year } + currentYear)
            .distinct()
            .sortedDescending()
    }
    var selectedYear by rememberSaveable { mutableIntStateOf(currentYear) }
    val review = remember(journalEntries, selectedYear, practiceDays, doneByJourney, wall, today) {
        Content.faithfulnessReview(
            journalEntries, selectedYear,
            practiced = practiceDays, journeyProgress = doneByJourney.values, wall = wall, today = today
        )
    }
    val target = LocalSupporterSection.current
    val sections = remember { SupporterSection.entries.associateWith { BringIntoViewRequester() } }
    LaunchedEffect(target, active) {
        if (target != null && active) {
            withFrameNanos { }
            sections.getValue(target).bringIntoView()
        }
    }

    suspend fun process(purchases: List<Purchase>) {
        val owned = purchases.filter { Play.PRODUCT in it.products }
        owned.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }.forEach {
            community.verifyPurchase(it.purchaseToken)
        }
        if (owned.any { it.purchaseState == Purchase.PurchaseState.PENDING }) notify("Purchase pending in Google Play.")
        if (owned.isEmpty()) notify("No Flourish Supporter subscription found in Google Play.")
    }
    val play = remember(member.uid) {
        Play(context) { result, purchases ->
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
                selectedOfferToken = offers.preferred(null)?.offerToken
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

    // A plan chosen before sign-in opens Google Play as soon as the account is ready.
    LaunchedEffect(offer, subscribeIntent, active) {
        val intent = subscribeIntent ?: return@LaunchedEffect
        val loaded = offer
        val currentActivity = activity
        if (active) onIntentUsed()
        else if (loaded != null && currentActivity != null) {
            onIntentUsed()
            val token = loaded.baseOffers().firstOrNull { it.period() == intent }?.offerToken
            if (token != null) {
                selectedOfferToken = token
                run { play.purchase(currentActivity, loaded, member.uid, token) }
            }
        }
    }

    if (!active) {
        SupporterPitch(tradition)
        Panel("Choose your plan") {
            val item = offer
            val offers = remember(item) { item?.baseOffers().orEmpty() }
            when {
                billingBusy && item == null -> Text("Loading plans from Google Play...", color = FlourishTokens.TextSecondary)
                offers.isNotEmpty() -> {
                    PlanChoices(offers, selectedOfferToken) { selectedOfferToken = it }
                    Action(
                        "Become a Supporter",
                        !billingBusy && selectedOfferToken != null && activity != null,
                        icon = Icons.Filled.Star
                    ) {
                        activity?.let { currentActivity ->
                            run { play.purchase(currentActivity, requireNotNull(item), member.uid, selectedOfferToken) }
                        }
                    }
                }
                else -> {
                    Text(
                        offerError ?: "Google Play plans are unavailable right now.",
                        color = FlourishTokens.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton({ run { loadOffer() } }, enabled = !billingBusy) { ActionLabel("Retry pricing", Icons.Filled.Refresh) }
                }
            }
            TextButton({ showSponsoredDialog = true }) {
                                    ActionLabel("Need Supporter but cannot afford it right now? Request a sponsored month.", Icons.Filled.Handshake)
            }
        }
        SupportFlourishCard(
            app = app,
            run = run,
            notify = notify,
            title = "Prefer a one-time gift?",
            subtitle = "No subscription needed. A one-time gift keeps Flourish running with no annoying ads, or you can sponsor a month for someone else.",
            primary = false
        )
    } else {
        val unlocked = unlockedByJourney.getValue(selectedJourney.title)
        val safeDay = planDay.coerceIn(0, minOf(selectedJourney.steps.lastIndex, unlocked - 1))
        SupporterWelcome(
            member = member,
            streak = Content.streak(practiceDays, today),
            daysDone = doneByJourney.values.sumOf { days -> days.count { it } },
            prayersReceived = circlePosts.sumOf { it.prayerCount }
        )
        Box(Modifier.bringIntoViewRequester(sections.getValue(SupporterSection.Journey))) {
            Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)) {
                JourneyPanel(
                    journey = selectedJourney,
                    tradition = tradition,
                    day = safeDay,
                    done = doneByJourney.getValue(selectedJourney.title),
                    onDay = {
                        if (it < unlocked) planDay = it
                        else run { notify(dayOpensText(it, it - unlocked + 1) + ". Take one day at a time.") }
                    },
                    onToggle = { checked ->
                        val startKey = "${member.uid}:${selectedJourney.title}:start"
                        planPrefs.edit().apply {
                            putBoolean("${member.uid}:${selectedJourney.title}:$safeDay", checked)
                            if (checked && !planPrefs.contains(startKey)) putString(startKey, today.toString())
                        }.apply()
                        if (checked) app.practice.record(today)
                        progressVersion++
                    }
                )
                ReflectionCard(app, selectedJourney.steps[safeDay], bibleVersion, run)
            }
        }
        Box(Modifier.bringIntoViewRequester(sections.getValue(SupporterSection.Suggested))) {
            SuggestedForYou(app, journalEntries, bibleVersion, run)
        }
        JourneyList(
            journeys = orderedJourneys,
            doneCounts = orderedJourneys.map { journey -> doneByJourney.getValue(journey.title).count { it } },
            selected = selectedJourney.title
        ) { journey ->
            journeyTitle = journey.title
            planDay = doneByJourney.getValue(journey.title).indexOfFirst { !it }.coerceAtLeast(0)
                .coerceAtMost(unlockedByJourney.getValue(journey.title) - 1)
        }
        Box(Modifier.bringIntoViewRequester(sections.getValue(SupporterSection.Circle))) {
            PrayerCirclePanel(circlePosts, circleTestimonies, circlePeople) { circleDialog = it }
        }
        Box(Modifier.bringIntoViewRequester(sections.getValue(SupporterSection.Review))) {
            FaithfulnessPanel(review, reviewYears, selectedYear) { selectedYear = it }
        }
        Panel("Spiritual mentorship", Modifier.bringIntoViewRequester(sections.getValue(SupporterSection.Mentorship))) {
            Text("Request a match with a verified mentor for one-to-one encouragement. Matching is done by people, so allow a few days. This is not emergency or professional care.")
            OutlinedButton({ request = true }) { ActionLabel("Request a match", Icons.Filled.Handshake) }
        }
        SupportFlourishCard(
            app = app,
            run = run,
            notify = notify,
            title = "Share the gift",
            subtitle = "Sponsor a month of Supporter for someone who cannot afford it, or send a one-time gift. Every gift keeps Flourish running with no annoying ads."
        )
    }
    TextButton({
        run { billingBusy = true; try { process(play.owned()) } finally { billingBusy = false } }
    }, enabled = !billingBusy) { ActionLabel("Restore purchase", Icons.Filled.Restore) }
    requests.forEach { row -> Panel(row.status) {
        Text(row.text)
        if (active && row.booking.startsWith("https://")) {
            activity?.let { currentActivity ->
                TextButton({
                    run { currentActivity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(row.booking))) }
                }) { ActionLabel("Open mentor booking", Icons.AutoMirrored.Filled.OpenInNew) }
            }
        }
    } }
    activity?.let { currentActivity ->
        TextButton({
            run {
                currentActivity.startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://play.google.com/store/account/subscriptions?package=${currentActivity.packageName}&sku=${Play.PRODUCT}")
                    )
                )
            }
        }) { ActionLabel("Manage Google Play subscription", Icons.Filled.Settings) }
    }
    AnimatedDialog(circleDialog.takeIf { active }) { id -> PrayerPeopleDialog(app, member.uid, id) { circleDialog = null } }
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
                    Action("Activate sponsored month", !poolBusy, icon = Icons.Filled.Handshake) {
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
                    }, enabled = !poolBusy) { ActionLabel("Refresh", Icons.Filled.Refresh) }
                }
            },
            dismissButton = { TextButton({ showSponsoredDialog = false }) { ActionLabel("Close", Icons.Filled.Close) } }
        )
    }
}

@Composable
internal fun SupportFlourishCard(
    app: FlourishApp,
    run: RunAction,
    notify: suspend (String) -> Unit,
    title: String = "Support Flourish",
    subtitle: String = "Your gift keeps Flourish running with no annoying ads. Give once, or sponsor a month of Supporter for someone else.",
    onDismiss: (() -> Unit)? = null,
    onDismissForever: (() -> Unit)? = null,
    primary: Boolean = true
) {
    val activity = LocalActivity.current
    val community = app.community
    var gifts by remember { mutableStateOf<Map<String, ProductDetails>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }

    suspend fun processGifts(purchases: List<Purchase>, playClient: Play, announcePending: Boolean = true) {
        val relevant = purchases.filter {
            Play.SPONSOR_PRODUCT in it.products || Play.SUPPORT_PRODUCT in it.products
        }
        for (purchase in relevant) {
            if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
                if (announcePending) notify("Gift purchase pending in Google Play.")
                continue
            }
            if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) continue
            val productId = purchase.products.firstOrNull {
                it == Play.SPONSOR_PRODUCT || it == Play.SUPPORT_PRODUCT
            } ?: continue
            if (productId == Play.SUPPORT_PRODUCT && community.uid == null) {
                playClient.consume(purchase.purchaseToken)
                notify("Thank you for supporting Flourish.")
            } else {
                val result = community.verifyGift(productId, purchase.purchaseToken)
                if (productId == Play.SPONSOR_PRODUCT) {
                    notify("Thank you. You sponsored a month of Supporter (${result.poolAvailable} now in the community pool).")
                } else {
                    notify("Thank you for supporting Flourish.")
                }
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
            // Finish gifts that were paid for but not recorded, for example after losing connection.
            try { processGifts(play.ownedGifts(), play, announcePending = false) } catch (_: Exception) {}
        }
    }

    val supportItem = gifts[Play.SUPPORT_PRODUCT]
    val sponsorItem = gifts[Play.SPONSOR_PRODUCT]
    val supportPrice = supportItem?.oneTimePurchaseOfferDetails?.formattedPrice
    val sponsorPrice = sponsorItem?.oneTimePurchaseOfferDetails?.formattedPrice

    Panel(title) {
        Text(subtitle, color = FlourishTokens.TextSecondary)
        val supportLabel = if (supportPrice != null) "Support Flourish ($supportPrice)" else "Support Flourish"
        val supportEnabled = !busy && activity != null && play != null
        val support = {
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
        if (primary) Action(supportLabel, supportEnabled, icon = Icons.Filled.FavoriteBorder) { support() }
        else OutlinedButton(support, supportEnabled) { ActionLabel(supportLabel, Icons.Filled.FavoriteBorder) }
        OutlinedButton(
            onClick = {
                run {
                    if (!community.enabled) {
                        notify("Sponsoring a month is not available in this build.")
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
            ActionLabel(
                if (sponsorPrice != null) "Sponsor a month for someone else ($sponsorPrice)"
                else "Sponsor a month for someone else",
                Icons.Filled.Handshake
            )
        }
        Text(
            "Processed as a one-time Google Play purchase. Not a tax-deductible charitable donation.",
            color = FlourishTokens.TextSecondary,
            style = MaterialTheme.typography.bodySmall
        )
        if (onDismiss != null || onDismissForever != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                onDismiss?.let { TextButton(it) { ActionLabel("Not now", Icons.Filled.Close) } }
                onDismissForever?.let { TextButton(it) { ActionLabel("Do not show again", Icons.Filled.VisibilityOff) } }
            }
        }
    }
}

private fun ProductDetails.SubscriptionOfferDetails.period() =
    pricingPhases.pricingPhaseList.lastOrNull()?.billingPeriod.orEmpty()

private fun List<ProductDetails.SubscriptionOfferDetails>.preferred(token: String?) =
    firstOrNull { it.offerToken == token } ?: firstOrNull { it.period() == "P1Y" } ?: firstOrNull()

@Composable
private fun PlanChoices(
    offers: List<ProductDetails.SubscriptionOfferDetails>,
    selectedToken: String?,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
    ) {
        offers.forEach { planOffer ->
            val pricing = planOffer.pricingPhases.pricingPhaseList.lastOrNull()
            val period = billingPeriod(planOffer.period())
            val selected = planOffer.offerToken == selectedToken
            Surface(
                onClick = { onSelect(planOffer.offerToken) },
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
                    Text(pricing?.formattedPrice.orEmpty(), style = MaterialTheme.typography.titleMedium)
                    Text("per $period", style = MaterialTheme.typography.bodySmall, color = FlourishTokens.TextSecondary)
                }
            }
        }
    }
    Text(
        "Renews automatically through Google Play until canceled.",
        color = FlourishTokens.TextSecondary,
        style = MaterialTheme.typography.bodySmall
    )
}

private fun billingPeriod(period: String): String = when (period) {
    "P1M" -> "month"
    "P1Y" -> "year"
    "P1W" -> "week"
    else -> period
}

@Composable
internal fun MessageDialog(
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
    var tried by remember { mutableStateOf(false) }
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
                    val tooShort = trimmedLength < minimum && (tried || trimmedLength > 0)
                    Text(
                        if (tooShort) "At least $minimum characters" else "",
                        color = if (tried && tooShort) MaterialTheme.colorScheme.error else FlourishTokens.TextSecondary,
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
        confirmButton = {
            Action(action, icon = Icons.AutoMirrored.Filled.Send) {
                if (trimmedLength < minimum) tried = true else send(text.trim())
            }
        },
        dismissButton = { TextButton(close) { ActionLabel("Cancel", Icons.Filled.Close) } }
    )
}
