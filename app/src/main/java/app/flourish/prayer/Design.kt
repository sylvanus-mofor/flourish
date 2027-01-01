package app.flourish.prayer

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal object FlourishTokens {
    val SurfacePage: Color @Composable get() = LocalFlourishPalette.current.surfacePage
    val SurfaceGroup: Color @Composable get() = LocalFlourishPalette.current.surfaceGroup
    val DividerLine: Color @Composable get() = LocalFlourishPalette.current.dividerLine
    val BorderInput: Color @Composable get() = LocalFlourishPalette.current.borderInput
    val BorderButton: Color @Composable get() = LocalFlourishPalette.current.borderButton
    val TextSecondary: Color @Composable get() = LocalFlourishPalette.current.textSecondary
    val TextPrimary: Color @Composable get() = LocalFlourishPalette.current.textPrimary
    val Primary: Color @Composable get() = LocalFlourishPalette.current.primary
    val PrimaryTint: Color @Composable get() = LocalFlourishPalette.current.primaryTint
    val PrimaryIndicator: Color @Composable get() = LocalFlourishPalette.current.primaryIndicator
    val Secondary: Color @Composable get() = LocalFlourishPalette.current.secondary
    val SecondaryTint: Color @Composable get() = LocalFlourishPalette.current.secondaryTint
    val Danger: Color @Composable get() = LocalFlourishPalette.current.danger

    object Spacing {
        val XSmall = 4.dp
        val Small = 8.dp
        val Medium = 16.dp
        val Large = 32.dp
    }

    object Radius {
        val Small = 8.dp
        val Medium = 16.dp
        val Large = 24.dp
    }

    object Elevation {
        val None = 0.dp
        val Low = 2.dp
        val High = 6.dp
    }

    object IconSize {
        val Small = 16.dp
        val Medium = 24.dp
        val Large = 32.dp
    }

    object Illustration {
        val Small = 64.dp
        val Medium = 128.dp
    }

    object TopBar {
        val Collapsed = 56.dp
        val Expanded = 64.dp
    }
}

/** Single-row large title: starts at 28sp and shrinks into the bar at 20sp as the page scrolls. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FlourishLargeTopBar(
    title: String,
    scrollBehavior: TopAppBarScrollBehavior,
    back: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val state = scrollBehavior.state
    val density = LocalDensity.current
    val collapsedPx = with(density) { FlourishTokens.TopBar.Collapsed.toPx() }
    val expandedPx = with(density) { FlourishTokens.TopBar.Expanded.toPx() }
    val typography = MaterialTheme.typography
    Row(
        Modifier
            .fillMaxWidth()
            .background(FlourishTokens.SurfacePage)
            .windowInsetsPadding(TopAppBarDefaults.windowInsets)
            .layout { measurable, constraints ->
                state.heightOffsetLimit = collapsedPx - expandedPx
                val height = (expandedPx + state.heightOffset).roundToInt()
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, height) { placeable.place(0, 0) }
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (back != null) {
            IconButton(onClick = back) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        } else {
            Spacer(Modifier.width(FlourishTokens.Spacing.Medium))
        }
        Text(
            title,
            Modifier.weight(1f).semantics { heading() },
            color = FlourishTokens.TextPrimary,
            style = lerp(typography.headlineMedium, typography.titleLarge, state.collapsedFraction),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        actions()
    }
}

internal data class FlourishPalette(
    val surfacePage: Color,
    val surfaceGroup: Color,
    val dividerLine: Color,
    val borderInput: Color,
    val borderButton: Color,
    val textSecondary: Color,
    val textPrimary: Color,
    val primary: Color,
    val primaryTint: Color,
    val primaryIndicator: Color,
    val secondary: Color,
    val secondaryTint: Color,
    val secondaryText: Color,
    val onAccent: Color,
    val inversePrimary: Color,
    val danger: Color
) {
    companion object {
        val Light = FlourishPalette(
            surfacePage = Color(0xFFF4F4F5),
            surfaceGroup = Color.White,
            dividerLine = Color.Black.copy(alpha = 0.08f),
            borderInput = Color(0xFF798293),
            borderButton = Color(0xFFD5D9E0),
            textSecondary = Color(0xFF434B58),
            textPrimary = Color(0xFF171B22),
            primary = Color(0xFF3B4A8A),
            primaryTint = Color(0xFFF1F3F9),
            primaryIndicator = Color(0xFFD8DEF0),
            secondary = Color(0xFF845F1F),
            secondaryTint = Color(0xFFFCF8EE),
            secondaryText = Color(0xFF423113),
            onAccent = Color.White,
            inversePrimary = Color(0xFFD8DEF0),
            danger = Color(0xFFB3261E)
        )
        val Dark = FlourishPalette(
            surfacePage = Color(0xFF09090B),
            surfaceGroup = Color(0xFF18181B),
            dividerLine = Color.White.copy(alpha = 0.08f),
            borderInput = Color(0xFF798293),
            borderButton = Color(0xFF2E3440),
            textSecondary = Color(0xFFA7AFBD),
            textPrimary = Color(0xFFF4F5F7),
            primary = Color(0xFFBEC9E6),
            primaryTint = Color(0xFF222C52),
            primaryIndicator = Color(0xFF2A3664),
            secondary = Color(0xFFD7B246),
            secondaryTint = Color(0xFF423113),
            secondaryText = Color(0xFFF4E7C3),
            onAccent = Color(0xFF09090B),
            inversePrimary = Color(0xFF3B4A8A),
            danger = Color(0xFFF2B8B5)
        )
    }
}

internal val LocalFlourishPalette = staticCompositionLocalOf { FlourishPalette.Light }
internal val LocalReduceMotion = staticCompositionLocalOf { false }
internal val LocalDialogClosing = staticCompositionLocalOf { false }

@Composable
internal fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun reduced() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var reduced by remember(resolver) { mutableStateOf(reduced()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { reduced = reduced() }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return reduced
}

@Composable
internal fun pressScale(interaction: MutableInteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val reduced = LocalReduceMotion.current
    val scale by animateFloatAsState(if (pressed && !reduced) 0.95f else 1f, spring(), label = "press")
    return Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
internal fun PressTextButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hapticFeedback = LocalHapticFeedback.current
    TextButton({
        hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
        onClick()
    }, pressScale(interaction), enabled = enabled && !LocalDialogClosing.current,
        interactionSource = interaction, content = content)
}

@Composable
internal fun PressOutlinedButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    keepBorder: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hapticFeedback = LocalHapticFeedback.current
    OutlinedButton(
        onClick = {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
            onClick()
        },
        modifier = modifier.then(pressScale(interaction)),
        enabled = enabled && !LocalDialogClosing.current,
        shape = RoundedCornerShape(FlourishTokens.Radius.Medium),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (keepBorder) FlourishTokens.SurfaceGroup else FlourishTokens.PrimaryTint,
            contentColor = FlourishTokens.Primary,
            disabledContainerColor = FlourishTokens.SurfacePage,
            disabledContentColor = FlourishTokens.TextSecondary
        ),
        border = BorderStroke(1.dp, if (keepBorder) FlourishTokens.BorderInput else FlourishTokens.BorderButton),
        interactionSource = interaction,
        content = content
    )
}

@Composable
internal fun PressIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hapticFeedback = LocalHapticFeedback.current
    IconButton(
        onClick = {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
            onClick()
        },
        modifier = pressScale(interaction),
        enabled = !LocalDialogClosing.current,
        colors = IconButtonDefaults.iconButtonColors(contentColor = FlourishTokens.Primary),
        interactionSource = interaction
    ) { Icon(icon, contentDescription) }
}

@Composable
internal fun PressFilterChip(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, label: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hapticFeedback = LocalHapticFeedback.current
    FilterChip(
        selected = selected,
        onClick = {
            if (!selected) hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
            onClick()
        },
        label = label,
        modifier = modifier.then(pressScale(interaction)),
        shape = RoundedCornerShape(FlourishTokens.Radius.Small),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = FlourishTokens.SurfaceGroup,
            labelColor = FlourishTokens.TextSecondary,
            selectedContainerColor = FlourishTokens.PrimaryTint,
            selectedLabelColor = FlourishTokens.Primary
        ),
        border = BorderStroke(1.dp, if (selected) FlourishTokens.Primary else FlourishTokens.BorderButton),
        interactionSource = interaction
    )
}

@Composable
internal fun Modifier.buttonBorder(shape: Shape = RoundedCornerShape(FlourishTokens.Radius.Small)): Modifier =
    border(1.dp, FlourishTokens.BorderButton, shape)

@Composable
internal fun HairlineDivider(startInset: Dp = 0.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startInset),
        thickness = 1.dp,
        color = FlourishTokens.DividerLine
    )
}

@Composable
internal fun SuccessCheckbox(checked: Boolean) {
    val reduced = LocalReduceMotion.current
    val border = FlourishTokens.BorderInput
    val primary = FlourishTokens.Primary
    val progress by animateFloatAsState(
        if (checked) 1f else 0f, tween(if (reduced) 0 else 400), label = "success check"
    )
    Canvas(Modifier.padding(FlourishTokens.Spacing.Small).size(FlourishTokens.IconSize.Medium)) {
        val stroke = 2.dp.toPx()
        val radius = (size.minDimension - stroke) / 2f
        drawCircle(border, radius = radius, style = Stroke(stroke))
        if (progress > 0f) {
            drawArc(
                primary, -90f, 360f * (progress * 2f).coerceAtMost(1f), false,
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                style = Stroke(stroke, cap = StrokeCap.Round)
            )
            val tick = ((progress - 0.5f) * 2f).coerceIn(0f, 1f)
            val start = Offset(size.width * 0.25f, size.height * 0.52f)
            val middle = Offset(size.width * 0.43f, size.height * 0.7f)
            val end = Offset(size.width * 0.76f, size.height * 0.33f)
            val path = Path().apply {
                moveTo(start.x, start.y)
                val first = (tick * 3f).coerceAtMost(1f)
                lineTo(start.x + (middle.x - start.x) * first, start.y + (middle.y - start.y) * first)
                if (tick > 1f / 3f) {
                    val second = ((tick - 1f / 3f) * 1.5f).coerceAtMost(1f)
                    lineTo(middle.x + (end.x - middle.x) * second, middle.y + (end.y - middle.y) * second)
                }
            }
            drawPath(path, primary, style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}

private data class DialogMotion(val scale: Float, val dim: Float)
private val DialogMaxWidth = 560.dp
private val LocalDialogMotion = staticCompositionLocalOf { DialogMotion(1f, 0.32f) }

@Composable
internal fun <T : Any> AnimatedDialog(value: T?, content: @Composable (T) -> Unit) {
    var retained by remember { mutableStateOf(value) }
    if (value != null) retained = value
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = value != null
    val transition = rememberTransition(visibility, label = "dialog")
    val progress by transition.animateFloat(
        transitionSpec = { tween(300, easing = LinearOutSlowInEasing) }, label = "dialog progress"
    ) { if (it) 1f else 0f }
    val current = retained
    if (current != null && (value != null || !visibility.isIdle || visibility.currentState)) {
        val scale = if (LocalReduceMotion.current) 1f else 0.95f + 0.05f * progress
        CompositionLocalProvider(
            LocalDialogMotion provides DialogMotion(scale, 0.32f * progress),
            LocalDialogClosing provides (value == null)
        ) {
            content(current)
        }
    }
}

@Composable
internal fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null
) {
    val motion = LocalDialogMotion.current
    val closing = LocalDialogClosing.current
    AlertDialog(
        onDismissRequest = { if (!closing) onDismissRequest() },
        modifier = Modifier
            .graphicsLayer { scaleX = motion.scale; scaleY = motion.scale }
            .padding(horizontal = FlourishTokens.Spacing.Medium)
            .widthIn(max = DialogMaxWidth)
            .fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        shape = RoundedCornerShape(FlourishTokens.Radius.Large),
        containerColor = FlourishTokens.SurfaceGroup,
        tonalElevation = FlourishTokens.Elevation.None,
        title = {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            SideEffect {
                window?.setWindowAnimations(0)
                window?.setDimAmount(motion.dim)
            }
            title()
        },
        text = text,
        confirmButton = confirmButton,
        dismissButton = dismissButton
    )
}

@Composable
internal fun PullToRefreshContainer(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val reduced = LocalReduceMotion.current
    val density = LocalDensity.current
    val triggerPx = with(density) { 56.dp.toPx() }
    val maxPullPx = with(density) { 96.dp.toPx() }
    val holdingPx = with(density) { 48.dp.toPx() }
    var rawPull by remember { mutableFloatStateOf(0f) }
    val latestRefreshing by rememberUpdatedState(refreshing)
    val latestOnRefresh by rememberUpdatedState(onRefresh)

    val connection = remember(triggerPx, maxPullPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y < 0f && rawPull > 0f) {
                    val consumed = available.y.coerceAtLeast(-rawPull)
                    rawPull = (rawPull + consumed).coerceAtLeast(0f)
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f && !latestRefreshing) {
                    val maxRaw = maxPullPx / 0.35f
                    val next = (rawPull + available.y).coerceAtMost(maxRaw)
                    val used = next - rawPull
                    rawPull = next
                    return Offset(0f, used)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (rawPull * 0.35f >= triggerPx && !latestRefreshing) {
                    latestOnRefresh()
                }
                rawPull = 0f
                return Velocity.Zero
            }
        }
    }

    val targetOffset = when {
        reduced -> 0f
        refreshing -> holdingPx
        else -> (rawPull * 0.35f).coerceAtMost(maxPullPx)
    }
    val offsetY by animateFloatAsState(
        targetValue = targetOffset,
        animationSpec = if (rawPull > 0f && !refreshing) tween(0) else spring(),
        label = "pull to refresh"
    )
    val progress = ((rawPull * 0.35f) / triggerPx).coerceIn(0f, 1f)

    Box(modifier.fillMaxSize().nestedScroll(connection)) {
        if (refreshing || progress > 0.05f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = FlourishTokens.Spacing.Small),
                contentAlignment = Alignment.Center
            ) {
                if (refreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(FlourishTokens.IconSize.Medium),
                        color = FlourishTokens.Primary,
                        strokeWidth = 2.dp
                    )
                } else {
                    CircularProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.size(FlourishTokens.IconSize.Medium),
                        color = FlourishTokens.Primary,
                        strokeWidth = 2.dp
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = offsetY },
            content = content
        )
    }
}

@Composable
internal fun RollingCount(count: Int) {
    val digits = count.toString()
    if (LocalReduceMotion.current) {
        Text(digits)
    } else {
        var slots by remember { mutableIntStateOf(digits.length) }
        LaunchedEffect(digits) {
            slots = maxOf(slots, digits.length)
            delay(200L + slots * 60L)
            slots = digits.length
        }
        Row(Modifier.clearAndSetSemantics { text = AnnotatedString(digits) }) {
            repeat(slots) { index ->
                val digit = digits.getOrNull(index)
                var lastDigit by remember(index) { mutableStateOf(digit ?: '0') }
                if (digit != null) lastDigit = digit
                val visible = remember(index) { MutableTransitionState(false) }
                visible.targetState = digit != null
                AnimatedVisibility(
                    visibleState = visible,
                    modifier = Modifier.clipToBounds(),
                    enter = slideInVertically(tween(200, delayMillis = index * 60)) { it },
                    exit = slideOutVertically(tween(200, delayMillis = index * 60)) { -it }
                ) {
                    AnimatedContent(
                        targetState = lastDigit,
                        transitionSpec = {
                            (slideInVertically(tween(200, delayMillis = index * 60)) { it } togetherWith
                                slideOutVertically(tween(200, delayMillis = index * 60)) { -it })
                                .using(SizeTransform(clip = true))
                        },
                        label = "count digit"
                    ) { Text(it.toString()) }
                }
            }
        }
    }
}
