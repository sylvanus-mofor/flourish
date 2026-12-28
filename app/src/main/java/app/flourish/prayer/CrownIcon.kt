package app.flourish.prayer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

// Material Icons has no crown, so this marks features that need Flourish Supporter.
internal val CrownIcon: ImageVector by lazy {
    ImageVector.Builder("Crown", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(3f, 7f)
            lineTo(8f, 11.5f)
            lineTo(12f, 5f)
            lineTo(16f, 11.5f)
            lineTo(21f, 7f)
            lineTo(19f, 17f)
            lineTo(5f, 17f)
            close()
            moveTo(5f, 18.5f)
            horizontalLineTo(19f)
            verticalLineTo(20f)
            horizontalLineTo(5f)
            close()
        }
    }.build()
}
