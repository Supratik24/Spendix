package com.smartspend.ai.ui.components

import com.smartspend.ai.ui.theme.animatedPaise
import com.smartspend.ai.ui.theme.animatedFraction

import com.smartspend.ai.ui.theme.appear
import com.smartspend.ai.ui.theme.pressScale

import com.smartspend.ai.i18n.tr

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartspend.ai.ui.theme.cardGlow
import com.smartspend.ai.ui.theme.glassBorder
import com.smartspend.ai.ui.theme.isAppDark

/** Hero card: what's left this month, a bar of how much of the income is spent, and in/out totals. */
@Composable
fun BalanceCard(
    balancePaise: Long,
    spentPaise: Long,
    earnedPaise: Long,
    monthLabel: String,
    modifier: Modifier = Modifier,
    cardSpentPaise: Long = 0L,
    showCardSummary: Boolean = false
) {
    val dark = isAppDark()
    val positive = balancePaise >= 0
    val glow = when {
        positive && dark -> Color(0xFF3FB27F)
        positive -> Color(0xFFB8E6CC)
        dark -> Color(0xFFC2485A)
        else -> Color(0xFFF6C6CE)
    }
    val fraction = if (earnedPaise > 0) (spentPaise.toFloat() / earnedPaise).coerceIn(0f, 1f) else if (spentPaise > 0) 1f else 0f
    val bar by animateFloatAsState(fraction, tween(700), label = "balanceBar")
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Card(
        border = glassBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(28.dp),
        modifier = modifier.appear().fillMaxWidth()
    ) {
        Column(Modifier.cardGlow(glow, if (dark) 0.8f else 0.9f).padding(horizontal = 22.dp, vertical = 20.dp)) {
            Text(
                text = tr("%1\$s · left", monthLabel).uppercase(),
                color = muted,
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 1.2.sp
            )
            run {
                // Counts up when the app opens and rolls when the balance changes
                val target = animatedPaise(balancePaise, 1100)
                Text(
                    text = (if (target < 0) "−₹" else "₹") + formatMoney(kotlin.math.abs(target)),
                    color = ink,
                    fontSize = 38.sp,
                    lineHeight = 44.sp,
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier.padding(top = 18.dp, bottom = 12.dp)
                )
            }
            // Spent share of income
            Box(
                Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                    .background(if (dark) Color.White.copy(alpha = 0.20f) else Color.Black.copy(alpha = 0.10f))
            ) {
                Box(
                    Modifier.fillMaxWidth(bar).fillMaxHeight().clip(CircleShape)
                        .background(if (fraction >= 0.9f) MaterialTheme.colorScheme.error else if (dark) Color(0xFFE4E4E7) else Color(0xFF27272A))
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("%1\$s going out", "₹" + formatMoney(spentPaise)), style = MaterialTheme.typography.bodyMedium, color = muted)
                    Text(tr("%1\$s coming in", "₹" + formatMoney(earnedPaise)), style = MaterialTheme.typography.bodyMedium, color = muted)
                    if (showCardSummary && cardSpentPaise > 0L) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = tr("💳 Card spend: ₹%1\$s (not in expenses)", formatMoney(cardSpentPaise)),
                            style = MaterialTheme.typography.bodySmall,
                            color = muted
                        )
                    }
                }
                if (earnedPaise > 0) {
                    Text(
                        tr("%1\$s%% spent", (fraction * 100).toInt()),
                        style = MaterialTheme.typography.labelMedium,
                        color = ink,
                        modifier = Modifier.clip(CircleShape)
                            .background(if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}
