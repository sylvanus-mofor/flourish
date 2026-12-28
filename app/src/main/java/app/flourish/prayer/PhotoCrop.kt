package app.flourish.prayer

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.flourish.prayer.AppAlertDialog as AlertDialog
import app.flourish.prayer.PressTextButton as TextButton
import kotlin.math.max
import kotlin.math.roundToInt

private const val MAX_ZOOM = 3f

/** Drag to move, pinch or use the slider to zoom. The circle shows how the photo appears as an avatar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhotoCropDialog(
    source: Bitmap,
    busy: Boolean,
    onCancel: () -> Unit,
    onUse: (x: Int, y: Int, side: Int) -> Unit
) {
    val image = remember(source) { source.asImageBitmap() }
    val viewport = with(LocalDensity.current) { 256.dp.toPx() }
    val baseScale = remember(source, viewport) { max(viewport / source.width, viewport / source.height) }
    var zoom by remember(source) { mutableFloatStateOf(1f) }
    var left by remember(source, viewport) { mutableFloatStateOf((viewport - source.width * baseScale) / 2) }
    var top by remember(source, viewport) { mutableFloatStateOf((viewport - source.height * baseScale) / 2) }

    // Zooms around the center of the viewport, then pans, always keeping the photo covering the viewport.
    fun update(newZoom: Float, panX: Float, panY: Float) {
        val before = baseScale * zoom
        val clamped = newZoom.coerceIn(1f, MAX_ZOOM)
        val after = baseScale * clamped
        val centerX = (viewport / 2 - left) / before
        val centerY = (viewport / 2 - top) / before
        zoom = clamped
        left = (viewport / 2 - centerX * after + panX).coerceIn(viewport - source.width * after, 0f)
        top = (viewport / 2 - centerY * after + panY).coerceIn(viewport - source.height * after, 0f)
    }

    val interaction = remember { MutableInteractionSource() }
    val dragging by interaction.collectIsDraggedAsState()
    val reduced = LocalReduceMotion.current
    val thumbScale by animateFloatAsState(if (dragging) 1.5f else 1f, tween(if (reduced) 0 else 150), label = "zoom thumb")

    AlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = { Text("Adjust your photo") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
            ) {
                val scrim = Color.Black.copy(alpha = 0.45f)
                Canvas(
                    Modifier.size(256.dp).clip(RoundedCornerShape(FlourishTokens.Radius.Medium))
                        .semantics { contentDescription = "Photo preview. Drag to move it." }
                        .pointerInput(source, viewport) {
                            detectTransformGestures { _, pan, gestureZoom, _ -> update(zoom * gestureZoom, pan.x, pan.y) }
                        }
                ) {
                    val scale = baseScale * zoom
                    drawImage(
                        image,
                        srcSize = IntSize(source.width, source.height),
                        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                        dstSize = IntSize((source.width * scale).roundToInt(), (source.height * scale).roundToInt()),
                        filterQuality = FilterQuality.Medium
                    )
                    val circle = Path().apply { addOval(Rect(Offset.Zero, size)) }
                    clipPath(circle, ClipOp.Difference) { drawRect(scrim) }
                }
                Slider(
                    value = zoom,
                    onValueChange = { update(it, 0f, 0f) },
                    modifier = Modifier.semantics { contentDescription = "Zoom" },
                    valueRange = 1f..MAX_ZOOM,
                    interactionSource = interaction,
                    colors = SliderDefaults.colors(activeTrackColor = FlourishTokens.Primary, inactiveTrackColor = FlourishTokens.PrimaryTint),
                    track = { state ->
                        SliderDefaults.Track(
                            sliderState = state,
                            colors = SliderDefaults.colors(
                                activeTrackColor = FlourishTokens.Primary,
                                inactiveTrackColor = FlourishTokens.PrimaryTint
                            ),
                            drawStopIndicator = null
                        )
                    },
                    thumb = {
                        Box(
                            Modifier.size(FlourishTokens.IconSize.Medium)
                                .graphicsLayer { scaleX = thumbScale; scaleY = thumbScale }
                                .background(FlourishTokens.Primary, CircleShape)
                        )
                    }
                )
                Text(
                    "Drag to move. Pinch or use the slider to zoom.",
                    color = FlourishTokens.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Action("Use this photo", !busy, icon = Icons.Filled.Done) {
                val scale = baseScale * zoom
                val side = (viewport / scale).roundToInt().coerceIn(1, minOf(source.width, source.height))
                val x = (-left / scale).roundToInt().coerceIn(0, source.width - side)
                val y = (-top / scale).roundToInt().coerceIn(0, source.height - side)
                onUse(x, y, side)
            }
        },
        dismissButton = { TextButton(onCancel, enabled = !busy) { ActionLabel("Cancel", Icons.Filled.Close) } }
    )
}
