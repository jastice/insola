package com.insola.uv.dashboard

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.insola.uv.domain.Acclimatization
import com.insola.uv.domain.AttenuationTimeline
import com.insola.uv.domain.SkinProfile
import com.insola.uv.domain.SkinSensitivity
import com.insola.uv.domain.Spf
import com.insola.uv.dose.BurnTier
import com.insola.uv.dose.VitaminDModel
import com.insola.uv.location.LocationSource
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * The dashboard, drawn on a full-bleed sky that follows the sun's height. [onSkyDarkChange] tells
 * the platform whether its system-bar icons need to be light; [onUseDeviceLocation] lets it ask for the
 * location permission first.
 */
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    devMode: Boolean = false,
    onSkyDarkChange: (Boolean) -> Unit = {},
    onUseDeviceLocation: () -> Unit = viewModel::useDeviceLocation,
    modifier: Modifier = Modifier,
) {
    // The dashboard always renders — load status is inline, never a blocking gate.
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val elevation = ui.dashboard.solarElevationDeg
    val sky = remember(elevation) { skyPalette(elevation) }
    // Remembered because ColorScheme compares by reference: a fresh copy every recomposition
    // would invalidate the whole themed subtree non-skippably.
    val scheme = remember(sky) { sky.toColorScheme() }
    LaunchedEffect(sky.isDark) { onSkyDarkChange(sky.isDark) }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalSkyPalette provides sky, LocalContentColor provides sky.content) {
            Box(
                modifier.fillMaxSize().background(sky.background).windowInsetsPadding(WindowInsets.safeDrawing),
                contentAlignment = Alignment.TopCenter,
            ) {
                DashboardContent(ui, viewModel, devMode, onUseDeviceLocation, Modifier.widthIn(max = 600.dp).fillMaxSize())
            }
        }
    }
}

/** Material components (sheets, dialogs, time picker, slider) dressed in the current sky. */
private fun SkyPalette.toColorScheme(): ColorScheme {
    val well = fill.compositeOver(sheet)
    return (if (isDark) darkColorScheme() else lightColorScheme()).copy(
        primary = content,
        onPrimary = sheet,
        primaryContainer = well,
        onPrimaryContainer = content,
        secondaryContainer = well,
        onSecondaryContainer = content,
        tertiaryContainer = well,
        onTertiaryContainer = content,
        background = sheet,
        onBackground = content,
        surface = sheet,
        onSurface = content,
        surfaceVariant = well,
        onSurfaceVariant = secondary,
        surfaceContainerLowest = sheet,
        surfaceContainerLow = sheet,
        surfaceContainer = sheet,
        surfaceContainerHigh = sheet,
        surfaceContainerHighest = well,
        surfaceTint = Color.Transparent,
        outline = secondary,
        outlineVariant = well,
    )
}

private enum class DashboardTab(val label: String) { Day("Day"), Skin("Skin") }

@Composable
private fun DashboardContent(
    ui: DashboardUiState,
    viewModel: DashboardViewModel,
    devMode: Boolean,
    onUseDeviceLocation: () -> Unit,
    modifier: Modifier,
) {
    val state = ui.dashboard
    var selectedTab by rememberSaveable { mutableStateOf(DashboardTab.Day) }
    var showLocation by rememberSaveable { mutableStateOf(false) }
    var infoTopic by rememberSaveable { mutableStateOf<InfoTopic?>(null) }
    // Skin-tab "what-if" — a pure preview that stretches the sundial's burn ticks; it never
    // feeds the Day-tab integrals (those are driven only by applied, decaying patches). The SPF
    // choice is scenario-independent; the UV level resets to each scenario's peak.
    var previewSpf by rememberSaveable { mutableStateOf(Spf.Off) }
    // Keyed on the whole day-model (not just dayStart): the estimate→forecast upgrade and fixture
    // switches keep the same local midnight, but each new curve should re-seed the slider at its peak.
    var previewUv by remember(state.day) {
        mutableFloatStateOf(state.skinSummary.peakUv.toFloat())
    }
    // Hidden dev tools, revealed by long-pressing the location header (debug builds only).
    var devToolsVisible by rememberSaveable { mutableStateOf(false) }
    val listPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)

    Column(modifier) {
        Crossfade(selectedTab, Modifier.weight(1f)) { tab ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = listPadding,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (tab) {
                    DashboardTab.Day -> {
                        if (devMode && devToolsVisible) item { DevPanel(viewModel) }
                        item {
                            DayHeader(
                                ui = ui,
                                scenarioName = viewModel.scenarios.firstOrNull { it.day == state.day }?.name,
                                onRefresh = viewModel::refresh,
                                onToggleOutside = viewModel::toggleOutside,
                                onChangeLocation = { showLocation = true },
                                onLongPress = { if (devMode) devToolsVisible = !devToolsVisible },
                            )
                        }
                        ui.error?.let { error ->
                            item { LoadError(error, ui.errorDetail, viewModel::refresh, viewModel::dismissError) }
                        }
                        item { UvToday(ui, viewModel, onInfo = { infoTopic = InfoTopic.Uv }) }
                        item { SunscreenTile(state, viewModel, onInfo = { infoTopic = InfoTopic.Sunscreen }) }
                        item { BurnTile(state, onInfo = { infoTopic = InfoTopic.Burn }) }
                        item { VitaminDTile(state, onInfo = { infoTopic = InfoTopic.VitaminD }) }
                    }
                    DashboardTab.Skin -> {
                        item {
                            SkinTypeTile(state.profile.phototype, viewModel::setPhototype) { infoTopic = InfoTopic.SkinType }
                        }
                        item { TanTile(state.profile, viewModel::setAcclimatization) { infoTopic = InfoTopic.Tan } }
                        item {
                            SkinSummaryChart(
                                summary = state.skinSummary,
                                previewSpf = previewSpf,
                                onPreviewSpfChange = { previewSpf = it },
                                previewUv = previewUv,
                                onPreviewUvChange = { previewUv = it },
                                onInfo = { infoTopic = InfoTopic.SunTime },
                            )
                        }
                    }
                }
            }
        }
        SlidingSelector(
            options = DashboardTab.entries.map { it.label },
            selectedIndex = selectedTab.ordinal,
            onSelect = { selectedTab = DashboardTab.entries[it] },
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp).widthIn(min = 200.dp),
        )
    }

    if (showLocation) {
        LocationSheet(
            chosen = ui.chosenPlace,
            search = viewModel::searchPlaces,
            onChoose = viewModel::choosePlace,
            onUseDeviceLocation = onUseDeviceLocation,
            onDismiss = { showLocation = false },
        )
    }
    infoTopic?.let { topic ->
        ExplanationSheet(explain(topic, state, ui.mode, ui.locationSource), onDismiss = { infoTopic = null })
    }
}

/** Hidden dev tools (debug builds): return to the live forecast, or replay a fixture scenario. */
@Composable
private fun DevPanel(viewModel: DashboardViewModel) {
    val selectedScenarioId by viewModel.selectedScenarioId.collectAsStateWithLifecycle()
    Column {
        Text("Dev scenarios", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selectedScenarioId == null,
                onClick = viewModel::goLive,
                label = { Text("Live forecast") },
            )
            viewModel.scenarios.forEach { scenario ->
                FilterChip(
                    selected = scenario.id == selectedScenarioId,
                    onClick = { viewModel.selectScenario(scenario.id) },
                    label = { Text(scenario.name) },
                )
            }
        }
    }
}

/** Where the forecast is for (tap to change it), refresh, and the inside/outside switch. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DayHeader(
    ui: DashboardUiState,
    scenarioName: String?,
    onRefresh: () -> Unit,
    onToggleOutside: () -> Unit,
    onChangeLocation: () -> Unit,
    onLongPress: () -> Unit,
) {
    val isFixture = ui.mode == DayMode.Fixture
    val title = when {
        isFixture -> scenarioName ?: "Scenario"
        !ui.place.isNullOrBlank() -> ui.place
        else -> "Current location"
    }
    val subtitle = when {
        isFixture -> formatClock(ui.dashboard.nowHour)
        ui.refreshing -> "Updating…"
        ui.isOtherTimeZone -> "${formatClock(ui.dashboard.nowHour)} there now"
        ui.mode == DayMode.LiveEstimate -> "Estimate, clear sky"
        ui.locationSource == LocationSource.Ip || ui.locationSource == LocationSource.Timezone -> "Approximate location"
        else -> null
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(
                    onClickLabel = "Change location",
                    onLongClick = onLongPress,
                    onClick = { if (!isFixture) onChangeLocation() },
                )
                .padding(vertical = 4.dp),
        ) {
            Text(
                if (isFixture) title else "$title ›",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalSkyPalette.current.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // Live modes can re-resolve location + re-fetch; fixtures are pinned.
        if (!isFixture) {
            IconButton(onClick = onRefresh, enabled = !ui.refreshing) {
                if (ui.refreshing) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    // Unicode refresh glyph — avoids a material-icons dependency for one icon.
                    Text(
                        "↻",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { contentDescription = "Refresh forecast" },
                    )
                }
            }
        }
        InsideOutsideToggle(ui.dashboard.isCurrentlyOutside, onToggleOutside)
    }
}

/** Non-blocking load error. The technical cause stays behind "Details", selectable for bug reports. */
@Composable
private fun LoadError(error: String, detail: String?, onRetry: () -> Unit, onDismiss: () -> Unit) {
    var showDetail by rememberSaveable(detail) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(LocalSkyPalette.current.card)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)
            .animateContentSize(),
    ) {
        Text(error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
        if (showDetail && !detail.isNullOrBlank()) {
            SelectionContainer(Modifier.padding(top = 4.dp)) {
                Text(detail, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (!detail.isNullOrBlank() && !showDetail) TextButton({ showDetail = true }) { Text("Details") }
            TextButton(onDismiss) { Text("Dismiss") }
            TextButton(onRetry) { Text("Retry") }
        }
    }
}

/** The current UV, the one-line advice and the day's curve, sitting directly on the sky. */
@Composable
private fun UvToday(ui: DashboardUiState, viewModel: DashboardViewModel, onInfo: () -> Unit) {
    val state = ui.dashboard
    val sky = LocalSkyPalette.current
    var showLog by rememberSaveable { mutableStateOf(false) }
    Column {
        Row(
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClickLabel = "Explain UV index", onClick = onInfo)
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                formatNumber(state.currentUv, 1),
                fontSize = 64.sp,
                lineHeight = 72.sp,
                letterSpacing = (-0.04).em,
                fontWeight = FontWeight.Light,
            )
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(uvBandColor(state.currentUv)))
                    Text(
                        "${uvBandLabel(state.currentUv)} UV",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    InfoGlyph()
                }
                Text(peakLabel(state), style = MaterialTheme.typography.bodySmall, color = sky.secondary)
            }
        }
        Text(sunAdvice(state), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 16.dp))
        UvCurveChart(
            day = state.day,
            nowHour = state.nowHour,
            currentUv = state.currentUv,
            sunriseHour = state.sunriseHour,
            sunsetHour = state.sunsetHour,
            sessions = state.sessions,
            onScrub = { if (ui.mode == DayMode.Fixture) viewModel.setPreviewHour(it) },
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(OutdoorGreen))
            Text("Time outside", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            PillButton(
                label = if (state.sessions.isEmpty()) "Add ›" else "${formatDuration(state.timeOutside)} · Edit ›",
                onClick = { showLog = true },
            )
        }
    }
    if (showLog) {
        OutdoorLogSheet(
            state = state,
            onUpdate = viewModel::updateSession,
            onAdd = viewModel::addSession,
            onRemove = viewModel::removeSession,
            onDismiss = { showLog = false },
        )
    }
}

private fun peakLabel(state: DashboardState): String {
    val peak = state.day.hourlyUv.max()
    val hour = state.day.hourlyUv.indexOf(peak)
    if (peak < 0.1) return "No real sun today"
    val verb = if (hour < state.nowHour) "Peaked" else "Peaks"
    return "$verb at ${formatNumber(peak, 1)} around ${formatClock(hour.toDouble())}"
}

/** SPF levels offered for ad-hoc application — bare skin (`Off`) is never an "apply" choice. */
private val ApplySpfChoices: List<Spf> = listOf(Spf.Spf15, Spf.Spf30, Spf.Spf50)

/** Collapsed to selector + Apply until sunscreen is on; then the fading-protection chart joins. */
@Composable
private fun SunscreenTile(state: DashboardState, viewModel: DashboardViewModel, onInfo: () -> Unit) {
    val timeline = state.attenuation
    val latest = timeline.patches.maxByOrNull { it.appliedAt }?.takeIf { it.expiresAt > state.now }
    var selection by rememberSaveable {
        mutableStateOf(latest?.let { Spf.nearestForTransmittance(it.labelTransmittance) } ?: Spf.Spf30)
    }
    var editTime by rememberSaveable { mutableStateOf(false) }
    val nudge = latest != null && isInReapplyZone(timeline, state.reapplyAdvisor, state.now)
    Tile("Sunscreen", onInfo, Modifier.animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SlidingSelector(
                options = ApplySpfChoices.map { it.factor.toString() },
                selectedIndex = ApplySpfChoices.indexOf(selection),
                onSelect = { selection = ApplySpfChoices[it] },
                modifier = Modifier.weight(1f).semantics { contentDescription = "SPF" },
            )
            ApplyButton(if (latest == null) "Apply" else "Reapply", nudge) { viewModel.applySunscreen(selection) }
        }
        if (latest != null) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val spf = Spf.nearestForTransmittance(latest.labelTransmittance).factor
                Text(
                    "SPF $spf put on at ${state.day.clockAt(latest.appliedAt)}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                PillButton("Change ›", onClick = { editTime = true })
            }
            Spacer(Modifier.height(12.dp))
            AttenuationChart(timeline = timeline, advisor = state.reapplyAdvisor, now = state.now)
        }
    }
    if (editTime && latest != null) {
        SunscreenTimeSheet(state, latest, viewModel, onDismiss = { editTime = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SunscreenTimeSheet(
    state: DashboardState,
    latest: AttenuationTimeline.Patch,
    viewModel: DashboardViewModel,
    onDismiss: () -> Unit,
) {
    var pickTime by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("When did you put it on?", style = MaterialTheme.typography.headlineSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Just now", 15 to "15 min ago", 30 to "30 min ago").forEach { (ago, label) ->
                    PillButton(label, onClick = {
                        viewModel.setLatestSunscreenTime(state.now - ago.minutes)
                        onDismiss()
                    })
                }
            }
            PillButton("Pick a time", onClick = { pickTime = true })
            TextButton(
                onClick = {
                    viewModel.removeLatestSunscreen()
                    onDismiss()
                },
                contentPadding = PaddingValues(0.dp),
            ) { Text("Remove this entry", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (pickTime) {
        TimeDialog(
            title = "When did you put it on?",
            initial = latest.appliedAt,
            day = state.day,
            problem = { if (it > state.now) SessionProblem.InFuture.message else null },
            onConfirm = {
                viewModel.setLatestSunscreenTime(it)
                onDismiss()
            },
            onDismiss = { pickTime = false },
        )
    }
}

@Composable
private fun ApplyButton(label: String, glow: Boolean, onClick: () -> Unit) {
    if (!glow) {
        PillButton(label, onClick, prominent = true)
        return
    }
    val transition = rememberInfiniteTransition(label = "reapplyGlow")
    val pulse by transition.animateFloat(
        initialValue = 0.7f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "reapplyGlowPulse",
    )
    val error = MaterialTheme.colorScheme.error
    PillButton(
        label,
        onClick,
        prominent = true,
        container = error.copy(alpha = pulse),
        contentColor = MaterialTheme.colorScheme.onError,
    )
}

private val BurnStops: List<Pair<Float, Color>> =
    BurnTier.entries.map { burnBarPosition(it.minFractionOfMed).toFloat() to it.color() }

/** The first-reddening limit and the sunburn line. */
private val BurnTicks: List<Float> =
    listOf(BurnTier.VisibleReddening, BurnTier.Sunburn).map { burnBarPosition(it.minFractionOfMed).toFloat() }

@Composable
private fun BurnTile(state: DashboardState, onInfo: () -> Unit) {
    Tile(
        "Burn risk",
        onInfo,
        trailing = { Text(state.burnTier.label, style = MaterialTheme.typography.bodyMedium) },
    ) {
        GradientBar(burnBarPosition(state.budgetPercent / 100.0).toFloat(), BurnStops, BurnTicks)
        Spacer(Modifier.height(8.dp))
        Text(
            "${formatNumber(state.budgetPercent.coerceAtLeast(0.0), 0)}% of your limit for today",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Reddening ${burnTimeLabel(state.timeToFirstReddening)} · Sunburn ${burnTimeLabel(state.timeToSunburn)}",
            style = MaterialTheme.typography.bodySmall,
            color = LocalSkyPalette.current.secondary,
        )
    }
}

private fun burnTimeLabel(time: Duration?): String = when (time) {
    null -> "not today"
    Duration.ZERO -> "reached"
    else -> "in ${formatDuration(time)}"
}

/** Vit-D bar scale: full width = 1.5 SDD so the Sufficient band keeps visible headroom past 1 SDD. */
private const val VITD_BAR_MAX_SDD = 1.5

/** Gradient anchors at the model's bucket boundaries mapped onto the 1.5-SDD bar. */
private val VitaminDStops: List<Pair<Float, Color>> = listOf(
    0f to VitDTrace,
    (VitaminDModel.LOW_MIN_SDD / VITD_BAR_MAX_SDD).toFloat() to VitDLow,
    (VitaminDModel.ADEQUATE_MIN_SDD / VITD_BAR_MAX_SDD).toFloat() to VitDAdequate,
    (VitaminDModel.SUFFICIENT_MIN_SDD / VITD_BAR_MAX_SDD).toFloat() to VitDSufficient,
    1f to VitDSufficient,
)

@Composable
private fun VitaminDTile(state: DashboardState, onInfo: () -> Unit) {
    // Fill matches the bucket: SDD anchored to baseline phototype MED, score attenuated by
    // melanin (acclimatization) — see VitaminDModel.bucket / effectiveYield.
    val effective = VitaminDModel.effectiveYield(state.vitaminDScore, state.profile)
    val fraction = effective / (VITD_BAR_MAX_SDD * VitaminDModel.sddFor(state.profile))
    Tile(
        "Vitamin D",
        onInfo,
        trailing = { Text(vitaminDLabel(state.vitaminDBucket), style = MaterialTheme.typography.bodyMedium) },
    ) {
        GradientBar(fraction.toFloat(), VitaminDStops)
    }
}

@Composable
private fun SkinTypeTile(selected: SkinSensitivity, onSelect: (SkinSensitivity) -> Unit, onInfo: () -> Unit) {
    Tile("Skin type", onInfo) {
        SwatchRow(
            swatches = SkinSensitivity.entries.map { it.name to skinTone(it) },
            selectedIndex = selected.ordinal,
            onSelect = { onSelect(SkinSensitivity.entries[it]) },
        )
        Spacer(Modifier.height(10.dp))
        Text(selected.description, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun TanTile(profile: SkinProfile, onSelect: (Acclimatization) -> Unit, onInfo: () -> Unit) {
    Tile("Tan", onInfo) {
        SwatchRow(
            swatches = Acclimatization.entries.map { it.name to skinTone(profile.phototype, it) },
            selectedIndex = profile.acclimatization.ordinal,
            onSelect = { onSelect(Acclimatization.entries[it]) },
        )
        Spacer(Modifier.height(10.dp))
        Text(profile.acclimatization.description, style = MaterialTheme.typography.bodyMedium)
    }
}
