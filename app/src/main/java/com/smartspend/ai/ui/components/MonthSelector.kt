package com.smartspend.ai.ui.components

import com.smartspend.ai.i18n.tr

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun MonthSelector(
    selectedMonth: YearMonth?,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onCurrentMonth: () -> Unit,
    onAllTime: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentCycle = com.smartspend.ai.domain.BillingCycle.current()
    val isAllTime = selectedMonth == null
    val isCurrent = selectedMonth == currentCycle
    val formattedMonth = if (selectedMonth == null) {
        tr("All Time")
    } else {
        com.smartspend.ai.domain.BillingCycle.label(selectedMonth)
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        border = com.smartspend.ai.ui.theme.glassBorder(),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Previous Button
            IconButton(
                onClick = onPreviousMonth,
                enabled = !isAllTime
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = tr("Previous Month")
                )
            }

            // Month Center Label (tap to jump back to current cycle when viewing past/all-time)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = !isCurrent) { onCurrentMonth() }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                AnimatedContent(
                    targetState = formattedMonth,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "MonthLabelAnimation"
                ) { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Next Button
                IconButton(
                    onClick = onNextMonth,
                    enabled = selectedMonth != null && selectedMonth < currentCycle
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = tr("Next Month")
                    )
                }

                // All Time toggle
                IconButton(
                    onClick = { if (isAllTime) onCurrentMonth() else onAllTime() }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AllInclusive,
                        contentDescription = tr("All Time"),
                        tint = if (isAllTime) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}
