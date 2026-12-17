"""
Keeps a WSA test run out of the user's way on Windows: finds the app's window and which monitor it
is on, and hands keyboard focus back to whatever window the user had in front, since every
activity start brings the WSA window forward. Does nothing off Windows.
"""
import ctypes
import sys
from ctypes import wintypes

ON_WINDOWS = sys.platform == "win32"

if ON_WINDOWS:
    user32 = ctypes.WinDLL("user32", use_last_error=True)
    kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)
    user32.GetForegroundWindow.restype = wintypes.HWND
    user32.GetWindowThreadProcessId.argtypes = [wintypes.HWND, ctypes.POINTER(wintypes.DWORD)]
    user32.GetWindowThreadProcessId.restype = wintypes.DWORD
    user32.AttachThreadInput.argtypes = [wintypes.DWORD, wintypes.DWORD, wintypes.BOOL]
    user32.SetForegroundWindow.argtypes = [wintypes.HWND]
    user32.BringWindowToTop.argtypes = [wintypes.HWND]
    user32.IsWindow.argtypes = [wintypes.HWND]
    user32.GetWindowRect.argtypes = [wintypes.HWND, ctypes.POINTER(wintypes.RECT)]
    user32.GetWindowTextW.argtypes = [wintypes.HWND, wintypes.LPWSTR, ctypes.c_int]
    user32.IsWindowVisible.argtypes = [wintypes.HWND]
    user32.MonitorFromWindow.argtypes = [wintypes.HWND, wintypes.DWORD]
    user32.MonitorFromWindow.restype = wintypes.HANDLE
    kernel32.OpenProcess.restype = wintypes.HANDLE
    kernel32.OpenProcess.argtypes = [wintypes.DWORD, wintypes.BOOL, wintypes.DWORD]
    kernel32.QueryFullProcessImageNameW.argtypes = [wintypes.HANDLE, wintypes.DWORD, wintypes.LPWSTR,
                                                    ctypes.POINTER(wintypes.DWORD)]
    kernel32.CloseHandle.argtypes = [wintypes.HANDLE]

    class MONITORINFOEX(ctypes.Structure):
        _fields_ = [("cbSize", wintypes.DWORD), ("rcMonitor", wintypes.RECT), ("rcWork", wintypes.RECT),
                    ("dwFlags", wintypes.DWORD), ("szDevice", wintypes.WCHAR * 32)]

    user32.GetMonitorInfoW.argtypes = [wintypes.HANDLE, ctypes.POINTER(MONITORINFOEX)]


def foreground():
    """The window the user has in front now, to give focus back to later."""
    return user32.GetForegroundWindow() if ON_WINDOWS else None


def give_back(hwnd):
    """Puts [hwnd] back in front if something else took its place."""
    if not ON_WINDOWS or not hwnd or not user32.IsWindow(hwnd):
        return
    current = user32.GetForegroundWindow()
    if current == hwnd:
        return
    # Windows only lets the foreground's own input queue hand the foreground on: join it briefly.
    mine = kernel32.GetCurrentThreadId()
    theirs = user32.GetWindowThreadProcessId(current, None) if current else 0
    attached = bool(theirs) and theirs != mine and user32.AttachThreadInput(mine, theirs, True)
    try:
        user32.BringWindowToTop(hwnd)
        user32.SetForegroundWindow(hwnd)
    finally:
        if attached:
            user32.AttachThreadInput(mine, theirs, False)


def _process_name(hwnd):
    pid = wintypes.DWORD()
    user32.GetWindowThreadProcessId(hwnd, ctypes.byref(pid))
    handle = kernel32.OpenProcess(0x1000, False, pid.value)  # PROCESS_QUERY_LIMITED_INFORMATION
    if not handle:
        return ""
    try:
        buf = ctypes.create_unicode_buffer(512)
        size = wintypes.DWORD(512)
        kernel32.QueryFullProcessImageNameW(handle, 0, buf, ctypes.byref(size))
        return buf.value.rsplit("\\", 1)[-1].lower()
    finally:
        kernel32.CloseHandle(handle)


def _is_wsa(hwnd):
    return bool(hwnd) and _process_name(hwnd).startswith("wsa")


class FocusGuard:
    """
    For as long as it runs, hands focus straight back whenever a WSA window takes the foreground
    (each activity start brings the app's window forward), to the last window the user had in
    front. Windows the user brings forward themselves are left alone.
    """

    def __init__(self, interval=0.03):
        import threading
        self.interval = interval
        self.last_user = None
        self.stop_event = threading.Event()
        self.thread = threading.Thread(target=self._run, daemon=True)

    def __enter__(self):
        if ON_WINDOWS:
            current = user32.GetForegroundWindow()
            self.last_user = None if _is_wsa(current) else current
            self.thread.start()
        return self

    def __exit__(self, *exc):
        self.stop_event.set()
        if self.thread.is_alive():
            self.thread.join(1)
            give_back(self.last_user)

    def _run(self):
        while not self.stop_event.wait(self.interval):
            current = user32.GetForegroundWindow()
            if not current or current == self.last_user:
                continue
            if _is_wsa(current):
                give_back(self.last_user)
            else:
                self.last_user = current


def windows_titled(fragment):
    """(title, monitor device name, (l, t, r, b)) of each visible top-level window whose title contains [fragment]."""
    found = []
    if not ON_WINDOWS:
        return found

    @ctypes.WINFUNCTYPE(wintypes.BOOL, wintypes.HWND, wintypes.LPARAM)
    def visit(hwnd, _):
        if user32.IsWindowVisible(hwnd):
            buf = ctypes.create_unicode_buffer(256)
            user32.GetWindowTextW(hwnd, buf, 256)
            if fragment.lower() in buf.value.lower():
                r = wintypes.RECT()
                user32.GetWindowRect(hwnd, ctypes.byref(r))
                info = MONITORINFOEX()
                info.cbSize = ctypes.sizeof(MONITORINFOEX)
                user32.GetMonitorInfoW(user32.MonitorFromWindow(hwnd, 2), ctypes.byref(info))
                found.append((buf.value, info.szDevice, (r.left, r.top, r.right, r.bottom)))
        return True

    user32.EnumWindows(visit, 0)
    return found


if __name__ == "__main__":
    for w in windows_titled(sys.argv[1] if len(sys.argv) > 1 else "Dantotsu"):
        print(w)
