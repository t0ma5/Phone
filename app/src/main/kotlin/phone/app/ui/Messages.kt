// Short messages at the bottom, with "Undo" for what can be taken back
package phone.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import phone.app.R
import androidx.compose.foundation.border

private const val UNDO_TIME = 5_000L

// A new message replaces the one before at once. They never wait in a line: "Undo" would belong to something long ago.
class Messages(private val scope: CoroutineScope, val host: SnackbarHostState, private val undoLabel: String, private val accessibility: AccessibilityManager?) {
    private var job: Job? = null

    // What "Undo" does right now
    private var pending: (() -> Unit)? = null

    // Nobody can see a message then, or press "Undo"
    var isLeft = false

    // When what "Undo" would bring back is gone for good
    fun clear() {
        job?.cancel()
    }

    // At once when it is pressed: a moment later the time could be over, and both would happen
    fun undo() {
        val press = pending
        pending = null
        press?.invoke()
    }

    // done: when "Undo" can't be pressed any more, for whatever reason: time, another message, or the app was left
    fun show(text: String, undo: (() -> Unit)? = null, done: () -> Unit = {}) {
        job?.cancel()
        if (isLeft && undo != null) {
            done()
            return
        }
        var isUndone = false
        val press: (() -> Unit)? = if (undo == null) null else {
            {
                isUndone = true
                undo.invoke()
            }
        }
        pending = press
        val shown = scope.launch {
            if (undo == null) {
                host.showSnackbar(text)
                return@launch
            }
            // Android gives more time to those who asked for it in its settings
            val time = accessibility?.calculateRecommendedTimeoutMillis(UNDO_TIME, containsText = true, containsControls = true) ?: UNDO_TIME
            withTimeoutOrNull(time) { host.showSnackbar(text, undoLabel, duration = SnackbarDuration.Indefinite) }
        }
        job = shown
        // Not at the end of the block above: that never runs if it was cancelled before it began
        shown.invokeOnCompletion {
            if (pending === press) pending = null
            if (!isUndone) done()
        }
    }
}

// Once, at the top of the app, so a message stays when the page changes
@Composable
fun rememberMessages(): Messages {
    val scope = rememberCoroutineScope()
    val undo = stringResource(R.string.undo)
    val accessibility = LocalAccessibilityManager.current
    return remember(scope, undo, accessibility) { Messages(scope, SnackbarHostState(), undo, accessibility) }
}

// What stays below the top row until its reason is gone: "Your storage is full". Two at most.
@Composable
fun Notice(text: String, action: Action? = null) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.page().padding(horizontal = SidePadding, vertical = 6.dp).border(1.dp, colors.outline).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f).padding(vertical = 12.dp).padding(end = 14.dp), colors.onSurface, style = MaterialTheme.typography.bodyMedium)
        if (action != null) {
            Box(Modifier.clickable(role = Role.Button, onClick = action.onClick).heightIn(min = 48.dp).padding(horizontal = 14.dp), Alignment.Center) { Caps(action.text) }
        }
    }
}

// Below the top row while many things are being done. Not a message: those go away and replace each other.
// text: "Copying 12 of 40"
@Composable
fun JobRow(text: String, done: Int, total: Int, cancel: String, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val part = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = SidePadding, end = SidePadding - 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).semantics { progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f) }, colors.onSurface, style = MaterialTheme.typography.bodyMedium)
            Box(Modifier.clickable(role = Role.Button, onClick = onCancel).heightIn(min = 48.dp).padding(horizontal = 12.dp), Alignment.Center) { Caps(cancel) }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(colors.outlineVariant)) {
            Box(Modifier.fillMaxWidth(part).height(2.dp).background(colors.onSurface))
        }
    }
}

// Last in the Box around all pages, with Modifier.align(Alignment.BottomCenter)
@Composable
fun MessageBar(messages: Messages, modifier: Modifier = Modifier) =
    SnackbarHost(messages.host, modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))) { data ->
        Banner(data) {
            messages.undo()
            data.performAction()
        }
    }
