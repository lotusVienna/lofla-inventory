package at.noodlefun.checklist.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Markenrot (#AA0D0C) stammt aus dem Logo; uebrige Farben sind abgestimmt darauf.
private val Colors = lightColorScheme(
    primary = Color(0xFFAA0D0C),
    onPrimary = Color.White,
    secondary = Color(0xFF5D4037),
    background = Color(0xFFFFFBF7),
    surface = Color(0xFFFFFBF7),
    surfaceVariant = Color(0xFFF3E9E4),
)

@Composable
fun NoodleFunTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
