package com.smartspend.ai.ui.screens

import com.smartspend.ai.ui.theme.appear
import com.smartspend.ai.ui.theme.pressScale

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreferencesScreen(
    onBack: () -> Unit,
    onRescanSms: () -> Unit,
    onRenameCustomCategory: (String, String) -> Unit = { _, _ -> },
    onDeleteCustomCategory: (String) -> Unit = {},
    onRenameTag: (String, String) -> Unit = { _, _ -> },
    onDeleteTag: (String) -> Unit = {},
    includeCreditCardInExpenses: Boolean = false,
    onIncludeCreditCardChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showSpendCategories by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showCreditCategories by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showTagsScreen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    if (showSpendCategories) {
        SpendCategoriesScreen(
            onBack = { showSpendCategories = false },
            onRenameCategory = onRenameCustomCategory,
            onDeleteCategory = onDeleteCustomCategory
        )
        return
    }
    if (showCreditCategories) {
        CreditCategoriesScreen(
            onBack = { showCreditCategories = false },
            onRenameCategory = onRenameCustomCategory,
            onDeleteCategory = onDeleteCustomCategory
        )
        return
    }
    if (showTagsScreen) {
        TagsScreen(
            onBack = { showTagsScreen = false },
            onRenameTag = onRenameTag,
            onDeleteTag = onDeleteTag
        )
        return
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(tr("Preferences"), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr("Back"))
                    }
                }
            )
        }
    ) { innerPadding ->


        LazyColumn(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Text(
                        text = tr("Categorization"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
                    )
                    Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                        modifier = Modifier.appear().fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        )
                    ) {
                        Column {
                            AccountMenuRow(
                                icon = Icons.Rounded.Category,
                                iconTint = MaterialTheme.colorScheme.onSurface,
                                text = tr("Spend Categories"),
                                onClick = { showSpendCategories = true }
                            )
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                            AccountMenuRow(
                                icon = Icons.Rounded.CreditCard,
                                iconTint = MaterialTheme.colorScheme.onSurface,
                                text = tr("Credit Categories"),
                                onClick = { showCreditCategories = true }
                            )
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                            AccountMenuRow(
                                icon = Icons.AutoMirrored.Rounded.Label,
                                iconTint = MaterialTheme.colorScheme.onSurface,
                                text = tr("Tags"),
                                onClick = { showTagsScreen = true }
                            )
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = tr("Expenses"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
                    )
                    Card(border = com.smartspend.ai.ui.theme.glassBorder(),
                        modifier = Modifier.appear().fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        )
                    ) {
                        AccountMenuRow(
                            icon = Icons.Rounded.CreditCard,
                            iconTint = MaterialTheme.colorScheme.primary,
                            text = tr("Include credit card in expenses"),
                            trailing = {
                                Switch(
                                    checked = includeCreditCardInExpenses,
                                    onCheckedChange = onIncludeCreditCardChanged
                                )
                            },
                            onClick = { onIncludeCreditCardChanged(!includeCreditCardInExpenses) }
                        )
                    }
                    Text(
                        text = tr("Off by default so only bank debits & credits count toward expenses and balance. Credit card transactions still appear in your list."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = tr("Data Sync"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
                    )
                    Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                        modifier = Modifier.appear().fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        )
                    ) {
                        AccountMenuRow(
                            icon = Icons.Rounded.Sync,
                            iconTint = MaterialTheme.colorScheme.secondary,
                            text = tr("Rescan SMS"),
                            onClick = onRescanSms
                        )
                    }
                    Text(
                        text = tr("Manually trigger a deep scan of your SMS inbox to find missing transactions. This may take a few moments."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
