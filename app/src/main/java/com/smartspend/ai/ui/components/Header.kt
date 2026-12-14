package com.smartspend.ai.ui.components

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Big day-name title with the date and a greeting under it; avatar opens Account. */
@Composable
fun Header(
    userName: String?,
    onOpenAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    val today = remember { LocalDate.now() }
    val dayName = tr(today.dayOfWeek.name.lowercase().replaceFirstChar { it.titlecase(Locale.ROOT) })
    val date = today.format(DateTimeFormatter.ofPattern("d MMMM", Locale("en", "IN")))
    val first = userName?.trim()?.split(" ")?.firstOrNull()?.takeIf { it.isNotBlank() }
    Row(
        modifier = modifier
            .statusBarsPadding()
            .padding(start = 22.dp, end = 20.dp, top = 14.dp, bottom = 10.dp)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(dayName, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.onBackground)
            Text(
                if (first != null) tr("%1\$s · Hi, %2\$s", date, first) else date,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val initial = (first ?: "S").first().uppercaseChar().toString()
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color(0xFFE8A88A))
                .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                .clickable(onClickLabel = tr("Account"), role = Role.Button, onClick = onOpenAccount),
            contentAlignment = Alignment.Center
        ) {
            Text(initial, color = Color(0xFF3A1A0C), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        }
    }
}
