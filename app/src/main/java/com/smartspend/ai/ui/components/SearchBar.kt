package com.smartspend.ai.ui.components

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartspend.ai.data.Category
import com.smartspend.ai.ui.theme.getCategoryColor

@Composable
fun SearchAndFilterBar(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    selectedCategory: Category?,
    onCategorySelected: (Category?) -> Unit,
    modifier: Modifier = Modifier,
    activeFilterCount: Int = 0,
    onOpenFilters: (() -> Unit)? = null,
    availableCategories: List<Category> = Category.entries,
    customCategories: List<String> = emptyList(),
    selectedCustomCategory: String? = null,
    onCustomCategorySelected: (String?) -> Unit = {}
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text(tr("Search transactions, merchants, sender…")) },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = tr("Search"), tint = MaterialTheme.colorScheme.primary)
            },
            trailingIcon = {
                Row {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = tr("Clear search"))
                        }
                    }
                    if (onOpenFilters != null) {
                        IconButton(onClick = onOpenFilters) {
                            BadgedBox(badge = { if (activeFilterCount > 0) Badge { Text("$activeFilterCount") } }) {
                                Icon(
                                    androidx.compose.material.icons.Icons.Rounded.Tune,
                                    contentDescription = tr("More filters"),
                                    tint = if (activeFilterCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            shape = RoundedCornerShape(18.dp),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedCategory == null && selectedCustomCategory == null,
                onClick = {
                    onCategorySelected(null)
                    onCustomCategorySelected(null)
                },
                label = { Text(tr("All"), fontSize = 12.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.FilterAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                shape = RoundedCornerShape(14.dp)
            )
            availableCategories.forEach { category ->
                val isSelected = selectedCategory == category && selectedCustomCategory == null
                val color = getCategoryColor(category)
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        if (isSelected) {
                            onCategorySelected(null)
                        } else {
                            onCustomCategorySelected(null)
                            onCategorySelected(category)
                        }
                    },
                    label = { Text(category.label(), fontSize = 12.sp) },
                    leadingIcon = {
                        Icon(
                            imageVector = getCategoryIcon(category),
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else color,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = RoundedCornerShape(14.dp)
                )
            }
            customCategories.forEach { custom ->
                val isSelected = selectedCustomCategory == custom
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        if (isSelected) {
                            onCustomCategorySelected(null)
                        } else {
                            onCategorySelected(null)
                            onCustomCategorySelected(custom)
                        }
                    },
                    label = { Text(custom, fontSize = 12.sp) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Label,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = RoundedCornerShape(14.dp)
                )
            }
        }
    }
}
