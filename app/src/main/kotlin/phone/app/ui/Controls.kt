// Pages, settings and sliders
package phone.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import phone.app.R

@Composable
fun ToolScreen(title: String, onClose: () -> Unit, action: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().besideCutout()) {
        TopRow {
            IconAction(R.drawable.ic_back, stringResource(R.string.back), onClose, Modifier.padding(start = 6.dp))
            Caps(title, Modifier.weight(1f).padding(start = 6.dp, end = 12.dp).semantics { heading() }, MaterialTheme.typography.labelLarge)
            action()
        }
        content()
    }
}

@Composable
fun Group(name: Int) = Caps(
    stringResource(name),
    Modifier.padding(horizontal = SidePadding).padding(top = 24.dp, bottom = 4.dp).semantics { heading() },
    MaterialTheme.typography.labelSmall,
    MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
fun Setting(name: Int, note: Int?, isOn: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().toggleable(isOn, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(horizontal = SidePadding, vertical = 10.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(stringResource(name), color = colors.onSurface, style = MaterialTheme.typography.bodyLarge)
            if (note != null) {
                Text(stringResource(note), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        // Flat and square like the rest
        Box(
            Modifier.size(44.dp, 24.dp).background(if (isOn) colors.onSurface else colors.background).border(1.dp, if (isOn) colors.onSurface else colors.onSurfaceVariant).padding(5.dp),
            if (isOn) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(Modifier.size(14.dp).background(if (isOn) colors.background else colors.onSurfaceVariant))
        }
    }
}

// Does something at once
@Composable
fun Press(name: String, note: String, icon: Int? = null, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = SidePadding, vertical = 10.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(name, color = colors.onSurface, style = MaterialTheme.typography.bodyLarge)
            Text(note, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(24.dp), colors.onSurface)
        }
    }
}

@Composable
fun BoxRow(text: String, quiet: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(vertical = 12.dp), Arrangement.spacedBy(2.dp)) {
        Text(text, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
        if (quiet != null) {
            Caps(quiet, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// A thin line with a small square on it. value: 0 to 1; middle: the filled part starts in the middle
@Composable
fun SeekLine(value: Float, onChange: (Float) -> Unit, label: String, modifier: Modifier = Modifier, state: String? = null, middle: Boolean = false) {
    val strong = MaterialTheme.colorScheme.onSurface
    val quiet = MaterialTheme.colorScheme.outlineVariant
    val change by rememberUpdatedState(onChange)
    val at = value.coerceIn(0f, 1f)
    Box(
        modifier
            .padding(horizontal = 4.dp)
            .height(48.dp)
            .fillMaxWidth()
            .semantics {
                contentDescription = label
                if (state != null) stateDescription = state
                progressBarRangeInfo = ProgressBarRangeInfo(at, 0f..1f)
                setProgress {
                    change(it.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(Unit) {
                val knob = 6.dp.toPx()
                detectTapGestures { change(((it.x - knob) / (size.width - 2 * knob)).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                val knob = 6.dp.toPx()
                detectHorizontalDragGestures { event, _ ->
                    event.consume()
                    change(((event.position.x - knob) / (size.width - 2 * knob)).coerceIn(0f, 1f))
                }
            }
            .drawBehind {
                val knob = 6.dp.toPx()
                val y = size.height / 2
                val x = knob + at * (size.width - 2 * knob)
                val from = if (middle) size.width / 2 else knob
                drawLine(quiet, Offset(knob, y), Offset(size.width - knob, y), 1.dp.toPx())
                drawLine(strong, Offset(from, y), Offset(x, y), 2.dp.toPx())
                drawRect(strong, Offset(x - knob, y - knob), Size(2 * knob, 2 * knob))
            },
    )
}

@Composable
fun Modifier.drawBehindLine(isOn: Boolean): Modifier {
    val color = MaterialTheme.colorScheme.onSurface
    return if (isOn) drawBehind { drawRect(color, Offset(12.dp.toPx(), size.height - 2.dp.toPx()), Size(size.width - 24.dp.toPx(), 2.dp.toPx())) } else this
}
