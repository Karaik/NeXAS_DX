"""Check embedded icons and start each packaged x64 launcher on a private Windows desktop."""
from __future__ import annotations

import argparse
import ctypes
import os
import struct
import subprocess
import time
from ctypes import wintypes
from pathlib import Path

import pefile
import win32api
import win32con
import win32event
import win32process
import psutil
import win32job

from private_run import private_job

from measure import ROOT, private_desktop

user = ctypes.WinDLL("user32", use_last_error=True)
visit = ctypes.WINFUNCTYPE(wintypes.BOOL, wintypes.HWND, wintypes.LPARAM)
user.OpenDesktopW.argtypes = [wintypes.LPCWSTR, wintypes.DWORD, wintypes.BOOL, wintypes.DWORD]
user.OpenDesktopW.restype = wintypes.HANDLE
user.CloseDesktop.argtypes = [wintypes.HANDLE]
user.EnumDesktopWindows.argtypes = [wintypes.HANDLE, visit, wintypes.LPARAM]
user.GetWindowThreadProcessId.argtypes = [wintypes.HWND, ctypes.POINTER(wintypes.DWORD)]
user.GetWindowTextW.argtypes = [wintypes.HWND, wintypes.LPWSTR, ctypes.c_int]
user.IsWindowVisible.argtypes = user.IsHungAppWindow.argtypes = [wintypes.HWND]
user.PostMessageW.argtypes = [wintypes.HWND, wintypes.UINT, wintypes.WPARAM, wintypes.LPARAM]


def icons(path: Path) -> int:
    data = (ROOT / "src/main/resources/icon.ico").read_bytes()
    count = struct.unpack_from("<H", data, 4)[0]
    with pefile.PE(str(path)) as pe:
        if pe.FILE_HEADER.Machine != 0x8664:
            raise ValueError(f"{path.name} is not x64")
        groups = {r.id: r.directory.entries for r in pe.DIRECTORY_ENTRY_RESOURCE.entries}

        def read(item):
            record = item.directory.entries[0].data.struct
            return pe.get_data(record.OffsetToData, record.Size)

        parts = {item.id: read(item) for item in groups[3]}
        actual = read(groups[14][0])
        if count != len(parts) or count != struct.unpack_from("<H", actual, 4)[0]:
            raise ValueError("Wrong number of icon sizes")
        for i in range(count):
            ico = struct.unpack_from("<BBBBHHII", data, 6 + i * 16)
            group = struct.unpack_from("<BBBBHHIH", actual, 6 + i * 14)
            if ico[:-1] != group[:-1] or data[ico[-1]:ico[-1] + ico[-2]] != parts[group[-1]]:
                raise ValueError(f"Different icon at index {i} in {path.name}")
    return count


def visible(desktop, pids):
    found = {}

    @visit
    def read(window, unused):
        current = wintypes.DWORD()
        user.GetWindowThreadProcessId(window, ctypes.byref(current))
        if current.value in pids and user.IsWindowVisible(window):
            caption = ctypes.create_unicode_buffer(512)
            user.GetWindowTextW(window, caption, len(caption))
            found[window] = caption.value
        return True

    user.EnumDesktopWindows(desktop, read, 0)
    return found


def run(exe: Path, folder: Path, name: str, game: Path | None, classes: Path) -> None:
    count = icons(exe)
    env = dict(os.environ)
    env["TMPDIR"] = env["TEMP"] = env["TMP"] = env["APPDATA"] = env["LOCALAPPDATA"] = str(folder)
    env["JAVA_TOOL_OPTIONS"] = (
        f'-XX:-UsePerfData -Dprism.order=sw "-Duser.home={folder}" "-Djava.io.tmpdir={folder}" '
        f'"-Xbootclasspath/a:{classes}" -Djava.util.prefs.PreferencesFactory=com.giga.nexas.IsolatedPreferences')
    si = win32process.STARTUPINFO()
    si.lpDesktop = name
    desktop = user.OpenDesktopW(name.rsplit(chr(92), 1)[-1], 0, False, 0x41)
    if not desktop:
        raise ctypes.WinError(ctypes.get_last_error())
    args = [str(exe)]
    studio = "StageStudio" in exe.name
    sfw = "-SFW" in exe.stem
    if studio and game is not None:
        args.append("--game=" + str(game))
    wanted = "NeXAS Stage Studio" if studio else "NeXAS DX Converter"
    proc = thread = None
    windows = {}
    job = private_job()
    try:
        proc, thread, pid, _ = win32process.CreateProcess(
            str(exe), subprocess.list2cmdline(args), None, None, False,
            win32con.CREATE_NO_WINDOW | win32con.CREATE_UNICODE_ENVIRONMENT | win32con.CREATE_SUSPENDED,
            env, str(folder), si)
        try:
            win32job.AssignProcessToJobObject(job, proc)
        except Exception:
            win32api.TerminateProcess(proc, 1)
            raise
        win32process.ResumeThread(thread)
        parent = psutil.Process(pid)
        deadline = time.monotonic() + 40
        while time.monotonic() < deadline:
            if win32event.WaitForSingleObject(proc, 80) == win32event.WAIT_OBJECT_0:
                raise RuntimeError(f"{exe.name} exited early with code {win32process.GetExitCodeProcess(proc)}")
            pids = {pid, *(process.pid for process in parent.children(recursive=True))}
            windows = visible(desktop, pids)
            match = next(((hwnd, title) for hwnd, title in windows.items()
                          if wanted in title and ("[SFW]" in title) == sfw), None)
            if match:
                hwnd, title = match
                # Allow auto-connect, background art and the next few JavaFX pulses to complete.
                if win32event.WaitForSingleObject(proc, 2400) == win32event.WAIT_OBJECT_0:
                    raise RuntimeError(f"{exe.name} stopped after initial display")
                if visible(desktop, pids).get(hwnd) != title or user.IsHungAppWindow(hwnd):
                    raise RuntimeError(f"Window unavailable: {exe.name}")
                if not user.PostMessageW(hwnd, win32con.WM_CLOSE, 0, 0):
                    raise ctypes.WinError(ctypes.get_last_error())
                if win32event.WaitForSingleObject(proc, 12000) != win32event.WAIT_OBJECT_0:
                    raise TimeoutError(f"{exe.name} did not close")
                if win32process.GetExitCodeProcess(proc):
                    raise RuntimeError(f"{exe.name} exited abnormally")
                print(f"{exe.name} | {count} embedded icons | {title} | closed normally", flush=True)
                return
        raise TimeoutError(f"No matching window for {exe.name}: {list(windows.values())}")
    finally:
        if proc is not None:
            if win32event.WaitForSingleObject(proc, 0) != win32event.WAIT_OBJECT_0:
                win32api.TerminateProcess(proc, 1)
            proc.Close()
        if thread is not None:
            thread.Close()
        job.Close()
        user.CloseDesktop(desktop)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--app", type=Path, required=True)
    cli.add_argument("--out", type=Path, required=True)
    cli.add_argument("--classes", type=Path, default=ROOT / "target/test-classes")
    cli.add_argument("--game", type=Path)
    opt = cli.parse_args()
    base = ROOT / "target"
    if base.resolve() != base or any(not p.resolve().is_relative_to(base) for p in (opt.out, opt.app)):
        raise ValueError("Use a local desktop image and a new test directory beneath target/")
    opt.out = opt.out.resolve()
    opt.out.mkdir(parents=True)
    isolated = opt.out / "preferences"
    package = Path("com/giga/nexas")
    (isolated / package).mkdir(parents=True)
    for cls in ["IsolatedPreferences.class", "IsolatedPreferences$MemoryNode.class"]:
        source = (opt.classes / package / cls).resolve()
        if not source.is_relative_to(base):
            raise ValueError("Choose test classes under target/")
        (isolated / package / cls).write_bytes(source.read_bytes())
    with private_desktop() as desktop_name:
        for launcher in ("NeXASConverter", "NeXASConverter-SFW", "NeXASStageStudio", "NeXASStageStudio-SFW"):
            run(opt.app.resolve() / (launcher + ".exe"), opt.out, desktop_name,
                opt.game.resolve() if opt.game else None, isolated)
