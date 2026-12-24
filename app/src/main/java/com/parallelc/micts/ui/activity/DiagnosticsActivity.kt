package com.parallelc.micts.ui.activity

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.parallelc.micts.R
import com.parallelc.micts.config.AppConfig
import com.parallelc.micts.trigger.Prerequisites
import com.parallelc.micts.trigger.TriggerEngine
import com.parallelc.micts.trigger.TriggerFailure
import com.parallelc.micts.trigger.TriggerResult
import com.parallelc.micts.ui.theme.MiCTSTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Checks the prerequisites Circle to Search needs and says which one is missing, with a button
 * that opens the matching settings screen.
 */
class DiagnosticsActivity : ComponentActivity() {

    companion object {
        const val EXTRA_FAILURE = "failure_reason"
    }

    private val refreshTick = mutableIntStateOf(0)
    private var failureName: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        failureName = intent.getStringExtra(EXTRA_FAILURE)
        setContent {
            MiCTSTheme {
                DiagnosticsScreen(failureName, refreshTick.intValue)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshTick.intValue = refreshTick.intValue + 1
    }
}

private data class DiagnosticCheck(
    val title: String,
    val ok: Boolean?,
    val detail: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

@Composable
private fun DiagnosticsScreen(failureName: String?, refreshTick: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var lastResult by remember { mutableStateOf<TriggerResult?>(null) }
    val storedResult = remember(refreshTick) { TriggerEngine.lastResult(context) }
    val checks = remember(refreshTick) { buildChecks(context) }

    val banner = failureName?.let { name ->
        val reason = runCatching { TriggerFailure.valueOf(name) }.getOrNull()
        if (reason != null) context.getString(TriggerEngine.messageRes(reason)) else null
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.diagnostics_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.diagnostics_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (banner != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = banner,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = {
                    if (!busy) {
                        busy = true
                        scope.launch {
                            val prefs = context.getSharedPreferences(AppConfig.CONFIG_NAME, Context.MODE_PRIVATE)
                            val vibrate = prefs.getBoolean(
                                AppConfig.KEY_VIBRATE,
                                AppConfig.DEFAULT_CONFIG[AppConfig.KEY_VIBRATE] as Boolean,
                            )
                            val result = withContext(Dispatchers.Default) {
                                TriggerEngine.trigger(context, vibrate)
                            }
                            lastResult = result
                            busy = false
                            if (result is TriggerResult.Failure) {
                                Toast.makeText(
                                    context,
                                    context.getString(TriggerEngine.messageRes(result.reason)),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.diagnostics_run_test))
            }

            Spacer(modifier = Modifier.height(12.dp))
            val shown = lastResult ?: storedResult
            Text(
                text = stringResource(R.string.diagnostics_last_result) + ": " + when (shown) {
                    null -> stringResource(R.string.diagnostics_never)
                    is TriggerResult.Success -> stringResource(R.string.diagnostics_last_ok)
                    is TriggerResult.Failure -> stringResource(
                        R.string.diagnostics_last_fail,
                        stringResource(TriggerEngine.messageRes(shown.reason)),
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
            )

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider()
            checks.forEach { check ->
                CheckRow(check)
                HorizontalDivider()
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CheckRow(check: DiagnosticCheck) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        val icon = when (check.ok) {
            true -> Icons.Default.CheckCircle
            false -> Icons.Default.Warning
            null -> Icons.Default.Info
        }
        val tint = when (check.ok) {
            true -> MaterialTheme.colorScheme.primary
            false -> MaterialTheme.colorScheme.error
            null -> MaterialTheme.colorScheme.onSurfaceVariant
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(text = check.title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = check.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val label = check.actionLabel
            val action = check.onAction
            if (label != null && action != null) {
                TextButton(onClick = action, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text(label)
                }
            }
        }
    }
}

private fun buildChecks(context: Context): List<DiagnosticCheck> {
    val checks = mutableListOf<DiagnosticCheck>()

    val overlay = Prerequisites.overlayGranted(context)
    checks += DiagnosticCheck(
        title = context.getString(R.string.check_overlay),
        ok = overlay,
        detail = context.getString(if (overlay) R.string.check_overlay_ok else R.string.check_overlay_fail),
        actionLabel = if (overlay) null else context.getString(R.string.diagnostics_fix),
        onAction = if (overlay) null else fun() { openOverlaySettings(context) },
    )

    val notifications = Prerequisites.notificationsEnabled(context)
    checks += DiagnosticCheck(
        title = context.getString(R.string.check_notifications),
        ok = notifications,
        detail = context.getString(if (notifications) R.string.check_notifications_ok else R.string.check_notifications_fail),
        actionLabel = if (notifications) null else context.getString(R.string.diagnostics_fix),
        onAction = if (notifications) null else fun() { openNotificationSettings(context) },
    )

    val google = Prerequisites.googleApp(context)
    val versionText = google.versionName ?: "-"
    checks += DiagnosticCheck(
        title = context.getString(R.string.check_google_installed),
        ok = google.installed,
        detail = if (google.installed) {
            context.getString(R.string.check_google_installed_ok, versionText)
        } else {
            context.getString(R.string.check_google_installed_fail)
        },
        actionLabel = if (google.installed) null else context.getString(R.string.diagnostics_fix),
        onAction = if (google.installed) null else fun() { openPlayStore(context) },
    )

    if (google.installed) {
        val major = google.majorVersion
        val newEnough = major != null && major >= Prerequisites.MIN_GOOGLE_MAJOR_VERSION
        checks += DiagnosticCheck(
            title = context.getString(R.string.check_google_outdated),
            ok = newEnough,
            detail = context.getString(
                if (newEnough) R.string.check_google_outdated_ok else R.string.check_google_outdated_fail,
                versionText,
            ),
            actionLabel = if (newEnough) null else context.getString(R.string.diagnostics_fix),
            onAction = if (newEnough) null else fun() { openPlayStore(context) },
        )
    }

    val assistant = Prerequisites.googleIsDefaultAssistant(context)
    checks += DiagnosticCheck(
        title = context.getString(R.string.check_assistant),
        ok = assistant,
        detail = context.getString(if (assistant) R.string.check_assistant_ok else R.string.check_assistant_fail),
        actionLabel = if (assistant) null else context.getString(R.string.diagnostics_fix),
        onAction = if (assistant) null else fun() { openAssistantSettings(context) },
    )

    val vis = Prerequisites.voiceInteractionAvailable()
    checks += DiagnosticCheck(
        title = context.getString(R.string.check_vis),
        ok = vis,
        detail = context.getString(if (vis) R.string.check_vis_ok else R.string.check_vis_fail),
    )

    val battery = Prerequisites.batteryUnrestricted(context)
    checks += DiagnosticCheck(
        title = context.getString(R.string.check_battery),
        ok = battery,
        detail = context.getString(if (battery) R.string.check_battery_ok else R.string.check_battery_fail),
        actionLabel = if (battery) null else context.getString(R.string.diagnostics_fix),
        onAction = if (battery) null else fun() { openBatterySettings(context) },
    )

    val last = TriggerEngine.lastResult(context)
    checks += DiagnosticCheck(
        title = context.getString(R.string.check_cts),
        ok = when (last) {
            null -> null
            is TriggerResult.Success -> true
            is TriggerResult.Failure -> false
        },
        detail = when (last) {
            null -> context.getString(R.string.check_cts_unknown)
            is TriggerResult.Success -> context.getString(R.string.check_cts_ok)
            is TriggerResult.Failure -> context.getString(
                R.string.check_cts_fail,
                context.getString(TriggerEngine.messageRes(last.reason)),
            )
        },
    )

    return checks
}

private fun openOverlaySettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure { openAppSettings(context) }
}

private fun openNotificationSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure { openAppSettings(context) }
}

private fun openAssistantSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure { openAppSettings(context) }
}

private fun openBatterySettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure { openAppSettings(context) }
}

private fun openPlayStore(context: Context) {
    val pkg = Prerequisites.GOOGLE_PACKAGE
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + pkg))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

private fun openAppSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
