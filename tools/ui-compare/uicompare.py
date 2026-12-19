"""
Screenshots the same pages of two Dantotsu builds and diffs them, to check that a screen moved to
Compose looks the way it did. Works on WSA (each app window is its own display there) and on phones.

On WSA the app is started on Android display UICOMPARE_DISPLAY (default 3: the right-hand Windows
monitor, DISPLAY3, on this machine; set it empty to leave the choice to WSA), and keyboard focus is
handed straight back whenever the WSA window takes it, so a run doesn't get in the user's way.

    python uicompare.py capture ani.dantotsu.beta runs/before flows/settings.flow
    python uicompare.py capture ani.dantotsu       runs/release flows/settings.flow
    python uicompare.py diff runs/before runs/after runs/diff-settings

A flow is one step per line:
    launch                 force-stop, then start the app from its launcher icon
    link <url>             send a link to the running app (no force-stop)
    size W H               resize the app window to W x H pixels (WSA), so both builds match
    tap <text>             tap the first view whose text or content description is <text>
    tapid <id>             tap the first view with that resource id (without the package prefix)
    tapat X Y              tap at X, Y pixels from the app window's top left (unlabelled icons)
    flingid <id> up|down   swipe that view away, if it's there (banners)
    type <text>            type into the focused field (spaces allowed)
    hidekb                 close the on-screen keyboard if it's up
    back                   the back key
    swipe up|down          scroll the page by most of its height
    wait <seconds>
    shot <name>            screenshot the app window into <name>.png
Lines starting with # are comments.

diff writes, per screenshot present in both runs, <name>.png: before | after | changed pixels in
red, and prints the share of pixels that differ.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from io import BytesIO

from PIL import Image, ImageChops

ADB = ["adb"] + (["-s", os.environ["ANDROID_SERIAL"]] if os.environ.get("ANDROID_SERIAL") else [])
# Git Bash rewrites /sdcard/... arguments into Windows paths without this.
ENV = dict(os.environ, MSYS_NO_PATHCONV="1")


def adb(*args, binary=False):
    out = subprocess.run(ADB + list(args), capture_output=True, env=ENV, check=False)
    return out.stdout if binary else out.stdout.decode("utf-8", "replace")


# The Android display apps are started on. WSA has one per Windows monitor: here 0 is DISPLAY1 (the
# main one), 2 is DISPLAY2 (left) and 3 is DISPLAY3 (right), where the user wants test runs.
TARGET_DISPLAY = os.environ.get("UICOMPARE_DISPLAY", "3") or None

DISPLAY = {"id": None}  # logical display of the app being driven (WSA gives each window its own)


def dump(pkg=None):
    """Views of every window (focused or not, since WSA windows often aren't):
    (text, desc, resource-id, (l, t, r, b), package). With [pkg], only that app's, and its display
    is remembered for taps."""
    adb("shell", "uiautomator", "dump", "--windows", "/sdcard/uicompare.xml")
    xml = adb("exec-out", "cat", "/sdcard/uicompare.xml")
    nodes = []
    try:
        root = ET.fromstring(xml[xml.index("<"):])
    except (ValueError, ET.ParseError):
        return nodes
    displays_ = root.findall("display") or [root]
    for disp in displays_:
        for n in disp.iter("node"):
            package = n.get("package", "")
            if pkg and package != pkg:
                continue
            if pkg:
                DISPLAY["id"] = disp.get("id")
            b = [int(v) for v in re.findall(r"-?\d+", n.get("bounds", "[0,0][0,0]"))]
            nodes.append((n.get("text", ""), n.get("content-desc", ""), n.get("resource-id", ""), tuple(b), package))
    return nodes


def input_(*args):
    d = DISPLAY["id"]
    adb("shell", "input", *(["-d", d] if d else []), *args)


def app_bounds(pkg):
    boxes = []
    for _ in range(5):  # uiautomator sometimes returns nothing while the screen animates
        boxes = [n[3] for n in dump(pkg)]
        if boxes:
            break
        time.sleep(1)
    if not boxes:
        return None
    # The window's root view; children (Compose nodes especially) can report bounds past its edge.
    return boxes[0]


def displays():
    ids = re.findall(r"Display (\d+) ", adb("shell", "dumpsys", "SurfaceFlinger", "--display-id"))
    return ids or [None]


def screenshot(pkg):
    """The app's window. With several displays (WSA), the one that isn't black where the app is."""
    box = app_bounds(pkg)
    best = None
    for d in displays():
        png = adb("exec-out", "screencap", "-p", *(["-d", d] if d else []), binary=True)
        try:
            img = Image.open(BytesIO(png)).convert("RGB")
        except Exception:
            continue
        crop = img.crop(box) if box else img
        if crop.convert("L").getextrema()[1] > 0:
            return crop
        best = best or crop
    return best


def task_id(pkg):
    m = re.search(r"Task\{\w+ #(\d+)[^}]*A=\d+:" + re.escape(pkg) + r"\b", adb("shell", "dumpsys", "activity", "activities"))
    return m.group(1) if m else None


def tap_node(pkg, pred, what):
    for _ in range(10):
        for text, desc, rid, b, _pkg in dump(pkg):
            if pred(text, desc, rid) and b[2] > b[0]:
                input_("tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
                return
        time.sleep(1)
    raise SystemExit(f"nothing to tap: {what}")


def on_target():
    """`am start` options putting the activity on [TARGET_DISPLAY], if the device has that display."""
    logical = set(re.findall(r"mDisplayId=(\d+)", adb("shell", "dumpsys", "display")))
    if TARGET_DISPLAY and TARGET_DISPLAY in logical:
        return ["--display", TARGET_DISPLAY]
    return []


def launcher_activity(pkg):
    out = adb("shell", "cmd", "package", "resolve-activity", "--brief",
              "-c", "android.intent.category.LAUNCHER", pkg).strip().splitlines()
    return out[-1].strip() if out and "/" in out[-1] else None


def capture(pkg, out, flow):
    from winfocus import FocusGuard
    with FocusGuard():
        run_flow(pkg, out, flow)


def run_flow(pkg, out, flow):
    os.makedirs(out, exist_ok=True)
    size = None
    for raw in open(flow, encoding="utf-8"):
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        cmd, _, arg = line.partition(" ")
        print(f"  {pkg}: {line}")
        if cmd == "launch":
            adb("shell", "am", "force-stop", pkg)
            activity = launcher_activity(pkg)
            if activity:
                adb("shell", "am", "start", *on_target(), "-n", activity)
            else:
                adb("shell", "monkey", "-p", pkg, "-c", "android.intent.category.LAUNCHER", "1")
            time.sleep(6)
            if size:
                resize(pkg, size)
        elif cmd == "open":
            # A link the app handles, opened straight into its page (fresh process, as launch).
            adb("shell", "am", "force-stop", pkg)
            adb("shell", "am", "start", *on_target(), "-a", "android.intent.action.VIEW", "-d", arg, "-p", pkg)
            time.sleep(6)
            if size:
                resize(pkg, size)
        elif cmd == "link":
            # A link sent to the running app: some (anilist.co/user/...) only land when the app
            # is already up, as its main screen hands them on once loaded.
            adb("shell", "am", "start", *on_target(), "-a", "android.intent.action.VIEW", "-d", arg, "-p", pkg)
            time.sleep(6)
            if size:
                resize(pkg, size)
        elif cmd == "size":
            size = tuple(int(v) for v in arg.split())
            resize(pkg, size)
        elif cmd == "tap":
            tap_node(pkg, lambda t, d, r: arg in (t, d), arg)
            time.sleep(2)
        elif cmd == "tapid":
            tap_node(pkg, lambda t, d, r: r.endswith(":id/" + arg), arg)
            time.sleep(2)
        elif cmd == "tapat":
            box = app_bounds(pkg) or (0, 0, 0, 0)
            x, y = (int(v) for v in arg.split())
            input_("tap", str(box[0] + x), str(box[1] + y))
            time.sleep(2)
        elif cmd == "mouseat":
            # A mouse click, as WSA delivers one (hover, button press/release), not a touch.
            box = app_bounds(pkg) or (0, 0, 0, 0)
            x, y = (int(v) for v in arg.split())
            input_("mouse", "tap", str(box[0] + x), str(box[1] + y))
            time.sleep(2)
        elif cmd == "flingid":
            rid, _, direction = arg.partition(" ")
            hit = [n[3] for n in dump(pkg) if n[2].endswith(":id/" + rid)]
            if hit:
                b = hit[0]
                x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
                dy = -(b[3] - b[1]) * 2 if direction == "up" else (b[3] - b[1]) * 2
                input_("swipe", str(x), str(y), str(x), str(max(0, y + dy)), "150")
                time.sleep(1.5)
        elif cmd == "type":
            input_("text", arg.replace(" ", "%s"))
            time.sleep(2)
        elif cmd == "hidekb":
            if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
                input_("keyevent", "111")  # Escape closes the IME without leaving the page
                time.sleep(1)
        elif cmd == "key":
            # An Android keycode, e.g. 66 (Enter) to submit a search field.
            input_("keyevent", arg)
            time.sleep(1.5)
        elif cmd == "back":
            input_("keyevent", "4")
            time.sleep(1.5)
        elif cmd == "swipe":
            box = app_bounds(pkg) or (0, 0, 1080, 1920)
            x = (box[0] + box[2]) // 2
            top, bottom = box[1] + (box[3] - box[1]) // 5, box[3] - (box[3] - box[1]) // 5
            a, b = (bottom, top) if arg == "up" else (top, bottom)
            input_("swipe", str(x), str(a), str(x), str(b), "600")
            time.sleep(1.5)
        elif cmd == "swipexy":
            # x1 y1 x2 y2 [ms], in the app window's coordinates, as tapat.
            box = app_bounds(pkg) or (0, 0, 0, 0)
            v = [int(n) for n in arg.split()]
            ms = str(v[4]) if len(v) > 4 else "400"
            input_("swipe", str(box[0] + v[0]), str(box[1] + v[1]),
                   str(box[0] + v[2]), str(box[1] + v[3]), ms)
            time.sleep(1.5)
        elif cmd == "wait":
            time.sleep(float(arg))
        elif cmd == "shot":
            img = screenshot(pkg)
            img.save(os.path.join(out, arg + ".png"))
            print(f"    saved {arg}.png {img.size}")
        else:
            raise SystemExit(f"unknown step: {line}")


ORIGINAL = {}  # task id -> bounds before the first resize, put back when the run ends


def task_bounds(tid):
    out = adb("shell", "dumpsys", "activity", "activities")
    i = out.find("Task{") if tid is None else out.find("#" + tid + " ")
    m = re.search(r"mBounds=Rect\((-?\d+), (-?\d+) - (-?\d+), (-?\d+)\)", out[i:]) if i >= 0 else None
    return tuple(int(v) for v in m.groups()) if m else None


def restore():
    for tid, b in ORIGINAL.items():
        adb("shell", "am", "task", "resize", tid, *map(str, b))
    ORIGINAL.clear()


def resize(pkg, size):
    tid = task_id(pkg)
    if tid and tid not in ORIGINAL:
        b = task_bounds(tid)
        if b and b[2] > b[0]:
            ORIGINAL[tid] = b
    if tid:
        w, h = size
        adb("shell", "am", "task", "resize", tid, "100", "50", str(100 + w), str(50 + h))
        time.sleep(2)


def diff(a_dir, b_dir, out):
    os.makedirs(out, exist_ok=True)
    names = sorted(set(os.listdir(a_dir)) & set(os.listdir(b_dir)))
    for name in names:
        a = Image.open(os.path.join(a_dir, name)).convert("RGB")
        b = Image.open(os.path.join(b_dir, name)).convert("RGB")
        if a.size != b.size:
            b = b.resize(a.size)
            print(f"{name}: sizes differ, after resized to {a.size}")
        # Anti-aliasing noise below 24/255 doesn't count as a change.
        mask = ImageChops.difference(a, b).convert("L").point(lambda v: 255 if v > 24 else 0)
        changed = mask.histogram()[255] / (a.size[0] * a.size[1])
        red = Image.new("RGB", a.size, (255, 0, 0))
        overlay = Image.composite(red, a.point(lambda v: v // 3), mask)
        sheet = Image.new("RGB", (a.size[0] * 3 + 20, a.size[1]), (40, 40, 40))
        for i, im in enumerate((a, b, overlay)):
            sheet.paste(im, (i * (a.size[0] + 10), 0))
        sheet.save(os.path.join(out, name))
        print(f"{name}: {changed * 100:.2f}% of pixels differ")


if __name__ == "__main__":
    if len(sys.argv) == 5 and sys.argv[1] == "capture":
        try:
            capture(sys.argv[2], sys.argv[3], sys.argv[4])
        finally:
            # The window on screen keeps its own size: leave the app's layout matching it again.
            restore()
    elif len(sys.argv) == 5 and sys.argv[1] == "diff":
        diff(sys.argv[2], sys.argv[3], sys.argv[4])
    else:
        print(__doc__)
        sys.exit(1)
