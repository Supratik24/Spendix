package com.smartspend.ai.ui.screens

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Add
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.smartspend.ai.ui.model.MainTab
import com.smartspend.ai.ui.model.SpendUiState
import com.smartspend.ai.ui.viewmodel.SpendViewModel

import androidx.compose.foundation.layout.WindowInsets

@Composable
fun MainScreen(
    state: SpendUiState,
    viewModel: SpendViewModel,
    onRequestSmsPermission: () -> Unit,
    userName: String?,
    onOpenAccount: () -> Unit,
    openAddRequest: Boolean = false,
    onAddRequestHandled: () -> Unit = {}
) {
    // Widget "+ Add" opens the Activity tab with the add dialog
    androidx.compose.runtime.LaunchedEffect(openAddRequest) {
        if (openAddRequest) viewModel.setTab(MainTab.TRANSACTIONS)
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val hasSmsPerm = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (hasSmsPerm) {
            viewModel.importSms(context)
        }
    }

    // Undo snackbar after deleting transactions (from the list or the details screen)
    val snackbarHostState = androidx.compose.runtime.remember { SnackbarHostState() }
    androidx.compose.runtime.LaunchedEffect(state.undoCount) {
        val n = state.undoCount
        if (n > 0) {
            val result = snackbarHostState.showSnackbar(
                message = if (n == 1) tr("Transaction deleted") else tr("%1\$s transactions deleted", n),
                actionLabel = tr("Undo"),
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete() else viewModel.finalizeDelete()
        }
    }

    var addRequested by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            FloatingNavBar(
                current = state.currentTab,
                onSelect = viewModel::setTab,
                onAdd = {
                    viewModel.setTab(MainTab.TRANSACTIONS)
                    addRequested = true
                }
            )
        }
    ) { innerPadding ->
        when (state.currentTab) {
            MainTab.TRANSACTIONS -> {
                DashboardScreen(
                    state = state,
                    viewModel = viewModel,
                    onRequestSmsPermission = onRequestSmsPermission,
                    userName = userName,
                    onOpenAccount = onOpenAccount,
                    openAddRequest = openAddRequest || addRequested,
                    onAddRequestHandled = { addRequested = false; onAddRequestHandled() },
                    modifier = Modifier.padding(innerPadding)
                )
            }
            MainTab.ANALYTICS -> {
                AnalyticsScreen(
                    state = state,
                    modifier = Modifier.padding(innerPadding)
                )
            }
            MainTab.PLAN -> {
                PlanScreen(
                    state = state,
                    viewModel = viewModel,
                    modifier = Modifier.padding(innerPadding)
                )
            }
            MainTab.SPLITS -> {
                SplitsScreen(
                    state = state,
                    viewModel = viewModel,
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }
    }
}

@Composable
private fun FloatingNavBar(current: MainTab, onSelect: (MainTab) -> Unit, onAdd: () -> Unit) {
    val dark = com.smartspend.ai.ui.theme.isAppDark()
    val pill = if (dark) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.97f)
    val selectedBg = if (dark) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.30f) else androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.10f)
    val tabs = listOf(
        Triple(MainTab.TRANSACTIONS, Icons.AutoMirrored.Rounded.List, tr("Activity")),
        Triple(MainTab.ANALYTICS, Icons.Rounded.BarChart, tr("Analytics")),
        Triple(MainTab.PLAN, Icons.Rounded.Savings, tr("Plan")),
        Triple(MainTab.SPLITS, Icons.Rounded.People, tr("Splits")),
    )
    androidx.compose.foundation.layout.Row(
        androidx.compose.ui.Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
    ) {
        androidx.compose.foundation.layout.Row(
            androidx.compose.ui.Modifier
                .weight(1f)
                .height(62.dp)
                .clip(CircleShape)
                .background(pill)
                .border(com.smartspend.ai.ui.theme.glassBorder(), CircleShape)
                .padding(horizontal = 6.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            tabs.forEach { (tab, icon, label) ->
                val selected = tab == current
                val bg by androidx.compose.animation.animateColorAsState(if (selected) selectedBg else androidx.compose.ui.graphics.Color.Transparent, label = "navBg")
                androidx.compose.foundation.layout.Column(
                    androidx.compose.ui.Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(bg)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(tab) })
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                ) {
                    Icon(
                        icon, contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = androidx.compose.ui.Modifier.size(22.dp)
                    )
                    Text(
                        label, fontSize = 10.sp, maxLines = 1,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        val actionBg = if (dark) androidx.compose.ui.graphics.Color(0xFFF4F4F5) else androidx.compose.ui.graphics.Color(0xFF18181B)
        val actionInk = if (dark) androidx.compose.ui.graphics.Color(0xFF18181B) else androidx.compose.ui.graphics.Color.White
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(actionBg)
                .clickable(onClickLabel = tr("Add transaction"), role = Role.Button, onClick = onAdd),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            Icon(Icons.Rounded.Add, contentDescription = tr("Add transaction"), tint = actionInk, modifier = androidx.compose.ui.Modifier.size(28.dp))
        }
    }
}
