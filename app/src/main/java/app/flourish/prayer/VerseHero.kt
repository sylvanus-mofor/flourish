package app.flourish.prayer

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.flourish.prayer.data.Verse
import kotlinx.coroutines.delay
import java.time.LocalDate

/**
 * A bundled background plus the flat scrim strength that keeps white text readable on it.
 * [focusY] picks the part kept when the photo is cropped: -1 is the top, 0 the center and 1 the bottom.
 */
internal class VerseHeroImage(@DrawableRes val image: Int, val scrimAlpha: Float, val focusY: Float = 0f)

/** Bundled time-of-day backgrounds for the daily verse. Three images per moment rotate by date. */
internal object VerseHeroes {
    private val morning = arrayOf(
        VerseHeroImage(R.drawable.hero_morning_1, 0.45f),
        VerseHeroImage(R.drawable.hero_morning_2, 0.4f),
        VerseHeroImage(R.drawable.hero_morning_3, 0.4f)
    )
    private val afternoon = arrayOf(
        VerseHeroImage(R.drawable.loading_background, 0.5f),
        VerseHeroImage(R.drawable.hero_afternoon_2, 0.4f),
        VerseHeroImage(R.drawable.hero_afternoon_3, 0.4f, focusY = 1f)
    )
    private val night = arrayOf(
        VerseHeroImage(R.drawable.hero_night_1, 0.3f),
        VerseHeroImage(R.drawable.hero_night_2, 0.3f),
        VerseHeroImage(R.drawable.hero_night_3, 0.3f)
    )

    fun forMoment(moment: String, day: LocalDate): VerseHeroImage {
        val images = when (moment) {
            "Morning" -> morning
            "Afternoon" -> afternoon
            else -> night
        }
        return images[Math.floorMod(day.toEpochDay(), images.size.toLong()).toInt()]
    }
}

private val ScrimColor = Color(0xFF11172C)
private val HeroText = Color.White
private val HeroAccent = Color(0xFFF4E7C3)
private const val LargeVerseLength = 150
private const val MediumVerseLength = 400
private val EaseOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Full-card photo that fades in while easing from a slight zoom. The card clips it to its shape. */
@Composable
internal fun BoxScope.VerseHeroBackdrop(hero: VerseHeroImage, title: String) {
    val image = hero.image
    val reducedMotion = LocalReduceMotion.current
    val imageProgress = remember(image, title) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(image, title, reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        imageProgress.animateTo(1f, tween(1000, easing = EaseOut))
    }
    Image(
        painterResource(image),
        contentDescription = null,
        Modifier.matchParentSize().graphicsLayer {
            alpha = imageProgress.value
            val zoom = 1.08f - 0.08f * imageProgress.value
            scaleX = zoom
            scaleY = zoom
        },
        alignment = BiasAlignment(0f, hero.focusY),
        contentScale = ContentScale.Crop
    )
}

/** Daily verse set in large text over the card photo. The scrim and text fade up after the photo. */
@Composable
internal fun VerseHero(hero: VerseHeroImage, title: String, verses: List<Verse>?) {
    val image = hero.image
    val reducedMotion = LocalReduceMotion.current
    val textProgress = remember(image, title) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(image, title, reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        delay(350)
        textProgress.animateTo(1f, tween(900, easing = EaseOut))
    }
    Box(Modifier.fillMaxWidth().heightIn(min = 300.dp)) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = textProgress.value }.background(ScrimColor.copy(alpha = hero.scrimAlpha)))
        Column(
            Modifier.fillMaxWidth().padding(FlourishTokens.Spacing.Medium).align(Alignment.BottomStart).graphicsLayer {
                alpha = textProgress.value
                translationY = (1f - textProgress.value) * 24.dp.toPx()
            },
            verticalArrangement = Arrangement.spacedBy(FlourishTokens.Spacing.Small)
        ) {
            Text(title, Modifier.semantics { heading() }, color = HeroAccent, style = MaterialTheme.typography.labelLarge)
            val text = verses?.takeIf { it.isNotEmpty() }?.joinToString(" ") { it.text }
            when {
                verses == null -> Text("Opening Scripture…", color = HeroText, style = MaterialTheme.typography.bodyLarge)
                text == null -> Text("This passage could not be found.", color = HeroText, style = MaterialTheme.typography.bodyLarge)
                else -> {
                    val (size, lineHeight) = when {
                        text.length <= LargeVerseLength -> 28 to 34
                        text.length <= MediumVerseLength -> 20 to 26
                        else -> 16 to 22
                    }
                    Text(
                        text,
                        color = HeroText,
                        style = TextStyle(fontWeight = FontWeight.Normal, fontSize = size.sp, lineHeight = lineHeight.sp)
                    )
                    Text(passageReference(verses), color = HeroAccent, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

