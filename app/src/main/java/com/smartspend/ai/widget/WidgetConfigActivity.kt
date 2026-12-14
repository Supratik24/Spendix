package com.smartspend.ai.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.smartspend.ai.i18n.tr
import com.smartspend.ai.ui.theme.AmbientBackground
import com.smartspend.ai.ui.theme.SmartSpendTheme
import com.smartspend.ai.ui.theme.glassBorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens when a widget is placed, or from the launcher's "Reconfigure" on a placed widget. */
class WidgetConfigActivity : ComponentActivity() {
    private companion object { const val PREFS = "spendix_prefs" }
    override fun onCreate(savedInstanceState: Bundle?) {
        com.smartspend.ai.i18n.L10n.init(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Backing out leaves the widget unplaced, as Android expects
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }

        val dark = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("is_dark_mode", false)
        setContent {
            SmartSpendTheme(darkTheme = dark) {
                AmbientBackground(darkTheme = dark) {
                    ConfigScreen(WidgetPrefs.load(this, id)) { chosen ->
                        WidgetPrefs.save(this, id, chosen)
                        lifecycleScope.launch {
                            withContext(Dispatchers.IO) {
                                SpendWidgetProvider.render(this@WidgetConfigActivity, AppWidgetManager.getInstance(this@WidgetConfigActivity), intArrayOf(id))
                            }
                            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                            finish()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfigScreen(initial: WidgetSettings, onDone: (WidgetSettings) -> Unit) {
    var s by remember { mutableStateOf(initial) }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(tr("Widget"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(tr("Resize it on your home screen to switch between small, medium and large."),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Preview(s)

        Section(tr("Look")) {
            WidgetStyle.entries.forEach { st ->
                Choice(tr(st.english), s.style == st) { s = s.copy(style = st) }
            }
        }
        Section(tr("Big number")) {
            WidgetMain.entries.forEach { m ->
                Choice(tr(m.english), s.main == m) { s = s.copy(main = m) }
            }
        }
        Section(tr("Show")) {
            Toggle(tr("Quick-add buttons (medium and large)"), s.showQuickAdd) { s = s.copy(showQuickAdd = it) }
            Toggle(tr("Top categories (large)"), s.showCategories) { s = s.copy(showCategories = it) }
        }
        Button(onClick = { onDone(s) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(26.dp)) {
            Text(tr("Save"), fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun Preview(s: WidgetSettings) {
    val (bg, ink, muted) = when (s.style) {
        WidgetStyle.DARK -> Triple(Brush.linearGradient(listOf(Color(0xFF2A3550), Color(0xFF0B0C10), Color(0xFF3E2C22))), Color.White, Color(0xFFD4D4DB))
        WidgetStyle.LIGHT -> Triple(Brush.linearGradient(listOf(Color(0xFFE3E9F7), Color(0xFFF3F2F0), Color(0xFFF7E8DC))), Color(0xFF18181B), Color(0xFF4B4B55))
        WidgetStyle.CLEAR -> Triple(Brush.linearGradient(listOf(Color(0x66000000), Color(0x66000000))), Color.White, Color(0xFFD4D4DB))
    }
    val label = tr(s.main.english).uppercase()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(bg)
            .border(1.dp, if (s.style == WidgetStyle.LIGHT) Color(0x1A000000) else Color(0x33FFFFFF), RoundedCornerShape(28.dp))
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = muted, fontSize = 10.sp, letterSpacing = 1.2.sp)
            Text("₹1,240", color = ink, fontSize = 28.sp, fontWeight = FontWeight.Light)
            Text(tr("This month ₹%1\$s", "18,450"), color = muted, fontSize = 12.sp)
        }
        Box(
            Modifier.size(56.dp, 48.dp).clip(RoundedCornerShape(24.dp))
                .background(if (s.style == WidgetStyle.LIGHT) Color(0xFF18181B) else Color(0xFFF4F4F5)),
            contentAlignment = Alignment.Center
        ) { Text("+", fontSize = 26.sp, color = if (s.style == WidgetStyle.LIGHT) Color.White else Color(0xFF18181B)) }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        border = glassBorder(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.2.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            content()
        }
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(8.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Toggle(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
