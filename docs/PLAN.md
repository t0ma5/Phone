# Plan

Phone (`phone.app`) is a new, simple phone app for Android 11 and up, arm64. It takes its features from Fossify Phone and its look from
Gallery and NoteSync. English only, dark by default. No internet permission, no Google Play services, no ads, no tracking.

A step is done when its tests are green. Steps 1 and 2 are only done when they were tried on a real phone too. Nothing is built, locally or
on GitHub, before the owner says so.

**28 December 2026:** all seven steps and the four features below are written. It builds on GitHub, the tests are green, and it starts on the OnePlus 13R. Simulated
calls work in an emulator, see "Tests". Nobody has made a real call with it yet, so steps 1 and 2 are not done. Fable has read all of the code, each part once, and what it found was checked and put right, except this:

- If a very long row of calls with one number is not read to its end yet, deleting it leaves the older ones.
- The notification of a reminder stays if they have talked while it was already showing.
- A note for a number without a country code is not found while a SIM card of another country is in the phone.
- Series of numbers without + only work in countries where numbers begin with 0, or without anything before them. Elsewhere it asks for the +.

## Decided by the owner, 28 December 2026

- A phone app based on [Fossify Phone](https://github.com/FossifyOrg/Phone), arm64 only.
- Planned like the other apps: Notes, Contacts, Gallery, Messages, Calendar. The look is that of the skill `minimalist-dark-design`.
- The repository is [t0ma5/Phone](https://github.com/t0ma5/Phone), public. Signed with the same key as the other apps.
- No tab with all contacts. Tabs: Calls and Favorites. Search finds all contacts, the menu opens Contacts.
- Answering with two large buttons, "Decline" and "Answer". No swiping.
- Callers who aren't in the contacts: a setting, off at first. They don't ring, but stay in the history and in a notification.
- It is tried on a OnePlus 13R with Android 16.
- "Allow restricted settings" works as in Messages, taken over from there.
- Only one build, arm64. No second one for an emulator: the one on GitHub translates the APK for phones.
- "Decline" is red and "Answer" is green.
- "Allow restricted settings", and why calls can't be recorded, are explained in the README.
- From the popular wishes for Fossify Phone: "Silence", which number of a contact it was, always begin with the speaker, name of the SIM, keys that hide while
  scrolling, a warning in flight mode, "Block" and "Add to contacts" after a call. Not chosen: company of the caller, changing a number before
  calling, swipes, searching the web for a number.

Taken over from those apps, not asked again: the name of the package, Android 11 and up, AGPL-3.0, tests and builds on GitHub, and
**new code in Kotlin and Compose instead of a fork**.

Why not a fork: Fossify Phone is about 7,500 lines of old Views code on top of a shared library (Commons), which brings the colors, dialogs and
contacts code along. The look would have to be replaced everywhere, and that is most of the work anyway. What is worth
having is the knowledge in it: how two calls, conferences, SIM cards and the call history behave. It is read for that, and named where
code follows it.

## What it can't do

- **Record calls.** The most wanted feature of Fossify Phone (issue 17). Android gives the sound of a call only to apps that come with the
  phone. The ways around it use the accessibility service or root, and break often. Not planned. The README says it like this:

  > **Can it record calls?** No. Android gives the sound of a call only to apps that came with the phone, and this one is installed later. No
  > setting or permission changes that. If the phone app of your phone can record, you can change back to it at any time: Settings, Apps, Default apps.

- **Visual voicemail.** It depends on each phone company. Holding 1 calls the voicemail.
- **Show the names of contacts hidden in Contacts.** Only the number. Contacts promises that no other app gets them.
- **Show who an unknown number is.** That needs the internet, and sends the number to somebody.
- **Video calls**, and calls of WhatsApp or Signal. Those stay in their own apps.
- **Emergency calls in its own look.** Android always uses the phone app that came with the phone for them. That is good.

## Steps

The order is different from the other apps: the call comes first, the lists after it. A list with a mistake is annoying, a call that can't be
answered is a reason to throw the app away. If the call part doesn't work on the owner's phone, the rest isn't worth writing.

The signing key is in the secrets of the repository since 28 December 2026.

1. **Call**: project, look (dark and light), GitHub workflow with the check that the app can't go online, becoming the phone app, a plain dial pad, `tel:` links
   (Android wants them from a phone app), incoming and outgoing call, notification with "Answer" and "Decline", "Silence", mute, speaker, Bluetooth,
   keypad, screen off at the ear, a warning when flight mode is on. A first README with "Allow restricted settings" and why it can't record calls.
   **First test on a real phone.**
2. **Harder calls**: a second call, hold, swap, join and split a conference, two SIM cards with their names, "I can't talk now" as SMS, missed calls.
   **Second test on a real phone.**
3. **History**: list of calls, grouped, which number of a contact it was, details of one number, delete with undo, search, filter.
4. **Dial pad and favorites**: names while typing (T9), keys that hide while scrolling, speed dial, codes of the phone company such as `*100#`, favorites.
5. **Block**: Android's list, hidden numbers, unknown callers, "Block" and "Add to contacts" after a call with an unknown number.
6. **Files and other apps**: export and import of the history, calls started by other apps, always begin with the speaker.
7. **Release**: icon, README with pictures, first release for others, as a test version.

The settings page is there from step 1 and grows: each setting comes with the step it belongs to.

Until step 2 was tried on a real phone, the old phone app stays the one in use. Changing back takes a few seconds: Settings, Apps, Default apps.

## Pages

| Page | What is there |
|---|---|
| Phone | Title row with search, dial pad and menu. Tabs: Calls, Favorites. The dial pad icon takes the place of the plus |
| Calls | Rows: name or number, below it "Missed", "Incoming" or "Outgoing" and the kind of number, time at the right. Several calls in a row with one number: "(3)". Missed: brighter, and the word. The SIM only if there are two. The number itself if the contact has several. A tap on the row calls, the icon at the right opens the details |
| Favorites | The contacts with a star, as rows. A tap calls. Several numbers: asks which one, and can remember it |
| One number | Name, all calls with date and length. At the top call, message, contact (opens Contacts, or "Add to contacts"), menu (copy number, block, delete calls) |
| Dial pad | Number large, can be pasted, matching contacts and numbers from the history above it. Twelve square keys with thin lines. Hold 1: voicemail, hold 2 to 9: speed dial, hold 0: +. Call button, one for each SIM if there are two, with the name the SIM has in Android. Scrolling the matches hides the keys |
| Call | Name, number, "Ringing" or the time. Six fields: Mute, Speaker, Keypad, Hold, Add call, and Join or Swap if there are two. "Hang up" below |
| Incoming call | Name, kind of number, photo if there is one, SIM. "Decline" and "Answer", above them "Silence" and "Send a message" |
| After a call | Only if the number is not in the contacts, for 5 seconds: "Call again", "Add to contacts", "Block" |
| Conference | Who is in it, with "Hang up" and "Talk alone" for each |
| Settings | Missed calls and notifications (Android's page), speed dial, messages for declining, SIM cards (Android's page), blocked numbers, hidden numbers, unknown callers, sounds of the dial pad, full screen for calls, always begin with the speaker, light theme, export, import, licences, About |

Main menu: Select, Filter, Contacts, Settings.

The call page is always dark, like photos in Gallery: at night it lies next to the bed.

**Red and green** are an exception from the design, by decision of the owner, because these buttons must be found half asleep. They are filled squares
with an icon and a word in white, so nobody has to tell the colors apart. Only here, nowhere else in the app:

| Button | Color | Contrast to white |
|---|---|---|
| Decline, Hang up | `#B03030`, the red the design has already | 6.3 to 1 |
| Answer | `#2E7D32` | 5.1 to 1 |

"Decline" is left and "Answer" right, with space between them. In the notification Android gives its own red and green. If calls are answered by mistake in a pocket,
a setting for swiping comes later.

A tap on a row calls at once. That is how phone apps work, but people also call by mistake. "Hang up" is there at once. Who wants a question before it turns on "Ask before calling".

## How the hard parts work

**No call may be lost.** This comes before everything else:

- The call part (`calls/`) is small and depends on nothing: no contacts, no settings file, no history are needed to show "Answer". The name comes
  later, if it comes. An error while looking for it leaves the number.
- The page is opened in two ways: by the notification over the full screen, and directly if Android doesn't allow the first. Android 14 and up can take
  the permission for the full screen away. The app then says so in a notice, with a button to Android's page. It checks after becoming the phone app
  and at each start, not only once.
- The notification of a call can't be lost by swiping. If somebody manages it anyway, it comes back, and opening the app leads to the call.
- As long as there is a call, the app has a row "Call with Anna, 2:14" at the top of all pages.
- If the app crashes during a call, the call goes on, but its buttons are gone. So after a restart the app takes over the calls that
  Android hands it again, instead of beginning empty.

**The phone app of the phone.** Only one app at a time can have the role (`ROLE_DIALER`). It needs the page for dialing and an `InCallService`, both
in the manifest. The role brings the permissions for phone, history, contacts and notifications along, as far as the app asks for them. Without
the role the app shows the history (from step 3 on) and a notice with "Make this the phone app". From Android 15 on Android refuses the role to an app that was
installed from a file, until "Allow restricted settings" is chosen in its app info (read in Android's source).

This is taken over from Messages (`Access.kt`), where it works on the owner's phone: the app asks for the role. If the answer is no, a box says "Android didn't allow it" and
what to do, with the button "App info", which opens the right page of Android. When the user comes back, the app looks again by itself. Changed are only
the role (`ROLE_DIALER` instead of `ROLE_SMS`), the permissions and the words. The README has this section, near the download:

> **If Android refuses to make it the phone app**
>
> From Android 15 on, Android protects this for apps that were not installed from a store. You allow it once:
>
> 1. Open Phone and press "Make this the phone app". Android says that it is restricted. This has to happen first, or step 3 is missing.
> 2. Press "App info" in the box that comes then.
> 3. Press the three dots at the top right, then "Allow restricted settings". Android asks for your PIN or fingerprint.
> 4. Go back to Phone and press "Make this the phone app" again.
>
> The names can differ a little on phones of Samsung, Xiaomi and others.

The words of the menus are checked on the OnePlus 13R in step 1 before they are published.

**Calls.** Android's `Call` objects can't be made in tests. So there is a thin layer (`Line`) between Android and the pages: state, name,
what is possible right now. The pages only know that, and tests can play every case: a second call while the first is on hold, a conference that
loses somebody, a call that ends while "Answer" is pressed.

**Which button is on** is never remembered by the app. Mute, speaker and hold show what Android's part for calls (Telecom) reports, not what was pressed.

This matters most for mute, and on OnePlus: people with a OnePlus 8 to 13 report that "Mute" is lit at the start of a call although the other side hears everything
(issues 56 and 302). Fossify Phone takes the state from another place, the microphone of the whole phone (`AudioManager.isMicrophoneMute`), and also switches that one. On these phones the
two probably differ. So here only Telecom is asked and told (`isMuted`, `setMuted`), and the microphone of the phone is never touched. Whether this is really the
reason shows the first test.

**Where the sound goes.** Android 14 has a new way for it (`CallEndpoint`), Android 11 to 13 the old one (`setAudioRoute`). Both are behind one small
file. Fossify only uses the old one, and there are reports that the speaker takes seconds to switch, among them a OnePlus 13 since Android 17 (issue 906). Whether that is the reason is not known.
With more than ear and speaker, "Speaker" becomes "Sound" and opens a menu with the names of the devices.

**Ringing** is left to Android, with the ringtone of each contact, vibration and "Do not disturb". The app doesn't declare that it rings itself.
Volume or power key make it silent, as usual, and so does "Silence" on the page: the caller hears it ringing on and doesn't learn that somebody
looked (issue 65).

**Always begin with the speaker** is a setting, off at first. It counts from the moment the call is answered, not while it rings. Headphones, a hearing aid or a car that
is connected goes first: nobody wants the call loud in the room then.

**Flight mode.** "Flight mode is on" stands above the call button, and the button still works: calls over Wi-Fi are possible in flight mode with some phone companies.

**While the phone is in use** an incoming call is only a notification at the top, not a whole page. A setting makes it the whole page.

**Notification.** `CallStyle` of Android (12 and up), on Android 11 a normal one with the same two buttons. Android refuses `CallStyle` unless it
belongs to a foreground service or may use the full screen, so during a call the service of the call runs in the foreground.
"Decline" and "Hang up" go straight to the calls, so they still work after the app was swiped away (issue 105 of Fossify). "Answer" opens the page, which
answers: since Android 12 a button of a notification may only open a page directly. If Android refuses the foreground, a normal notification takes its place.

**Missed calls.** The app tells Android that it shows them itself (`ACTION_SHOW_MISSED_CALLS_NOTIFICATION`), with "Call back" and "Message". Fossify
leaves that out, and Android then shows its own. It counts as seen when the tab Calls was open or the notification was swiped away.

**Two SIM cards.** The order: the SIM that was pressed, then what was chosen for this number, then the SIM of the call in the history that is called back, then
what is set in Android, then ask. The question always comes on the page of the call, because Android asks it there, also for calls that other apps
start. Fossify sometimes shows an empty page instead (issue 473), because it waits for the name first.

**Calls started by other apps.** `tel:` links and `ACTION_DIAL` fill in the number and don't call. `ACTION_CALL` calls at once, and this app has nothing for
it: Android takes it itself, checks that the other app has `CALL_PHONE`, and hands the call over. Fossify has a page of its own for it, and through that any app could
start a call without the permission (pull request 754).

**After a call** the page with "Block" is not shown while the phone is locked: whoever holds it then may not be its owner. Hidden numbers don't get it either.

**History.** It is Android's own list (`CallLog`), so changing to this app or away from it loses nothing. There is no second copy. It is read in pieces of
100, the first ones at once and without waiting for the contacts: in Fossify a slow start is reported (issue 385). Names are looked up new, not
taken from the history, where they are old after a contact was renamed. "+358 40" and "040" are the same person.

**Delete with undo.** As in Contacts and Messages: gone at once, really deleted after 5 seconds or when the app is left. Only the
calls that were there when it was pressed.

**Blocked numbers** are Android's list, the same one as in Messages. Android rejects those calls before any app hears of them.
For hidden numbers and unknown callers there is a `CallScreeningService`. It has 5 seconds to answer. Rules:

- If anything is unclear (no access to the contacts, an error, too slow), the phone rings.
- Unknown callers are made silent, not rejected. Who calls again within 15 minutes rings (wished for in issue 191).
- Numbers the user has called before are not unknown.
- Hidden numbers have the same choice: ring or silent.
- After an emergency call nobody is made silent for a day: the ambulance calls from a number that nobody knows. Most phones keep emergency calls out of the
  history, so the app remembers the time itself. If the call was made in the phone app that came with the phone, it may not learn of it.

**Screen off at the ear.** With the sensor of the phone (`PROXIMITY_SCREEN_OFF_WAKE_LOCK`), only while the sound is at the ear, not with the speaker or
Bluetooth, and not while it rings.

**Search by keys (T9)** finds names, also in the middle ("Anna Maria" by 6274) and without accents, and numbers from the history. The letters
come from `Letters.kt` of Messages.

**Export** writes the history as a JSON file. The same file imported twice doesn't make everything double. Fossify's files can be read, if their
format is still what it is today. A daily backup like the one of Messages comes later, only if missed.

## Added on 28 December 2026

Chosen by the owner from a list of ideas.

- **Mute and speaker in the notification.** Android puts them beside "Hang up", if there is room. The words say what a press does ("Unmute"), because a button can't look pressed
  there. Away from the speaker means to headphones or Bluetooth, if there are any, otherwise to the ear.
- **Ask before calling**, off at first. Only for a tap on a row of a list. The call button, speed dial and choosing one of several numbers are no slips.
- **Remind me**: on the page of an incoming call (it declines), in the notification of a missed call, and in the menu of a number. In 1 hour, this morning, this evening, or
  tomorrow morning. One for each number. It doesn't come if they have talked since. "Call back" asks for the PIN on a locked phone. Reminders are kept in the settings and set again
  after a reboot (`RECEIVE_BOOT_COMPLETED`) and when the app starts. No exact alarms: they need another permission. Two alarms instead, one within ten minutes and one for a phone
  that sleeps deeply. If notifications are off, a reminder waits. Other apps can't open the question: it needs a secret that only this app knows.
- **Series of numbers** don't ring, also not at a second try, unlike unknown callers: spam tries twice. Contacts, numbers that were called before, and everybody for a day after an
  emergency call ring. "020 3" gets the country code of the SIM. A whole country can't be chosen. When in doubt it rings.

## Added on 31 December 2026

After looking at [Goodwy's Dialer](https://github.com/Goodwy/Dialer) (8.3.0, also based on Fossify Phone), its code and its reported mistakes. Only ideas were taken, no code.

- **A call never begins muted.** Its code has a workaround that names the OnePlus 13R with Android 16 (issues 175 and 186 there). Android tells phone apps when the microphone is off, but
  not who did it. So `Calls.unmute` turns it on, at most twice, in the first 3 seconds after the first call was answered. Not if "Mute" was pressed, not if it was muted later while it
  rang on the other side (from a watch or a car), not if the app was started again during a call. What is left: muting with something else than this app in those first seconds is undone.
- **Vibrate when they answer**, off at first, only for dialed calls. Needs `VIBRATE`.
- **Notes for numbers**, in the settings of the app. On the page of the number, on the page of the call and in the notification while it rings. On a locked phone too, by choice: that is when
  they are needed, and the box says so. Not in the exported file, which is Android's list of calls.
- **After a restart, before the PIN**: left to the phone app that came with the phone. Android starts it if it doesn't find this one (`InCallController`). An app that can start that early
  can't read its settings or the contacts, and Goodwy's Dialer crashed there with each call (issue 135).

Not taken: themes, fonts, swipes, sizes of buttons, timers, messengers, a flashing light. Its "Busy" is shown for each call that didn't go through. Here it is what the phone company says.

Not added: a daily backup of the calls and searching by company (maybe later), deleting old calls by itself, SMS after a missed call, themes.

## Technology

- The versions of Contacts and Messages: Kotlin 2.5.0, AGP 9.5.3, Compose BOM 2026.12.00, `minSdk` 30, `targetSdk` 37, one module, no Hilt, no Room. To
  be looked up again when the work starts.
- Added: nothing. Fossify uses libphonenumber (for the place of a number) and Commons. Android's `PhoneNumberUtils` is enough for comparing and
  writing numbers. The place ("Helsinki") is left out.
- No native code of its own. Compose brings a small library, so `abiFilters` is `arm64-v8a`, as in Contacts.
- Permissions: calls, phone state, read and write the history, read contacts, notifications, full screen for calls, service in the foreground (phone
  call), keep the screen in hand (`WAKE_LOCK`). **Not** taken over from Fossify: microphone, drawing over other apps, changing contacts, changing the sound settings.
  The microphone belongs to Android during a call.
- Taken from the sister apps:

| What | From |
|---|---|
| `Theme`, `Controls`, `Parts` | Contacts and Messages, there almost the same file |
| `Lists`, `Messages` (undo) | The version of Messages |
| Names for numbers (`Contacts.kt`), search without accents (`Letters.kt`), `Access.kt` for the role | Messages |
| Workflow, `RELEASE.md`, manifest without internet | Messages |

- `calls/` for what happens during a call, `data/` for history, SIM cards, blocking, speed dial and settings, `ui/` for the pages.

## Tests

- Robolectric with a pretend history and pretend calls. Screenshots in dark and light, at normal and largest font, 360 dp wide.
- **Simulated calls in an emulator** with Android 16, on GitHub: workflow "Calls in an emulator", `.github/emulator/calls.py`. Only when started by hand, two halves at the same time, and
  apart from the builds, so it can't stop a release. It takes the APK of the latest release, or of a run of the workflow "Android" (its number is in the address):
  `gh workflow run emulator.yml -R t0ma5/Phone --ref main -f run=NUMBER`. The result is on the page of the run, with pictures.
  - It tries: decline and answer in the notification, on the page, and on a locked phone with a PIN. Mute, hanging up on both sides, two calls with hold and swap, calling, a missed
    call, a reminder after a restart, unknown callers and their second try, a note, the vibration, and a call after a restart before the PIN.
  - It can't: sound, the speaker (it has only that one), Bluetooth, what OnePlus changes, and a second call that comes in, because its radio doesn't pass that on.
  - Its radio sometimes drops all calls the moment one is answered or two are swapped. The test sees that in the log and tries again.
  - It found on its first day that "Answer" in the notification asked for the PIN on a locked phone.
- Each version that changes `calls/` is still tried by hand first, see below.
- Must hold: 10,000 calls scroll smoothly. "Answer" is there before the name is. No case of two calls ends without "Hang up".
- Android 17 is not installed on this PC, so tests and builds run on GitHub.

## Only a real phone can show

- Whether sound comes through at all, at the ear, on the speaker and over Bluetooth.
- The full screen while the phone is locked and the screen is off. There are reports for Fossify on Pixel phones (issue 676).
- The sensor at the ear, two real SIM cards, waiting calls and conferences of the phone company.
- "Allow restricted settings", and what OnePlus does with apps in the background. Samsung and Xiaomi can't be tried here.

**On the OnePlus 13R** look at these first. All are reported for Fossify Phone on OnePlus phones, none for exactly this one:

| What | Issue |
|---|---|
| "Mute" is lit at the start of a call, though nobody pressed it. The app turns it off again. Does the other side hear you? | Goodwy 175, 186 |
| "Mute" is off at the start of a call. Press it: the other side hears nothing. Press again: they hear you | 56, 302 |
| The speaker switches at once, and turning it on doesn't light up "Mute" | 906, 302 |
| The other side hears you without the speaker, too | 56 |
| An incoming call is on top of the lock screen, not under it | 456 |
| The name of the caller is there, also when the app wasn't opened for days | 71 |

**By hand, before each version that changes `calls/`**, with a second phone. About ten minutes:

1. Called while the phone is locked and dark, while it is in use, and after the app was swiped away. Each time "Answer" and "Decline".
2. Calling somebody, hanging up at once, and hanging up after talking. The notification is gone, and the app that was open before is back.
3. Mute (does the other side really hear nothing?), speaker turned on before the other side answers, Bluetooth on and off.
4. A second call: hold, swap, join, hang up one of them.
5. The notification swiped away during a call. There is still a way back.
6. "Mute" and "Speaker" in the notification. A second call while the page of the first is closed: does it come up with "Answer"?
7. "Remind me" while it rings, with the phone left alone and locked for the hour.
8. `*#06#` in the dial pad: Android lets no app from outside read the IMEI, so it may do nothing. And a hidden number with "Silence hidden numbers" on: Android may not ask the app about those.

Emergency numbers are never called for a test.

## What Fossify Phone has

Looked at on 28 December 2026: version 1.11.1, its open pull requests and all 168 open issues, by votes. Since February it had no release. What was merged since
summer are translations and newer libraries.

| Feature | Here |
|---|---|
| Incoming and outgoing calls, hold, swap, conference, keypad, mute, speaker, Bluetooth | yes |
| History, grouped, details, delete | yes. Delete with undo |
| Favorites, search, T9, speed dial | yes |
| Two SIM cards, a SIM for each number | yes |
| Blocked numbers, hidden numbers, unknown callers | yes, unknown callers silent |
| Export and import of the history | yes |
| Tab with all contacts, sorting and filtering them | no, Contacts does that |
| Colors, icon colors, fonts, font size, which tabs, date format, start tab | no. Font size follows Android |
| Swipe to answer, no sensor, no vibration | no settings at first, only if missed |
| Many languages | English first, all texts are in `strings.xml` |

**Wished for there and in the plan here**, by votes on 28 December 2026. Those marked "new" were chosen by the owner from the popular wishes:

| Wish | Votes | Issue | Step |
|---|---|---|---|
| Notification for missed calls | 16 | 83 | 2 |
| Search in everything, not only in one tab | 14 | 150 | 3 |
| Choose the number if a contact has several | 11 | 102 | 4 |
| Ignore a call without declining it: "Silence" | 8 | 65 | 1, new |
| Spaces in the number while typing | 8 | 104 | 4 |
| Numbers from the history in the dial pad | 8 | 86 | 4 |
| Calls of one number in a row as one | 7 | 45 | 3 |
| Unknown callers ring if they call again | 6 | 191 | 5 |
| Which number of a contact it was, in the history | 6 | 174 | 3, new |
| Sensor at the ear only after answering | 6 | 166 | 1 |
| Always begin with the speaker, for people who hear badly | 5 | 200 | 6, new |
| Filter: missed, incoming, outgoing, blocked | 5 | 222 | 3 |
| Name of the SIM | 4 | 162 | 2, new |
| Mute and speaker in the notification | 4 | 173 | added later |
| Hide the keys while scrolling | 4 | 99 | 4, new |
| Warning when flight mode is on | 4 | 34 | 1, new |
| "+358" and "0" are the same in the search | 4 | 254 | 3 |
| Block right after the call | 2 | 622 | 5, new |

**Popular, but not planned:**

| Wish | Votes | Issue | Why not |
|---|---|---|---|
| Record calls | 80 | 17 | Android doesn't allow it, see above |
| Visual voicemail | 33 | 48 | Different for each phone company, can't be tested here |
| More about the caller, such as the company | 14 | 477 | Not chosen by the owner |
| Another ringtone for unknown callers | 11 | 31 | The app would have to ring itself instead of Android. If that fails, calls are lost. Making them silent does what it is wished for |
| SMS by itself after a missed call | 9 | 4 | Costs money, answers fraud too, and tells strangers that the number is in use. "Message" in the notification is one tap |
| Change a number before calling | 6 | 149 | Not chosen. "Copy number" and pasting it into the dial pad does it |
| Delete old calls by itself | 5 | 220 | Later, only if missed. What is gone is gone |
| Video calls | 5 | 113 | Depends on the phone company and the maker of the phone |
| Swipe to message | 4 | 77 | Not chosen |
| Typed text during a call (RTT) | 4 | 402 | Good for deaf people, but only some phone companies have it. Later, if somebody needs it |
| Search the web for a number | 3 | 590 | Not chosen. It would send the number to a search engine |
| Reject calls with a forged number (STIR/SHAKEN) | 3 | 24 | Needs phone companies that check numbers, mostly in North America |

**Mistakes reported there**, to be avoided here: the call can't be reached after its notification was swiped away (338, 903), "Hang up" doesn't work after the app
was swiped away (105), mute that isn't (56, 302), the speaker turned on before the answer is lost (575), the app stays in front after the call (761),
no question for the SIM (473), calls of hidden numbers are missing in the history (695), joining drops the call (685).

Open pull requests with something for this app: 859 (full screen on Android 14 and up), 754 (permission for calls by other apps), 794 (wrong contact is
opened after a call), 795 (telephony as optional). All four are taken care of above or in the manifest from the start.

## Licence

AGPL-3.0 like the sister apps. Fossify Phone is GPL-3.0: parts that follow its code stay GPL-3.0 and are named in the code and in the app, with the text of the
licence in `docs/`. Its name, icon and pictures are not used. Montserrat: OFL.
