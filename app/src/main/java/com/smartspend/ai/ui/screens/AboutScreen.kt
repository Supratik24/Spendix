package com.smartspend.ai.ui.screens

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dialogTitle by remember { mutableStateOf<String?>(null) }
    var dialogText by remember { mutableStateOf("") }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(tr("About Spendix")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr("Back"))
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            AboutRow(
                title = tr("Source & Releases"),
                icon = Icons.Rounded.Language,
                onClick = {
                    dialogTitle = tr("Source & Releases")
                    dialogText = tr("Spendix is open source. View the source code, release notes, and documentation on GitHub:\n\nhttps://github.com/Supratik24/Spendix")
                }
            )
            
            AboutRow(
                title = tr("Terms of Use"),
                icon = Icons.Rounded.Gavel,
                onClick = {
                    dialogTitle = tr("Terms of Use")
                    dialogText = tr("1. ACCEPTANCE OF TERMS\nBy using Spendix, you agree to these terms.\n\n2. PRIVACY AND LOCAL PROCESSING\nYour SMS messages and transaction history are stored locally on your device. If you optionally enable AI Q&A with your own Claude API key, only aggregated summaries and your question are sent.\n\n3. ACCURACY\nParsed SMS balances, splits, and analytics are informational aids; always verify important financial decisions with your bank statements.")
                }
            )
            
            AboutRow(
                title = tr("Privacy Policy"),
                icon = Icons.Rounded.Security,
                onClick = {
                    dialogTitle = tr("Privacy Policy")
                    dialogText = tr("1. ON-DEVICE DATA STORAGE\nSpendix parses transactional SMS and bank statements directly on your phone and saves records in your local database.\n\n2. OPTIONAL CLOUD AI\nBy default no financial data leaves your device. If you manually add a Claude API key in Settings, only your question and compact monthly totals are sent to Anthropic when you ask a question.\n\n3. YOUR CONTROL\nYou can export, back up, restore, or clear all data anytime from Account Settings.")
                }
            )
            
            AboutRow(
                title = tr("Support & Issue Reporting"),
                icon = Icons.Rounded.Policy,
                onClick = {
                    dialogTitle = tr("Support & Issue Reporting")
                    dialogText = tr("Found a bug, missing bank SMS format, or translation issue? Open an issue on our GitHub repository so it can be tracked transparently:\n\nhttps://github.com/Supratik24/Spendix/issues")
                }
            )
            
            Spacer(modifier = Modifier.weight(1f))
            
            Text(
                text = tr("Spendix v%1\$s", com.smartspend.ai.BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 32.dp)
            )
        }

        if (dialogTitle != null) {
            AlertDialog(
                onDismissRequest = { dialogTitle = null },
                title = { Text(dialogTitle!!) },
                text = {
                    Text(
                        text = dialogText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                confirmButton = {
                    TextButton(onClick = { dialogTitle = null }) {
                        Text(tr("Close"))
                    }
                }
            )
        }
    }
}

@Composable
fun AboutRow(title: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = tr("View"),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
}
