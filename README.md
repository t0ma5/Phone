# Phone

Minimalist phone app with privacy in mind, for Android 11+ on phones with arm64. No internet permission, no Google Play services, no ads, no tracking.

**This is a test version.** It has not been tried on a real phone yet. Keep the phone app that came with your phone, so you can change back at any time: Settings, Apps, Default apps.

## What it does

- **Calls**: two large buttons, "Decline" and "Answer". "Silence" stops the ringing, and the caller doesn't notice. "Send a message" declines with an SMS. Mute, speaker, Bluetooth, keypad, hold, a second call, swap and conference.
- **History**: calls in a row are one, with the kind of call, which number of a contact it was, and the SIM card if there are two. Filter, search, delete with undo for 5 seconds.
- **Favorites**: the contacts with a star. If one has several numbers, it asks which one, and can remember it.
- **Dial pad**: finds names by the letters on the keys, and numbers from the history. Speed dial on 2 to 9, hold 1 for voicemail. Warns when flight mode is on.
- **Two SIM cards**: by the name you gave them in Android, and one for each number if you want.
- **Who may ring**: blocked numbers are Android's own list. If you turn it on, hidden numbers and unknown callers don't ring, but you still see them. Who tries again within 15 minutes rings. After an emergency call made with this app everybody rings for a day.
- **After a call with an unknown number**: "Call again", "Add to contacts" or "Block", for 5 seconds.
- **Always begin with the speaker**, if you turn it on. Not with headphones or in the car.
- **Export and import** of the history as a file. It reads the files of Fossify Phone too.

The history stays in Android's own list. Changing to this app or away from it loses nothing.

## If Android refuses to make it the phone app

From Android 15 on, Android protects this for apps that were not installed from a store. You allow it once:

1. Open Phone and press "Make this the phone app". Android says that it is restricted. This has to happen first, or step 3 is missing.
2. Press "App info" in the box that comes then.
3. Press the three dots at the top right, then "Allow restricted settings". Android asks for your PIN or fingerprint.
4. Go back to Phone and press "Make this the phone app" again.

The names can differ a little on phones of Samsung, Xiaomi and others.

## Questions

**Can it record calls?** No. Android gives the sound of a call only to apps that came with the phone, and this one is installed later. No setting or permission changes that. If the phone app of your phone can record, you can change back to it at any time: Settings, Apps, Default apps.

**Where are all my contacts?** The search finds them, and "Contacts" in the menu opens your contacts app.

**Can it tell who an unknown number is?** No. That needs the internet, and sends the number to somebody.

**What about emergency calls?** Android always uses the phone app that came with the phone for them.

It has no visual voicemail and no video calls.

The plan and the choices behind it are in [docs/PLAN.md](docs/PLAN.md).

## Licence

[AGPL-3.0](LICENSE). Work of others in it keeps its own licence. The full list is in the app: Settings, Licences. Among it:

- [Fossify Phone](https://github.com/FossifyOrg/Phone), [GPL-3.0](docs/GPL-3.0.txt): how two calls are ordered and how its files are read follows it
- The font Montserrat, [SIL Open Font License](docs/OFL.txt)
- Icons from [Feather](https://feathericons.com), MIT, and the mark of GitHub from Octicons, MIT
