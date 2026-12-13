package com.smartspend.ai.ui.screens

import androidx.compose.foundation.layout.padding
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

    Scaffold(
        bottomBar = {
            NavigationBar(
                windowInsets = NavigationBarDefaults.windowInsets
            ) {
                NavigationBarItem(
                    icon = { Icon(Icons.AutoMirrored.Rounded.List, contentDescription = "Transactions") },
                    label = { Text("Activity") },
                    selected = state.currentTab == MainTab.TRANSACTIONS,
                    onClick = { viewModel.setTab(MainTab.TRANSACTIONS) }
                )
                NavigationBarItem(
                    icon = { Icon(Icons.Rounded.BarChart, contentDescription = "Analytics") },
                    label = { Text("Analytics") },
                    selected = state.currentTab == MainTab.ANALYTICS,
                    onClick = { viewModel.setTab(MainTab.ANALYTICS) }
                )
                NavigationBarItem(
                    icon = { Icon(Icons.Rounded.Savings, contentDescription = "Plan") },
                    label = { Text("Plan") },
                    selected = state.currentTab == MainTab.PLAN,
                    onClick = { viewModel.setTab(MainTab.PLAN) }
                )
                NavigationBarItem(
                    icon = { Icon(Icons.Rounded.People, contentDescription = "Splits") },
                    label = { Text("Splits") },
                    selected = state.currentTab == MainTab.SPLITS,
                    onClick = { viewModel.setTab(MainTab.SPLITS) }
                )
            }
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
                    openAddRequest = openAddRequest,
                    onAddRequestHandled = onAddRequestHandled,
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
