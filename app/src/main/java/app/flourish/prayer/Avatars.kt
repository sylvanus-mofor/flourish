package app.flourish.prayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

internal data class AvatarPerson(val name: String, val photo: String = "")

private const val MAX_PHOTO_BYTES = 2_000_000
private const val PHOTO_TARGET_PX = 128
private const val UPLOAD_PX = 96
private const val UPLOAD_MAX_BYTES = 6_000
private const val CROP_SOURCE_PX = 1024
internal const val INLINE_PHOTO_PREFIX = "data:image/jpeg;base64,"

/** Decodes a picked photo at a working size for the cropper, upright according to its EXIF orientation. */
internal suspend fun loadAvatarSource(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= CROP_SOURCE_PX) sample *= 2
    val decoded = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: error("That photo could not be read.")
    val degrees = resolver.openInputStream(uri)?.use {
        when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } ?: 0f
    if (degrees == 0f) decoded
    else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(degrees) }, true)
}

/** Encodes the chosen square as a tiny JPEG data URL, small enough to store with the profile at no extra cost. */
internal suspend fun encodeAvatar(source: Bitmap, x: Int, y: Int, side: Int): String = withContext(Dispatchers.Default) {
    val square = Bitmap.createBitmap(source, x, y, side, side)
    val scaled = Bitmap.createScaledBitmap(square, UPLOAD_PX, UPLOAD_PX, true)
    for (quality in 80 downTo 30 step 10) {
        val out = java.io.ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (out.size() <= UPLOAD_MAX_BYTES) {
            return@withContext INLINE_PHOTO_PREFIX + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
    }
    error("That photo is too detailed. Try another.")
}

private object AvatarImages {
    private val cache = LruCache<String, ImageBitmap>(48)
    private val failed = java.util.Collections.synchronizedSet(HashSet<String>())

    fun cached(url: String): ImageBitmap? = cache.get(url)

    private fun download(url: String): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 8_000
            val out = java.io.ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8_192)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    check(out.size() <= MAX_PHOTO_BYTES) { "Profile photo is too large." }
                }
            }
            return out.toByteArray()
        } finally {
            connection.disconnect()
        }
    }

    suspend fun load(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
        if (url in failed) return@withContext null
        try {
            val bytes = when {
                url.startsWith(INLINE_PHOTO_PREFIX) -> Base64.decode(url.substring(INLINE_PHOTO_PREFIX.length), Base64.DEFAULT)
                url.startsWith("https://") -> download(url)
                else -> return@withContext null
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= PHOTO_TARGET_PX) sample *= 2
            val decoded = BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: error("Profile photo could not be decoded.")
            decoded.asImageBitmap().also { cache.put(url, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed += url
            null
        }
    }
}

@Composable
private fun rememberAvatarImage(url: String): ImageBitmap? {
    if (url.isBlank()) return null
    // Keyed by url so a changed photo is never shown as the previous image.
    val image = remember(url) { mutableStateOf(AvatarImages.cached(url)) }
    LaunchedEffect(url) { if (image.value == null) image.value = AvatarImages.load(url) }
    return image.value
}

private fun initialsOf(name: String, single: Boolean): String {
    val parts = name.trim().split(Regex("\\s+")).map { it.firstOrNull { c -> c.isLetter() } }.filterNotNull()
    val letters = when {
        parts.isEmpty() -> "?"
        parts.size == 1 || single -> parts.first().toString()
        else -> "${parts.first()}${parts.last()}"
    }
    return letters.uppercase(Locale.getDefault())
}

// Same name, same colors on every screen. Only indigo and gold ramp steps are used.
private fun avatarColors(name: String, dark: Boolean): Pair<Color, Color> {
    val bucket = Math.floorMod(name.trim().lowercase(Locale.ROOT).hashCode(), 6)
    return if (dark) {
        when (bucket) {
            0 -> Color(0xFF2A3664) to Color(0xFFD8DEF0)
            1 -> Color(0xFF423113) to Color(0xFFF4E7C3)
            2 -> Color(0xFF3B4A8A) to Color(0xFFF1F3F9)
            3 -> Color(0xFF624719) to Color(0xFFFCF8EE)
            4 -> Color(0xFF222C52) to Color(0xFFA5B3DB)
            else -> Color(0xFF845F1F) to Color(0xFFFCF8EE)
        }
    } else {
        when (bucket) {
            0 -> Color(0xFFD8DEF0) to Color(0xFF222C52)
            1 -> Color(0xFFF4E7C3) to Color(0xFF423113)
            2 -> Color(0xFF3B4A8A) to Color.White
            3 -> Color(0xFF845F1F) to Color.White
            4 -> Color(0xFFA5B3DB) to Color(0xFF11172C)
            else -> Color(0xFFECD699) to Color(0xFF423113)
        }
    }
}

@Composable
internal fun PrayerAvatar(name: String, photo: String = "", size: Dp = FlourishTokens.IconSize.Large) {
    val image = rememberAvatarImage(photo)
    val shape = Modifier.size(size).clip(CircleShape)
    if (image != null) {
        Image(image, contentDescription = null, modifier = shape, contentScale = ContentScale.Crop)
        return
    }
    val (background, foreground) = avatarColors(name, LocalFlourishPalette.current == FlourishPalette.Dark)
    Box(shape.background(background), contentAlignment = Alignment.Center) {
        Text(initialsOf(name, single = size < 28.dp), color = foreground, style = MaterialTheme.typography.labelMedium)
    }
}

/** Overlapping avatars (about 35%), at most four, then a "+X" badge. Fewer avatars show as the width narrows. */
@Composable
internal fun AvatarStack(people: List<AvatarPerson>, total: Int, modifier: Modifier = Modifier) {
    val size = FlourishTokens.IconSize.Large
    val step = size * 0.65f
    val everyone = maxOf(total, people.size)
    val ring = FlourishTokens.SurfaceGroup
    BoxWithConstraints(modifier) {
        fun width(items: Int) = if (items == 0) 0.dp else size + step * (items - 1)
        fun items(visible: Int) = visible + if (everyone > visible) 1 else 0
        var visible = people.size.coerceAtMost(4)
        while (visible > 0 && width(items(visible)) > maxWidth) visible--
        val hidden = everyone - visible
        val names = people.take(visible).joinToString(", ") { it.name }
        Box(
            Modifier.width(width(items(visible))).height(size).clearAndSetSemantics {
                contentDescription = if (hidden > 0) "$names and $hidden more prayed" else "$names prayed"
            }
        ) {
            people.take(visible).forEachIndexed { index, person ->
                Box(Modifier.offset(x = step * index).border(2.dp, ring, CircleShape)) {
                    PrayerAvatar(person.name, person.photo)
                }
            }
            if (hidden > 0) {
                Box(
                    Modifier.offset(x = step * visible).size(size).clip(CircleShape)
                        .border(2.dp, ring, CircleShape).background(FlourishTokens.PrimaryTint),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "+${hidden.coerceAtMost(99)}",
                        color = FlourishTokens.Primary,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}
