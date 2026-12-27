"""Reproducible packaged JavaFX measurement. Run from repo root on an interactive Windows station."""
from __future__ import annotations

import argparse
import ctypes
import hashlib
import json
import os
import platform
import statistics
import subprocess
import time
import uuid
from contextlib import contextmanager
from ctypes import wintypes
from pathlib import Path

import psutil
import win32api
import win32con
import win32event
import win32file
import win32process
import win32security

ROOT = Path(__file__).resolve().parents[2]
PROBE = "com.giga.nexas.stage.studio.DesktopProbe"


@contextmanager
def private_desktop():
    """Never switch the user's desktop. All test windows, including dialogs, stay here."""
    user = ctypes.WinDLL("user32", use_last_error=True)
    user.CreateDesktopW.restype = wintypes.HANDLE
    user.CreateDesktopW.argtypes = [wintypes.LPCWSTR, wintypes.LPCWSTR, ctypes.c_void_p,
                                    wintypes.DWORD, wintypes.DWORD, ctypes.c_void_p]
    user.CloseDesktop.argtypes = [wintypes.HANDLE]
    name = "NexasCheck" + uuid.uuid4().hex
    desk = user.CreateDesktopW(name, None, None, 0, 0x1FF, None)
    if not desk:
        raise ctypes.WinError(ctypes.get_last_error())
    try:
        yield "WinSta0\\" + name
    finally:
        user.CloseDesktop(desk)


def java_run(desktop, command, folder, log, capture):
    si = win32process.STARTUPINFO()
    si.lpDesktop = desktop
    env = dict(os.environ)
    env["USERPROFILE"] = env["APPDATA"] = env["LOCALAPPDATA"] = env["TEMP"] = env["TMP"] = str(folder)
    env["JAVA_TOOL_OPTIONS"] = "-XX:-UsePerfData -Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8"
    sec = win32security.SECURITY_ATTRIBUTES()
    sec.bInheritHandle = True
    handles = []
    try:
        si.dwFlags = win32con.STARTF_USESTDHANDLES
        si.hStdOutput = si.hStdError = win32file.CreateFile(str(log), win32con.GENERIC_WRITE, win32con.FILE_SHARE_READ,
                                                           sec, win32con.CREATE_NEW, win32con.FILE_ATTRIBUTE_NORMAL, None)
        handles.append(si.hStdOutput)
        si.hStdInput = win32file.CreateFile("NUL", win32con.GENERIC_READ,
                                          win32con.FILE_SHARE_READ | win32con.FILE_SHARE_WRITE,
                                          sec, win32con.OPEN_EXISTING, 0, None)
        handles.append(si.hStdInput)
        begin = time.perf_counter()
        args = command + [str(time.time_ns() // 1_000_000)] + ([str(folder)] if capture else [])
        proc, thread, pid, _ = win32process.CreateProcess(
            command[0], subprocess.list2cmdline(args), None, None, True,
            win32con.CREATE_NO_WINDOW | win32con.CREATE_UNICODE_ENVIRONMENT, env, str(ROOT), si)
        handles.extend([thread, proc])
        watched = psutil.Process(pid)
        rss = private = 0
        while win32event.WaitForSingleObject(proc, 10) != 0:
            try:
                info = watched.memory_info()
                rss = max(rss, info.peak_wset)
                private = max(private, info.private)
            except psutil.NoSuchProcess:
                break
            if time.perf_counter() - begin > 160:
                win32api.TerminateProcess(proc, 1)
                raise TimeoutError(log)
        if win32event.WaitForSingleObject(proc, 2000) != 0:
            raise TimeoutError(log)
        result = win32process.GetExitCodeProcess(proc)
    finally:
        for handle in reversed(handles):
            handle.Close()
    output = log.read_text(encoding="utf-8", errors="replace")
    if result or "PROBE_OK" not in output:
        raise RuntimeError(f"{result} for {log}\n{output[-3200:]}")
    data = {"peak_working_set_mib": rss / 1048576, "sampled_peak_private_mib": private / 1048576}
    for line in output.splitlines():
        if line.startswith("METRIC "):
            _, key, value = line.split()
            data[key] = float(value)
    return {k: round(v, 3) for k, v in data.items()}


def sha(path):
    with path.open("rb") as file:
        return hashlib.file_digest(file, "sha256").hexdigest()


def measure(args):
    folder = args.out.resolve()
    if not folder.is_relative_to((ROOT / "target").resolve()) or folder.exists():
        raise ValueError("Choose a fresh output directory under target/")
    folder.mkdir(parents=True)
    runtime = args.app / "runtime/bin/java.exe"
    jars = args.app / "app"
    classpath = os.pathsep.join(map(str, (args.classes, jars / "*")))
    command = [str(runtime), "--add-modules", "javafx.controls,javafx.fxml",
               "-Dprism.order=sw", "-Xms64m", "-Xmx1024m", "-XX:+UseG1GC",
               f"-Djava.io.tmpdir={folder}", f"-Duser.home={folder}",
               f"-Djava.util.prefs.PreferencesFactory={PROBE}$Ephemeral", "-cp", classpath, PROBE]
    scans = ROOT / "src/main/resources/game/bsdx/mek"
    games = args.game.resolve()
    results = {"machine": platform.platform(), "logical_cpus": os.cpu_count(),
               "runtime_sha256": sha(runtime), "app_sha256": sha(jars / "StageStudio.jar"),
               "probe_sha256": sha(args.classes / (PROBE.replace(".", "/") + ".class")),
               "project_sha256": sha(args.classes / "stage/overdrive.json"),
               "mod_sha256": sha(games / "05ModBfe.pac"), "exe_sha256": sha(games / "BaldrSky.exe"),
               "scan_files": len(list(scans.iterdir())), "converter": [], "studio": []}
    workloads = [("studio", games), ("converter", scans)]
    if args.editor:
        fixture = args.editor.resolve()
        if not fixture.is_relative_to((ROOT / "target").resolve()) or not fixture.is_dir():
            raise ValueError("Prepare local EditorProbe inputs under target first")
        command[-1] = PROBE.replace("DesktopProbe", "EditorProbe")
        workloads = [("editor", fixture)]
        results["probe_sha256"] = sha(args.classes / (command[-1].replace(".", "/") + ".class"))
        results["fixture_sha256"] = hashlib.sha256("".join(
            f.name + sha(f) for f in sorted(fixture.iterdir()) if f.is_file()).encode()).hexdigest()
        results["editor"] = []
    with private_desktop() as desktop:
        for i in range(args.count + 1):
            for app, path in workloads:
                metrics = java_run(desktop, command + [app, str(path)], folder, folder / f"{app}-{i}.log", i == 0)
                print(app, i, metrics, flush=True)
                if i:  # Screenshots and filesystem warm-up run are never included in the comparison.
                    results[app].append(metrics)
                    (folder / "samples.json").write_text(json.dumps(results, indent=2) + "\n", encoding="utf-8")
    if args.count:
        for app, _ in workloads:
            print(app, "median", {k: statistics.median(row[k] for row in results[app]) for k in results[app][0]})


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--out", type=Path, required=True)
    cli.add_argument("--app", type=Path, default=ROOT / "target/NeXASStageStudio")
    cli.add_argument("--game", type=Path, default=ROOT / "target/bhe-user-playable/game")
    cli.add_argument("--classes", type=Path, required=True)
    cli.add_argument("--count", type=int, default=5)
    cli.add_argument("--editor", type=Path, help="Measure the loaded Converter, Hell and BIN fixture only")
    measure(cli.parse_args())
