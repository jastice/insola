package com.insola.uv.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.insola.uv.domain.OutdoorSession
import com.insola.uv.domain.UvDay
import kotlinx.datetime.Instant
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Which time is being picked. Adding an entry walks through [AddStart], then [AddEnd]. */
private sealed interface LogEdit {
    data class Start(val index: Int) : LogEdit
    data class End(val index: Int) : LogEdit
    data object AddStart : LogEdit
    data class AddEnd(val start: Instant) : LogEdit
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OutdoorLogSheet(
    state: DashboardState,
    onUpdate: (Int, OutdoorSession) -> Unit,
    onAdd: (OutdoorSession) -> Unit,
    onRemove: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var edit by remember { mutableStateOf<LogEdit?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Time outside today", style = MaterialTheme.typography.headlineSmall)
            Text(
                if (state.sessions.isEmpty()) "Nothing logged yet." else "Tap a time to change it.",
                style = MaterialTheme.typography.bodyMedium,
                color = LocalSkyPalette.current.secondary,
            )
            state.sessions.forEachIndexed { index, session ->
                SessionRow(
                    session = session,
                    state = state,
                    onEditStart = { edit = LogEdit.Start(index) },
                    onEditEnd = { edit = LogEdit.End(index) },
                    onRemove = { onRemove(index) },
                )
            }
            PillButton("Add entry", onClick = { edit = LogEdit.AddStart }, Modifier.padding(top = 8.dp), prominent = true)
        }
    }
    LogTimeDialog(edit, state, onUpdate, onAdd) { edit = it }
}

@Composable
private fun SessionRow(
    session: OutdoorSession,
    state: DashboardState,
    onEditStart: () -> Unit,
    onEditEnd: () -> Unit,
    onRemove: () -> Unit,
) {
    val start = state.day.clockAt(session.start)
    val end = session.end?.let { state.day.clockAt(it) } ?: "now"
    val length = (session.effectiveEnd(state.now) - session.start).coerceAtLeast(0.minutes)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PillButton(start, onEditStart, Modifier.semantics { contentDescription = "Went out at $start. Change" })
        Text("to", style = MaterialTheme.typography.bodyMedium)
        PillButton(end, onEditEnd, Modifier.semantics { contentDescription = "Came back in: $end. Change" })
        Text(
            formatDuration(length),
            style = MaterialTheme.typography.bodyMedium,
            color = LocalSkyPalette.current.secondary,
            modifier = Modifier.weight(1f).padding(start = 4.dp),
        )
        IconButton(onClick = onRemove) {
            Text(
                "×",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { contentDescription = "Delete entry from $start to $end" },
            )
        }
    }
}

@Composable
private fun LogTimeDialog(
    edit: LogEdit?,
    state: DashboardState,
    onUpdate: (Int, OutdoorSession) -> Unit,
    onAdd: (OutdoorSession) -> Unit,
    onEdit: (LogEdit?) -> Unit,
) {
    val now = state.now
    fun others(index: Int) = state.sessions.filterIndexed { i, _ -> i != index }
    when (edit) {
        null -> Unit
        is LogEdit.Start -> state.sessions.getOrNull(edit.index)?.let { session ->
            TimeDialog(
                title = "When did you go out?",
                initial = session.start,
                day = state.day,
                problem = { sessionProblem(session.copy(start = it), others(edit.index), now)?.message },
                onConfirm = { onUpdate(edit.index, session.copy(start = it)); onEdit(null) },
                onDismiss = { onEdit(null) },
            )
        }
        is LogEdit.End -> state.sessions.getOrNull(edit.index)?.let { session ->
            TimeDialog(
                title = "When did you come back in?",
                initial = session.effectiveEnd(now),
                day = state.day,
                problem = { sessionProblem(session.copy(end = it), others(edit.index), now)?.message },
                onConfirm = { onUpdate(edit.index, session.copy(end = it)); onEdit(null) },
                onDismiss = { onEdit(null) },
            )
        }
        LogEdit.AddStart -> TimeDialog(
            title = "When did you go out?",
            initial = maxOf(now - 1.hours, state.day.dayStart),
            day = state.day,
            confirmLabel = "Next",
            // The end isn't known yet: only reject a start that no end could make valid.
            problem = { start ->
                val inside = state.sessions.any { start >= it.start && start < it.effectiveEnd(now) }
                when {
                    start >= now -> SessionProblem.InFuture.message
                    inside -> SessionProblem.Overlaps.message
                    else -> null
                }
            },
            onConfirm = { onEdit(LogEdit.AddEnd(it)) },
            onDismiss = { onEdit(null) },
        )
        is LogEdit.AddEnd -> TimeDialog(
            title = "When did you come back in?",
            initial = minOf(edit.start + 30.minutes, now),
            day = state.day,
            problem = { sessionProblem(OutdoorSession(edit.start, it), state.sessions, now)?.message },
            onConfirm = { onAdd(OutdoorSession(edit.start, it)); onEdit(null) },
            onDismiss = { onEdit(null) },
        )
    }
}

/** 24-hour time picker for a moment on [day]. Explains right away when the picked time can't be saved. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(
    title: String,
    initial: Instant,
    day: UvDay,
    problem: (Instant) -> String?,
    onConfirm: (Instant) -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String = "Save",
) {
    val initialMinutes = remember(title, initial) { ((initial - day.dayStart).inWholeMinutes).toInt().coerceIn(0, 24 * 60 - 1) }
    val picker = key(title) {
        rememberTimePickerState(initialMinutes / 60, initialMinutes % 60, is24Hour = true)
    }
    val picked = day.dayStart + picker.hour.hours + picker.minute.minutes
    val message = problem(picked)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                TimePicker(picker)
                Text(
                    message.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    minLines = 1,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(picked) }, enabled = message == null) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Clock time on [this] day's clock. Wraps for entries just before it, seen from a place where it's already tomorrow. */
internal fun UvDay.clockAt(instant: Instant): String =
    formatClock(((instant - dayStart).inWholeMilliseconds / 3_600_000.0).mod(24.0))
