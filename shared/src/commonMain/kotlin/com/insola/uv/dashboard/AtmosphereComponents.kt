package com.insola.uv.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private val TileShape = RoundedCornerShape(24.dp)
private val ControlHeight = 44.dp

/** Dark enough for white text on it; [OutdoorGreen] stays the brighter chart color. */
private val OutsideThumb = Color(0xFF207A3D)

/** Translucent tile on the sky. Tapping it opens the plain-language explanation for its content. */
@Composable
internal fun Tile(
    title: String,
    onInfo: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(LocalSkyPalette.current.card)
            .clickable(onClickLabel = "Explain $title", onClick = onInfo)
            .padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            InfoGlyph()
            Spacer(Modifier.weight(1f))
            trailing()
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

/** Small circled "i" marking tiles that explain themselves; the whole tile is the touch target. */
@Composable
internal fun InfoGlyph() {
    val color = LocalSkyPalette.current.secondary
    Canvas(Modifier.size(14.dp)) {
        val w = 1.3.dp.toPx()
        drawCircle(color, radius = size.minDimension / 2f - w / 2f, style = Stroke(w))
        drawCircle(color, radius = w * 0.75f, center = Offset(center.x, size.height * 0.3f))
        drawLine(
            color,
            Offset(center.x, size.height * 0.47f),
            Offset(center.x, size.height * 0.72f),
            strokeWidth = w,
            cap = StrokeCap.Round,
        )
    }
}

/** Pill of equal-width options with a thumb that slides to the selected one. */
@Composable
internal fun SlidingSelector(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.RadioButton,
) {
    SlidingPill(options, selectedIndex, modifier.selectableGroup()) { index ->
        Modifier.selectable(
            selected = index == selectedIndex,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = role,
            onClick = { onSelect(index) },
        )
    }
}

/** Two-sided switch: tap anywhere to flip it, or swipe the thumb across. */
@Composable
internal fun InsideOutsideToggle(isOutside: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    var dragged by remember { mutableFloatStateOf(0f) }
    SlidingPill(
        options = listOf("Inside", "Outside"),
        selectedIndex = if (isOutside) 1 else 0,
        modifier = modifier
            .draggable(
                state = rememberDraggableState { dragged += it },
                orientation = Orientation.Horizontal,
                onDragStarted = { dragged = 0f },
                onDragStopped = { if (dragged != 0f && (dragged > 0f) != isOutside) onToggle() },
            )
            .toggleable(
                value = isOutside,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
                onValueChange = { onToggle() },
            )
            .semantics {
                contentDescription = "Outside"
                stateDescription = if (isOutside) "You're outside" else "You're inside"
            },
        thumbColor = if (isOutside) OutsideThumb else null,
        thumbContentColor = if (isOutside) Color.White else null,
    )
}

@Composable
private fun SlidingPill(
    options: List<String>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    thumbColor: Color? = null,
    thumbContentColor: Color? = null,
    optionModifier: @Composable (Int) -> Modifier = { Modifier },
) {
    val sky = LocalSkyPalette.current
    val position by animateFloatAsState(
        selectedIndex.toFloat(),
        spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
    )
    val thumb by animateColorAsState(thumbColor ?: if (sky.isDark) sky.content else Color.White)
    val selectedText = thumbContentColor ?: if (sky.isDark) sky.sheet else sky.content
    Row(
        modifier
            .height(ControlHeight)
            .clip(CircleShape)
            .background(sky.fill)
            .padding(4.dp)
            .drawBehind {
                val w = size.width / options.size
                drawRoundRect(thumb, Offset(w * position, 0f), Size(w, size.height), CornerRadius(size.height / 2f))
            }
            .width(IntrinsicSize.Max),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, label ->
            Box(
                optionModifier(index).weight(1f).fillMaxHeight().clip(CircleShape).padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (index == selectedIndex) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (index == selectedIndex) selectedText else sky.content,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Compact filled pill: the primary action when [prominent], a quiet secondary one otherwise. */
@Composable
internal fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    container: Color? = null,
    contentColor: Color? = null,
) {
    val sky = LocalSkyPalette.current
    Box(
        modifier
            .heightIn(min = if (prominent) ControlHeight else 36.dp)
            .clip(CircleShape)
            .background(container ?: if (prominent) sky.content else sky.fill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = if (prominent) 20.dp else 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = contentColor ?: if (prominent) sky.sheet else sky.content,
            maxLines = 1,
        )
    }
}

/** Equal-width skin-tone pills; the selected one gets a ring. */
@Composable
internal fun SwatchRow(swatches: List<Pair<String, Color>>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    val sky = LocalSkyPalette.current
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        swatches.forEachIndexed { index, (label, tone) ->
            val selected = index == selectedIndex
            val ring by animateColorAsState(if (selected) sky.content else sky.content.copy(alpha = 0f))
            Box(
                Modifier
                    .weight(1f)
                    .height(ControlHeight)
                    .border(2.dp, ring, CircleShape)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(tone)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tone.contrastingOnTone(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Rounded progress bar. [stops] are anchored to the full bar width, so the color at the head of the
 * fill always matches the level it has reached. [ticks] mark notable positions along it.
 */
@Composable
internal fun GradientBar(fraction: Float, stops: List<Pair<Float, Color>>, ticks: List<Float> = emptyList()) {
    val sky = LocalSkyPalette.current
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(600, easing = FastOutSlowInEasing))
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(sky.fill, cornerRadius = radius)
        if (shown > 0f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(*stops.toTypedArray(), startX = 0f, endX = size.width),
                size = Size((size.width * shown).coerceAtLeast(size.height), size.height),
                cornerRadius = radius,
            )
        }
        ticks.forEach { x ->
            drawLine(
                color = sky.content.copy(alpha = 0.65f),
                start = Offset(x * size.width, 1.5.dp.toPx()),
                end = Offset(x * size.width, size.height - 1.5.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExplanationSheet(explanation: Explanation, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(explanation.title, style = MaterialTheme.typography.headlineSmall)
            explanation.body.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
            if (explanation.details.isNotEmpty()) {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    explanation.details.forEach {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalSkyPalette.current.secondary,
                        )
                    }
                }
            }
        }
    }
}
