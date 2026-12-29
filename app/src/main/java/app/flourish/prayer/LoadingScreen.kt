package app.flourish.prayer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private const val LoadingDurationMillis = 4_000L
private const val LoadingFadeMillis = 300
private val LoadingScrim = Color(0xFF11172C).copy(alpha = 0.45f)
private val LoadingTitle = Color.White
private val LoadingTagline = Color(0xFFF4E7C3)
private val LoadingIconSize = 128.dp

/**
 * Full-screen launch screen drawn above the app for a fixed four seconds, then faded away.
 * The app composes underneath meanwhile, so the database and Scripture warm up during the wait.
 */
@Composable
internal fun LoadingScreen() {
    var visible by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        if (visible) {
            delay(LoadingDurationMillis)
            visible = false
        }
    }
    val exit = fadeOut(tween(if (LocalReduceMotion.current) 0 else LoadingFadeMillis))
    AnimatedVisibility(visible, exit = exit) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) {}) {
            Image(painterResource(R.drawable.loading_background), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(LoadingScrim))
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.weight(1f))
                Image(painterResource(R.drawable.ic_flourish_image), null, Modifier.size(LoadingIconSize))
                Column(
                    Modifier.weight(1f).padding(top = FlourishTokens.Spacing.Medium, start = FlourishTokens.Spacing.Large, end = FlourishTokens.Spacing.Large),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
                ) {
                    Text("FLOURISH", color = LoadingTitle, style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 4.sp))
                    Text(
                        "A quiet moment of Scripture and prayer",
                        color = LoadingTagline,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
    }
}
