package com.smartspend.ai.ui.screens

import com.smartspend.ai.ui.theme.appear
import com.smartspend.ai.ui.theme.pressScale

import com.smartspend.ai.i18n.tr

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartspend.ai.data.Category
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.data.isIncome
import com.smartspend.ai.data.isSpend
import com.smartspend.ai.ui.components.formatMoney
import com.smartspend.ai.ui.model.SpendUiState
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsScreen(state: SpendUiState, onOpenPage: (com.smartspend.ai.ui.model.Page) -> Unit = {}, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val zone = ZoneId.systemDefault()
    var selectedDay by remember { mutableStateOf<Int?>(null) }
    var chatInput by remember { mutableStateOf("") }
    var chatHistory by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    val focusManager = LocalFocusManager.current

    val cycle = state.selectedMonth ?: com.smartspend.ai.domain.BillingCycle.current()
    fun cycleDay(t: com.smartspend.ai.data.Transaction) =
        com.smartspend.ai.domain.BillingCycle.dayIndex(Instant.ofEpochMilli(t.occurredAt).atZone(zone).toLocalDate(), cycle)
    val dailyDebits = state.monthTransactions
        .filter { it.isSpend }
        .groupBy { cycleDay(it) }
        .mapValues { it.value.sumOf { t -> t.amountPaise } }

    val dailyCredits = state.monthTransactions
        .filter { it.isIncome && !it.isCreditCard }
        .groupBy { cycleDay(it) }
        .mapValues { it.value.sumOf { t -> t.amountPaise } }

    val daysInMonth = com.smartspend.ai.domain.BillingCycle.length(cycle)
    val activeDays = (1..daysInMonth).toList()
    val maxAmount = (dailyDebits.values + dailyCredits.values).maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val totalSpent = state.spentPaise
    val totalEarned = state.earnedPaise
    val netBalance = totalEarned - totalSpent
    val savingsRate = if (totalEarned > 0) ((netBalance.toFloat() / totalEarned) * 100).roundToInt() else 0
    val topCategory = state.spendingByCategory.firstOrNull()
    
    // For average, it's better to divide by the days passed if it's the current month
    val currentYearMonth = com.smartspend.ai.domain.BillingCycle.current()
    val daysPassed = if (state.selectedMonth == currentYearMonth || state.selectedMonth == null) {
        com.smartspend.ai.domain.BillingCycle.dayIndex(java.time.LocalDate.now(), currentYearMonth)
    } else {
        daysInMonth
    }
    val avgDailySpend = if (daysPassed > 0) totalSpent / daysPassed else 0L
    val userName = remember { context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE).getString("user_name", null) }
    val advisorData = remember(state.transactions, state.budgets, state.goals, state.overallBudgetPaise, state.selectedMonth, state.cycleStartDay) {
        com.smartspend.ai.ai.AdvisorData(
            transactions = state.transactions, budgets = state.budgets, goals = state.goals,
            overallBudgetPaise = state.overallBudgetPaise, userName = userName, focusCycle = state.selectedMonth,
        )
    }
    val insights = remember(advisorData) { com.smartspend.ai.ai.LocalAdvisor.insights(advisorData) }
    var lastQuery by remember { mutableStateOf<com.smartspend.ai.ai.Query?>(null) }
    var followUps by remember { mutableStateOf(emptyList<com.smartspend.ai.ai.Suggestion>()) }
    fun askLocal(label: String, run: () -> com.smartspend.ai.ai.Answer) {
        val ans = run()
        lastQuery = ans.query
        followUps = ans.suggestions
        chatHistory = chatHistory + Pair(label, ans.text)
    }
    val onSuggestion: (com.smartspend.ai.ai.Suggestion) -> Unit = { sug ->
        focusManager.clearFocus()
        askLocal(sug.text) { com.smartspend.ai.ai.LocalAdvisor.answerQuery(sug.query, advisorData.copy(now = System.currentTimeMillis())) }
    }
    val scope = rememberCoroutineScope()
    val aiEnabled = remember { com.smartspend.ai.ai.SpendixAi.isEnabled(context) }
    var aiBusy by remember { mutableStateOf(false) }

    Scaffold(modifier = modifier) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            FinancialHealthCard(savingsRate, totalSpent, totalEarned, netBalance)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiniStatCard(Modifier.weight(1f), tr("Spent"), tr("Rs.%1\$s", formatMoney(totalSpent)), MaterialTheme.colorScheme.error, Icons.AutoMirrored.Rounded.TrendingDown)
                MiniStatCard(Modifier.weight(1f), tr("Earned"), tr("Rs.%1\$s", formatMoney(totalEarned)), Color(0xFF4CAF50), Icons.AutoMirrored.Rounded.TrendingUp)
                MiniStatCard(Modifier.weight(1f), tr("Avg/Day"), tr("Rs.%1\$s", formatMoney(avgDailySpend)), MaterialTheme.colorScheme.primary, Icons.Rounded.CalendarMonth)
            }

            ToolsGrid(onOpen = onOpenPage)

            if (activeDays.isNotEmpty()) {
                DailyBarChart(activeDays, dailyDebits, dailyCredits, maxAmount, selectedDay) { selectedDay = it }
            }

            MonthComparisonChart(state.transactions)
            CumulativeTrendChart(state.transactions, cycle)
            SpendingHeatmap(state.transactions, cycle)

            if (insights.isNotEmpty()) {
                SmartInsightsCard(insights, onAsk = onSuggestion)
            }

            AiAssistantCard(chatInput, chatHistory,
                starters = remember(advisorData) { com.smartspend.ai.ai.LocalAdvisor.starterSuggestions(advisorData) },
                followUps = if (aiBusy) emptyList() else followUps,
                onSuggestion = onSuggestion,
                onInputChange = { chatInput = it },
                onSend = { q ->
                    chatInput = ""
                    focusManager.clearFocus()
                    if (aiEnabled) {
                        if (!aiBusy) {
                            followUps = emptyList()
                            val previous = chatHistory
                            chatHistory = previous + Pair(q, tr("Thinking…"))
                            aiBusy = true
                            scope.launch {
                                val name = context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE).getString("user_name", null)
                                val summary = com.smartspend.ai.ai.SpendixAi.buildSummary(state.transactions, state.budgets, name)
                                val ans = com.smartspend.ai.ai.SpendixAi.ask(context, q, previous, summary)
                                chatHistory = previous + Pair(q, ans)
                                aiBusy = false
                            }
                        }
                    } else {
                        val previous = lastQuery
                        askLocal(q) { com.smartspend.ai.ai.LocalAdvisor.answer(q, advisorData.copy(now = System.currentTimeMillis()), previous) }
                    }
                },
                onClear = { chatHistory = emptyList(); followUps = emptyList(); lastQuery = null }
            )

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FinancialHealthCard(savingsRate: Int, totalSpent: Long, totalEarned: Long, netBalance: Long) {
    val score = when {
        savingsRate >= 30 -> 90; savingsRate >= 20 -> 75; savingsRate >= 10 -> 55; savingsRate >= 0 -> 35; else -> 15
    }
    val label = when {
        savingsRate >= 30 -> tr("Excellent"); savingsRate >= 20 -> tr("Good"); savingsRate >= 10 -> tr("Fair"); savingsRate >= 0 -> tr("Needs Attention"); else -> tr("Critical")
    }
    val color = when {
        savingsRate >= 30 -> Color(0xFF4CAF50); savingsRate >= 20 -> Color(0xFF8BC34A); savingsRate >= 10 -> Color(0xFFFFC107); savingsRate >= 0 -> Color(0xFFFF9800); else -> Color(0xFFE53935)
    }
    val animScore by animateFloatAsState(targetValue = score.toFloat() / 100f, animationSpec = tween(800), label = "score")
    Card(border = com.smartspend.ai.ui.theme.glassBorder(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.appear().fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(color.copy(alpha = 0.15f), MaterialTheme.colorScheme.surface))).padding(16.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Favorite, null, tint = color, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(tr("Financial Health"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color)
                    }
                    Spacer(Modifier.weight(1f))
                    Text("$score", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, color = color)
                    Text("/100", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(12.dp))
                Box(modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))) {
                    Box(modifier = Modifier.fillMaxWidth(animScore).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(color))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (netBalance >= 0) tr("Saving %1\$s%% of income this period", savingsRate) else tr("Spending exceeds income by Rs.%1\$s", formatMoney(-netBalance)),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MiniStatCard(modifier: Modifier, label: String, value: String, color: Color, icon: ImageVector) {
    Card(border = com.smartspend.ai.ui.theme.glassBorder(), modifier = modifier.appear(), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(10.dp)) {
            Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DailyBarChart(
    activeDays: List<Int>,
    dailyDebits: Map<Int, Long>,
    dailyCredits: Map<Int, Long>,
    maxAmount: Long,
    selectedDay: Int?,
    onDaySelected: (Int?) -> Unit
) {
    Card(border = com.smartspend.ai.ui.theme.glassBorder(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.appear().fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.BarChart, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("Daily Activity"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(tr("%1\$s active days", activeDays.size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(tr("Tap a bar to see details"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))

            AnimatedVisibility(visible = selectedDay != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                val day = selectedDay
                if (day != null) {
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text(tr("Day %1\$s", day), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                val d = dailyDebits[day] ?: 0L
                                val c = dailyCredits[day] ?: 0L
                                Text(tr("Spent: Rs.%1\$s", formatMoney(d)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = if (d > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(tr("Earned: Rs.%1\$s", formatMoney(c)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = if (c > 0) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onDaySelected(null) }) { Icon(Icons.Rounded.Close, null, modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }

            val maxBarH = 130.dp
            Row(modifier = Modifier.fillMaxWidth().height(maxBarH), horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.Bottom) {
                activeDays.forEach { day ->
                    val debit = dailyDebits[day] ?: 0L
                    val credit = dailyCredits[day] ?: 0L
                    val isSel = selectedDay == day
                    val df by animateFloatAsState((debit.toFloat() / maxAmount).coerceIn(0f, 1f), tween(500), label = "d${day}")
                    val cf by animateFloatAsState((credit.toFloat() / maxAmount).coerceIn(0f, 1f), tween(500), label = "c${day}")
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight()
                            .semantics { contentDescription = tr("Day %1\$s: spent ₹%2\$s, received ₹%3\$s", day, formatMoney(debit), formatMoney(credit)); selected = isSel }
                            .clickable(role = androidx.compose.ui.semantics.Role.Tab) { onDaySelected(if (isSel) null else day) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        if (credit > 0) {
                            Box(modifier = Modifier.fillMaxWidth(0.8f).height((maxBarH * cf).coerceAtLeast(3.dp)).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(if (isSel) MaterialTheme.colorScheme.primary else Color(0xFF4CAF50).copy(alpha = 0.65f)))
                            Spacer(Modifier.height(2.dp))
                        }
                        if (debit > 0) {
                            Box(modifier = Modifier.fillMaxWidth(0.9f).height((maxBarH * df).coerceAtLeast(3.dp)).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error))
                        }
                        if (credit == 0L && debit == 0L) {
                            Box(modifier = Modifier.fillMaxWidth(0.8f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)))
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error)); Spacer(Modifier.width(4.dp)); Text(tr("Spent"), style = MaterialTheme.typography.labelSmall) }
                Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF4CAF50).copy(alpha = 0.65f))); Spacer(Modifier.width(4.dp)); Text(tr("Earned"), style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}

@Composable
private fun SmartInsightsCard(insights: List<com.smartspend.ai.ai.SmartInsight>, onAsk: (com.smartspend.ai.ai.Suggestion) -> Unit) {
    Card(border = com.smartspend.ai.ui.theme.glassBorder(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.appear().fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lightbulb, null, tint = Color(0xFFFFC107), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Smart insights"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            Text(tr("Worked out on your phone from your own transactions. Tap one for details."), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            insights.forEach { ins ->
                val color = when (ins.tone) {
                    com.smartspend.ai.ai.Tone.ALERT -> Color(0xFFE53935)
                    com.smartspend.ai.ai.Tone.WARN -> Color(0xFFFF9800)
                    com.smartspend.ai.ai.Tone.INFO -> Color(0xFF039BE5)
                    com.smartspend.ai.ai.Tone.GOOD -> Color(0xFF43A047)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.10f))
                        .clickable(enabled = ins.ask != null) { ins.ask?.let(onAsk) }.padding(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(ins.emoji, fontSize = 18.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(ins.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                        Text(ins.body, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (ins.ask != null) Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun TypewriterText(text: String, modifier: Modifier = Modifier) {
    var textToDisplay by remember { mutableStateOf("") }
    LaunchedEffect(text) {
        textToDisplay = ""
        val words = text.split(" ")
        for (i in words.indices) {
            textToDisplay += words[i] + " "
            kotlinx.coroutines.delay(35)
        }
    }
    Text(textToDisplay.trim(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun AiAssistantCard(
    chatInput: String, chatHistory: List<Pair<String, String>>,
    starters: List<com.smartspend.ai.ai.Suggestion>, followUps: List<com.smartspend.ai.ai.Suggestion>,
    onSuggestion: (com.smartspend.ai.ai.Suggestion) -> Unit,
    onInputChange: (String) -> Unit, onSend: (String) -> Unit, onClear: () -> Unit
) {
    Card(border = com.smartspend.ai.ui.theme.glassBorder(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.appear().fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(36.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF263238), Color(0xFF455A64)))), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(tr("AI Insights"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                    Text(if (com.smartspend.ai.ai.SpendixAi.isEnabled(androidx.compose.ui.platform.LocalContext.current)) tr("Powered by Claude") else tr("On your phone · private · no API key needed"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(16.dp))

            if (chatHistory.isEmpty()) {
                Text(tr("Suggested topics:"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                SuggestionChips(starters, onSuggestion)
                Spacer(Modifier.height(16.dp))
            }

            chatHistory.forEachIndexed { index, (u, a) ->
                val isLast = index == chatHistory.lastIndex
                AnimatedVisibility(visible = true, enter = fadeIn(tween(300)) + expandVertically(tween(300))) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Box(modifier = Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(16.dp, 4.dp, 16.dp, 16.dp)).background(MaterialTheme.colorScheme.primary).padding(14.dp, 10.dp)) {
                                Text(u, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Medium)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.Top) {
                            Box(modifier = Modifier.size(28.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF263238), Color(0xFF455A64)))), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
                            Spacer(Modifier.width(8.dp))
                            Box(modifier = Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(14.dp, 10.dp)) {
                                if (isLast) TypewriterText(a) else Text(a, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }

            if (chatHistory.isNotEmpty() && followUps.isNotEmpty()) {
                SuggestionChips(followUps, onSuggestion)
                Spacer(Modifier.height(4.dp))
            }

            if (chatHistory.isNotEmpty()) {
                TextButton(onClick = onClear, modifier = Modifier.align(Alignment.End)) { Text(tr("Clear conversation"), style = MaterialTheme.typography.labelSmall) }
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = chatInput, onValueChange = onInputChange, modifier = Modifier.weight(1f),
                    placeholder = { Text(tr("Ask about your finances..."), style = MaterialTheme.typography.bodySmall) },
                    shape = RoundedCornerShape(24.dp), singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (chatInput.isNotBlank()) onSend(chatInput) }),
                    textStyle = MaterialTheme.typography.bodySmall
                )
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(if (chatInput.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        .clickable(enabled = chatInput.isNotBlank(), onClickLabel = tr("Send"), role = androidx.compose.ui.semantics.Role.Button) { onSend(chatInput) },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.AutoMirrored.Rounded.Send, null, tint = if (chatInput.isNotBlank()) Color.White else MaterialTheme.colorScheme.outline, modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionChips(items: List<com.smartspend.ai.ai.Suggestion>, onClick: (com.smartspend.ai.ai.Suggestion) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { sug ->
            SuggestionChip(
                onClick = { onClick(sug) },
                label = { Text(sug.text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium) },
                shape = CircleShape
            )
        }
    }
}
