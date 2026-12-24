package com.parallelc.micts.ui.activity

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.parallelc.micts.R
import com.parallelc.micts.config.BubbleConfig
import com.parallelc.micts.config.BubbleIcon
import com.parallelc.micts.config.DoubleTapAction
import com.parallelc.micts.config.SearchConfig
import com.parallelc.micts.config.SearchEngine
import com.parallelc.micts.overlay.BubbleService
import com.parallelc.micts.overlay.ForegroundAppWatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class AppEntry(val packageName: String, val label: String)

private fun loadLaunchableApps(context: Context): List<AppEntry> {
    val manager = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return manager.queryIntentActivities(intent, 0)
        .asSequence()
        .map { resolve ->
            val packageName = resolve.activityInfo?.packageName.orEmpty()
            val label = runCatching { resolve.loadLabel(manager)?.toString() }.getOrNull() ?: packageName
            AppEntry(packageName, label)
        }
        .filter { it.packageName.isNotEmpty() && it.packageName != context.packageName }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
        .toList()
}

private fun iconFor(icon: BubbleIcon): ImageVector = when (icon) {
    BubbleIcon.Search -> Icons.Filled.Search
    BubbleIcon.Lens -> Icons.Filled.CenterFocusStrong
    BubbleIcon.Text -> Icons.Filled.TextFields
    BubbleIcon.Qr -> Icons.Filled.QrCodeScanner
    BubbleIcon.Dot -> Icons.Filled.Circle
}

@Composable
private fun ValueSlider(
    title: String,
    value: Int,
    suffix: String,
    range: IntRange,
    onChange: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = "$value$suffix",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
        )
    }
}

/** Size, opacity, colour, icon, snap, vibration and the double tap action. */
@Composable
fun BubbleLookSection() {
    val context = LocalContext.current
    var size by remember { mutableIntStateOf(BubbleConfig.sizeDp(context)) }
    var opacity by remember { mutableIntStateOf(BubbleConfig.opacity(context)) }
    var color by remember { mutableIntStateOf(BubbleConfig.color(context)) }
    var icon by remember { mutableStateOf(BubbleConfig.icon(context)) }
    var snap by remember { mutableStateOf(BubbleConfig.snap(context)) }
    var haptic by remember { mutableStateOf(BubbleConfig.haptic(context)) }
    var doubleTap by remember { mutableStateOf(BubbleConfig.doubleTap(context)) }
    var doubleTapOpen by remember { mutableStateOf(false) }

    Text(
        text = stringResource(R.string.bubble_appearance),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
    )

    ValueSlider(
        title = stringResource(R.string.bubble_size),
        value = size,
        suffix = " dp",
        range = BubbleConfig.MIN_SIZE_DP..BubbleConfig.MAX_SIZE_DP,
    ) { newValue ->
        size = newValue
        BubbleConfig.setSizeDp(context, newValue)
        BubbleService.refresh(context)
    }

    ValueSlider(
        title = stringResource(R.string.bubble_opacity),
        value = opacity,
        suffix = "%",
        range = BubbleConfig.MIN_OPACITY..100,
    ) { newValue ->
        opacity = newValue
        BubbleConfig.setOpacity(context, newValue)
        BubbleService.refresh(context)
    }

    Text(
        text = stringResource(R.string.bubble_color),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BubbleConfig.COLORS.forEach { option ->
            val selected = option == color
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(Color(option), CircleShape)
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        shape = CircleShape,
                    )
                    .clickable {
                        color = option
                        BubbleConfig.setColor(context, option)
                        BubbleService.refresh(context)
                    },
            )
        }
    }

    Text(
        text = stringResource(R.string.bubble_icon),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BubbleIcon.entries.forEach { option ->
            val selected = option == icon
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        shape = CircleShape,
                    )
                    .clickable {
                        icon = option
                        BubbleConfig.setIcon(context, option)
                        BubbleService.refresh(context)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = iconFor(option),
                    contentDescription = stringResource(option.labelRes),
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    ListItem(
        headlineContent = { Text(stringResource(R.string.bubble_snap)) },
        supportingContent = { Text(stringResource(R.string.bubble_snap_desc)) },
        trailingContent = {
            Switch(
                checked = snap,
                onCheckedChange = {
                    snap = it
                    BubbleConfig.setSnap(context, it)
                },
            )
        },
    )

    ListItem(
        headlineContent = { Text(stringResource(R.string.bubble_haptic)) },
        trailingContent = {
            Switch(
                checked = haptic,
                onCheckedChange = {
                    haptic = it
                    BubbleConfig.setHaptic(context, it)
                },
            )
        },
    )

    ListItem(
        headlineContent = { Text(stringResource(R.string.bubble_double_tap)) },
        trailingContent = {
            Box {
                TextButton(onClick = { doubleTapOpen = true }) {
                    Text(stringResource(doubleTap.labelRes))
                }
                DropdownMenu(expanded = doubleTapOpen, onDismissRequest = { doubleTapOpen = false }) {
                    DoubleTapAction.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.labelRes)) },
                            onClick = {
                                doubleTapOpen = false
                                doubleTap = option
                                BubbleConfig.setDoubleTap(context, option)
                            },
                        )
                    }
                }
            }
        },
    )

    ListItem(
        headlineContent = { Text(stringResource(R.string.bubble_menu_section)) },
        supportingContent = { Text(stringResource(R.string.bubble_menu_desc)) },
    )
}

/** Which apps the bubble stays out of the way in. */
@Composable
fun HideInAppsItem() {
    val context = LocalContext.current
    var showDialog by remember { mutableStateOf(false) }
    var hidden by remember { mutableStateOf(BubbleConfig.hiddenApps(context)) }

    ListItem(
        headlineContent = { Text(stringResource(R.string.hidden_apps)) },
        supportingContent = {
            Text(
                if (hidden.isEmpty()) {
                    stringResource(R.string.hidden_apps_desc)
                } else {
                    stringResource(R.string.hidden_apps_count, hidden.size)
                },
            )
        },
        modifier = Modifier.clickable { showDialog = true },
    )

    if (showDialog) {
        HideInAppsDialog(
            onDismiss = {
                showDialog = false
                hidden = BubbleConfig.hiddenApps(context)
                BubbleService.refresh(context)
            },
        )
    }
}

@Composable
private fun HideInAppsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(BubbleConfig.hiddenApps(context)) }
    var hasAccess by remember { mutableStateOf(ForegroundAppWatcher.hasUsageAccess(context)) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { loadLaunchableApps(context) }
    }
    LaunchedEffect(Unit) {
        hasAccess = ForegroundAppWatcher.hasUsageAccess(context)
    }

    val filtered = if (query.isBlank()) {
        apps
    } else {
        apps.filter { it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_list_title)) },
        text = {
            Column {
                if (!hasAccess) {
                    Text(
                        text = stringResource(R.string.hidden_apps_permission),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }) {
                        Text(stringResource(R.string.hidden_apps_grant))
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.app_list_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (filtered.isEmpty()) {
                    Text(
                        text = stringResource(R.string.app_list_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 340.dp)) {
                        items(filtered, key = { it.packageName }) { app ->
                            val checked = selected.contains(app.packageName)
                            ListItem(
                                headlineContent = { Text(app.label) },
                                supportingContent = { Text(app.packageName, style = MaterialTheme.typography.bodySmall) },
                                trailingContent = {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            val updated = if (isChecked) {
                                                selected + app.packageName
                                            } else {
                                                selected - app.packageName
                                            }
                                            selected = updated
                                            BubbleConfig.setHiddenApps(context, updated)
                                        },
                                    )
                                },
                                modifier = Modifier.clickable {
                                    val updated = if (checked) {
                                        selected - app.packageName
                                    } else {
                                        selected + app.packageName
                                    }
                                    selected = updated
                                    BubbleConfig.setHiddenApps(context, updated)
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
        },
    )
}

/** Search engine choice and the local history. */
@Composable
fun SearchSection() {
    val context = LocalContext.current
    var engine by remember { mutableStateOf(SearchConfig.engine(context)) }
    var engineOpen by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(SearchConfig.history(context)) }
    var showHistory by remember { mutableStateOf(false) }

    Text(
        text = stringResource(R.string.search_section),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
    )

    ListItem(
        headlineContent = { Text(stringResource(R.string.search_engine)) },
        supportingContent = { Text(stringResource(R.string.search_engine_desc)) },
        trailingContent = {
            Box {
                TextButton(onClick = { engineOpen = true }) {
                    Text(stringResource(engine.labelRes))
                }
                DropdownMenu(expanded = engineOpen, onDismissRequest = { engineOpen = false }) {
                    SearchEngine.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.labelRes)) },
                            onClick = {
                                engineOpen = false
                                engine = option
                                SearchConfig.setEngine(context, option)
                            },
                        )
                    }
                }
            }
        },
    )

    ListItem(
        headlineContent = { Text(stringResource(R.string.search_history)) },
        supportingContent = {
            Text(
                if (history.isEmpty()) {
                    stringResource(R.string.search_history_desc)
                } else {
                    stringResource(R.string.search_history_count, history.size)
                },
            )
        },
        modifier = Modifier.clickable { showHistory = true },
    )

    if (showHistory) {
        AlertDialog(
            onDismissRequest = { showHistory = false },
            title = { Text(stringResource(R.string.search_history)) },
            text = {
                if (history.isEmpty()) {
                    Text(
                        text = stringResource(R.string.search_history_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(history) { entry ->
                            Text(
                                text = entry,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Normal,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistory = false }) { Text(stringResource(R.string.done)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    SearchConfig.clear(context)
                    history = emptyList()
                    showHistory = false
                }) {
                    Text(stringResource(R.string.search_history_clear))
                }
            },
        )
    }
}
