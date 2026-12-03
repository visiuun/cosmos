package dev.vis.cosmos.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.vis.cosmos.R
import dev.vis.cosmos.data.update.Release
import dev.vis.cosmos.data.update.Updater
import dev.vis.cosmos.ui.theme.Symbol
import dev.vis.cosmos.ui.theme.Symbols
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class UpdateUi(
    val release: Release? = null,
    val progress: Float? = null,
    val message: String? = null,
    val dismissed: Boolean = false,
    val checking: Boolean = false,
)

/** Drives update checks, downloads and installs; shared by the start-up check and Settings. */
class UpdateController(private val context: Context, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(UpdateUi())
    val state: StateFlow<UpdateUi> = _state.asStateFlow()

    fun checkOnStart() {
        if (Updater.checkDue(context)) check(manual = false)
    }

    fun check(manual: Boolean) {
        if (_state.value.checking) return
        _state.value = _state.value.copy(checking = true, message = null)
        scope.launch {
            val r = runCatching { Updater.check(context) }
            _state.value = r.fold(
                onSuccess = { rel ->
                    if (rel != null) UpdateUi(release = rel)
                    else UpdateUi(message = if (manual) context.getString(R.string.update_latest, Updater.currentVersion) else null)
                },
                onFailure = { UpdateUi(message = if (manual) context.getString(R.string.update_check_failed, it.message.orEmpty()) else null) },
            )
        }
    }

    fun later() {
        _state.value = _state.value.copy(dismissed = true)
    }

    fun update() {
        val rel = _state.value.release ?: return
        if (!Updater.canInstall(context)) {
            _state.value = _state.value.copy(message = context.getString(R.string.update_allow_install))
            Updater.openInstallPermissionSettings(context)
            return
        }
        scope.launch {
            runCatching {
                val apk = Updater.download(context, rel) { p -> _state.value = _state.value.copy(progress = p) }
                Updater.install(context, apk)
            }.onFailure { _state.value = _state.value.copy(progress = null, message = context.getString(R.string.update_failed, it.message.orEmpty())) }
        }
    }
}

@Composable
fun UpdateDialog(u: UpdateUi, onUpdate: () -> Unit, onLater: () -> Unit) {
    val r = u.release ?: return
    if (u.dismissed) return
    val busy = u.progress != null
    AlertDialog(
        onDismissRequest = { if (!busy) onLater() },
        icon = { Symbol(Symbols.Download, contentDescription = null) },
        title = { Text(stringResource(R.string.update_available)) },
        text = {
            Column {
                Text(stringResource(R.string.update_ready, r.version, Updater.currentVersion), style = MaterialTheme.typography.bodyMedium)
                if (r.notes.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        r.notes.take(1500),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                    )
                }
                u.progress?.let { p ->
                    Spacer(Modifier.height(16.dp))
                    LinearWavyProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                }
                if (!busy && u.message != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(u.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        confirmButton = {
            Button(onClick = onUpdate, enabled = !busy) {
                Text(if (busy) stringResource(R.string.update_downloading, ((u.progress ?: 0f) * 100).toInt()) else stringResource(R.string.update_update))
            }
        },
        dismissButton = { TextButton(onClick = onLater, enabled = !busy) { Text(stringResource(R.string.update_later)) } },
    )
}
