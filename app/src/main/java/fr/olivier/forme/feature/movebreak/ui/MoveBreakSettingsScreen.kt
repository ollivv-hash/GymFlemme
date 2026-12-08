package fr.olivier.forme.feature.movebreak.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.olivier.forme.R
import fr.olivier.forme.feature.hydration.ui.clock
import fr.olivier.forme.feature.movebreak.data.MoveBreakSettings
import fr.olivier.forme.feature.movebreak.data.MoveBreakSettingsRepository
import fr.olivier.forme.feature.movebreak.reminder.MoveBreakReminder
import fr.olivier.forme.ui.components.FormeTopBar
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.DayOfWeek
import javax.inject.Inject

/** Réglages › Pause active (V2.31). */
@HiltViewModel
class MoveBreakSettingsViewModel @Inject constructor(
    private val settings: MoveBreakSettingsRepository,
    private val reminder: MoveBreakReminder,
) : ViewModel() {
    val current: StateFlow<MoveBreakSettings?> = settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val writing = Mutex()

    /** Applied to the stored settings, one change at a time: two quick taps both count. */
    fun update(change: (MoveBreakSettings) -> MoveBreakSettings) = viewModelScope.launch {
        writing.withLock { settings.set(change(settings.current())) }
        reminder.reschedule()
    }
}

const val MOVE_BREAK_SWITCH_TAG = "move_break_switch"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MoveBreakSettingsScreen(onBack: () -> Unit, viewModel: MoveBreakSettingsViewModel = hiltViewModel()) {
    val current by viewModel.current.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    // Android 13+: turning it on asks for the notifications; refused, it stays on and says why nothing comes.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) scope.launch { snackbar.showSnackbar(resources.getString(R.string.move_break_permission_denied)) }
    }

    Scaffold(
        topBar = { FormeTopBar(stringResource(R.string.move_break_title), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val s = current ?: return@Scaffold
        Column(Modifier.padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.move_break_intro), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
            ListItem(
                headlineContent = { Text(stringResource(R.string.move_break_switch)) },
                trailingContent = { Switch(checked = s.enabled, onCheckedChange = null) },
                modifier = Modifier.testTag(MOVE_BREAK_SWITCH_TAG).toggleable(value = s.enabled, role = Role.Switch) { on ->
                    viewModel.update { it.copy(enabled = on) }
                    val needsPermission = on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    if (needsPermission) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                },
            )
            if (s.enabled) {
                Text(stringResource(R.string.move_break_hours, clock(s.startMinutes), clock(s.endMinutes)), modifier = Modifier.padding(top = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { picking = "start" }) { Text(stringResource(R.string.move_break_start) + " " + clock(s.startMinutes)) }
                    OutlinedButton(onClick = { picking = "end" }) { Text(stringResource(R.string.move_break_end) + " " + clock(s.endMinutes)) }
                }
                Text(stringResource(R.string.move_break_interval), modifier = Modifier.padding(top = 12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoveBreakSettings.INTERVALS.forEach { minutes ->
                        FilterChip(s.intervalMinutes == minutes, { viewModel.update { it.copy(intervalMinutes = minutes) } }, { Text(stringResource(R.string.move_break_interval_value, minutes)) })
                    }
                }
                Text(stringResource(R.string.move_break_days), modifier = Modifier.padding(top = 12.dp))
                val short = stringArrayResource(R.array.move_break_days_short)
                val long = stringArrayResource(R.array.move_break_days_long)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DayOfWeek.entries.forEach { day ->
                        val on = day in s.days
                        FilterChip(
                            selected = on,
                            // The last day cannot be removed: no day at all is the switch's job.
                            onClick = { viewModel.update { if (day !in it.days) it.copy(days = it.days + day) else if (it.days.size > 1) it.copy(days = it.days - day) else it } },
                            label = { Text(short[day.value - 1]) },
                            modifier = Modifier.semantics { contentDescription = long[day.value - 1] },
                        )
                    }
                }
                Text(
                    stringResource(R.string.move_break_rules),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            Text(
                stringResource(R.string.move_break_indicative),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
        picking?.let { which ->
            val minutes = if (which == "start") s.startMinutes else s.endMinutes
            val state = rememberTimePickerState(minutes / 60, minutes % 60, is24Hour = true)
            AlertDialog(
                onDismissRequest = { picking = null },
                title = { Text(stringResource(if (which == "start") R.string.move_break_start else R.string.move_break_end)) },
                text = { TimePicker(state) },
                confirmButton = {
                    TextButton(onClick = {
                        val picked = state.hour * 60 + state.minute
                        viewModel.update { if (which == "start") it.copy(startMinutes = picked) else it.copy(endMinutes = picked) }
                        picking = null
                    }) { Text(stringResource(R.string.move_break_ok)) }
                },
                dismissButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.move_break_cancel)) } },
            )
        }
    }
}
