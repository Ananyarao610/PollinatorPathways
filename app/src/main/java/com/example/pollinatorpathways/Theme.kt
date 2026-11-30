package com.example.pollinatorpathways

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Field-notebook palette: cream paper, blush pink, honey yellow, leaf green, deep rose accents. */
object Bee {
    val Cream = Color(0xFFFFF6E8)
    val Paper = Color(0xFFFFFBF4)
    val Blush = Color(0xFFFFE9F0)
    val Rose = Color(0xFFE66C8C)
    val DeepRose = Color(0xFFB03A5E)
    val Honey = Color(0xFFFFD75E)
    val Brown = Color(0xFF552D36)
    val Leaf = Color(0xFF6F9A5B)
    val Sand = Color(0xFFF1E1C4)

    val TierColours = listOf(Color(0xFFE9D7B6), Color(0xFFF4A6C1), Color(0xFFD6457A))
    val TierEmoji = listOf("🏜️", "🍯", "🌸")

    /** Map shading: sand (no flowers) -> pink -> deep rose (flower buffet). */
    fun scoreColour(s: Float): Color {
        val stops = listOf(0f to Color(0xFFF3E6CC), 0.15f to Color(0xFFF9CFDD), 0.4f to Color(0xFFEE7FA5), 0.8f to Color(0xFFB03A5E))
        val x = s.coerceIn(0f, 0.8f)
        for (i in 1 until stops.size) {
            if (x <= stops[i].first) {
                val (a, ca) = stops[i - 1]; val (b, cb) = stops[i]
                return lerp(ca, cb, (x - a) / (b - a))
            }
        }
        return stops.last().second
    }
}

@Composable
fun PollinatorTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Bee.Rose, onPrimary = Color.White,
            secondary = Bee.Honey, onSecondary = Bee.Brown,
            background = Bee.Cream, surface = Bee.Paper, surfaceVariant = Bee.Blush,
            onSurface = Bee.Brown, onBackground = Bee.Brown
        ),
        content = content
    )
}
