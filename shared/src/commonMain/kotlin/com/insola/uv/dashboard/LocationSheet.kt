package com.insola.uv.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.insola.uv.location.Place
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** The search service ignores shorter queries. */
private const val MIN_QUERY_LENGTH = 2

/** Wait for a pause in typing rather than searching on every letter. */
private const val TYPING_PAUSE_MILLIS = 350L

private sealed interface SearchState {
    data object Idle : SearchState
    data object Searching : SearchState
    data object Failed : SearchState
    data class Found(val places: List<Place>) : SearchState
}

/** Choose between the phone's location and a city found by name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocationSheet(
    chosen: Place?,
    search: suspend (String) -> List<Place>,
    onChoose: (Place) -> Unit,
    onUseDeviceLocation: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var state by remember { mutableStateOf<SearchState>(SearchState.Idle) }
    LaunchedEffect(query) {
        val name = query.trim()
        if (name.length < MIN_QUERY_LENGTH) {
            state = SearchState.Idle
            return@LaunchedEffect
        }
        delay(TYPING_PAUSE_MILLIS)
        state = SearchState.Searching
        state = try {
            SearchState.Found(search(name))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            SearchState.Failed
        }
    }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .heightIn(min = 420.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Location", style = MaterialTheme.typography.headlineSmall)
            PlaceRow("Use my location", null, selected = chosen == null) { onUseDeviceLocation(); onDismiss() }
            if (chosen != null) PlaceRow(chosen.name, chosen.detail, selected = true, onClick = onDismiss)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Search for a city") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Search,
                ),
            )
            when (val result = state) {
                SearchState.Idle -> Unit
                SearchState.Searching -> SearchHint("Searching…")
                SearchState.Failed -> SearchHint("Couldn't search right now. Check your connection and try again.")
                is SearchState.Found ->
                    if (result.places.isEmpty()) {
                        SearchHint("No place found with that name.")
                    } else {
                        result.places.forEach { place ->
                            PlaceRow(place.name, place.detail, selected = false) { onChoose(place); onDismiss() }
                        }
                    }
            }
        }
    }
}

@Composable
private fun SearchHint(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = LocalSkyPalette.current.secondary,
    modifier = Modifier.padding(vertical = 8.dp),
)

@Composable
private fun PlaceRow(name: String, detail: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = LocalSkyPalette.current.secondary)
            }
        }
        if (selected) Text("✓", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 12.dp))
    }
}
