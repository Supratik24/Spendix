package com.smartspend.ai.ui.components

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartspend.ai.data.Category
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.ui.dialogs.CategoryDropdown

/** Shown in place of the header while transactions are selected (long-press a row to start). */
@Composable
fun BulkActionBar(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onSetCategory: (Category, String?, TransactionType) -> Unit,
    onAddTag: (String) -> Unit,
    onMarkTransfer: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    var showCategory by remember { mutableStateOf(false) }
    var showTag by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Surface(color = MaterialTheme.colorScheme.primaryContainer, tonalElevation = 3.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = tr("Cancel selection")) }
            Text(tr("%1\$s selected", count), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onSelectAll) { Icon(Icons.Rounded.SelectAll, contentDescription = tr("Select all shown")) }
            IconButton(onClick = { showCategory = true }) { Icon(Icons.Rounded.Category, contentDescription = tr("Change category")) }
            IconButton(onClick = { showTag = true }) { Icon(Icons.Rounded.Sell, contentDescription = tr("Add tag")) }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, contentDescription = tr("Delete")) }
            Box {
                IconButton(onClick = { showMenu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = tr("More")) }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(text = { Text(tr("Mark as transfer")) }, onClick = { showMenu = false; onMarkTransfer(true) })
                    DropdownMenuItem(text = { Text(tr("Not a transfer")) }, onClick = { showMenu = false; onMarkTransfer(false) })
                }
            }
        }
    }

    if (showCategory) {
        var cat by remember { mutableStateOf(Category.OTHER) }
        var custom by remember { mutableStateOf<String?>(null) }
        var selType by remember { mutableStateOf(TransactionType.DEBIT) }
        AlertDialog(
            onDismissRequest = { showCategory = false },
            title = { Text(tr("Category for %1\$s transactions", count)) },
            text = { CategoryDropdown(selected = cat, selectedCustom = custom, isCredit = null, onSelect = { c, cc, t -> cat = c; custom = cc; selType = t }) },
            confirmButton = { TextButton(onClick = { showCategory = false; onSetCategory(cat, custom, selType) }) { Text(tr("Apply")) } },
            dismissButton = { TextButton(onClick = { showCategory = false }) { Text(tr("Cancel")) } }
        )
    }

    if (showTag) {
        var tag by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTag = false },
            title = { Text(tr("Add a tag")) },
            text = {
                OutlinedTextField(
                    value = tag, onValueChange = { tag = it.replace(",", "") },
                    placeholder = { Text(tr("e.g. goa-trip")) }, singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
            },
            confirmButton = {
                TextButton(enabled = tag.isNotBlank(), onClick = { showTag = false; onAddTag(tag.trim()) }) { Text(tr("Add")) }
            },
            dismissButton = { TextButton(onClick = { showTag = false }) { Text(tr("Cancel")) } }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("Delete %1\$s transactions?", count)) },
            text = { Text(tr("You can undo this for a few seconds afterwards.")) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(tr("Delete")) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(tr("Cancel")) } }
        )
    }
}
