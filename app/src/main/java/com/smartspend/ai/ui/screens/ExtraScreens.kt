package com.smartspend.ai.ui.screens

import com.smartspend.ai.ui.theme.animatedPaise
import com.smartspend.ai.ui.theme.animatedFraction

import com.smartspend.ai.ui.theme.appear
import com.smartspend.ai.ui.theme.pressScale

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.isSpend
import com.smartspend.ai.domain.*
import com.smartspend.ai.i18n.tr
import com.smartspend.ai.ui.components.TransactionRow
import com.smartspend.ai.ui.components.formatMoney
import com.smartspend.ai.ui.components.formatShortDate
import com.smartspend.ai.ui.components.getCategoryIcon
import com.smartspend.ai.ui.components.label
import com.smartspend.ai.ui.model.Badge
import com.smartspend.ai.ui.model.Page
import com.smartspend.ai.ui.model.PageEntry
import com.smartspend.ai.ui.model.SpendUiState
import com.smartspend.ai.ui.theme.cardGlow
import com.smartspend.ai.ui.theme.getCategoryColor
import com.smartspend.ai.ui.theme.glassBorder
import com.smartspend.ai.ui.theme.isAppDark
import com.smartspend.ai.ui.viewmodel.SpendViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private fun rupees(paise: Long) = (if (paise < 0) "−₹" else "₹") + formatMoney(kotlin.math.abs(paise))

// ─── Shared pieces ──────────────────────────────────────────────────────────

@Composable
fun GlassCard(modifier: Modifier = Modifier, glow: Color? = null, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    val inner: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.fillMaxWidth().then(if (glow != null) Modifier.cardGlow(glow, if (isAppDark()) 0.6f else 0.8f) else Modifier).padding(18.dp), content = content)
    }
    if (onClick != null) Card(onClick = onClick, border = glassBorder(), colors = colors, shape = RoundedCornerShape(24.dp), modifier = modifier.appear().pressScale().fillMaxWidth(), content = inner)
    else Card(border = glassBorder(), colors = colors, shape = RoundedCornerShape(24.dp), modifier = modifier.appear().fillMaxWidth(), content = inner)
}

@Composable
fun SmallLabel(text: String, modifier: Modifier = Modifier) = Text(
    text.uppercase(), modifier = modifier, style = MaterialTheme.typography.labelSmall,
    letterSpacing = 1.2.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageScaffold(title: String, subtitle: String? = null, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    BackHandler(onBack = onBack)
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = {
                    Column {
                        Text(title, fontWeight = FontWeight.Normal, fontSize = 24.sp, modifier = Modifier.semantics { heading() })
                        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr("Back")) } }
            )
        }
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

/** Simple bar chart. Each bar is (label, value); the tallest is full height. */
@Composable
private fun MiniBars(values: List<Pair<String, Long>>, highlight: Int? = null, description: String) {
    val max = (values.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
    val barColor = MaterialTheme.colorScheme.primary
    val grow = com.smartspend.ai.ui.theme.animatedFraction(1f, 1100)
    Row(
        Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom
    ) {
        values.forEachIndexed { i, (label, v) ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                val t = ((grow * (values.size + 4) - i) / 4f).coerceIn(0f, 1f)
                val f = (v.toFloat() / max).coerceIn(0f, 1f) * (1f - (1f - t) * (1f - t) * (1f - t))
                Box(
                    Modifier.fillMaxWidth().fillMaxHeight(0.82f * f + 0.01f)
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(if (highlight == null || highlight == i) barColor else barColor.copy(alpha = 0.35f))
                )
                Spacer(Modifier.height(4.dp))
                Text(label, fontSize = 9.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp)) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis)
    }
}

// ─── Page host ──────────────────────────────────────────────────────────────

@Composable
fun PageHost(entry: PageEntry, state: SpendUiState, viewModel: SpendViewModel) {
    val back = { viewModel.closePage() }
    val openTxn = { t: Transaction -> viewModel.selectTransaction(t) }
    when (val p = entry.page) {
        Page.Subscriptions -> SubscriptionsPage(state, back, onMerchant = { viewModel.openPage(Page.Merchant(it)) })
        Page.YearReview -> YearReviewPage(state, back, onMerchant = { viewModel.openPage(Page.Merchant(it)) }, onTransaction = openTxn)
        Page.Tax -> TaxPage(state, back, onTransaction = openTxn)
        Page.Challenges -> ChallengesPage(state, viewModel, back)
        is Page.Merchant -> MerchantPage(p.name, state, back, onTransaction = openTxn)
    }
}

// ─── Tools row (Analytics tab) ──────────────────────────────────────────────

@Composable
fun ToolsGrid(onOpen: (Page) -> Unit) {
    val tools = listOf(
        Triple(Page.Subscriptions, Icons.Rounded.Autorenew, tr("Subscriptions")),
        Triple(Page.YearReview, Icons.Rounded.AutoAwesome, tr("Year in review")),
        Triple(Page.Tax, Icons.Rounded.AccountBalance, tr("Tax helper")),
        Triple(Page.Challenges, Icons.Rounded.EmojiEvents, tr("Challenges")),
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tools.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (page, icon, label) -> ToolTile(icon, label, Modifier.weight(1f)) { onOpen(page) } }
            }
        }
    }
}

@Composable
private fun ToolTile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick, border = glassBorder(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = modifier.appear().pressScale()
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ─── 11. Safe to spend today (dashboard) ────────────────────────────────────

@Composable
fun SafeToSpendCard(state: SpendUiState, onOpenChallenges: () -> Unit, onSetBudget: () -> Unit) {
    val today = remember { LocalDate.now() }
    val safe = remember(state.transactions, state.overallBudgetPaise, state.cycleStartDay) {
        SafeToSpendCalc.compute(state.transactions, state.overallBudgetPaise, today)
    }
    val streak = remember(state.transactions, safe?.dailyPaise) {
        safe?.dailyPaise?.takeIf { it > 0 }?.let { Streaks.underLimit(state.transactions, it, today) }
    }
    if (safe == null) {
        if (state.transactions.isEmpty()) return
        GlassCard(onClick = onSetBudget) {
            SmallLabel(tr("Safe to spend today"))
            Spacer(Modifier.height(6.dp))
            Text(tr("Set a monthly budget to see how much you can spend each day."), style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    val over = safe.leftTodayPaise < 0
    val glow = if (over) Color(0xFFE5484D) else if (isAppDark()) Color(0xFF5B7BD5) else Color(0xFFC9D6F7)
    GlassCard(glow = glow, onClick = onOpenChallenges) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SmallLabel(tr("Safe to spend today"), Modifier.weight(1f))
            if (streak != null && streak.current >= 2) {
                Text(
                    tr("🔥 %1\$s days", streak.current), style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 10.dp, vertical = 4.dp)
                        .semantics { contentDescription = tr("%1\$s days in a row within your daily amount", streak.current) }
                )
            }
        }
        Text(
            rupees(animatedPaise(safe.leftTodayPaise)),
            fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Normal,
            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
        )
        Text(
            when {
                over -> tr("Over today's share by %1\$s. Tomorrow's amount will be a bit lower.", rupees(-safe.leftTodayPaise))
                safe.upcomingPaise > 0 -> tr("%1\$s a day for %2\$s days, after %3\$s of repeating payments still due", rupees(safe.dailyPaise), safe.daysLeft, rupees(safe.upcomingPaise))
                else -> tr("%1\$s a day for the %2\$s days left in this month", rupees(safe.dailyPaise), safe.daysLeft)
            },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (safe.basis == SafeBasis.INCOME) {
            Text(tr("Based on your income, keeping 20% aside. Set a budget in Plan to use that instead."), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** Shows how the search box was understood, e.g. "Food · over ₹500 · Last month". */
@Composable
fun SmartSearchSummary(filter: SmartFilter) {
    val parts = buildList {
        filter.type?.let { add(if (it == com.smartspend.ai.data.TransactionType.CREDIT) tr("Money in") else tr("Money out")) }
        filter.category?.let { add(it.label()) }
        filter.merchant?.let { add("“$it”") }
        if (filter.minPaise != null && filter.maxPaise != null) add(tr("%1\$s–%2\$s", rupees(filter.minPaise), rupees(filter.maxPaise)))
        else {
            filter.minPaise?.let { add(tr("over %1\$s", rupees(it))) }
            filter.maxPaise?.let { add(tr("under %1\$s", rupees(it))) }
        }
        filter.periodLabel?.let { add(it) }
        if (filter.leftoverText.isNotBlank()) add("“${filter.leftoverText}”")
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(tr("Showing: %1\$s", parts.joinToString(" · ")), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun SampleDataBanner(onRemove: () -> Unit) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🧪", fontSize = 20.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(tr("You're looking at sample data"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(tr("Remove it once you've had a look, then import your own SMS."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onRemove) { Text(tr("Remove")) }
        }
    }
}

@Composable
fun TrySampleDataButton(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(tr("Explore with sample data"))
    }
}

/** Grey placeholder blocks with a moving sheen, shown while data loads. */
@Composable
fun ShimmerList(rows: Int = 5) {
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(-400f, 1200f, infiniteRepeatable(tween(1100), RepeatMode.Restart), label = "shimmerX")
    val base = if (isAppDark()) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
    val shine = if (isAppDark()) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.9f)
    val brush = Brush.linearGradient(listOf(base, shine, base), start = androidx.compose.ui.geometry.Offset(x, 0f), end = androidx.compose.ui.geometry.Offset(x + 400f, 200f))
    Column(Modifier.semantics { contentDescription = tr("Loading") }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(28.dp)).background(brush))
        repeat(rows) { Box(Modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(20.dp)).background(brush)) }
    }
}

// ─── 10. Subscriptions ──────────────────────────────────────────────────────

@Composable
private fun SubscriptionsPage(state: SpendUiState, onBack: () -> Unit, onMerchant: (String) -> Unit) {
    val now = remember { System.currentTimeMillis() }
    val subs = remember(state.transactions) { Subscriptions.list(state.transactions, now) }
    val monthly = subs.sumOf { it.monthlyPaise }
    val yearly = subs.sumOf { it.yearlyPaise }
    PageScaffold(tr("Subscriptions"), tr("Repeating payments found in your history"), onBack) {
        item {
            GlassCard(glow = Color(0xFFD946EF)) {
                SmallLabel(tr("Every month"))
                Text(rupees(monthly), fontSize = 34.sp, modifier = Modifier.padding(vertical = 6.dp))
                Text(tr("That's %1\$s a year across %2\$s payments", rupees(yearly), subs.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val rises = subs.count { it.priceRise }
                if (rises > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(tr("⚠️ %1\$s went up in price recently", rises), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (subs.isEmpty()) item {
            Text(tr("No repeating payments yet. Once the same merchant charges you at regular times (like Netflix every month) it shows up here."),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(subs, key = { it.payment.merchant }) { s -> SubscriptionRow(s, now) { onMerchant(s.payment.merchant) } }
        if (subs.isNotEmpty()) item {
            Text(tr("Not using one? Cancel it in that app or with your bank. Spendix only reads your messages, it can't cancel anything."),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SubscriptionRow(s: SubscriptionInfo, now: Long, onClick: () -> Unit) {
    val r = s.payment
    GlassCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(getCategoryColor(r.category).copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(getCategoryIcon(r.category), contentDescription = null, tint = getCategoryColor(r.category), modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.merchant, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val days = Math.floorDiv(r.nextExpectedAt - now, 86_400_000L).toInt()
                Text(
                    tr("%1\$s · next %2\$s", r.frequencyLabel, if (days <= 0) tr("today") else formatShortDate(r.nextExpectedAt)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(rupees(s.lastAmountPaise), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(tr("%1\$s/yr", rupees(s.yearlyPaise)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (s.priceRise && s.previousAmountPaise != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                tr("Price went up from %1\$s to %2\$s", rupees(s.previousAmountPaise), rupees(s.lastAmountPaise)),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

// ─── 7. Year in review ──────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YearReviewPage(state: SpendUiState, onBack: () -> Unit, onMerchant: (String) -> Unit, onTransaction: (Transaction) -> Unit) {
    val today = remember { LocalDate.now() }
    val years = remember(state.transactions) { YearReviewBuilder.years(state.transactions).ifEmpty { listOf(today.year) } }
    var year by remember { mutableIntStateOf(years.first()) }
    val r = remember(state.transactions, year) { YearReviewBuilder.build(state.transactions, year, today) }
    PageScaffold(tr("Your %1\$s", year), tr("Year in review"), onBack) {
        if (years.size > 1) item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                years.forEach { y -> FilterChip(selected = y == year, onClick = { year = y }, label = { Text(y.toString()) }) }
            }
        }
        item {
            GlassCard(glow = if (r.savedPaise >= 0) Color(0xFF3FB27F) else Color(0xFFC2485A)) {
                SmallLabel(tr("Spent in %1\$s", year))
                Text(rupees(animatedPaise(r.spentPaise, 1200)), fontSize = 38.sp, lineHeight = 44.sp, modifier = Modifier.padding(vertical = 6.dp))
                Text(
                    if (r.savedPaise >= 0) tr("You earned %1\$s and kept %2\$s of it", rupees(r.earnedPaise), rupees(r.savedPaise))
                    else tr("You earned %1\$s and spent %2\$s more than that", rupees(r.earnedPaise), rupees(-r.savedPaise)),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(tr("Transactions"), r.transactionCount.toString(), Modifier.weight(1f))
                StatTile(tr("No-spend days"), tr("%1\$s of %2\$s", r.noSpendDays, r.daysCounted), Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(tr("Biggest month"), r.biggestMonth?.first?.month?.getDisplayName(TextStyle.SHORT, Locale.getDefault()) ?: "–", Modifier.weight(1f))
                StatTile(tr("Busiest day"), r.busiestWeekday?.let { tr(it.name.lowercase().replaceFirstChar { c -> c.titlecase() }) } ?: "–", Modifier.weight(1f))
            }
        }
        item {
            GlassCard {
                SmallLabel(tr("Month by month"))
                Spacer(Modifier.height(10.dp))
                val bars = r.byMonth.map { (m, v) -> m.month.getDisplayName(TextStyle.NARROW, Locale.getDefault()) to v }
                val peak = r.byMonth.indexOfFirst { it == r.biggestMonth }.takeIf { it >= 0 }
                MiniBars(bars, peak, tr("Spending by month in %1\$s. Highest: %2\$s", year,
                    r.biggestMonth?.let { "${it.first.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${rupees(it.second)}" } ?: "–"))
            }
        }
        if (r.topCategories.isNotEmpty()) item {
            GlassCard {
                SmallLabel(tr("Where it went"))
                Spacer(Modifier.height(8.dp))
                val max = r.topCategories.first().second.coerceAtLeast(1)
                r.topCategories.forEach { (c, v) ->
                    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(getCategoryIcon(c), contentDescription = null, tint = getCategoryColor(c), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Row { Text(c.label(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f)); Text(rupees(v), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
                            Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                Box(Modifier.fillMaxWidth(v.toFloat() / max).fillMaxHeight().clip(CircleShape).background(getCategoryColor(c)))
                            }
                        }
                    }
                }
            }
        }
        if (r.topMerchants.isNotEmpty()) item {
            GlassCard {
                SmallLabel(tr("Top places"))
                Spacer(Modifier.height(4.dp))
                r.topMerchants.forEachIndexed { i, (name, total, visits) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { onMerchant(name) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${i + 1}", modifier = Modifier.width(22.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(tr("%1\$s visits", visits), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(rupees(total), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        r.biggest?.let { b ->
            item { SmallLabel(tr("Biggest single spend")) }
            item { TransactionRow(transaction = b, onClick = { onTransaction(b) }) }
        }
    }
}

// ─── 8. Tax helper ──────────────────────────────────────────────────────────

@Composable
private fun TaxPage(state: SpendUiState, onBack: () -> Unit, onTransaction: (Transaction) -> Unit) {
    val today = remember { LocalDate.now() }
    val s = remember(state.transactions) { TaxHelper.summarize(state.transactions, today) }
    PageScaffold(tr("Tax helper"), s.label, onBack) {
        item {
            Text(
                tr("Payments that can lower your income tax under the old regime, found in this financial year. Check the totals with your Form 16 or CA before filing."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TaxSection.entries.forEach { section ->
            val list = s.items.filter { it.section == section }
            val total = s.total(section)
            item(key = section.name) {
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Section %1\$s", section.code), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(tr(section.title), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(rupees(total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    section.limitPaise?.let { limit ->
                        val f = (total.toFloat() / limit).coerceIn(0f, 1f)
                        Spacer(Modifier.height(10.dp))
                        val animFill4 = animatedFraction((f).toFloat())
                        LinearProgressIndicator(progress = { animFill4 }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (total >= limit) tr("Limit of %1\$s reached", rupees(limit))
                            else tr("%1\$s more can still be claimed (limit %2\$s)", rupees(limit - total), rupees(limit)),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (list.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        list.take(8).forEach { item ->
                            val t = item.transaction
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { onTransaction(t) }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(t.merchant ?: t.category.label(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(formatShortDate(t.occurredAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(10.dp))
                                Text(rupees(t.amountPaise), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (list.size > 8) Text(tr("and %1\$s more", list.size - 8), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Text(
                tr("Missing something? Open the transaction and add a tag like 80C, 80D or 80G, and it will be counted here."),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ─── 12. Challenges & streaks ───────────────────────────────────────────────

@Composable
private fun ChallengesPage(state: SpendUiState, viewModel: SpendViewModel, onBack: () -> Unit) {
    val today = remember { LocalDate.now() }
    val active by viewModel.challenges.collectAsState()
    val badges by viewModel.badges.collectAsState()
    LaunchedEffect(state.transactions) { viewModel.settleChallenges(state.transactions) }
    val safe = remember(state.transactions, state.overallBudgetPaise) { SafeToSpendCalc.compute(state.transactions, state.overallBudgetPaise, today) }
    val avgDaily = remember(state.transactions) {
        val from = today.minusDays(30)
        val zone = java.time.ZoneId.systemDefault()
        state.transactions.filter { t -> t.isSpend && !java.time.Instant.ofEpochMilli(t.occurredAt).atZone(zone).toLocalDate().isBefore(from) }
            .sumOf { it.ownSharePaise() } / 30
    }
    val dailyLimit = (safe?.dailyPaise?.takeIf { it > 0 } ?: avgDaily).let { ((it / 100 + 49) / 50 * 50) * 100 }.coerceAtLeast(100_00)
    val streak = remember(state.transactions, dailyLimit) { Streaks.underLimit(state.transactions, dailyLimit, today) }
    val noSpend = remember(state.transactions) { Streaks.noSpendDaysThisCycle(state.transactions, today) }
    var pickLimitFor by remember { mutableStateOf<ChallengeType?>(null) }

    PageScaffold(tr("Challenges"), tr("Small goals that add up"), onBack) {
        item {
            // Three matching tiles: same height, label and value each on one line
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(tr("Streak"), tr("🔥 %1\$s days", streak.current), Modifier.weight(1f).fillMaxHeight())
                StatTile(tr("Best"), tr("🏆 %1\$s days", streak.best), Modifier.weight(1f).fillMaxHeight())
                StatTile(tr("No spend"), tr("🌿 %1\$s days", noSpend), Modifier.weight(1f).fillMaxHeight())
            }
        }
        item {
            Text(tr("A streak counts the days in a row you stayed within %1\$s.", rupees(dailyLimit)),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (active.isNotEmpty()) {
            item { SmallLabel(tr("In progress")) }
            items(active, key = { it.type.name }) { c ->
                val p = remember(c, state.transactions) { Challenges.progress(c, state.transactions, today) }
                GlassCard(glow = if (p.state == ChallengeState.LOST) Color(0xFFE5484D) else Color(0xFFF2A65A)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.type.emoji, fontSize = 26.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(challengeTitle(c), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                when (p.state) {
                                    ChallengeState.LOST -> tr("Broken on %1\$s%2\$s", p.brokenOn?.format(DateTimeFormatter.ofPattern("d MMM")) ?: "", p.brokenBy?.merchant?.let { " · $it" } ?: "")
                                    ChallengeState.WON -> tr("Done! 🎉")
                                    ChallengeState.ACTIVE -> tr("Day %1\$s of %2\$s · ends %3\$s", p.daysDone.coerceAtLeast(1), c.days, c.end.format(DateTimeFormatter.ofPattern("d MMM")))
                                },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { viewModel.stopChallenge(c) }) { Text(tr("Stop")) }
                    }
                    Spacer(Modifier.height(8.dp))
                    val animFill5 = animatedFraction((p.daysDone.toFloat() / c.days).toFloat())
                    LinearProgressIndicator(progress = { animFill5 }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
                }
            }
        }
        item { SmallLabel(tr("Start a challenge")) }
        val available = ChallengeType.entries.filter { t -> active.none { it.type == t } }
        items(available, key = { "new_" + it.name }) { type ->
            GlassCard(onClick = {
                when (type) {
                    ChallengeType.DAILY_LIMIT -> pickLimitFor = type
                    ChallengeType.NO_SPEND_WEEKEND -> viewModel.startChallenge(Challenge(type, Challenges.weekendStart(today), 2))
                    else -> viewModel.startChallenge(Challenge(type, today, 7))
                }
            }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(type.emoji, fontSize = 24.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(tr(type.english), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            when (type) {
                                ChallengeType.NO_DELIVERY -> tr("7 days without Swiggy, Zomato and other delivery apps")
                                ChallengeType.NO_SHOPPING -> tr("7 days without Amazon, Flipkart, Myntra and similar")
                                ChallengeType.NO_CABS -> tr("7 days without Uber, Ola or Rapido")
                                ChallengeType.DAILY_LIMIT -> tr("7 days, each under %1\$s", rupees(dailyLimit))
                                ChallengeType.NO_SPEND_WEEKEND -> tr("Spend nothing this Saturday and Sunday")
                            },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Rounded.PlayArrow, contentDescription = tr("Start"), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (badges.isNotEmpty()) {
            item { SmallLabel(tr("Badges")) }
            item { BadgeShelf(badges) }
        }
    }
    pickLimitFor?.let { type ->
        var text by remember { mutableStateOf((dailyLimit / 100).toString()) }
        AlertDialog(
            onDismissRequest = { pickLimitFor = null },
            title = { Text(tr("Daily limit")) },
            text = {
                OutlinedTextField(value = text, onValueChange = { v -> text = v.filter(Char::isDigit).take(7) }, label = { Text(tr("Amount per day (₹)")) }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
            },
            confirmButton = {
                TextButton(onClick = {
                    text.toLongOrNull()?.takeIf { it > 0 }?.let { viewModel.startChallenge(Challenge(type, today, 7, it * 100)) }
                    pickLimitFor = null
                }) { Text(tr("Start")) }
            },
            dismissButton = { TextButton(onClick = { pickLimitFor = null }) { Text(tr("Cancel")) } }
        )
    }
}

@Composable
private fun challengeTitle(c: Challenge): String =
    if (c.type == ChallengeType.DAILY_LIMIT && c.limitPaise != null) tr("Under %1\$s a day", rupees(c.limitPaise)) else tr(c.type.english)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BadgeShelf(badges: List<Badge>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        badges.reversed().forEach { b ->
            Column(
                Modifier.width(92.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp)
                    .semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(if (b.won) b.type.emoji else "🔁", fontSize = 26.sp)
                Text(if (b.won) tr("Won") else tr("Try again"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Text(tr(b.type.english), style = MaterialTheme.typography.labelSmall, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(b.end.format(DateTimeFormatter.ofPattern("d MMM yy")), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ─── 13. Merchant page ──────────────────────────────────────────────────────

@Composable
private fun MerchantPage(name: String, state: SpendUiState, onBack: () -> Unit, onTransaction: (Transaction) -> Unit) {
    val today = remember { LocalDate.now() }
    val m = remember(name, state.transactions) { MerchantAnalyzer.of(name, state.transactions, today) }
    PageScaffold(m.name, m.mainCategory?.label(), onBack) {
        item {
            GlassCard(glow = m.mainCategory?.let { getCategoryColor(it) }) {
                SmallLabel(tr("Spent here in total"))
                Text(rupees(animatedPaise(m.totalPaise)), fontSize = 34.sp, modifier = Modifier.padding(vertical = 6.dp))
                Text(
                    tr("%1\$s%% of all your spending · since %2\$s", m.shareOfSpendPercent, m.firstAt?.let { formatShortDate(it) } ?: "–"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(tr("Visits"), m.visits.toString(), Modifier.weight(1f))
                StatTile(tr("Average"), rupees(m.averagePaise), Modifier.weight(1f))
                StatTile(tr("Every"), m.averageGapDays?.let { tr("%1\$s days", it) } ?: "–", Modifier.weight(1f))
            }
        }
        if (m.byMonth.any { it.second > 0 }) item {
            GlassCard {
                SmallLabel(tr("Last 12 months"))
                Spacer(Modifier.height(10.dp))
                MiniBars(
                    m.byMonth.map { (ym, v) -> ym.month.getDisplayName(TextStyle.NARROW, Locale.getDefault()) to v },
                    highlight = m.byMonth.lastIndex,
                    description = tr("Monthly spending at %1\$s for the last 12 months. This month: %2\$s", m.name, rupees(m.byMonth.last().second))
                )
            }
        }
        item { SmallLabel(tr("All transactions")) }
        items(m.transactions, key = { it.id }) { t -> TransactionRow(transaction = t, onClick = { onTransaction(t) }) }
    }
}
