package app.flourish.prayer

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Church
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Nightlight
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.flourish.prayer.data.*
import app.flourish.prayer.domain.*
import app.flourish.prayer.AppAlertDialog as AlertDialog
import app.flourish.prayer.PressFilterChip as FilterChip
import app.flourish.prayer.PressOutlinedButton as OutlinedButton
import app.flourish.prayer.PressTextButton as TextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.UUID

internal const val STORE_LINK = "https://play.google.com/store/apps/details?id=app.flourish.prayer"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as FlourishApp
        val prefs = app.getSharedPreferences("preferences", 0)
        val startupAppearance = savedAppearance()
        val startupDark = when (startupAppearance) {
            Appearance.Dark -> true
            Appearance.Light -> false
            Appearance.System -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }
        val startupBarStyle = if (startupDark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
        enableEdgeToEdge(statusBarStyle = startupBarStyle, navigationBarStyle = startupBarStyle)
        setContent {
            var appearance by remember {
                mutableStateOf(startupAppearance)
            }
            FlourishTheme(appearance) {
                Box {
                    Flourish(app, appearance) {
                        appearance = it
                        prefs.edit().putString("appearance", it.name).apply()
                    }
                    LoadingScreen()
                }
            }
        }
    }
}

internal enum class Appearance { System, Light, Dark }

internal fun Context.savedAppearance(): Appearance {
    val name = getSharedPreferences("preferences", Context.MODE_PRIVATE).getString("appearance", null)
    return Appearance.entries.firstOrNull { it.name == name } ?: Appearance.System
}

@Composable
internal fun ComponentActivity.FlourishTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val dark = appearance == Appearance.Dark || appearance == Appearance.System && isSystemInDarkTheme()
    val palette = if (dark) FlourishPalette.Dark else FlourishPalette.Light
    val bars = remember(dark) { if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0) }
    LaunchedEffect(bars) {
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
    }
    val scheme = remember(palette) {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onAccent,
            primaryContainer = palette.primaryTint,
            onPrimaryContainer = palette.primary,
            secondary = palette.secondary,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.secondaryTint,
            onSecondaryContainer = palette.secondaryText,
            tertiary = palette.primary,
            onTertiary = palette.onAccent,
            tertiaryContainer = palette.primaryTint,
            onTertiaryContainer = palette.primary,
            background = palette.surfacePage,
            onBackground = palette.textPrimary,
            surface = palette.surfacePage,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfacePage,
            onSurfaceVariant = palette.textSecondary,
            surfaceTint = palette.primary,
            inverseSurface = palette.textPrimary,
            inverseOnSurface = palette.surfaceGroup,
            inversePrimary = palette.inversePrimary,
            outline = palette.borderInput,
            outlineVariant = palette.dividerLine,
            error = palette.secondary,
            onError = palette.onAccent,
            errorContainer = palette.secondaryTint,
            onErrorContainer = palette.secondaryText,
            surfaceBright = palette.surfacePage,
            surfaceDim = palette.surfacePage,
            surfaceContainerLowest = palette.surfaceGroup,
            surfaceContainerLow = palette.surfacePage,
            surfaceContainer = palette.surfacePage,
            surfaceContainerHigh = palette.surfaceGroup,
            surfaceContainerHighest = palette.surfaceGroup
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(
            small = RoundedCornerShape(FlourishTokens.Radius.Small),
            medium = RoundedCornerShape(FlourishTokens.Radius.Medium),
            large = RoundedCornerShape(FlourishTokens.Radius.Large),
            extraLarge = RoundedCornerShape(FlourishTokens.Radius.Large)
        ),
        typography = Typography(
            displayLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 28.sp),
            displayMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 28.sp),
            displaySmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 28.sp),
            headlineLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 28.sp),
            headlineMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 28.sp),
            headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
            titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
            titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp),
            titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
            bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
            bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
            bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp),
            labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
            labelMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
            labelSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        )
    ) {
        CompositionLocalProvider(LocalFlourishPalette provides palette, LocalReduceMotion provides rememberReducedMotion(), content = content)
    }
}

internal fun interface RunAction { operator fun invoke(action: suspend () -> Unit) }

@Composable
private fun Flourish(app: FlourishApp, appearance: Appearance, setAppearance: (Appearance) -> Unit) {
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val run = remember(scope) {
        RunAction { action ->
            scope.launch {
                try { action() } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    android.util.Log.w("Flourish", "Action failed: ${e.javaClass.simpleName}")
                    snack.showSnackbar(e.localizedMessage ?: "Something went wrong. Try again.")
                }
            }
        }
    }
    val prefs = remember(app) { app.getSharedPreferences("preferences", 0) }
    var tradition by remember { mutableStateOf(Tradition.entries.firstOrNull { it.name == prefs.getString("tradition", null) } ?: Tradition.Shared) }
    val setTradition: (Tradition) -> Unit = { tradition = it; prefs.edit().putString("tradition", it.name).apply() }
    var bibleVersion by remember { mutableStateOf(BibleVersion.fromId(prefs.getString("bibleVersion", null))) }
    var page by rememberSaveable { mutableStateOf("Today") }
    var openSupporter by remember { mutableStateOf(false) }
    var supporterSection by remember { mutableStateOf<SupporterSection?>(null) }
    var supporterFrom by remember { mutableStateOf<String?>(null) }
    val showSupporter: (SupporterSection?) -> Unit = { section ->
        supporterFrom = page.takeIf { it != "More" }
        supporterSection = section
        openSupporter = true
        page = "More"
    }
    val pages = listOf("Today", "Bible", "Journal", "Wall", "More")
    val hapticFeedback = LocalHapticFeedback.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    val localNow = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    val member = rememberSignedInMember(app)
    val supporter = member.activeSupporter(now)
    val celebrate by app.practice.celebrate.collectAsStateWithLifecycle()
    var openAccount by remember { mutableStateOf(false) }
    val showAccount: () -> Unit = {
        supporterFrom = null
        openAccount = true
        page = "Wall"
    }
    Scaffold(
        containerColor = FlourishTokens.SurfacePage,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar(
                containerColor = FlourishTokens.SurfaceGroup,
                tonalElevation = FlourishTokens.Elevation.None
            ) {
                pages.forEachIndexed { index, item ->
                    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    val icon = when (index) {
                        0 -> Icons.Filled.Home
                        1 -> Icons.AutoMirrored.Filled.MenuBook
                        2 -> Icons.Filled.EditNote
                        3 -> Icons.Filled.Forum
                        else -> Icons.Filled.MoreHoriz
                    }
                    NavigationBarItem(page == item, {
                        if (page != item) {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                            supporterFrom = null
                            page = item
                        }
                    }, modifier = pressScale(interaction), icon = {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(FlourishTokens.IconSize.Medium))
                    }, label = { Text(item, style = MaterialTheme.typography.labelLarge) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = FlourishTokens.Primary,
                            selectedTextColor = FlourishTokens.Primary,
                            indicatorColor = FlourishTokens.PrimaryIndicator,
                            unselectedIconColor = FlourishTokens.TextSecondary,
                            unselectedTextColor = FlourishTokens.TextSecondary
                        ),
                        interactionSource = interaction)
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) {
            CompositionLocalProvider(LocalSignedInMember provides member, LocalOpenAccount provides showAccount) {
                when (page) {
                    "Today" -> Today(
                        app, localNow.toLocalDate(), localNow.toLocalTime(), tradition, setTradition, celebrate != null,
                        bibleVersion, prefs, run, supporter, showSupporter
                    )
                    "Bible" -> Bible(app, bibleVersion, {
                        bibleVersion = it
                        prefs.edit().putString("bibleVersion", it.id).apply()
                        DailyVerseWidgetProvider.updateAll(app)
                    }, run)
                    "Journal" -> JournalPage(app, now, run, notify = { snack.showSnackbar(it) })
                    "Wall" -> CompositionLocalProvider(LocalOpenSupporter provides { showSupporter(null) }) {
                        OnlinePage(
                            app, false, now, bibleVersion, run, notify = { snack.showSnackbar(it) }, tradition = tradition,
                            openAccount = openAccount, onAccountOpened = { openAccount = false }
                        )
                    }
                    else -> More(app, tradition, now, bibleVersion, appearance, setAppearance, setTradition, run,
                        supporter = supporter,
                        startOnSupporter = openSupporter, startSection = supporterSection,
                        onStarted = { openSupporter = false; supporterSection = null },
                        onSupporterClosed = { supporterFrom?.let { page = it }; supporterFrom = null },
                        signIn = { supporterFrom = null; page = "Wall" }) { snack.showSnackbar(it) }
                }
            }
        }
    }
    AnimatedDialog(celebrate) { days ->
        MilestoneDialog(app, days, bibleVersion, run) { app.practice.dismissCelebration() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Page(title: String, scroll: LazyListState = rememberLazyListState(), content: @Composable ColumnScope.() -> Unit) {
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Column(Modifier.fillMaxSize().background(FlourishTokens.SurfacePage).nestedScroll(behavior.nestedScrollConnection)) {
        FlourishLargeTopBar(title, behavior, actions = { AccountAction() })
        LazyColumn(state = scroll, contentPadding = PaddingValues(FlourishTokens.Spacing.Medium)) {
            item { Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)) { content() } }
        }
    }
}

@Composable
internal fun Panel(
    title: String,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    backdrop: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(FlourishTokens.Radius.Medium),
        colors = CardDefaults.cardColors(containerColor = FlourishTokens.SurfaceGroup),
        elevation = CardDefaults.cardElevation(defaultElevation = FlourishTokens.Elevation.None)
    ) {
        Box {
            backdrop?.invoke(this)
            Column {
                header?.invoke()
                // Nearly opaque so body text stays legible while the photo still shows faintly through.
                val bodySurface = if (backdrop != null) Modifier.background(FlourishTokens.SurfaceGroup.copy(alpha = BackdropBodyAlpha)) else Modifier
                Column(
                    Modifier.fillMaxWidth().then(bodySurface).padding(FlourishTokens.Spacing.Medium),
                    verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
                ) {
                    if (header == null) {
                        Text(title, Modifier.semantics { heading() }, color = FlourishTokens.Primary, style = MaterialTheme.typography.titleMedium)
                    }
                    content()
                }
            }
        }
    }
}

private const val BackdropBodyAlpha = 0.88f

/** Spot illustration with a short title and one line of guidance, used instead of plain text when a list is empty. */
@Composable
internal fun EmptyState(
    @DrawableRes image: Int,
    title: String,
    body: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier.fillMaxWidth().padding(vertical = FlourishTokens.Spacing.Large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
    ) {
        Image(painterResource(image), null, Modifier.size(FlourishTokens.Illustration.Medium))
        Text(title, Modifier.semantics { heading() }, color = FlourishTokens.Primary, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(body, color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun Action(text: String, enabled: Boolean = true, icon: ImageVector? = null, click: () -> Unit) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hapticFeedback = LocalHapticFeedback.current
    Button({
        hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
        click()
    }, pressScale(interaction), enabled = enabled && !LocalDialogClosing.current,
        shape = RoundedCornerShape(FlourishTokens.Radius.Medium),
        interactionSource = interaction) {
        if (icon != null) ActionLabel(text, icon) else Text(text)
    }
}

@Composable
internal fun ActionLabel(
    text: String,
    icon: ImageVector,
    iconAtEnd: Boolean = false,
    color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified
) {
    val tint = if (color.isSpecified) color else LocalContentColor.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!iconAtEnd) Icon(icon, null, Modifier.size(FlourishTokens.IconSize.Small), tint = tint)
        Text(text, Modifier.weight(1f, fill = false), color = color)
        if (iconAtEnd) Icon(icon, null, Modifier.size(FlourishTokens.IconSize.Small), tint = tint)
    }
}

@Composable
internal fun Field(
    value: String,
    set: (String) -> Unit,
    label: String,
    max: Int,
    lines: Int = 1,
    leadingIcon: ImageVector? = null,
    error: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    contentType: ContentType? = null,
    trailing: (@Composable () -> Unit)? = null,
    onSearch: (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= max) set(it) },
        modifier = Modifier.fillMaxWidth().then(if (contentType != null) Modifier.semantics { this.contentType = contentType } else Modifier),
        label = { Text(label) },
        leadingIcon = leadingIcon?.let { icon -> { Icon(icon, contentDescription = null) } },
        trailingIcon = trailing,
        supportingText = error?.let { { Text(it) } },
        isError = error != null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = if (onSearch != null) ImeAction.Search else ImeAction.Default),
        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
        singleLine = lines == 1,
        minLines = lines,
        shape = RoundedCornerShape(FlourishTokens.Radius.Small),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = FlourishTokens.BorderInput,
            focusedBorderColor = FlourishTokens.Primary
        )
    )
}

@Composable
internal fun <T> Picker(label: String, options: List<T>, name: (T) -> String, selected: (T) -> Unit) {
    Picker(label, options, name, supportingText = null, showChevron = false, selected = selected)
}

@Composable
internal fun <T> Picker(
    label: String,
    options: List<T>,
    name: (T) -> String,
    supportingText: String? = null,
    showChevron: Boolean = false,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
    leadingIcon: ImageVector? = null,
    premium: (T) -> Boolean = { false },
    selected: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box(if (fillWidth) modifier.fillMaxWidth() else modifier) {
        OutlinedButton({ open = true }, enabled = options.isNotEmpty(), keepBorder = true,
            modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier) {
            if (supportingText == null && !showChevron && leadingIcon == null) {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else Row(
                if (fillWidth) Modifier.fillMaxWidth() else Modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
            ) {
                leadingIcon?.let { Icon(it, null, Modifier.size(FlourishTokens.IconSize.Small)) }
                Column(
                    modifier = Modifier.weight(1f, fill = fillWidth),
                    verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)
                ) {
                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    supportingText?.let {
                        Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (showChevron) Icon(
                    Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(FlourishTokens.IconSize.Medium),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        PickerMenu(open, { open = false }, options, name, premium, selected)
    }
}

@Composable
internal fun <T> PickerMenu(
    open: Boolean,
    dismiss: () -> Unit,
    options: List<T>,
    name: (T) -> String,
    premium: (T) -> Boolean = { false },
    selected: (T) -> Unit
) {
    val hapticFeedback = LocalHapticFeedback.current
    DropdownMenu(
        expanded = open,
        onDismissRequest = dismiss,
        containerColor = FlourishTokens.SurfaceGroup
    ) {
        options.forEach { option ->
            DropdownMenuItem(
                text = { Text(name(option)) },
                trailingIcon = if (premium(option)) {
                    { Icon(CrownIcon, "Supporter", Modifier.size(FlourishTokens.IconSize.Small), tint = FlourishTokens.Secondary) }
                } else null,
                onClick = {
                    dismiss()
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                    selected(option)
                }
            )
        }
    }
}

@Composable
internal fun RowGroup(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(FlourishTokens.Radius.Medium),
        colors = CardDefaults.cardColors(containerColor = FlourishTokens.SurfaceGroup),
        elevation = CardDefaults.cardElevation(defaultElevation = FlourishTokens.Elevation.None)
    ) {
        Column(Modifier.padding(vertical = FlourishTokens.Spacing.Small), content = content)
    }
}

@Composable
internal fun IconRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    gold: Boolean = false,
    trailing: ImageVector = Icons.Filled.ChevronRight,
    onClick: () -> Unit
) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hapticFeedback = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth()
            .then(pressScale(interaction))
            .clickable(interactionSource = interaction, indication = LocalIndication.current, role = Role.Button) {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .heightIn(min = FlourishTokens.IconSize.Large + FlourishTokens.Spacing.Large)
            .padding(horizontal = FlourishTokens.Spacing.Medium, vertical = FlourishTokens.Spacing.Small),
        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(FlourishTokens.IconSize.Large).clip(CircleShape)
                .background(if (gold) FlourishTokens.SecondaryTint else FlourishTokens.PrimaryTint),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(FlourishTokens.IconSize.Small), tint = if (gold) FlourishTokens.Secondary else FlourishTokens.Primary)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            subtitle?.let { Text(it, color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodyMedium) }
        }
        Icon(trailing, null, Modifier.size(FlourishTokens.IconSize.Medium), tint = FlourishTokens.TextSecondary)
    }
}

private const val DEVOTIONAL = "devotional"

@Composable
private fun TodayDateHeader(chosen: LocalDate, dayOffset: Int, onResetToday: () -> Unit) {
    val isToday = dayOffset == 0
    val weekday = remember(chosen) {
        chosen.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
    }
    val monthYear = remember(chosen) {
        chosen.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(FlourishTokens.Radius.Medium),
        colors = CardDefaults.cardColors(containerColor = FlourishTokens.SurfaceGroup),
        elevation = CardDefaults.cardElevation(defaultElevation = FlourishTokens.Elevation.None)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(FlourishTokens.Spacing.Medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(FlourishTokens.Radius.Small))
                    .background(if (isToday) FlourishTokens.SecondaryTint else FlourishTokens.PrimaryTint)
                    .padding(horizontal = FlourishTokens.Spacing.Medium, vertical = FlourishTokens.Spacing.Small),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = chosen.dayOfMonth.toString(),
                    color = if (isToday) FlourishTokens.Secondary else FlourishTokens.Primary,
                    style = MaterialTheme.typography.headlineMedium
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)
            ) {
                Text(
                    text = if (isToday) "TODAY" else "DAY ${dayOffset + 1} OF 14",
                    color = if (isToday) FlourishTokens.Secondary else FlourishTokens.Primary,
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    text = weekday,
                    color = FlourishTokens.TextPrimary,
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = monthYear,
                    color = FlourishTokens.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (!isToday) {
                TextButton(onResetToday) { ActionLabel("Today", Icons.Filled.Today) }
            }
        }
    }
}

private const val TRADITION_PROMPTED = "traditionPrompted"
private const val TRADITION_PROMPT_SECONDS = 20
private const val TRADITION_PROMPT_SCROLL = 0.4f
private const val TraditionFadeMillis = 300

private fun LazyListState.scrolledFraction(): Float {
    val item = layoutInfo.visibleItemsInfo.firstOrNull() ?: return 0f
    val range = item.size - layoutInfo.viewportSize.height
    return if (range <= 0) 0f else firstVisibleItemScrollOffset.toFloat() / range
}

/** Asks once, after the user has seen some content, which prayer style to show first. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TraditionPrompt(scroll: LazyListState, prefs: android.content.SharedPreferences, busy: Boolean, choose: (Tradition) -> Unit) {
    var eligible by remember { mutableStateOf(!prefs.contains("tradition") && !prefs.getBoolean(TRADITION_PROMPTED, false)) }
    var open by rememberSaveable { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(eligible, lifecycle) {
        if (eligible) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (seconds < TRADITION_PROMPT_SECONDS) { delay(1_000); seconds++ }
        }
    }
    val deepEnough by remember(scroll) { derivedStateOf { scroll.scrolledFraction() >= TRADITION_PROMPT_SCROLL } }
    val ready = deepEnough || seconds >= TRADITION_PROMPT_SECONDS
    val typing = WindowInsets.isImeVisible
    LaunchedEffect(eligible, ready, busy, typing) {
        if (eligible && ready && !busy && !typing) {
            prefs.edit().putBoolean(TRADITION_PROMPTED, true).apply()
            eligible = false
            open = true
        }
    }
    AnimatedDialog(open.takeIf { it }) {
        TraditionDialog(skip = { open = false }, choose = { open = false; choose(it) })
    }
}

@Composable
private fun TraditionDialog(skip: () -> Unit, choose: (Tradition) -> Unit) {
    var picked by rememberSaveable { mutableStateOf<Tradition?>(null) }
    AlertDialog(skip, title = { Text("Choose your prayer style") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)) {
            Text("Pick the prayers and journeys you would like to see first. You can change this anytime in More.", color = FlourishTokens.TextSecondary)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                Tradition.entries.forEach { option -> TraditionCard(option, picked == option) { picked = option } }
            }
        }
    }, confirmButton = {
        Action("Continue", enabled = picked != null) { picked?.let(choose) }
    }, dismissButton = { TextButton(skip) { Text("Skip") } })
}

@Composable
private fun TraditionCard(option: Tradition, selected: Boolean, pick: () -> Unit) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(FlourishTokens.Radius.Medium)
    val (image, hint) = when (option) {
        Tradition.Shared -> R.drawable.tradition_shared to "Core prayers for all believers"
        Tradition.Catholic -> R.drawable.tradition_catholic to "Rosary, liturgical & saint prayers"
        Tradition.Protestant -> R.drawable.tradition_protestant to "Scripture-focused & devotional"
        Tradition.Charismatic -> R.drawable.tradition_charismatic to "Spirit-led, spontaneous & praise"
    }
    Row(
        Modifier.fillMaxWidth()
            .then(pressScale(interaction))
            .clip(shape)
            .background(if (selected) FlourishTokens.PrimaryTint else FlourishTokens.SurfacePage)
            .border(2.dp, if (selected) FlourishTokens.Primary else androidx.compose.ui.graphics.Color.Transparent, shape)
            .selectable(selected, interaction, LocalIndication.current, role = Role.RadioButton) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                pick()
            }
            .padding(FlourishTokens.Spacing.Small),
        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(painterResource(image), null, Modifier.size(FlourishTokens.Illustration.Small))
        Column(Modifier.weight(1f)) {
            Text(option.title, style = MaterialTheme.typography.titleMedium)
            Text(hint, color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Today(
    app: FlourishApp,
    date: LocalDate,
    time: LocalTime,
    tradition: Tradition,
    setTradition: (Tradition) -> Unit,
    dialogShowing: Boolean,
    bibleVersion: BibleVersion,
    prefs: android.content.SharedPreferences,
    run: RunAction,
    supporter: Member?,
    openSupporter: (SupporterSection?) -> Unit
) {
    val context = LocalContext.current
    val scroll = rememberLazyListState()
    TraditionPrompt(scroll, prefs, busy = dialogShowing, choose = setTradition)
    val practice = app.practice
    val practiceDays by practice.days.collectAsStateWithLifecycle()
    val activity by practice.activity.collectAsStateWithLifecycle()
    val showStreaks by practice.showStreaks.collectAsStateWithLifecycle()
    val doneToday = remember(activity, date) { if (activity.day == date) activity.done else emptySet() }
    val streak = remember(practiceDays, date) { Content.streakState(practiceDays, date) }
    val lastMonth = remember(date) { YearMonth.from(date).minusMonths(1) }
    val lastMonthDays = remember(practiceDays, lastMonth) { practiceDays.filter { YearMonth.from(it) == lastMonth }.toSet() }
    var recapClosed by remember(lastMonth) { mutableStateOf(prefs.getString("recapClosed", null) == lastMonth.toString()) }
    var day by rememberSaveable { mutableIntStateOf(0) }
    var chosenMoment by rememberSaveable { mutableStateOf<String?>(null) }
    val moment = chosenMoment ?: Content.defaultMoment(time)
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var description by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<Reflection>?>(null) }
    var devotionals by remember { mutableStateOf<DailyDevotionals?>(null) }
    LaunchedEffect(Unit) { run { devotionals = app.devotionals.load() } }
    val reveal = remember { BringIntoViewRequester() }
    var revealCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(revealCount) {
        if (revealCount > 0) {
            withFrameNanos { }
            reveal.bringIntoView()
        }
    }
    val chosen = date.plusDays(day.toLong())
    val heroMoment = Content.defaultMoment(time)
    fun topicOffsetKey(topic: String) = "situation_offset_$topic"
    fun readOffsets(): Map<String, Int> = Content.categories.associateWith { prefs.getInt(topicOffsetKey(it), 0) }
    fun advanceTopicOffset(topic: String): Int {
        val next = prefs.getInt(topicOffsetKey(topic), 0) + 1
        prefs.edit().putInt(topicOffsetKey(topic), next).apply()
        return next
    }

    var topicTried by remember { mutableStateOf(false) }
    var needsSupport by remember { mutableStateOf(false) }
    fun findSuggestions(topic: String?) {
        val recommended = Content.recommend(topic, description, readOffsets())
        recommended.forEach { advanceTopicOffset(it.title) }
        suggestions = recommended
        needsSupport = Content.needsCrisisSupport(description)
        revealCount++
    }

    Page("Flourish", scroll) {
        val firstName = LocalSignedInMember.current?.alias?.trim()?.substringBefore(' ').orEmpty()
        if (firstName.isEmpty()) {
            Text("A little time with God, wherever you are.", color = FlourishTokens.TextSecondary)
        } else {
            val (greeting, intro) = when (Content.defaultMoment(time)) {
                "Morning" -> "Good morning" to "Start the day with a quiet moment of Scripture and prayer."
                "Afternoon" -> "Good afternoon" to "Pause for a few minutes with God before the day carries on."
                else -> "Good evening" to "Close the day with gratitude and rest in God's peace."
            }
            Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                Text("$greeting, $firstName", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                Text(intro, color = FlourishTokens.TextSecondary)
            }
        }
        TodayDateHeader(chosen, day) { day = 0 }
        devotionals?.let { daily ->
            Crossfade(tradition, animationSpec = tween(TraditionFadeMillis), label = "devotional tradition") { current ->
                ReflectionCard(
                    app = app,
                    reflection = daily[chosen].reflection(current),
                    bibleVersion = bibleVersion,
                    run = run,
                    onAddWidget = { context.startActivity(DailyVerseWidgetConfiguration.pinIntent(context)) },
                    hero = VerseHeroes.forMoment(heroMoment, chosen)
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
            OutlinedButton({ day-- }, enabled = day > 0) { ActionLabel("Previous", Icons.Filled.ChevronLeft) }
            OutlinedButton({ day++ }, enabled = day < 13) {
                ActionLabel("Next devotional", Icons.Filled.ChevronRight, iconAtEnd = true)
            }
        }
        if (day == 0) RowGroup {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(start = FlourishTokens.Spacing.Small)) {
                    Check("I read today's devotional", DEVOTIONAL in doneToday, success = true) { practice.mark(date, DEVOTIONAL, it) }
                }
                if (showStreaks && streak.days > 0) Box(Modifier.padding(end = FlourishTokens.Spacing.Medium)) { StreakChip(streak.days) }
            }
            if (showStreaks && streak.restDay) Text(
                "Rest day, your streak is safe.",
                Modifier.padding(horizontal = FlourishTokens.Spacing.Medium).padding(bottom = FlourishTokens.Spacing.Small),
                color = FlourishTokens.TextSecondary,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        if (showStreaks && day == 0 && date.dayOfMonth <= 7 && !recapClosed && lastMonthDays.isNotEmpty()) MonthRecap(
            month = DateTimeFormatter.ofPattern("MMMM", Locale.getDefault()).format(lastMonth),
            days = lastMonthDays.size,
            longest = Content.longestStreak(lastMonthDays),
            openReview = { openSupporter(SupporterSection.Review) },
            dismiss = {
                prefs.edit().putString("recapClosed", lastMonth.toString()).apply()
                recapClosed = true
            }
        )
        supporter?.let { ContinueJourneyCard(app, it, tradition) { openSupporter(SupporterSection.Journey) } }
        Panel("Prayer moments") {
            val icon = when (moment) {
                "Morning", "Afternoon" -> Icons.Filled.LightMode
                "Bedtime" -> Icons.Filled.Nightlight
                else -> Icons.Filled.Fastfood
            }
            Picker(moment, Content.moments.keys.toList(), { it }, showChevron = true, leadingIcon = icon) { chosenMoment = it }
            Crossfade(tradition, animationSpec = tween(TraditionFadeMillis), label = "prayer tradition") { current ->
                val prayer = Content.prayer(moment, current, date)
                Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                    Text(prayer.title, style = MaterialTheme.typography.labelLarge)
                    Text(prayer.text)
                }
            }
        }
        Panel("Pray through a situation") {
            Picker(category ?: "Choose a topic", listOf(null) + Content.categories, { it ?: "No topic selected" }, showChevron = true) {
                category = it
                if (it != null) findSuggestions(it)
            }
            Field(
                description, { description = it }, "Optional: what is on your mind?", 240, 2,
                error = if (topicTried && category == null && description.isBlank()) "Choose a topic or describe what is on your mind." else null
            )
            Action("Find Scripture and prayer", icon = Icons.Filled.Search) {
                if (category == null && description.isBlank()) {
                    topicTried = true
                    return@Action
                }
                findSuggestions(category)
            }
            Text(
                "Your description stays on this device. Prayer is not a substitute for professional counseling, therapy or local pastoral care.",
                color = FlourishTokens.TextSecondary,
                style = MaterialTheme.typography.bodyMedium
            )
            if (suggestions?.isEmpty() == true && !needsSupport) Text("No matching topic. Choose the closest topic above.")
        }
        val shown = suggestions.orEmpty()
        if (shown.isNotEmpty() || needsSupport) {
            Column(
                Modifier.bringIntoViewRequester(reveal),
                verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)
            ) {
                if (needsSupport) Panel("You are not alone") {
                    Text(
                        "If you are thinking about harming yourself or you are in danger, please contact your local emergency number or a crisis line in your country right now. " +
                            "If you can, tell someone you trust how you feel and stay near them. " +
                            "You can find a free helpline for your country at findahelpline.com."
                    )
                }
                shown.forEach { reflection ->
                    ReflectionCard(
                        app = app,
                        reflection = reflection,
                        bibleVersion = bibleVersion,
                        run = run,
                        relatedPassages = Content.relatedPassages(reflection),
                        onAnotherReflection = {
                            val nextIndex = advanceTopicOffset(reflection.title)
                            val nextReflection = Content.reflectionAt(reflection.title, nextIndex)
                            if (nextReflection != null) {
                                suggestions = suggestions?.map { if (it.title == reflection.title) nextReflection else it }
                            }
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReflectionCard(
    app: FlourishApp,
    reflection: Reflection,
    bibleVersion: BibleVersion,
    run: RunAction,
    relatedPassages: List<Passage> = emptyList(),
    onAnotherReflection: (() -> Unit)? = null,
    onAddWidget: (() -> Unit)? = null,
    hero: VerseHeroImage? = null
) {
    var verses by remember(reflection) { mutableStateOf<List<Verse>?>(null) }
    var showMore by remember(reflection) { mutableStateOf(false) }
    var visibleRelatedCount by remember(reflection) { mutableIntStateOf(2) }
    var relatedVerses by remember(reflection, bibleVersion) { mutableStateOf<Map<Passage, List<Verse>>>(emptyMap()) }
    val reducedMotion = LocalReduceMotion.current

    LaunchedEffect(reflection.scripture, bibleVersion) {
        run { verses = app.scripture.read(reflection.scripture, bibleVersion) }
    }
    LaunchedEffect(showMore, visibleRelatedCount, relatedPassages, bibleVersion) {
        if (showMore && relatedPassages.isNotEmpty()) {
            val needed = relatedPassages.take(visibleRelatedCount).filter { it !in relatedVerses }
            if (needed.isNotEmpty()) {
                run {
                    val loaded = needed.associateWith { app.scripture.read(it, bibleVersion) }
                    relatedVerses = relatedVerses + loaded
                }
            }
        }
    }
    val context = LocalContext.current
    Panel(
        reflection.title,
        header = hero?.let { image -> { VerseHero(image, reflection.title, verses) } },
        backdrop = hero?.let { image -> { VerseHeroBackdrop(image, reflection.title) } }
    ) {
        if (hero == null) {
            verses?.let { rows ->
                if (rows.isEmpty()) Text("This passage could not be found.")
                else {
                    Text(rows.joinToString(" ") { it.text })
                    Text(passageReference(rows), color = FlourishTokens.Primary, style = MaterialTheme.typography.labelLarge)
                }
            } ?: Text("Opening Scripture…", color = FlourishTokens.TextSecondary)
        }
        Text(reflection.thought)
        Text(reflection.prayer, color = FlourishTokens.TextSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
            verses?.takeIf { it.isNotEmpty() }?.let { rows ->
                TextButton({ share(context, rows, "") }) { ActionLabel("Share passage", Icons.Filled.Share) }
            }
            onAddWidget?.let { addWidget ->
                TextButton(addWidget) { ActionLabel("Add widget", Icons.Filled.Widgets) }
            }
            onAnotherReflection?.let { another ->
                TextButton(another) { ActionLabel("Another reflection", Icons.Filled.Refresh) }
            }
            if (relatedPassages.isNotEmpty()) {
                TextButton({ showMore = !showMore }) {
                    ActionLabel(
                        if (showMore) "Hide more passages" else "More passages",
                        if (showMore) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = showMore && relatedPassages.isNotEmpty(),
            enter = expandVertically(tween(if (reducedMotion) 0 else 350, easing = LinearOutSlowInEasing)) +
                fadeIn(tween(if (reducedMotion) 0 else 350, easing = LinearOutSlowInEasing)),
            exit = shrinkVertically(tween(if (reducedMotion) 0 else 350, easing = LinearOutSlowInEasing)) +
                fadeOut(tween(if (reducedMotion) 0 else 350, easing = LinearOutSlowInEasing))
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                HairlineDivider()
                Text(
                    "More passages with this message",
                    color = FlourishTokens.Secondary,
                    style = MaterialTheme.typography.labelLarge
                )
                val shown = relatedPassages.take(visibleRelatedCount)
                shown.forEachIndexed { index, passage ->
                    if (index > 0) HairlineDivider()
                    val rows = relatedVerses[passage]
                    if (rows == null) {
                        Text("Opening Scripture…", color = FlourishTokens.TextSecondary)
                    } else if (rows.isNotEmpty()) {
                        Text(rows.joinToString(" ") { it.text })
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                passageReference(rows),
                                color = FlourishTokens.Primary,
                                style = MaterialTheme.typography.labelLarge
                            )
                            TextButton({ share(context, rows, "") }) { ActionLabel("Share", Icons.Filled.Share) }
                        }
                    }
                }
                if (visibleRelatedCount < relatedPassages.size) {
                    TextButton({ visibleRelatedCount = (visibleRelatedCount + 2).coerceAtMost(relatedPassages.size) }) {
                        ActionLabel("Read more passages", Icons.Filled.KeyboardArrowDown)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Bible(app: FlourishApp, bibleVersion: BibleVersion, setBibleVersion: (BibleVersion) -> Unit, run: RunAction) {
    val store = app.database.store()
    val marks by store.marks().collectAsStateWithLifecycle(emptyList())
    var books by remember { mutableStateOf(emptyList<Book>()) }
    var code by rememberSaveable { mutableStateOf("JHN") }
    var chapter by rememberSaveable { mutableIntStateOf(1) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchTried by remember { mutableStateOf(false) }
    var activeQuery by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf("Read") }
    var verses by remember { mutableStateOf<List<Verse>?>(null) }
    var selected by remember { mutableStateOf<Verse?>(null) }
    var options by remember { mutableStateOf<Verse?>(null) }
    var focusKey by remember { mutableStateOf<String?>(null) }
    var pendingScroll by remember { mutableStateOf<String?>(null) }
    var shareChapter by remember { mutableStateOf(false) }
    val state = rememberLazyListState()
    val context = LocalContext.current
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val book = books.find { it.code == code }
    LaunchedEffect(app, bibleVersion) { run { books = app.scripture.books(bibleVersion) } }
    LaunchedEffect(mode, code, chapter, activeQuery, bibleVersion) {
        verses = null
        if (mode != "Saved") state.scrollToItem(0)
        try {
            verses = when (mode) {
                "Read" -> app.scripture.read(Passage(code, chapter, 1, Int.MAX_VALUE), bibleVersion)
                "Search" -> app.scripture.search(activeQuery, bibleVersion)
                else -> emptyList()
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { run { throw e } }
        pendingScroll?.let { key ->
            val index = verses.orEmpty().indexOfFirst { it.key == key }
            // Three header items (version picker, mode chips, Read controls) precede the verses; keep the previous verse visible above the target
            if (index >= 0) state.scrollToItem((READER_HEADER_ITEMS + index - 1).coerceAtLeast(0))
            pendingScroll = null
        }
    }
    LaunchedEffect(mode) { if (mode != "Read") focusKey = null }
    val chaptersRead by app.practice.chaptersRead.collectAsStateWithLifecycle()
    // A chapter counts as read once its last verse has stayed in view for a moment.
    LaunchedEffect(mode, code, chapter, verses) {
        val lastKey = verses?.lastOrNull()?.key
        if (mode == "Read" && lastKey != null) {
            snapshotFlow { state.layoutInfo.visibleItemsInfo.any { it.key == lastKey } }.collectLatest { visible ->
                if (visible) {
                    delay(2_500)
                    app.practice.markChapter(code, chapter, LocalDate.now())
                }
            }
        }
    }
    val indexedMarks = remember(marks) { marks.associateBy { it.key } }
    Column(Modifier.fillMaxSize().background(FlourishTokens.SurfacePage).nestedScroll(behavior.nestedScrollConnection)) {
    FlourishLargeTopBar("Bible", behavior, actions = { AccountAction() })
    LazyColumn(
        state = state,
        contentPadding = PaddingValues(FlourishTokens.Spacing.Medium),
        verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
    ) {
        item {
            Picker(bibleVersion.displayName, BibleVersion.entries.toList(), BibleVersion::displayName,
                supportingText = "Available offline", showChevron = true, fillWidth = true, selected = setBibleVersion)
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                listOf("Read", "Search", "Saved").forEach { tab ->
                    FilterChip(mode == tab, { mode = tab }, Modifier.weight(1f)) {
                        Text(tab, Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    }
                }
            }
        }
        when (mode) {
            "Search" -> item {
                val search = {
                    if (query.isBlank()) searchTried = true else activeQuery = query.trim()
                }
                Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                    Field(
                        query, { query = it }, "Search verse text", 120,
                        error = if (searchTried && query.isBlank()) "Enter a word or phrase to search." else null,
                        trailing = { PressIconButton(Icons.Filled.Search, "Search Scripture", search) },
                        onSearch = search
                    )
                    if (activeQuery.isNotBlank() && verses?.isEmpty() == true) Text("No matching verses.")
                }
            }
            "Read" -> item {
                Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                    Picker(book?.name ?: "Choose book", books, Book::name, showChevron = true, fillWidth = true) { code = it.code; chapter = 1 }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton({ chapter-- }, enabled = chapter > 1, keepBorder = true) {
                            Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous chapter",
                                modifier = Modifier.size(FlourishTokens.IconSize.Medium))
                        }
                        Picker(
                            if ("$code:$chapter" in chaptersRead) "Chapter $chapter · read" else "Chapter $chapter",
                            (1..(book?.chapters ?: 0)).toList(),
                            { if ("$code:$it" in chaptersRead) "$it · read" else it.toString() },
                            showChevron = true, modifier = Modifier.weight(1f), fillWidth = true
                        ) { chapter = it }
                        OutlinedButton({ chapter++ }, enabled = chapter < (book?.chapters ?: 1), keepBorder = true) {
                            Icon(Icons.Filled.ChevronRight, contentDescription = "Next chapter",
                                modifier = Modifier.size(FlourishTokens.IconSize.Medium))
                        }
                    }
                    book?.let { current ->
                        val readInBook = chaptersRead.count { it.startsWith("${current.code}:") }
                        if (readInBook > 0) ChapterProgress(
                            current.name, readInBook, current.chapters,
                            chaptersRead.map { it.substringBefore(':') }.distinct().size, books.size
                        )
                    }
                    if (!verses.isNullOrEmpty()) {
                        TextButton({ shareChapter = true }) { ActionLabel("Share verse range", Icons.Filled.Share) }
                    }
                }
            }
            else -> {
                if (marks.isEmpty()) item {
                    EmptyState(R.drawable.empty_saved_verses, "No saved verses", "Bookmarks, highlights and notes appear here.")
                }
                items(marks, key = { it.key }) { mark ->
                    val markVersion = BibleVersion.fromMarkKey(mark.key)
                    SavedVerse(mark, markVersion) {
                        val parts = BibleVersion.referenceKey(mark.key).split(':')
                        setBibleVersion(markVersion)
                        code = parts[0]; chapter = parts[1].toInt()
                        focusKey = mark.key; pendingScroll = mark.key
                        mode = "Read"
                    }
                }
            }
        }
        if (mode != "Saved") {
            if (verses == null) item { Text("Opening Scripture…") }
            items(verses.orEmpty(), key = { it.key }) { verse ->
                val mark = indexedMarks[verse.key]
                val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                val hapticFeedback = LocalHapticFeedback.current
                Card(
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                        if (mode == "Search") options = verse else selected = verse
                    },
                    modifier = pressScale(interaction),
                    shape = RoundedCornerShape(FlourishTokens.Radius.Medium),
                    interactionSource = interaction,
                    elevation = CardDefaults.cardElevation(defaultElevation = FlourishTokens.Elevation.None),
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            mark?.highlight == true -> FlourishTokens.SecondaryTint
                            verse.key == focusKey -> FlourishTokens.PrimaryTint
                            else -> FlourishTokens.SurfaceGroup
                        }
                    )
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(FlourishTokens.Spacing.Medium),
                        verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)
                        ) {
                            Text(verse.reference, Modifier.weight(1f),
                                color = if (mark?.bookmark == true) FlourishTokens.Secondary else FlourishTokens.Primary,
                                style = MaterialTheme.typography.labelLarge)
                            if (mark?.bookmark == true) {
                                Icon(Icons.Filled.Bookmark, contentDescription = "Bookmarked",
                                    tint = FlourishTokens.Secondary, modifier = Modifier.size(FlourishTokens.IconSize.Small))
                            }
                            if (mark?.note?.isNotBlank() == true) {
                                Icon(Icons.Filled.EditNote, contentDescription = "Has a private note",
                                    tint = FlourishTokens.Primary, modifier = Modifier.size(FlourishTokens.IconSize.Small))
                            }
                        }
                        Text(verse.text, color = if (verse.key == focusKey) FlourishTokens.TextPrimary else androidx.compose.ui.graphics.Color.Unspecified)
                    }
                }
            }
        }
    }
    }
    AnimatedDialog(options) { verse ->
        VerseOptions(verse, { options = null },
            read = {
                code = verse.book; chapter = verse.chapter
                focusKey = verse.key; pendingScroll = verse.key
                mode = "Read"
                options = null
            },
            share = { share(context, listOf(verse), ""); options = null },
            save = { selected = verse; options = null })
    }
    AnimatedDialog(selected) { verse ->
        val existing = indexedMarks[verse.key]
        val mark = existing ?: VerseMark(verse.key, verse.reference, verse.text)
        VerseEditor(verse, mark, existing == null, { selected = null }) { changed ->
            run {
                if (!changed.highlight && !changed.bookmark && changed.note.isBlank()) store.delete(changed) else store.save(changed)
                selected = null
            }
        }
    }
    AnimatedDialog(shareChapter.takeIf { it }) { RangeShare(verses.orEmpty(), { shareChapter = false }) }
}

private const val READER_HEADER_ITEMS = 3

@Composable
private fun SavedVerse(mark: VerseMark, version: BibleVersion, openChapter: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(FlourishTokens.Radius.Medium),
        colors = CardDefaults.cardColors(
            containerColor = if (mark.highlight) FlourishTokens.SecondaryTint else FlourishTokens.SurfaceGroup
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = FlourishTokens.Elevation.None)
    ) {
        Column(
            Modifier.padding(FlourishTokens.Spacing.Medium),
            verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)
            ) {
                Text(
                    "${mark.reference} (${version.abbreviation})",
                    Modifier.weight(1f).semantics { heading() },
                    color = FlourishTokens.Primary,
                    style = MaterialTheme.typography.titleMedium
                )
                if (mark.bookmark) {
                    Icon(Icons.Filled.Bookmark, contentDescription = "Bookmarked",
                        tint = FlourishTokens.Secondary, modifier = Modifier.size(FlourishTokens.IconSize.Small))
                }
                if (mark.highlight) {
                    Icon(Icons.Filled.Highlight, contentDescription = "Highlighted",
                        tint = FlourishTokens.Secondary, modifier = Modifier.size(FlourishTokens.IconSize.Small))
                }
                if (mark.note.isNotBlank()) {
                    Icon(Icons.Filled.EditNote, contentDescription = "Has a private note",
                        tint = FlourishTokens.Primary, modifier = Modifier.size(FlourishTokens.IconSize.Small))
                }
            }
            Text(mark.text)
            if (mark.note.isNotBlank()) {
                Text(mark.note, color = FlourishTokens.TextSecondary, style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(openChapter) { ActionLabel("Open chapter", Icons.AutoMirrored.Filled.MenuBook) }
        }
    }
}

@Composable
private fun VerseOptions(verse: Verse, close: () -> Unit, read: () -> Unit, share: () -> Unit, save: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(verse.reference, Modifier.weight(1f))
            IconButton(close) { Icon(Icons.Filled.Close, contentDescription = "Close") }
        }
    }, text = { Text(verse.text, maxLines = 4, overflow = TextOverflow.Ellipsis) }, confirmButton = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(share) { ActionLabel("Share", Icons.Filled.Share) }
            TextButton(save) { ActionLabel("Save", Icons.Filled.Bookmark) }
            Action("Read", icon = Icons.AutoMirrored.Filled.MenuBook, click = read)
        }
    })
}

@Composable
private fun VerseEditor(verse: Verse, mark: VerseMark, isNew: Boolean, close: () -> Unit, save: (VerseMark) -> Unit) {
    val context = LocalContext.current
    var note by rememberSaveable(verse.key) { mutableStateOf(mark.note) }
    var shareNote by rememberSaveable(verse.key) { mutableStateOf("") }
    var bookmark by rememberSaveable(verse.key) { mutableStateOf(mark.bookmark) }
    var highlight by rememberSaveable(verse.key) { mutableStateOf(mark.highlight) }
    var tried by rememberSaveable(verse.key) { mutableStateOf(false) }
    // An existing mark may be cleared to remove it, but a new one needs at least one choice
    val missingChoice = tried && isNew && !bookmark && !highlight && note.isBlank()
    AlertDialog(onDismissRequest = close, title = { Text(verse.reference) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
            Check("Bookmark", bookmark, goldAccent = true, error = missingChoice) { bookmark = it }
            Check("Highlight", highlight, goldAccent = true, error = missingChoice) { highlight = it }
            Field(
                note, { note = it }, "Private note", 1200, 2,
                error = if (missingChoice) "Pick Bookmark or Highlight, or add a note." else null
            )
            Field(shareNote, { shareNote = it }, "Optional note to share", 160)
            TextButton({ share(context, listOf(verse), shareNote) }) { ActionLabel("Share verse", Icons.Filled.Share) }
        }
    }, confirmButton = {
        Action("Save", icon = Icons.Filled.Done) {
            if (isNew && !bookmark && !highlight && note.isBlank()) tried = true
            else save(mark.copy(note = note.trim(), bookmark = bookmark, highlight = highlight))
        }
    }, dismissButton = { TextButton(close) { ActionLabel("Cancel", Icons.Filled.Close) } })
}

@Composable
private fun RangeShare(verses: List<Verse>, close: () -> Unit) {
    val context = LocalContext.current
    var from by rememberSaveable { mutableStateOf(verses.firstOrNull()?.first?.toString().orEmpty()) }
    var to by rememberSaveable { mutableStateOf(from) }
    var note by rememberSaveable { mutableStateOf("") }
    val start = from.toIntOrNull()
    val end = to.toIntOrNull()
    val selected = if (start != null && end != null && start <= end) verses.filter { it.last >= start && it.first <= end } else emptyList()
    var tried by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = close, title = { Text("Share Scripture") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
            Field(from, { from = it }, "First verse", 3, keyboardType = KeyboardType.Number)
            Field(to, { to = it }, "Last verse", 3, keyboardType = KeyboardType.Number)
            Field(note, { note = it }, "Optional note to share", 160)
            if (tried && selected.isEmpty()) {
                Text("Enter a first and last verse from this chapter.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }, confirmButton = {
        Action("Share", icon = Icons.Filled.Share) {
            if (selected.isEmpty()) tried = true else { share(context, selected, note); close() }
        }
    }, dismissButton = { TextButton(close) { ActionLabel("Cancel", Icons.Filled.Close) } })
}

@Composable
internal fun Check(
    text: String,
    checked: Boolean,
    success: Boolean = false,
    goldAccent: Boolean = false,
    error: Boolean = false,
    set: (Boolean) -> Unit
) {
    val hapticFeedback = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
            set(it)
        }),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (success) SuccessCheckbox(checked) else Checkbox(checked, null, Modifier.padding(FlourishTokens.Spacing.Small),
            colors = CheckboxDefaults.colors(
                checkedColor = if (goldAccent) FlourishTokens.Secondary else FlourishTokens.Primary,
                uncheckedColor = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            ))
        Text(text, color = if (error) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JournalPage(app: FlourishApp, now: Long, run: RunAction, notify: suspend (String) -> Unit) {
    val store = app.database.store()
    val entries by store.journal().collectAsStateWithLifecycle(emptyList())
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<Journal?>(null) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var gratitudeStage by rememberSaveable { mutableIntStateOf(0) } // 0=hidden, 1=prompt, 2=thanksOnly, 3=thanksWithGift
    val thanksgivingPrefs = remember(app) { app.getSharedPreferences("thanksgiving", 0) }
    val answeredCount = remember(entries) { entries.count { it.answered } }
    val tags = remember(entries) { entries.flatMap { it.tags.split(',').map(String::trim) }.filter(String::isNotBlank).distinct().sorted() }
    val filtered = remember(entries, tag) { tag?.let { chosen -> entries.filter { chosen in it.tags.split(',').map(String::trim) } } ?: entries }
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val reducedMotion = LocalReduceMotion.current
    LaunchedEffect(gratitudeStage) {
        if (gratitudeStage == 1) {
            if (reducedMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
        }
    }
    Column(Modifier.fillMaxSize().background(FlourishTokens.SurfacePage).nestedScroll(behavior.nestedScrollConnection)) {
    FlourishLargeTopBar("Prayer journal", behavior, actions = { AccountAction() })
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(FlourishTokens.Spacing.Medium),
        verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                Text(
                    if (entries.isEmpty()) "Private to this device. No account required."
                    else "Private to this device. ${entries.size} ${if (entries.size == 1) "prayer" else "prayers"}, $answeredCount answered.",
                    color = FlourishTokens.TextSecondary
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Action("New entry", icon = Icons.Filled.Add) { editId = "" }
                    if (tags.isNotEmpty() || tag != null) {
                        Picker(
                            tag ?: "All tags",
                            listOf(null) + tags,
                            { it ?: "All tags" },
                            modifier = Modifier.weight(1f),
                            showChevron = true,
                            selected = { tag = it }
                        )
                    }
                }
            }
        }
        if (gratitudeStage == 1) {
            item {
                Panel("Prayer marked answered") {
                    Text(
                        "Take a moment to pause with God. Some answers bring joy and some are hard.",
                        color = FlourishTokens.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                        OutlinedButton({
                            val lastPrompt = thanksgivingPrefs.getLong("lastPromptAt", 0L)
                            val dismissedForever = thanksgivingPrefs.getBoolean("dismissedForever", false)
                            if (ThanksgivingPolicy.shouldShow(
                                    answeredCount = answeredCount,
                                    lastPromptAt = lastPrompt,
                                    dismissedForever = dismissedForever,
                                    now = now
                                )
                            ) {
                                thanksgivingPrefs.edit().putLong("lastPromptAt", now).apply()
                                gratitudeStage = 3
                            } else {
                                gratitudeStage = 2
                            }
                        }) { ActionLabel("Give thanks", Icons.Filled.Favorite) }
                        TextButton({ gratitudeStage = 0 }) { ActionLabel("Close", Icons.Filled.Close) }
                    }
                }
            }
        } else if (gratitudeStage == 2) {
            item {
                Panel("Give thanks") {
                    Text("Lord, thank you for hearing me and walking with me through this prayer. Amen.")
                    TextButton({ gratitudeStage = 0 }) { ActionLabel("Close", Icons.Filled.Close) }
                }
            }
        } else if (gratitudeStage == 3) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                    Panel("Give thanks") {
                        Text("Lord, thank you for hearing me and walking with me through this prayer. Amen.")
                    }
                    SupportFlourishCard(
                        app = app,
                        run = run,
                        notify = notify,
                        title = "A thanksgiving gift (optional)",
                        subtitle = "Grateful for this prayer? Your gift keeps Flourish running with no annoying ads. Give once, or sponsor a month of Supporter for someone else.",
                        onDismiss = { gratitudeStage = 0 },
                        onDismissForever = {
                            thanksgivingPrefs.edit().putBoolean("dismissedForever", true).apply()
                            gratitudeStage = 0
                        }
                    )
                }
            }
        }
        if (entries.isEmpty()) item {
            EmptyState(R.drawable.empty_journal, "Start your journal", "Write a prayer or a thought. Add tags to find it later.")
        }
        else if (filtered.isEmpty()) item { Text("No entries with this tag.") }
        items(filtered, key = { it.id }) { entry ->
            val updated = remember(entry.updated) {
                Instant.ofEpochMilli(entry.updated).atZone(ZoneId.systemDefault()).toLocalDate()
                    .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
            }
            Panel(if (entry.answered) "Answered prayer" else "Prayer") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)
                ) {
                    Icon(
                        if (entry.answered) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                        contentDescription = null,
                        modifier = Modifier.size(FlourishTokens.IconSize.Small),
                        tint = if (entry.answered) FlourishTokens.Primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("Updated $updated", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                }
                Text(entry.body)
                if (entry.tags.isNotBlank()) Text(entry.tags, style = MaterialTheme.typography.labelLarge)
                TextButton({ editId = entry.id }) { ActionLabel("Edit entry", Icons.Filled.Edit) }
            }
        }
    }
    }
    AnimatedDialog(editId?.let { id -> id to entries.find { it.id == id } }) { (id, entry) ->
        if (id.isEmpty() || entry != null) JournalEditor(entry, { editId = null }, { deleting = entry }) { saved ->
            val newlyAnswered = saved.answered && entry?.answered != true
            run {
                store.save(saved)
                editId = null
                if (newlyAnswered) gratitudeStage = 1
            }
        }
    }
    AnimatedDialog(deleting) { entry ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete this entry?") },
            text = { Text("This cannot be undone.") },
            confirmButton = { Action("Delete", icon = Icons.Filled.Delete) { run { store.delete(entry); deleting = null; editId = null } } },
            dismissButton = { TextButton({ deleting = null }) { ActionLabel("Keep entry", Icons.Filled.Close) } })
    }
}

@Composable
private fun JournalEditor(entry: Journal?, close: () -> Unit, delete: () -> Unit, save: (Journal) -> Unit) {
    var body by rememberSaveable(entry?.id) { mutableStateOf(entry?.body.orEmpty()) }
    var tags by rememberSaveable(entry?.id) { mutableStateOf(entry?.tags.orEmpty()) }
    var answered by rememberSaveable(entry?.id) { mutableStateOf(entry?.answered ?: false) }
    var tried by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = close, title = { Text(if (entry == null) "New prayer" else "Edit prayer") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
            Field(body, { body = it }, "Your prayer", 3000, 3, error = if (tried && body.isBlank()) "Write your prayer before saving." else null)
            Field(tags, { tags = it }, "Tags (separate with commas)", 100)
            Check("Mark as answered", answered, success = true) { answered = it }
            if (entry != null) TextButton(delete) { ActionLabel("Delete entry", Icons.Filled.Delete) }
        }
    }, confirmButton = {
        Action("Save", icon = Icons.Filled.Done) {
            if (body.isBlank()) { tried = true; return@Action }
            save(Journal(entry?.id ?: UUID.randomUUID().toString(), body.trim(), tags.split(',')
                .map(String::trim).filter(String::isNotBlank).distinct().joinToString(", "), answered, System.currentTimeMillis(), entry?.created ?: System.currentTimeMillis()))
        }
    }, dismissButton = { TextButton(close) { ActionLabel("Cancel", Icons.Filled.Close) } })
}

@Composable
private fun <T> PickerRow(
    icon: ImageVector, title: String, value: String, options: List<T>, name: (T) -> String, selected: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconRow(icon, title, value, trailing = Icons.Filled.KeyboardArrowDown) { open = true }
        PickerMenu(open, { open = false }, options, name, selected = selected)
    }
}

@Composable
private fun More(
    app: FlourishApp, tradition: Tradition, now: Long, bibleVersion: BibleVersion,
    appearance: Appearance, setAppearance: (Appearance) -> Unit,
    set: (Tradition) -> Unit, run: RunAction, supporter: Member?,
    startOnSupporter: Boolean, startSection: SupporterSection?, onStarted: () -> Unit, onSupporterClosed: () -> Unit,
    signIn: () -> Unit,
    notify: suspend (String) -> Unit
) {
    var plus by rememberSaveable { mutableStateOf(startOnSupporter) }
    var section by rememberSaveable { mutableStateOf(startSection) }
    val showStreaks by app.practice.showStreaks.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (startOnSupporter) onStarted() }
    val context = LocalContext.current
    val close = { plus = false; section = null; onSupporterClosed() }
    val open = { target: SupporterSection? -> section = target; plus = true }
    if (plus) {
        androidx.activity.compose.BackHandler(onBack = close)
        CompositionLocalProvider(LocalSupporterSection provides section) {
            OnlinePage(app, true, now, bibleVersion, run, notify, tradition = tradition, back = close)
        }
    } else Page("More") {
        if (supporter != null) SupporterHub(app, supporter, tradition, open)
        else RowGroup {
            IconRow(CrownIcon, "Flourish Supporter benefits", "Guided journeys, prayer circle and mentorship", gold = true) { open(null) }
        }
        RowGroup {
            PickerRow(Icons.Filled.Palette, "Appearance", appearance.name, Appearance.entries, Appearance::name, setAppearance)
            PickerRow(Icons.Filled.Church, "Prayer preference", tradition.title, Tradition.entries, Tradition::title, set)
            PickerRow(
                Icons.Filled.LocalFireDepartment, "Streaks and milestones", if (showStreaks) "Shown" else "Hidden",
                listOf(true, false), { if (it) "Shown" else "Hidden" }, app.practice::setShowStreaks
            )
            IconRow(Icons.Filled.Widgets, "Home screen widget", "Show today's verse on your home screen") {
                context.startActivity(DailyVerseWidgetConfiguration.pinIntent(context))
            }
        }
        SupportFlourishCard(
            app = app,
            run = run,
            notify = notify
        )
        RowGroup {
            IconRow(Icons.Filled.Share, "Invite a friend", "Share Flourish with someone you care about") {
                sendShare(context, "Try Flourish for daily prayer and offline Scripture.\n$STORE_LINK")
            }
        }
        FeedbackSection(app, LocalSignedInMember.current, run, notify, signIn)
        Text(
            "Flourish is not a substitute for professional counseling, therapy or local pastoral care.",
            color = FlourishTokens.TextSecondary,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

internal fun passageReference(verses: List<Verse>): String {
    val first = verses.first()
    val last = verses.last()
    return if (first == last) first.reference else "${first.name} ${first.chapter}:${first.first}-${last.last}"
}

private fun share(context: android.content.Context, verses: List<Verse>, note: String) {
    val addition = if (note.isBlank()) "" else "\n\n${note.trim()}"
    sendShare(context, "${passageReference(verses)} (${verses.first().version.abbreviation})\n${verses.joinToString(" ") { it.text }}$addition\n\n$STORE_LINK")
}

internal fun sendShare(context: android.content.Context, message: String) {
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message), null))
}
