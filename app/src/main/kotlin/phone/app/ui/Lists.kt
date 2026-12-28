// Lists of text: rows, check boxes, search, selecting, swiping away. Moving is in Reorder.kt, a filter by tags is Tabs in Parts.kt.
package phone.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.launch
import phone.app.R
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign

// The top row of the first page. status: a word or two such as "Offline", null when all is well.
@Composable
fun TitleRow(title: String, status: String? = null, icons: @Composable RowScope.() -> Unit) = TopRow {
    Caps(title, Modifier.padding(start = SidePadding, end = 12.dp).semantics { heading() }, MaterialTheme.typography.labelLarge)
    Caps(status.orEmpty(), Modifier.weight(1f), MaterialTheme.typography.labelSmall, MaterialTheme.colorScheme.onSurfaceVariant)
    icons()
}

// In the place of the title row while searching. The back button should close it too.
@Composable
fun SearchRow(words: String, onWords: (String) -> Unit, label: String, closeLabel: String, onClose: () -> Unit) = TopRow {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    PlainField(words, onWords, label, Modifier.weight(1f).padding(start = SidePadding).focusRequester(focus), label, KeyboardOptions(imeAction = ImeAction.Search))
    IconAction(R.drawable.ic_close, closeLabel, onClose)
}

// In the place of the title row while selecting. count: "3 selected"
@Composable
fun SelectionRow(count: String, closeLabel: String, onClose: () -> Unit, actions: @Composable RowScope.() -> Unit) = TopRow {
    IconAction(R.drawable.ic_close, closeLabel, onClose, Modifier.padding(start = 6.dp))
    Caps(count, Modifier.weight(1f).padding(start = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, MaterialTheme.typography.labelLarge)
    actions()
}

// Only what it looks like. What is around it reacts.
@Composable
fun Square(checked: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.size(18.dp).border(1.dp, if (checked) colors.outlineVariant else colors.outline), Alignment.Center) {
        if (checked) {
            Box(Modifier.size(8.dp).background(colors.outline))
        }
    }
}

// Beside a text that can be edited, so only the square reacts. It is small, the area that reacts is 48 high.
@Composable
fun CheckSquare(checked: Boolean, label: String, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Box(
        Modifier
            .toggleable(checked, enabled, Role.Checkbox, onValueChange = onChange)
            .semantics { contentDescription = label }
            .size(width = 34.dp, height = 48.dp),
        Alignment.CenterStart,
    ) {
        Square(checked)
    }
}

// A line, a name, and at the right a few words about it ("4 open").
// isBad: info says that something went wrong, note says why. selected: null while nothing can be selected. onSwipe: must offer "Undo". drag: Modifier.dragToMove of Reorder.kt.
// actions: "Delete", "Move up" and "Move down" for those who can't swipe or drag.
@Composable
fun ListRow(
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    info: String? = null,
    note: String? = null,
    isBad: Boolean = false,
    selected: Boolean? = null,
    onSwipe: (() -> Unit)? = null,
    drag: Modifier = Modifier,
    actions: List<CustomAccessibilityAction> = emptyList(),
) {
    val colors = MaterialTheme.colorScheme
    val react = if (selected == null) Modifier.clickable(onClick = onClick) else Modifier.toggleable(selected, role = Role.Checkbox) { onClick() }
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider(Modifier.padding(horizontal = SidePadding), color = colors.outlineVariant)
        Row(
            // In this order: a drag inside the click ends the click
            Modifier
                .swipeAway(onSwipe != null && selected == null) { onSwipe?.invoke() }
                .then(react)
                .then(drag)
                .semantics { if (selected == null) customActions = actions }
                .fillMaxWidth()
                .padding(horizontal = SidePadding, vertical = 14.dp),
            Arrangement.spacedBy(14.dp),
        ) {
            if (selected != null) {
                Square(selected, Modifier.padding(top = 3.dp))
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(name, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                if (note != null) {
                    Text(note, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (info != null) {
                Caps(info, Modifier.padding(top = 4.dp), MaterialTheme.typography.labelSmall, if (isBad) colors.error else colors.onSurfaceVariant)
            }
        }
    }
}

// For forms and boxes. On a page of its own text needs no border: PlainField.
// problem: what is wrong and how to put it right. What was typed stays.
@Composable
fun LineField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    problem: String? = null,
    keyboard: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
    onDone: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.bodySmall
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        Text(label, color = colors.onSurfaceVariant, style = small)
        PlainField(
            value, onChange, label,
            Modifier
                .semantics { if (problem != null) error(problem) }
                .fillMaxWidth()
                // Stronger than other lines: people must see where to type
                .border(1.dp, if (problem != null) colors.error else colors.outline)
                .padding(14.dp),
            placeholder, keyboard, KeyboardActions { onDone() },
        )
        if (problem != null) {
            Text(problem, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, colors.error, style = small)
        }
    }
}

// The first time there is nothing, the first step is here too. For "Nothing found" or an empty bin use Empty.
@Composable
fun EmptyStart(text: String, first: Action, second: Action? = null) =
    WithSteps(listOfNotNull(first, second)) { Caps(text, color = MaterialTheme.colorScheme.onSurfaceVariant) }

// What happened, as a sentence, and "Try again"
@Composable
fun FailedPage(text: String, again: Action) = WithSteps(listOf(again)) {
    Text(text, Modifier.widthIn(max = 320.dp), MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun WithSteps(steps: List<Action>, words: @Composable () -> Unit) {
    Column(Modifier.page().padding(SidePadding).padding(top = 140.dp), Arrangement.spacedBy(24.dp), Alignment.CenterHorizontally) {
        words()
        // Below each other with large text
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            steps.forEachIndexed { i, step -> LineButton(step.text, step.onClick, strong = i == 0) }
        }
    }
}

// Swiped far enough to one side, something happens. The word beside the row tells what, and gets bright once it is far enough.
// Only the way counts, not the speed: a quick flick while scrolling does nothing.
// onLeft: the row goes away, so it must offer "Undo". It returns false if nothing came of it. onRight: the row comes back.
// Those who can't swipe need the same as customActions or in a menu.
@Composable
fun SwipeRow(enabled: Boolean, leftWord: String, onLeft: () -> Boolean, rightWord: String, onRight: () -> Unit, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(1) }
    val left by rememberUpdatedState(onLeft)
    val right by rememberUpdatedState(onRight)
    val canSwipe by rememberUpdatedState(enabled)
    // -1: to the left, 1: to the right
    val side by remember { derivedStateOf { sign(offset.value).toInt() } }
    val isFar by remember { derivedStateOf { abs(offset.value) >= width * 0.4f } }
    Box(Modifier.fillMaxWidth()) {
        if (side != 0) {
            Box(Modifier.matchParentSize().padding(horizontal = SidePadding).clearAndSetSemantics {}, if (side < 0) Alignment.CenterEnd else Alignment.CenterStart) {
                Caps(if (side < 0) leftWord else rightWord, color = if (isFar) colors.onSurface else colors.onSurfaceVariant)
            }
        }
        Box(
            Modifier
                .onSizeChanged { width = it.width.coerceAtLeast(1) }
                .pointerInput(Unit) {
                    val back: () -> Unit = { scope.launch { offset.animateTo(0f) } }
                    detectHorizontalDragGestures(
                        onDragCancel = back,
                        onDragEnd = {
                            when {
                                abs(offset.value) < width * 0.4f -> back()
                                offset.value > 0 -> {
                                    right()
                                    back()
                                }
                                else -> scope.launch {
                                    offset.animateTo(-width.toFloat(), tween(120))
                                    if (left()) offset.snapTo(0f) else offset.animateTo(0f)
                                }
                            }
                        },
                    ) { change, amount ->
                        if (canSwipe) {
                            change.consume()
                            scope.launch { offset.snapTo((offset.value + amount).coerceIn(-width.toFloat(), width.toFloat())) }
                        }
                    }
                }
                .graphicsLayer { translationX = offset.value }
                .background(colors.background),
        ) { content() }
    }
}

// Swiped to either side far enough, it goes away. Always the same modifiers, also when off: taking some away would
// break off a drag that is going on.
@Composable
fun Modifier.swipeAway(enabled: Boolean, onAway: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val away by rememberUpdatedState(onAway)
    val canSwipe by rememberUpdatedState(enabled)
    return pointerInput(Unit) {
        val back: () -> Unit = { scope.launch { offset.animateTo(0f) } }
        detectHorizontalDragGestures(
            onDragCancel = back,
            onDragEnd = {
                if (abs(offset.value) < size.width * 0.35f) {
                    back()
                } else {
                    scope.launch {
                        offset.animateTo(size.width * sign(offset.value), tween(120))
                        away()
                        offset.snapTo(0f)
                    }
                }
            },
        ) { change, amount ->
            if (canSwipe) {
                change.consume()
                scope.launch { offset.snapTo(offset.value + amount) }
            }
        }
    }.graphicsLayer {
        translationX = offset.value
        alpha = 1f - (abs(offset.value) / size.width.coerceAtLeast(1f)).coerceAtMost(1f)
    }
}
