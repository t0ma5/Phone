// What is on the screen during a call. Everything shown is what Android reports, never what was pressed.
package phone.app.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import phone.app.MainActivity
import phone.app.PhoneApp
import phone.app.R
import phone.app.calls.Info
import phone.app.calls.Phase
import phone.app.calls.Way
import phone.app.calls.WayKind
import phone.app.data.block
import phone.app.data.canRemindOf

// The only colors of the app, by decision of the owner: these must be found half asleep. White on them: 6.3 and 5.1 to 1.
private val Red = Color(0xFFB03030)
private val Green = Color(0xFF2E7D32)

@Composable
fun nameOf(app: PhoneApp, info: Info): String = when {
    info.isConference -> stringResource(R.string.conference)
    info.isVoicemail -> stringResource(R.string.voicemail)
    else -> nameOf(app, info.number)
}

fun wordOf(info: Info) = when (info.phase) {
    Phase.RINGING -> if (info.isSilent) R.string.silent_call else R.string.incoming_call
    Phase.CHOOSING_SIM -> R.string.which_sim
    Phase.DIALING -> R.string.calling
    Phase.ACTIVE -> R.string.ongoing_call
    Phase.HELD -> R.string.on_hold
    Phase.ENDING, Phase.ENDED -> R.string.call_ended
}

// Counts along. since: 0 = not known.
@Composable
fun lengthSince(since: Long): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) {
        while (true) {
            now = System.currentTimeMillis()
            // At the moment the second changes
            delay(1000 - (now - since).mod(1000L))
        }
    }
    return if (since <= 0) "" else length(((now - since) / 1000).coerceAtLeast(0))
}

// isLocked: whoever has the phone then may not be its owner
@Composable
fun CallScreens(app: PhoneApp, isLocked: () -> Boolean, leave: () -> Unit) {
    val picked = app.calls.picked
    val main = picked.main
    val ended = app.calls.ended
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().besideCutout(), Alignment.TopCenter) {
        when {
            main != null -> CallPage(app, main, picked.others, isLocked)
            ended != null -> AfterPage(app, ended.info, isLocked) {
                app.calls.ended = null
                leave()
            }
            else -> LaunchedEffect(Unit) { leave() }
        }
    }
}

@Composable
private fun CallPage(app: PhoneApp, main: Info, others: List<Info>, isLocked: () -> Boolean) {
    val calls = app.calls
    LaunchedEffect(main.number, others) { app.contacts.load((others + main).map { it.number }) }

    // The screen must not go dark while it rings
    val view = LocalView.current
    val isRinging = main.phase == Phase.RINGING
    DisposableEffect(isRinging) {
        view.keepScreenOn = isRinging
        onDispose { view.keepScreenOn = false }
    }

    main.waitingTones?.let { tones ->
        Question(
            stringResource(R.string.send_tones, tones), stringResource(R.string.send_tones_text), stringResource(R.string.send),
            { calls.sendWaitingTones(main.id, false) }, { calls.sendWaitingTones(main.id, true) },
        )
    }

    when (main.phase) {
        Phase.RINGING -> Ringing(app, main, others)
        Phase.CHOOSING_SIM -> ChooseSim(app, main)
        else -> Talking(app, main, others, isLocked)
    }
}

@Composable
private fun ColumnScope.Who(app: PhoneApp, info: Info, below: String) {
    val colors = MaterialTheme.colorScheme
    val known = app.contacts.known(info.number)
    val sim = if (app.sims.areSeveral) app.sims.find(info.sim)?.name else null
    if (sim != null) Caps(sim, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    val photo = rememberPhoto(app, known?.photo.orEmpty())
    if (photo != null) Image(photo, null, Modifier.size(128.dp), contentScale = ContentScale.Crop)
    Text(
        nameOf(app, info), Modifier.semantics { heading() }, colors.onSurface, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.sp, lineHeight = 36.sp),
    )
    if (known != null) {
        Text(
            listOf(known.kind, app.numbers.pretty(info.number)).filter { it.isNotEmpty() }.joinToString(" · "),
            color = colors.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
        )
    }
    val note = app.noteOf(info.number)
    if (note.isNotEmpty()) {
        Text(note, color = colors.onSurface, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
    }
    // Not each second for a screen reader
    Text(
        below, if (info.phase == Phase.ACTIVE) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        colors.onSurface, style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun rememberPhoto(app: PhoneApp, address: String): ImageBitmap? {
    var photo by remember(address) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(address) { if (address.isNotEmpty()) photo = io { app.contacts.photo(address, 384) }?.asImageBitmap() }
    return photo
}

// middle is at the bottom, above the big buttons. If there is no room, for example with the phone held sideways, everything but
// the big buttons scrolls: those must always be there.
@Composable
private fun CallColumn(top: @Composable ColumnScope.() -> Unit, middle: @Composable ColumnScope.() -> Unit, buttons: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.page().fillMaxSize().padding(horizontal = SidePadding)) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val room = maxHeight
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = room), Arrangement.SpaceBetween) {
                Column(Modifier.fillMaxWidth().padding(top = if (room < 360.dp) 12.dp else 48.dp, bottom = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally, top)
                Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), content = middle)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 24.dp), Arrangement.spacedBy(24.dp), content = buttons)
    }
}

// Words in narrow buttons grow with the font of the phone, but only until they would be divided
@Composable
private fun UpTo(scale: Float, content: @Composable () -> Unit) {
    val now = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides if (now.fontScale > scale) Density(now.density, scale) else now, content = content)
}

@Composable
private fun Ringing(app: PhoneApp, main: Info, others: List<Info>) {
    val calls = app.calls
    var isWriting by remember(main.id) { mutableStateOf(false) }
    var isReminding by remember(main.id) { mutableStateOf(false) }
    if (isReminding) {
        ReminderBox(app, main.number, { isReminding = false }) { at ->
            isReminding = false
            app.reminders.set(main.number, at)
            app.notifications.forgetReminder(main.number)
            calls.end(main.id)
        }
    }
    if (isWriting) {
        ActionBox(stringResource(R.string.send_message), nameOf(app, main), { isWriting = false }, listOf(Action(stringResource(R.string.cancel)) { isWriting = false })) {
            Column {
                for (reply in repliesOf(app)) BoxRow(reply, null) {
                    isWriting = false
                    calls.decline(main.id, reply)
                }
            }
        }
    }
    CallColumn({
        Who(app, main, stringResource(wordOf(main)))
        Others(app, others)
    }, {
        val silence: @Composable (Modifier) -> Unit = { modifier ->
            LineButton(
                stringResource(R.string.silence),
                {
                    calls.silence(main.id)
                    app.dialing.silence()
                },
                modifier, enabled = !main.isSilent,
            )
        }
        val write: @Composable (Modifier) -> Unit = { modifier -> LineButton(stringResource(R.string.send_message), { isWriting = true }, modifier) }
        val canWrite = main.canDeclineWithText && main.number.isNotEmpty()
        // Declines too. Without notifications nobody would be reminded.
        val remind: @Composable (Modifier) -> Unit = { modifier -> LineButton(stringResource(R.string.remind_me), { isReminding = true }, modifier) }
        val canRemind = canRemindOf(main.number) && app.notifications.canRemind
        val buttons = listOfNotNull(silence, if (canRemind) remind else null, if (canWrite) write else null)
        // Below each other with large text, all in one row with the phone held sideways
        val inRow = if (LocalDensity.current.fontScale > 1.3f) 1 else if (LocalConfiguration.current.screenWidthDp >= 600) 3 else 2
        for (some in buttons.chunked(inRow)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                for (one in some) one(Modifier.weight(1f).fillMaxHeight())
            }
        }
        Spacer(Modifier.size(12.dp))
    }) {
        BigButton(R.string.decline, R.drawable.ic_hangup, Red) { calls.end(main.id) }
        BigButton(R.string.answer, R.drawable.ic_call, Green) { calls.answer(main.id) }
    }
}

@Composable
private fun RowScope.BigButton(text: Int, icon: Int, color: Color, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).background(color).clickable(role = Role.Button, onClick = onClick).heightIn(min = 88.dp).padding(horizontal = 4.dp, vertical = 12.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), null, Modifier.size(28.dp), Color.White)
        UpTo(1.5f) { Caps(stringResource(text), color = Color.White) }
    }
}

// Android asks which SIM card, for example for a call that another app started
@Composable
private fun ChooseSim(app: PhoneApp, main: Info) {
    var always by remember(main.id) { mutableStateOf(false) }
    // Those that Android offers, otherwise all
    val sims = main.sims.ifEmpty { app.sims.all.map { it.handle } }
    LaunchedEffect(Unit) { app.sims.look() }
    CallColumn({
        Who(app, main, stringResource(R.string.which_sim))
        Spacer(Modifier.size(16.dp))
        sims.forEachIndexed { i, sim ->
            LineButton(
                app.sims.find(sim)?.name ?: "SIM ${i + 1}",
                {
                    if (always) app.settings.setSimFor(app.numbers.key(main.number), sim.id)
                    app.calls.choose(main.id, sim)
                },
                Modifier.fillMaxWidth(), strong = true,
            )
        }
        if (main.number.isNotEmpty()) CheckRow(stringResource(R.string.always_sim), always) { always = it }
    }, {}) {
        BigButton(R.string.hang_up, R.drawable.ic_hangup, Red) { app.calls.end(main.id) }
    }
}

@Composable
private fun Talking(app: PhoneApp, main: Info, others: List<Info>, isLocked: () -> Boolean) {
    val calls = app.calls
    val sound = calls.sound
    var hasKeys by remember(main.id) { mutableStateOf(false) }
    var typed by remember(main.id) { mutableStateOf("") }
    var isChoosingSound by remember { mutableStateOf(false) }
    var showsPeople by remember(main.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val tones = remember(main.id) { Mutex() }
    val page = LocalActivity.current ?: app
    BackHandler(hasKeys) { hasKeys = false }

    if (isChoosingSound) SoundBox(sound.ways, sound.now, { isChoosingSound = false }) {
        isChoosingSound = false
        calls.send(it)
    }
    val members = main.members.mapNotNull(calls::find)
    if (showsPeople && members.isNotEmpty()) PeopleBox(app, members) { showsPeople = false }

    val isActive = main.phase == Phase.ACTIVE
    val canTalk = isActive || main.phase == Phase.HELD
    CallColumn({
        Who(app, main, if (isActive) lengthSince(main.since) else stringResource(wordOf(main)))
        if (typed.isNotEmpty() && hasKeys) Text(typed, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall)
        Others(app, others)
    }, {
        if (hasKeys) {
            // Android plays the tone itself
            PadKeys(hasSound = false) { key ->
                typed += key
                scope.launch {
                    // One after the other, or a fast second key would be cut off
                    tones.withLock {
                        calls.startTone(main.id, key)
                        try {
                            delay(150)
                        } finally {
                            calls.stopTone(main.id)
                        }
                        delay(50)
                    }
                }
            }
            LineButton(stringResource(R.string.hide_keys), { hasKeys = false }, Modifier.fillMaxWidth())
        } else {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Field(R.string.mute, R.drawable.ic_mute, isOn = sound.isMuted) { calls.mute(!sound.isMuted) }
                SoundField(sound.ways, sound.now, calls::send) { isChoosingSound = true }
                Field(R.string.keypad, R.drawable.ic_keypad, enabled = isActive) { hasKeys = true }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                if (others.isEmpty() || main.phase == Phase.HELD) {
                    Field(R.string.hold, R.drawable.ic_pause, isOn = main.phase == Phase.HELD, enabled = canTalk && main.canHold) {
                        if (main.phase == Phase.HELD) calls.resume(main.id) else calls.hold(main.id)
                    }
                } else {
                    // Android puts this one on hold
                    val held = others.firstOrNull { it.phase == Phase.HELD }
                    Field(R.string.swap, R.drawable.ic_swap, enabled = isActive && held != null) { held?.let { calls.resume(it.id) } }
                }
                Field(R.string.add_call, R.drawable.ic_add, enabled = canTalk && calls.canAdd) {
                    // The dial pad is not for strangers: over the lock screen Android asks for the PIN first
                    if (isLocked() && page is Activity) app.getSystemService(KeyguardManager::class.java).requestDismissKeyguard(page, null)
                    page.open(Intent(app, MainActivity::class.java).setAction(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                when {
                    others.isNotEmpty() -> Field(R.string.join, R.drawable.ic_join, enabled = (others + main).any { it.canJoin }) { calls.join() }
                    members.isNotEmpty() -> Field(R.string.people, R.drawable.ic_more) { showsPeople = true }
                    else -> Spacer(Modifier.weight(1f))
                }
            }
            // "Join" has its place then
            if (others.isNotEmpty() && members.isNotEmpty()) LineButton(stringResource(R.string.people), { showsPeople = true }, Modifier.fillMaxWidth())
        }
    }) {
        BigButton(R.string.hang_up, R.drawable.ic_hangup, Red) { calls.end(main.id) }
    }
}

// isOn: null = it can't be on or off
@Composable
private fun RowScope.Field(text: Int, icon: Int, isOn: Boolean? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val state = if (isOn == null) null else stringResource(if (isOn) R.string.on else R.string.off)
    val front = if (isOn == true) colors.background else colors.onSurface
    Column(
        Modifier
            .weight(1f)
            .alpha(if (enabled) 1f else 0.4f)
            .background(if (isOn == true) colors.onSurface else colors.background)
            .border(1.dp, if (isOn == true) colors.onSurface else colors.outlineVariant)
            .clickable(enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { if (state != null) stateDescription = state }
            .heightIn(min = 76.dp)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), front)
        UpTo(1.3f) { Caps(stringResource(text), style = MaterialTheme.typography.labelSmall.copy(textAlign = TextAlign.Center), color = front) }
    }
}

// Ear and speaker: on or off. More than that: a list.
@Composable
private fun RowScope.SoundField(ways: List<Way>, now: Way?, send: (Way) -> Unit, choose: () -> Unit) {
    val speaker = ways.firstOrNull { it.kind == WayKind.SPEAKER }
    val other = ways.singleOrNull { it != speaker }
    when {
        ways.size > 2 -> Field(R.string.sound, R.drawable.ic_speaker, onClick = choose)
        else -> {
            val isOn = now?.kind == WayKind.SPEAKER
            Field(R.string.speaker, R.drawable.ic_speaker, isOn = isOn, enabled = speaker != null && other != null) {
                if (isOn) other?.let(send) else speaker?.let(send)
            }
        }
    }
}

@Composable
private fun SoundBox(ways: List<Way>, now: Way?, onClose: () -> Unit, onChoose: (Way) -> Unit) {
    ActionBox(stringResource(R.string.sound), null, onClose, listOf(Action(stringResource(R.string.cancel), onClick = onClose))) {
        Column {
            for (way in ways) {
                val name = when (way.kind) {
                    WayKind.EAR -> stringResource(R.string.ear)
                    WayKind.SPEAKER -> stringResource(R.string.speaker)
                    WayKind.HEADSET -> stringResource(R.string.headset)
                    WayKind.BLUETOOTH -> way.name.ifBlank { stringResource(R.string.bluetooth) }
                    WayKind.OTHER -> way.name.ifBlank { stringResource(R.string.other_sound) }
                }
                BoxRow(name + if (way.key == now?.key) "  •" else "", null) { onChoose(way) }
            }
        }
    }
}

// The other calls. Each can be hung up here, so none is ever without that.
@Composable
private fun Others(app: PhoneApp, others: List<Info>) {
    val colors = MaterialTheme.colorScheme
    for (info in others) {
        Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(nameOf(app, info), color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(wordOf(info)), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                LineButton(stringResource(R.string.hang_up), { app.calls.end(info.id) }, danger = true)
            }
        }
    }
}

@Composable
private fun PeopleBox(app: PhoneApp, members: List<Info>, onClose: () -> Unit) {
    LaunchedEffect(members) { app.contacts.load(members.map { it.number }) }
    ActionBox(stringResource(R.string.people), null, onClose, listOf(Action(stringResource(R.string.back), onClick = onClose))) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            for (info in members) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(nameOf(app, info), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (info.canSeparate) LineButton(stringResource(R.string.talk_alone), {
                            app.calls.separate(info.id)
                            onClose()
                        })
                        if (info.canDrop) LineButton(stringResource(R.string.hang_up), { app.calls.end(info.id) }, danger = true)
                    }
                }
            }
        }
    }
}

private const val AFTER = 5_000L

// For a moment after a call: why it didn't go through, and what to do with a number that nobody knows
@Composable
private fun AfterPage(app: PhoneApp, info: Info, isLocked: () -> Boolean, leave: () -> Unit) {
    val scope = rememberCoroutineScope()
    val page = LocalActivity.current ?: app
    val accessibility = LocalAccessibilityManager.current
    val isStranger = remember(info) { !info.isConference && info.number.isNotEmpty() && app.isPhoneApp && app.contacts.isStranger(info.number) && !isLocked() }
    var said by remember { mutableStateOf<String?>(null) }
    val blocked = stringResource(R.string.blocked)
    val blockFailed = stringResource(R.string.block_failed)
    LaunchedEffect(info, said) {
        when {
            said != null -> delay(2_500)
            isStranger -> delay(accessibility?.calculateRecommendedTimeoutMillis(AFTER, containsText = true, containsControls = true) ?: AFTER)
            info.problem != null -> delay(3_000)
        }
        leave()
    }
    if (!isStranger && info.problem == null) return
    BackHandler { leave() }
    CallColumn({
        val problem = info.problem?.ifBlank { stringResource(R.string.call_not_made) }
        Who(app, info, said ?: problem ?: stringResource(R.string.call_ended))
    }, {
        if (isStranger && said == null) {
            Text(stringResource(R.string.not_in_contacts), Modifier.fillMaxWidth(), MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            LineButton(stringResource(R.string.call_again), { app.dialing.call(info.number, info.sim) }, Modifier.fillMaxWidth())
            LineButton(stringResource(R.string.add_contact), {
                page.addContact(info.number)
                leave()
            }, Modifier.fillMaxWidth(), strong = true)
            LineButton(stringResource(R.string.block), {
                scope.launch { said = if (io { block(app, info.number, true) } == true) blocked else blockFailed }
            }, Modifier.fillMaxWidth(), danger = true)
        }
    })
}
