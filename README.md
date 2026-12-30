# Phone

Minimalist phone app with privacy in mind, for Android 11+ on phones with arm64. No internet permission, no Google Play services, no ads, no tracking.

**[Download the test version](https://github.com/t0ma5/Phone/releases)**, about 3 MB. Open the APK on the phone to install it. It starts on a real phone, and simulated calls work, but nobody has made a real call with it yet. Keep the phone app that came with the phone, and don't turn it off: you can change back at any time, and it takes the calls after a restart, until you have typed your PIN once.

![Three phones: an incoming call with a red button "Decline" and a green button "Answer", the page during a call, and the list of all calls](docs/pictures/calls.png)

![Three phones: the dial pad, which finds "Mum" by the keys 686, the page of one person with all calls, and the settings in the light theme](docs/pictures/pages.png)

<sub>The pages are from the real app. The people and calls are made up.</sub>

## What it does

- **Answer**: two large buttons, "Decline" and "Answer". "Silence" stops the ringing without declining, and the caller doesn't notice. "Send a message" declines with an SMS that you can write yourself in the settings.
- **During a call**: mute, speaker, Bluetooth, keypad, hold, a second call, swap, conference. "Mute" and "Speaker" are in the notification too. The screen goes dark at the ear. A row at the top of the app always leads back to the call.
- **Remind me**: instead of answering, after a missed call, or for any number: in 1 hour, this evening or tomorrow morning. Then a notification comes with "Call back". If you have talked by then, it doesn't.
- **Notes**: write down something about a number, such as "Plumber, call after 5". You see it when they call, also while the phone is locked.
- **Calls**: calls in a row with one person are one, with the kind of call and which of their numbers it was. A tap calls, or asks first if you turn that on. Filter by missed, incoming, outgoing, declined and blocked.
- **One person**: all calls with date and length, "Message", "Contact" or "Add to contacts", copy the number, block it.
- **Delete with undo** for 5 seconds. After that a call is gone for good.
- **Favorites**: your contacts with a star. If somebody has several numbers, it asks which one, and can remember it.
- **Dial pad**: finds names by the letters on the keys ("686" finds Mum), and numbers from the list of calls. The keys hide while you scroll. Speed dial on 2 to 9, hold 1 for voicemail. Warns when flight mode is on.
- **Search** in all contacts and all calls. "jose" finds "José" too, and "040" finds "+358 40".
- **Two SIM cards**: a call button for each, by the name you gave them in Android. You can choose one for a number.
- **Who may ring**: blocked numbers, hidden numbers, unknown callers and whole series of numbers, see below.
- **After a call with an unknown number**: "Call again", "Add to contacts" or "Block", for 5 seconds. Not while the phone is locked.
- **Always begin with the speaker**, if you turn it on. Not with headphones or in the car.
- **Vibrate when they answer**, if you turn it on. So you know when to put the phone to your ear.
- **Export and import** the list of calls as a file. It reads the files of Fossify Phone too. Calls that are here already are not added twice.
- **Dark and light**. During a call it is always dark.

## If Android refuses to make it the phone app

From Android 15 on, Android protects this for apps that were not installed from a store. You allow it once:

1. Open Phone and press "Make this the phone app". Android says that it is restricted. This has to happen first, or step 3 is missing.
2. Press "App info" in the box that comes then.
3. Press the three dots at the top right, then "Allow restricted settings". Android asks for your PIN or fingerprint.
4. Go back to Phone and press "Make this the phone app" again.

The names can differ a little on phones of Samsung, Xiaomi and others.

You can change back at any time: Settings, Apps, Default apps.

## Who may ring

- **Blocked numbers** are Android's own list, and your SMS app uses it too. Android rejects these calls before any app hears of them.
- **Hidden numbers** and **unknown callers** ring as usual, until you turn on "Silence" for them in the settings. They are not rejected: they don't ring, and you find them under the missed calls.
- Unknown is who is not in your contacts and was never called by you. If somebody unknown tries again within 15 minutes, it rings.
- **Series of numbers**: spam often comes from numbers that begin the same. "Silence number series" in the settings, or "Silence similar numbers" on the page of a number, silences all that begin with, for example, `+44 20 3`. They don't ring at a second try either. Your contacts and numbers that you have called always ring.
- After an emergency call made with this app everybody rings for a day, because an ambulance calls back from a number you don't know.
- When in doubt it rings, for example if the app may not read your contacts or calls.

## Questions

**Can it record calls?** No. Android gives the sound of a call only to apps that came with the phone, and this one is installed later. No setting or permission changes that. If the phone app of your phone can record, you can change back to it at any time: Settings, Apps, Default apps.

**Where are all my contacts?** The search finds them, and "Contacts" in the menu opens your contacts app.

**Can it tell who an unknown number is?** No. That needs the internet, and sends the number to somebody.

**What about emergency calls?** Android uses the phone app that came with the phone for them.

**Does it have visual voicemail or video calls?** No. Holding 1 calls your voicemail.

## Good to know

- **After a restart**, Android starts no app that was installed later until you have typed your PIN once. Calls before that are taken by the phone app that came with the phone. So don't turn that one off.
- Some OnePlus phones begin a call with the microphone off, although nobody pressed "Mute". This app then turns it on, only in the first 3 seconds and never after you pressed "Mute". Look at "Mute" if somebody doesn't hear you, or if you don't want to be heard.
- Notes stay on this phone. They are not in the exported file, and gone if you remove the app.
- The list of calls is Android's own. Changing to this app or away from it loses nothing. What you delete here is gone in other phone apps as well.
- A reminder usually comes within ten minutes of its time. If the phone lies still for long, it can be up to 45 minutes late. If you stop the app in Android's settings, reminders come only after you open it again.
- Exported files are not encrypted. Everyone who has the file can read it.
- If you allow only the calls and not the contacts, you see numbers instead of names.
- "Check for updates" in the settings opens the releases in your browser. The app itself never goes online.

## What it asks for, and why

| Permission | Why |
|---|---|
| Phone | To call, and to know which SIM cards there are |
| Call list | To show, delete and import calls |
| Contacts | Names instead of numbers. Only reading |
| Notifications, full screen | To show who is calling, also while the phone is locked |
| Vibrate | When the other side answers, if you turn that on |
| Start after a reboot | Android forgets the reminders when the phone is turned off |

It doesn't ask for the internet, the microphone, your location or your files. During a call the microphone belongs to Android.

## Build it yourself

JDK 21 and the Android SDK are needed. `./gradlew assembleDebug` makes a test version, `./gradlew testDebugUnitTest` runs the tests. The APK is only for arm64. Emulators with Android 16 and Google APIs can run it on a normal PC too. The workflow "Calls in an emulator" does that on GitHub, with simulated calls.

The plan and the choices behind it are in [docs/PLAN.md](docs/PLAN.md).

## Licence

[AGPL-3.0](LICENSE). Work of others in it keeps its own licence. The full list is in the app: Settings, Licences. Among it:

- [Fossify Phone](https://github.com/FossifyOrg/Phone), [GPL-3.0](docs/GPL-3.0.txt): how two calls are ordered and how its files are read follows it
- The font Montserrat, [SIL Open Font License](docs/OFL.txt)
- Icons from [Feather](https://feathericons.com), MIT, and the mark of GitHub from Octicons, MIT
