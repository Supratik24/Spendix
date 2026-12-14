package com.smartspend.ai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val avatarPairs = listOf(
    Color(0xFF7C8CF0) to Color(0xFF4F5BD5),
    Color(0xFFF2A86B) to Color(0xFFD9733A),
    Color(0xFF5FC4A0) to Color(0xFF2E9475),
    Color(0xFFE184B5) to Color(0xFFB8508A),
    Color(0xFF6FA6DE) to Color(0xFF3B73B0),
    Color(0xFFD9B45E) to Color(0xFFA8832B),
    Color(0xFFA48BE8) to Color(0xFF7056C2),
)

/** A person's colour stays the same everywhere, worked out from their name. */
fun personColor(name: String): Color = avatarPairs[colorIndex(name)].second

private fun colorIndex(name: String) =
    (name.trim().lowercase().replace(Regex("\\s+"), " ").hashCode() and 0x7fffffff) % avatarPairs.size

fun initialsOf(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() && it[0].isLetterOrDigit() }
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(1).uppercase()
        else -> (words.first().take(1) + words.last().take(1)).uppercase()
    }
}

/** Round gradient avatar with initials; `ring` draws a gap around it so stacked avatars separate. */
@Composable
fun PersonAvatar(name: String, size: Dp, modifier: Modifier = Modifier, ring: Color? = null) {
    val (a, b) = avatarPairs[colorIndex(name)]
    Box(
        modifier = modifier.size(size).clip(CircleShape)
            .then(if (ring != null) Modifier.background(ring).padding(2.dp).clip(CircleShape) else Modifier)
            .background(Brush.linearGradient(listOf(a, b))),
        contentAlignment = Alignment.Center
    ) {
        Text(initialsOf(name), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.38f).sp)
    }
}
