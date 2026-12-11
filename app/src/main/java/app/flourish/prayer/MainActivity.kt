package app.flourish.prayer

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Nightlight
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flourish.prayer.data.*
import app.flourish.prayer.domain.*
import app.flourish.prayer.AppAlertDialog as AlertDialog
import app.flourish.prayer.PressFilterChip as FilterChip
import app.flourish.prayer.PressOutlinedButton as OutlinedButton
import app.flourish.prayer.PressTextButton as TextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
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
        setContent {
            var appearance by remember {
                mutableStateOf(savedAppearance())
            }
            FlourishTheme(appearance) {
                Flourish(app, appearance) {
                    appearance = it
                    prefs.edit().putString("appearance", it.name).apply()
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
    var bibleVersion by remember { mutableStateOf(BibleVersion.fromId(prefs.getString("bibleVersion", null))) }
    var page by rememberSaveable { mutableStateOf("Today") }
    val pages = listOf("Today", "Bible", "Journal", "Wall", "More")
    val hapticFeedback = LocalHapticFeedback.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    val localNow = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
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
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (page) {
                "Today" -> Today(app, localNow.toLocalDate(), localNow.toLocalTime(), tradition, bibleVersion, prefs, run)
                "Bible" -> Bible(app, bibleVersion, {
                    bibleVersion = it
                    prefs.edit().putString("bibleVersion", it.id).apply()
                    DailyVerseWidgetProvider.updateAll(app)
                }, run)
                "Journal" -> JournalPage(app, now, run, notify = { snack.showSnackbar(it) })
                "Wall" -> OnlinePage(app, false, now, bibleVersion, run, notify = { snack.showSnackbar(it) }, tradition = tradition)
                else -> More(app, tradition, now, bibleVersion, appearance, setAppearance,
                    { tradition = it; prefs.edit().putString("tradition", it.name).apply() }, run) { snack.showSnackbar(it) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberLazyListState()
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Column(Modifier.fillMaxSize().background(FlourishTokens.SurfacePage).nestedScroll(behavior.nestedScrollConnection)) {
        LargeTopAppBar(title = { Text(title, Modifier.semantics { heading() }) }, scrollBehavior = behavior,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = FlourishTokens.SurfacePage,
                scrolledContainerColor = FlourishTokens.SurfacePage
            ))
        LazyColumn(state = scroll, contentPadding = PaddingValues(FlourishTokens.Spacing.Medium)) {
            item { Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)) { content() } }
        }
    }
}

@Composable
internal fun Panel(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(FlourishTokens.Radius.Medium),
        colors = CardDefaults.cardColors(containerColor = FlourishTokens.SurfaceGroup),
        elevation = CardDefaults.cardElevation(defaultElevation = FlourishTokens.Elevation.None)
    ) {
        Column(
            Modifier.padding(FlourishTokens.Spacing.Medium),
            verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
        ) {
            Text(title, Modifier.semantics { heading() }, color = FlourishTokens.Primary, style = MaterialTheme.typography.titleMedium)
            content()
        }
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
private fun ActionLabel(text: String, icon: ImageVector, iconAtEnd: Boolean = false) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!iconAtEnd) Icon(icon, null, Modifier.size(FlourishTokens.IconSize.Small))
        Text(text, Modifier.weight(1f, fill = false))
        if (iconAtEnd) Icon(icon, null, Modifier.size(FlourishTokens.IconSize.Small))
    }
}

@Composable
internal fun Field(
    value: String,
    set: (String) -> Unit,
    label: String,
    max: Int,
    lines: Int = 1,
    leadingIcon: ImageVector? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= max) set(it) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        leadingIcon = leadingIcon?.let { icon -> { Icon(icon, contentDescription = null) } },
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
    leadingIcon: ImageVector? = null,
    selected: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val hapticFeedback = LocalHapticFeedback.current
    Box(modifier) {
        OutlinedButton({ open = true }, enabled = options.isNotEmpty(), keepBorder = true) {
            if (supportingText == null && !showChevron && leadingIcon == null) {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
            ) {
                leadingIcon?.let { Icon(it, null, Modifier.size(FlourishTokens.IconSize.Small)) }
                Column(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)
                ) {
                    Text(label)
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
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = FlourishTokens.SurfaceGroup
        ) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(name(option)) }, onClick = {
                    open = false
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                    selected(option)
                })
            }
        }
    }
}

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
                TextButton(onResetToday) { Text("Today") }
            }
        }
    }
}

@Composable
private fun Today(
    app: FlourishApp,
    date: LocalDate,
    time: LocalTime,
    tradition: Tradition,
    bibleVersion: BibleVersion,
    prefs: android.content.SharedPreferences,
    run: RunAction
) {
    val context = LocalContext.current
    var day by rememberSaveable { mutableIntStateOf(0) }
    var chosenMoment by rememberSaveable { mutableStateOf<String?>(null) }
    val moment = chosenMoment ?: Content.defaultMoment(time)
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var description by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<Reflection>?>(null) }
    val chosen = date.plusDays(day.toLong())

    fun topicOffsetKey(topic: String) = "situation_offset_$topic"
    fun readOffsets(): Map<String, Int> = Content.categories.associateWith { prefs.getInt(topicOffsetKey(it), 0) }
    fun advanceTopicOffset(topic: String): Int {
        val next = prefs.getInt(topicOffsetKey(topic), 0) + 1
        prefs.edit().putInt(topicOffsetKey(topic), next).apply()
        return next
    }

    Page("Flourish") {
        Text("A little time with God, wherever you are.", color = FlourishTokens.TextSecondary)
        TodayDateHeader(chosen, day) { day = 0 }
        ReflectionCard(
            app = app,
            reflection = Content.devotional(chosen),
            bibleVersion = bibleVersion,
            run = run,
            onAddWidget = { context.startActivity(DailyVerseWidgetConfiguration.pinIntent(context)) }
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
            OutlinedButton({ day-- }, enabled = day > 0) { ActionLabel("Previous", Icons.Filled.ChevronLeft) }
            OutlinedButton({ day++ }, enabled = day < 13) {
                ActionLabel("Next devotional", Icons.Filled.ChevronRight, iconAtEnd = true)
            }
        }
        Panel("Prayer moments") {
            val icon = when (moment) {
                "Morning", "Afternoon" -> Icons.Filled.LightMode
                "Bedtime" -> Icons.Filled.Nightlight
                else -> Icons.Filled.Fastfood
            }
            Picker(moment, Content.moments.keys.toList(), { it }, showChevron = true, leadingIcon = icon) { chosenMoment = it }
            val prayers = Content.moments.getValue(moment).sortedBy { if (it.tradition == tradition) 0 else 1 }
            Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Medium)) {
                prayers.forEach { prayer ->
                    Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.XSmall)) {
                        Text(prayer.title, style = MaterialTheme.typography.labelLarge)
                        Text(prayer.text)
                    }
                }
            }
        }
        Panel("Pray through a situation") {
            Picker(category ?: "Choose a topic", listOf(null) + Content.categories, { it ?: "No topic selected" }) { category = it }
            Field(description, { description = it }, "Optional: what is on your mind?", 240, 2)
            Action("Find Scripture and prayer", category != null || description.isNotBlank()) {
                val offsets = readOffsets()
                val recommended = Content.recommend(category, description, offsets)
                recommended.forEach { advanceTopicOffset(it.title) }
                suggestions = recommended
            }
            Text(
                "Your description stays on this device. Prayer is not a substitute for professional counseling, therapy or local pastoral care.",
                color = FlourishTokens.TextSecondary,
                style = MaterialTheme.typography.bodyMedium
            )
            if (suggestions?.isEmpty() == true) Text("No matching topic. Choose the closest topic above.")
        }
        suggestions.orEmpty().forEach { reflection ->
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReflectionCard(
    app: FlourishApp,
    reflection: Reflection,
    bibleVersion: BibleVersion,
    run: RunAction,
    relatedPassages: List<Passage> = emptyList(),
    onAnotherReflection: (() -> Unit)? = null,
    onAddWidget: (() -> Unit)? = null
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
    Panel(reflection.title) {
        verses?.let { rows ->
            if (rows.isEmpty()) Text("This passage could not be found.")
            else {
                Text(rows.joinToString(" ") { it.text })
                Text(passageReference(rows), color = FlourishTokens.Primary, style = MaterialTheme.typography.labelLarge)
            }
        } ?: Text("Opening Scripture…", color = FlourishTokens.TextSecondary)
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
                TextButton(another) { Text("Another reflection") }
            }
            if (relatedPassages.isNotEmpty()) {
                TextButton({ showMore = !showMore }) {
                    Text(if (showMore) "Hide more passages" else "More passages")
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
                            TextButton({ share(context, rows, "") }) { Text("Share") }
                        }
                    }
                }
                if (visibleRelatedCount < relatedPassages.size) {
                    TextButton({ visibleRelatedCount = (visibleRelatedCount + 2).coerceAtMost(relatedPassages.size) }) {
                        Text("Read more passages")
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
    var activeQuery by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf("Read") }
    var verses by remember { mutableStateOf<List<Verse>?>(null) }
    var selected by remember { mutableStateOf<Verse?>(null) }
    var shareChapter by remember { mutableStateOf(false) }
    val state = rememberLazyListState()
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
    }
    val indexedMarks = remember(marks) { marks.associateBy { it.key } }
    Column(Modifier.fillMaxSize().background(FlourishTokens.SurfacePage).nestedScroll(behavior.nestedScrollConnection)) {
    LargeTopAppBar(title = { Text("Bible", Modifier.semantics { heading() }) }, scrollBehavior = behavior,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = FlourishTokens.SurfacePage,
            scrolledContainerColor = FlourishTokens.SurfacePage
        ))
    LazyColumn(
        state = state,
        contentPadding = PaddingValues(FlourishTokens.Spacing.Medium),
        verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
    ) {
        item {
            Picker(bibleVersion.displayName, BibleVersion.entries.toList(), BibleVersion::displayName,
                supportingText = "Available offline", showChevron = true, selected = setBibleVersion)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                listOf("Read", "Search", "Saved").forEach { FilterChip(mode == it, { mode = it }, label = { Text(it) }) }
            }
        }
        when (mode) {
            "Search" -> item {
                Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                    Field(query, { query = it }, "Search verse text", 120)
                    Action("Search Scripture", query.isNotBlank()) { activeQuery = query.trim() }
                    if (activeQuery.isNotBlank() && verses?.isEmpty() == true) Text("No matching verses.")
                }
            }
            "Read" -> item {
                Column(verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                        Picker(book?.name ?: "Choose book", books, Book::name, showChevron = true) { code = it.code; chapter = 1 }
                        Picker("Chapter $chapter", (1..(book?.chapters ?: 0)).toList(), Int::toString, showChevron = true) { chapter = it }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)) {
                        OutlinedButton({ chapter-- }, enabled = chapter > 1) {
                            Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous chapter",
                                modifier = Modifier.size(FlourishTokens.IconSize.Medium))
                        }
                        OutlinedButton({ chapter++ }, enabled = chapter < (book?.chapters ?: 1)) {
                            Icon(Icons.Filled.ChevronRight, contentDescription = "Next chapter",
                                modifier = Modifier.size(FlourishTokens.IconSize.Medium))
                        }
                        if (!verses.isNullOrEmpty()) {
                            TextButton({ shareChapter = true }) { ActionLabel("Share verse range", Icons.Filled.Share) }
                        }
                    }
                }
            }
            else -> {
                if (marks.isEmpty()) item { Text("Bookmarks, highlights and notes appear here.") }
                items(marks, key = { it.key }) { mark ->
                    val markVersion = BibleVersion.fromMarkKey(mark.key)
                    Panel("${mark.reference} (${markVersion.abbreviation})") {
                        Text(mark.text)
                        if (mark.note.isNotBlank()) Text(mark.note)
                        TextButton({
                            val parts = BibleVersion.referenceKey(mark.key).split(':')
                            setBibleVersion(markVersion)
                            code = parts[0]; chapter = parts[1].toInt(); mode = "Read"
                        }) { Text("Open chapter") }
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
                        selected = verse
                    },
                    modifier = pressScale(interaction),
                    shape = RoundedCornerShape(FlourishTokens.Radius.Medium),
                    interactionSource = interaction,
                    elevation = CardDefaults.cardElevation(defaultElevation = FlourishTokens.Elevation.None),
                    colors = CardDefaults.cardColors(
                        containerColor = if (mark?.highlight == true) FlourishTokens.SecondaryTint else FlourishTokens.SurfaceGroup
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
                        Text(verse.text)
                    }
                }
            }
        }
    }
    }
    AnimatedDialog(selected) { verse ->
        val mark = indexedMarks[verse.key] ?: VerseMark(verse.key, verse.reference, verse.text)
        VerseEditor(verse, mark, { selected = null }) { changed ->
            run {
                if (!changed.highlight && !changed.bookmark && changed.note.isBlank()) store.delete(changed) else store.save(changed)
                selected = null
            }
        }
    }
    AnimatedDialog(shareChapter.takeIf { it }) { RangeShare(verses.orEmpty(), { shareChapter = false }) }
}

@Composable
private fun VerseEditor(verse: Verse, mark: VerseMark, close: () -> Unit, save: (VerseMark) -> Unit) {
    val context = LocalContext.current
    var note by rememberSaveable(verse.key) { mutableStateOf(mark.note) }
    var shareNote by rememberSaveable(verse.key) { mutableStateOf("") }
    var bookmark by rememberSaveable(verse.key) { mutableStateOf(mark.bookmark) }
    var highlight by rememberSaveable(verse.key) { mutableStateOf(mark.highlight) }
    AlertDialog(onDismissRequest = close, title = { Text(verse.reference) }, text = {
        Column {
            Check("Bookmark", bookmark, goldAccent = true) { bookmark = it }
            Check("Highlight", highlight, goldAccent = true) { highlight = it }
            Field(note, { note = it }, "Private note", 1200, 2)
            Field(shareNote, { shareNote = it }, "Optional note to share", 160)
            TextButton({ share(context, listOf(verse), shareNote) }) { Text("Share verse") }
        }
    }, confirmButton = { Action("Save") { save(mark.copy(note = note.trim(), bookmark = bookmark, highlight = highlight)) } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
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
    AlertDialog(onDismissRequest = close, title = { Text("Share Scripture") }, text = {
        Column {
            Field(from, { from = it }, "First verse", 3)
            Field(to, { to = it }, "Last verse", 3)
            Field(note, { note = it }, "Optional note to share", 160)
        }
    }, confirmButton = { Action("Share", selected.isNotEmpty()) { share(context, selected, note); close() } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
internal fun Check(text: String, checked: Boolean, success: Boolean = false, goldAccent: Boolean = false, set: (Boolean) -> Unit) {
    val hapticFeedback = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
            set(it)
        }),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (success) SuccessCheckbox(checked) else Checkbox(checked, null, Modifier.padding(FlourishTokens.Spacing.Small),
            colors = CheckboxDefaults.colors(checkedColor = if (goldAccent) FlourishTokens.Secondary else FlourishTokens.Primary))
        Text(text)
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
    Column(Modifier.fillMaxSize().background(FlourishTokens.SurfacePage).nestedScroll(behavior.nestedScrollConnection)) {
    LargeTopAppBar(title = { Text("Prayer journal", Modifier.semantics { heading() }) }, scrollBehavior = behavior,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = FlourishTokens.SurfacePage,
            scrolledContainerColor = FlourishTokens.SurfacePage
        ))
    LazyColumn(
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
                    Action("New entry") { editId = "" }
                    if (tags.isNotEmpty() || tag != null) {
                        Picker(
                            tag ?: "All tags",
                            listOf(null) + tags,
                            { it ?: "All tags" },
                            modifier = Modifier.weight(1f),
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
                        }) { Text("Give thanks") }
                        TextButton({ gratitudeStage = 0 }) { Text("Close") }
                    }
                }
            }
        } else if (gratitudeStage == 2) {
            item {
                Panel("Give thanks") {
                    Text("Lord, thank you for hearing me and walking with me through this prayer. Amen.")
                    TextButton({ gratitudeStage = 0 }) { Text("Close") }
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
                        subtitle = "Would you like to give a month of Supporter to someone else, or support Flourish with a one-time gift?",
                        onDismiss = { gratitudeStage = 0 },
                        onDismissForever = {
                            thanksgivingPrefs.edit().putBoolean("dismissedForever", true).apply()
                            gratitudeStage = 0
                        }
                    )
                }
            }
        }
        if (entries.isEmpty()) item { Text("Write a prayer, a question or something you want to remember.") }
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
                TextButton({ editId = entry.id }) { Text("Edit entry") }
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
            confirmButton = { Action("Delete") { run { store.delete(entry); deleting = null; editId = null } } },
            dismissButton = { TextButton({ deleting = null }) { Text("Keep entry") } })
    }
}

@Composable
private fun JournalEditor(entry: Journal?, close: () -> Unit, delete: () -> Unit, save: (Journal) -> Unit) {
    var body by rememberSaveable(entry?.id) { mutableStateOf(entry?.body.orEmpty()) }
    var tags by rememberSaveable(entry?.id) { mutableStateOf(entry?.tags.orEmpty()) }
    var answered by rememberSaveable(entry?.id) { mutableStateOf(entry?.answered ?: false) }
    AlertDialog(onDismissRequest = close, title = { Text(if (entry == null) "New prayer" else "Edit prayer") }, text = {
        Column {
            Field(body, { body = it }, "Your prayer", 3000, 3)
            Field(tags, { tags = it }, "Tags (separate with commas)", 100)
            Check("Mark as answered", answered, success = true) { answered = it }
            if (entry != null) TextButton(delete) { Text("Delete entry") }
        }
    }, confirmButton = {
        Action("Save", body.isNotBlank()) {
            save(Journal(entry?.id ?: UUID.randomUUID().toString(), body.trim(), tags.split(',')
                .map(String::trim).filter(String::isNotBlank).distinct().joinToString(", "), answered, System.currentTimeMillis()))
        }
    }, dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
private fun More(
    app: FlourishApp, tradition: Tradition, now: Long, bibleVersion: BibleVersion,
    appearance: Appearance, setAppearance: (Appearance) -> Unit,
    set: (Tradition) -> Unit, run: RunAction, notify: suspend (String) -> Unit
) {
    var plus by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    if (plus) {
        androidx.activity.compose.BackHandler { plus = false }
        OnlinePage(app, true, now, bibleVersion, run, notify, tradition = tradition) { plus = false }
    } else Page("More") {
        Panel("Appearance") {
            Text("Match your device or choose a theme for Flourish.")
            Picker(appearance.name, Appearance.entries, Appearance::name, showChevron = true, selected = setAppearance)
        }
        Panel("Home screen widget") {
            Text("Keep today's verse on your home screen. It updates each day with your chosen Bible version.")
            Text("Choose a font and background opacity before adding it.")
            Action("Add widget", icon = Icons.Filled.Widgets) {
                context.startActivity(DailyVerseWidgetConfiguration.pinIntent(context))
            }
        }
        Panel("Prayer preference") {
            Text("Choose which variants appear first. All variants stay available.")
            Picker(tradition.title, Tradition.entries, Tradition::title, set)
        }
        Panel("Flourish Supporter") {
            Text("Guided seasonal journeys, on-device Faithfulness Review and optional spiritual mentorship.")
            OutlinedButton({ plus = true }) { Text("Explore Supporter") }
        }
        SupportFlourishCard(
            app = app,
            run = run,
            notify = notify
        )
        Panel("Recommend Flourish") {
            OutlinedButton({ sendShare(context, "Try Flourish for daily prayer and offline Scripture.\n$STORE_LINK") }) {
                ActionLabel("Invite a friend", Icons.Filled.Share)
            }
        }
        Text(
            "Flourish is not a substitute for professional counseling, therapy or local pastoral care.",
            color = FlourishTokens.TextSecondary,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

private fun passageReference(verses: List<Verse>): String {
    val first = verses.first()
    val last = verses.last()
    return if (first == last) first.reference else "${first.name} ${first.chapter}:${first.first}-${last.last}"
}

private fun share(context: android.content.Context, verses: List<Verse>, note: String) {
    val addition = if (note.isBlank()) "" else "\n\n${note.trim()}"
    sendShare(context, "${passageReference(verses)} (${verses.first().version.abbreviation})\n${verses.joinToString(" ") { it.text }}$addition\n\n$STORE_LINK")
}

private fun sendShare(context: android.content.Context, message: String) {
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message), null))
}
