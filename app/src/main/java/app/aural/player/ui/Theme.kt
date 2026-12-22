package app.aural.player.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Scheme = darkColorScheme(
    primary = Color(0xFFBE4041),
    onPrimary = Color.White,
    background = Color(0xFF1F1F23),
    surface = Color(0xFF2A2A30),
    onBackground = Color(0xFFF2F2F4),
    onSurface = Color(0xFFF2F2F4)
)

@Composable
fun AuralTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
