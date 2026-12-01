package com.auravex.camera.ui.theme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val AuravexColors = darkColorScheme(
    primary = Color(0xFFD5B77A), onPrimary = Color(0xFF17140F),
    secondary = Color(0xFF9DB7B2), background = Color(0xFF090C10),
    surface = Color(0xFF12171D), surfaceVariant = Color(0xFF202831),
    onBackground = Color(0xFFF2F0EA), onSurface = Color(0xFFF2F0EA)
)
@Composable
fun AuravexTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AuravexColors, content = content)
}
