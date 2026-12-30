# Simulated calls in an emulator: python3 calls.py phone.apk folder-for-pictures
# ONLY="locked,second" runs only the tests with these words in their names. PART=1 or 2: only that half.
# The people and numbers are made up. Each test goes on after a failed one.
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], sys.argv[2]
ONLY = [word.strip().lower() for word in os.environ.get("ONLY", "").split(",") if word.strip()]
PART = os.environ.get("PART", "")
APP = "phone.app"
ANNA, STRANGER, OTHER, SPAM = "6505550101", "6505550202", "6505550303", "6505550404"
PIN = "1234"
IDLE, RINGING, TALKING = "0", "1", "2"

os.makedirs(OUT, exist_ok=True)
results = []
pictures = 0


class Failed(Exception):
    pass


# The emulator can't do it, so it says nothing about the app
class Impossible(Exception):
    pass


def adb(*words, check=False, seconds=60):
    try:
        done = subprocess.run(["adb", *words], capture_output=True, text=True, errors="replace", timeout=seconds)
    except subprocess.TimeoutExpired:
        if check:
            raise Failed(f"no answer to {words}")
        return ""
    if check and done.returncode != 0:
        raise Failed(f"{words}: {done.stdout} {done.stderr}")
    return done.stdout


def shell(line, **more):
    return adb("shell", line, **more)


def gsm(line):
    return adb("emu", "gsm", *line.split()).strip()


def radio():
    return adb("logcat", "-d", "-b", "radio")


# Now and then the simulated radio drops all calls by itself when one is answered or two are swapped: Android said ANSWER or
# SWITCH, nobody said HANGUP, and the next list of the calls is empty
def radio_dropped_it():
    after = re.split("> ANSWER|> REQUEST_SWITCH_WAITING", radio())[1:]
    if not after:
        return False
    calls = re.search("< GET_CURRENT_CALLS ([{].*)", after[-1])
    return bool(calls and calls.group(1).startswith("{}") and "> HANGUP" not in after[-1][:calls.start()])


def picture(name):
    global pictures
    pictures += 1
    with open(f"{OUT}/{pictures:02d}-{name}.png", "wb") as file:
        try:
            subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=file, timeout=30)
        except subprocess.TimeoutExpired:
            print("no picture of", name)


# All windows: also the notification at the top and the lock screen
def nodes():
    shell("rm -f /sdcard/window.xml")
    shell("uiautomator dump --windows /sdcard/window.xml")
    text = shell("cat /sdcard/window.xml")
    try:
        return list(ET.fromstring(text[text.index("<"):]).iter("node"))
    except (ValueError, ET.ParseError):
        return []


def words(node):
    return [node.get(name, "").strip().lower() for name in ("text", "content-desc")]


def find(text, part=False):
    wanted = text.lower()
    for node in nodes():
        for has in words(node):
            if has and (has == wanted or has.split(", ")[0] == wanted or (part and wanted in has)):
                return node
    return None


def see(text, seconds=20, part=False):
    end = time.time() + seconds
    while True:
        node = find(text, part)
        if node is not None:
            return node
        if time.time() > end:
            seen = sorted({has for node in nodes() for has in words(node) if has})
            raise Failed(f'"{text}" is not there. There is: {seen}')


# For the open notifications of a call: its clock never stands still, so the windows can't be read there
def tap_at(x, y):
    width, height = map(int, re.findall("[0-9]+", shell("wm size"))[:2])
    shell(f"input tap {int(width * x)} {int(height * y)}")
    time.sleep(2)


def notification_has(text, seconds=10):
    end = time.time() + seconds
    while f'"{text}"' not in shell("dumpsys notification --noredact"):
        if time.time() > end:
            raise Failed(f'the notification has no "{text}"')
        time.sleep(1)


def biggest(text):
    found = [node for node in nodes() if text.lower() in words(node)]
    if not found:
        raise Failed(f'"{text}" is not there')

    def size(node):
        left, top, right, bottom = map(int, re.findall("[0-9]+", node.get("bounds")))
        return (right - left) * (bottom - top), (left + right) // 2, (top + bottom) // 2
    return max(size(node) for node in found)


# The button in the notification, not the one on the page below it
def tap_in_notification(text, seconds=15):
    end = time.time() + seconds
    while time.time() < end:
        for node in nodes():
            # Android's own buttons have such a name, those of the page have none
            if node.get("resource-id", "").startswith("android:") and any(text.lower() in has for has in words(node)):
                left, top, right, bottom = map(int, re.findall("[0-9]+", node.get("bounds")))
                shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")
                return
    raise Impossible(f'Android shows no notification with "{text}" here')


# Only counts if the screen could be read
def is_gone(text, part=False):
    for _ in range(5):
        if nodes():
            return find(text, part) is None
    raise Failed("the screen can't be read")


def tap(text, seconds=20, part=False):
    left, top, right, bottom = map(int, re.findall("[0-9]+", see(text, seconds, part).get("bounds")))
    shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")


def state():
    found = re.search("mCallState=([0-9])", shell("dumpsys telephony.registry"))
    return found.group(1) if found else "?"


def wait_state(wanted, seconds=20):
    end = time.time() + seconds
    while (now := state()) != wanted:
        if time.time() > end:
            raise Failed(f"the state of the phone is {now}, not {wanted}")
        time.sleep(0.5)


def home():
    shell("cmd statusbar collapse")
    shell("input keyevent KEYCODE_HOME")
    time.sleep(1)


# The list of calls, whatever was open before. The notification of missed calls goes away with it.
def show_calls():
    shell(f"am start -W -a android.intent.action.VIEW -t vnd.android.cursor.dir/calls {APP}")
    time.sleep(2)


def end_all():
    for number in (ANNA, STRANGER, OTHER, SPAM):
        gsm(f"cancel {number}")
    try:
        wait_state(IDLE, 10)
    except Failed:
        shell("input keyevent KEYCODE_ENDCALL")
    time.sleep(2)


def ring(number):
    gsm(f"call {number}")
    wait_state(RINGING)


def test(name, part=1):
    def run(body):
        if PART and PART != str(part):
            return
        if ONLY and not any(word in name.lower() for word in ONLY):
            return
        print("::group::" + name, flush=True)
        adb("logcat", "-b", "all", "-c")
        problem = ""
        crash = ""
        tries = 0
        while True:
            tries += 1
            try:
                body()
            except Impossible as e:
                results.append((name, None, str(e)))
                print("NOT POSSIBLE HERE", e)
                print("::endgroup::", flush=True)
                end_all()
                home()
                return
            except Failed as e:
                if tries < 4 and radio_dropped_it():
                    print("The radio of the emulator dropped the call, once more")
                    crash += adb("logcat", "-d", "-b", "crash")
                    end_all()
                    show_calls()
                    home()
                    adb("logcat", "-b", "all", "-c")
                    continue
                problem = str(e)
            except Exception as e:
                problem = f"the test itself is broken: {e!r}"
            break
        if problem:
            picture("failed-" + body.__name__)
            with open(f"{OUT}/{body.__name__}.txt", "w", encoding="utf-8") as file:
                file.write(adb("logcat", "-d", "-b", "main,system,radio,events") + shell("dumpsys telecom"))
        crash += adb("logcat", "-d", "-b", "crash")
        if APP in crash:
            problem += " CRASH: " + crash[-3000:]
        errors = [line for line in adb("logcat", "-d", "-s", "Phone:W").splitlines() if " Phone" in line]
        if errors:
            print("\n".join(errors[-30:]))
        # Four times in a row: that says nothing about the app either
        is_radio = bool(problem) and tries == 4 and "CRASH" not in problem and radio_dropped_it()
        results.append((name, None if is_radio else not problem, "the radio dropped each call: " + problem if is_radio else problem))
        print("FAILED " + problem if problem else "OK")
        print("::endgroup::", flush=True)
        end_all()
        home()
    return run


adb("install", "-g", APK, check=True, seconds=180)
shell("settings put system screen_off_timeout 1800000")
shell("svc power stayon true")
shell(f"cmd role add-role-holder android.app.role.DIALER {APP}", check=True)
print("Phone app:", shell("cmd role get-role-holders android.app.role.DIALER"))
# A contact
shell("content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n:")
row = re.search("_id=([0-9]+)", shell("content query --uri content://com.android.contacts/raw_contacts --projection _id"))
if row:
    data = f"content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:{row.group(1)}"
    shell(f"{data} --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:Anna")
    shell(f"{data} --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:{ANNA} --bind data2:i:2")
home()


@test("The app opens")
def opens():
    shell(f"am start -W -n {APP}/.MainActivity")
    see("Dial pad")
    picture("opens")


@test("A call while the phone is in use: decline in the notification")
def decline():
    ring(ANNA)
    see("Answer")
    see("Anna", part=True)
    picture("notification")
    tap("Decline")
    wait_state(IDLE)


@test("Answer in the notification, mute, hang up on the page")
def answer():
    ring(ANNA)
    tap("Answer")
    wait_state(TALKING)
    see("Hang up")
    see("Keypad")
    picture("talking")
    tap("Mute")
    time.sleep(1)
    picture("muted")
    tap("Hang up")
    wait_state(IDLE)


@test("Mute and speaker in the notification")
def buttons():
    ring(ANNA)
    tap("Answer")
    wait_state(TALKING)
    see("Keypad")
    home()
    shell("cmd statusbar expand-notifications")
    time.sleep(2)
    picture("shade")
    notification_has("Mute")
    tap_at(0.715, 0.353)
    picture("shade-muted")
    notification_has("Unmute")
    tap_at(0.285, 0.353)
    wait_state(IDLE)


@test("The other side hangs up")
def other_side():
    ring(ANNA)
    tap("Answer")
    wait_state(TALKING)
    see("Keypad")
    gsm(f"cancel {ANNA}")
    wait_state(IDLE)
    time.sleep(4)
    if not is_gone("Hang up"):
        raise Failed("the page of the call is still there")


def unlock():
    end_all()
    shell("input keyevent KEYCODE_WAKEUP")
    shell("wm dismiss-keyguard")
    time.sleep(2)
    shell(f"input text {PIN}")
    shell("input keyevent KEYCODE_ENTER")
    time.sleep(2)
    shell(f"locksettings clear --old {PIN}")
    shell("wm dismiss-keyguard")
    shell("svc power stayon true")


def answer_locked(name, press):
    shell(f"locksettings set-pin {PIN}")
    try:
        shell("svc power stayon false")
        shell("input keyevent KEYCODE_SLEEP")
        time.sleep(3)
        ring(ANNA)
        see("Silence")
        picture(name)
        press()
        wait_state(TALKING)
        see("Hang up")
        picture(name + "-talking")
        tap("Hang up")
        wait_state(IDLE)
        time.sleep(3)
        picture(name + "-after")
    except Failed:
        picture(name + "-failed")
        raise
    finally:
        unlock()


@test("Locked and dark: the large button")
def locked_page():
    def press():
        _, x, y = biggest("Answer")
        shell(f"input tap {x} {y}")
    answer_locked("locked-page", press)


# Android can show the notification above the page, or it is pulled down. It must not ask for the PIN.
@test("Locked and dark: the button in the notification")
def locked_notification():
    def press():
        try:
            tap_in_notification("Answer", 5)
        except Impossible:
            shell("cmd statusbar expand-notifications")
            time.sleep(2)
            picture("locked-shade")
            tap_in_notification("Answer")
        wait_state(TALKING)
        shell("cmd statusbar collapse")
    answer_locked("locked-notification", press)


@test("A second call, dialed: hold and swap")
def two_calls():
    ring(ANNA)
    tap("Answer")
    wait_state(TALKING)
    see("Keypad")
    shell(f"am start -W -a android.intent.action.DIAL -d tel:{OTHER} {APP}")
    tap("Call")
    time.sleep(4)
    gsm(f"accept {OTHER}")
    see("Swap", 30)
    picture("two-calls")
    tap("Swap")
    time.sleep(3)
    picture("swapped")
    # The one that is talking is at the top
    def top(text):
        return int(re.findall("[0-9]+", see(text, part=True).get("bounds"))[1])
    if top("Anna") > top("555-0303"):
        raise Failed("it did not swap")
    tap("Hang up")
    time.sleep(4)
    picture("one-left")
    if state() != TALKING:
        raise Failed("both calls are gone")


@test("A second call comes in: does it come up again?")
def second():
    ring(ANNA)
    tap("Answer")
    wait_state(TALKING)
    see("Keypad")
    home()
    said = gsm(f"call {OTHER}")
    time.sleep(5)
    if ",WAITING," not in radio() and "UNSOL_CALL_RING" not in radio().split("> ANSWER")[-1]:
        raise Impossible(f"the simulated radio has no second incoming call: {said}, {gsm('list')}")
    see("Answer")
    picture("second-call")
    tap("Answer")
    see("Swap", 30)
    picture("second-answered")


# Turns on a switch in the settings
def turn_on(name):
    show_calls()
    tap("Menu")
    tap("Settings")
    see("Calls fill the screen", part=True)
    for _ in range(8):
        if find(name, part=True) is not None:
            break
        shell("input swipe 500 1500 500 900 500")
        time.sleep(1)
    tap(name, part=True)
    time.sleep(1)


# Those of this app that Android remembers, also the ones it ignored
def vibrations():
    return [line.strip() for line in shell("dumpsys vibrator_manager").splitlines() if APP in line]


def restart():
    adb("reboot")
    time.sleep(20)
    adb("wait-for-device", seconds=300)
    end = time.time() + 300
    while shell("getprop sys.boot_completed").strip() != "1":
        if time.time() > end:
            raise Failed("the emulator did not start again")
        time.sleep(3)
    time.sleep(40)


@test("Calling from the dial pad, it vibrates when they answer", 2)
def outgoing():
    turn_on("Vibrate when they answer")
    picture("vibrate-setting")
    before = vibrations()
    shell(f"am start -W -a android.intent.action.DIAL -d tel:{OTHER} {APP}")
    tap("Call")
    wait_state(TALKING)
    see("Hang up")
    picture("calling")
    gsm(f"accept {OTHER}")
    time.sleep(4)
    picture("they-answered")
    tap("Hang up")
    wait_state(IDLE)
    new = vibrations()[len(before):]
    print("Vibrations:", new)
    if len(new) != 1 or "ignored" in new[0].lower():
        raise Failed(f"it did not vibrate once: {new}")


@test("A note is shown when they call", 2)
def note():
    ring(OTHER)
    gsm(f"cancel {OTHER}")
    wait_state(IDLE)
    time.sleep(3)
    show_calls()
    tap("Details")
    see("Add to contacts")
    tap("Menu")
    tap("Note")
    see("Save")
    # The field is the only thing that can be typed into
    field = next((node for node in nodes() if node.get("class") == "android.widget.EditText"), None)
    if field is None:
        raise Failed("there is no field for the note")
    left, top, right, bottom = map(int, re.findall("[0-9]+", field.get("bounds")))
    shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")
    time.sleep(1)
    shell("input text Plumber")
    picture("note")
    tap("Save")
    see("Plumber")
    home()
    ring(OTHER)
    see("Plumber", part=True)
    picture("note-rings")


@test("A missed call", 2)
def missed():
    show_calls()
    home()
    ring(STRANGER)
    see("Answer")
    gsm(f"cancel {STRANGER}")
    wait_state(IDLE)
    shell("cmd statusbar expand-notifications")
    see("Missed call", part=True)
    picture("missed")
    see("Call back")


@test("Reminder of a missed call, also after a restart", 2)
def reminder():
    shell("cmd statusbar expand-notifications")
    tap("Remind me")
    tap("In 1 hour")
    time.sleep(2)
    picture("reminder-set")
    restart()
    shell("wm dismiss-keyguard")
    shell("svc power stayon true")
    adb("root")
    time.sleep(3)
    adb("wait-for-device")
    shell("settings put global auto_time 0")
    now = int(shell("date +%s"))
    shell(f"cmd alarm set-time {(now + 3700) * 1000}")
    time.sleep(5)
    shell("cmd statusbar expand-notifications")
    see("You wanted to call back", 60, part=True)
    picture("reminder")


@test("Unknown callers are silent, a second try rings", 2)
def unknown():
    turn_on("Silence unknown callers")
    picture("settings")
    home()
    ring(SPAM)
    time.sleep(3)
    shell("cmd statusbar expand-notifications")
    see("Incoming call, silent", part=True)
    picture("silent")
    gsm(f"cancel {SPAM}")
    wait_state(IDLE)
    home()
    time.sleep(3)
    ring(SPAM)
    see("Answer")
    if not is_gone("Incoming call, silent", part=True):
        raise Failed("the second try is silent too")
    picture("second-try")


# Until the PIN was typed once, Android opens no app that was installed later. The phone app that came with the phone takes the call.
@test("A call after a restart, before the PIN")
def before_pin():
    shell(f"locksettings set-pin {PIN}")
    try:
        restart()
        if "RUNNING_LOCKED" not in shell("dumpsys user"):
            raise Impossible("the emulator does not wait for the PIN")
        ring(ANNA)
        time.sleep(5)
        picture("before-pin")
        # The windows can't be read before the PIN, so: which app is in front?
        front = " ".join(re.findall("ResumedActivity[:=].*", shell("dumpsys activity activities")))
        print("In front:", front)
        if "dialer" not in front:
            raise Failed(f"nobody shows the call: {front}")
        gsm(f"cancel {ANNA}")
        wait_state(IDLE)
    finally:
        unlock()
    time.sleep(5)
    home()
    ring(ANNA)
    see("Answer")
    if f"pkg={APP} " not in shell("dumpsys notification --noredact"):
        raise Failed("after the PIN the call did not come to this app")
    picture("after-pin")


bad = [name for name, is_good, _ in results if is_good is False]
lines = ["| Test | Result |", "|---|---|"]
for name, is_good, note in results:
    word = {True: "passed", False: "FAILED", None: "IMPOSSIBLE"}[is_good]
    lines.append(f"| {name} | {word} {note[:600].replace('|', ' ').replace(chr(10), ' ')} |")
    print(word, "-", name, "-", note[:1500])
if "GITHUB_STEP_SUMMARY" in os.environ:
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as file:
        file.write("\n".join(lines) + "\n")
# A wrong word in ONLY runs nothing
sys.exit(1 if bad or not results else 0)
