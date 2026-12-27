"""Run Windows GUI tests on an isolated desktop. No foreground switch or input simulation."""
from __future__ import annotations

import argparse
import os
import shutil
import subprocess
import sys
import uuid
from pathlib import Path

import win32api
import win32con
import win32event
import win32file
import win32job
import win32process
import win32security

from measure import ROOT, private_desktop


def private_job():
    """Only our child processes belong to this lifetime. Some jpackage launchers start a second EXE."""
    job = win32job.CreateJobObject(None, "NexasCheck" + uuid.uuid4().hex)
    try:
        kind = win32job.JobObjectExtendedLimitInformation
        settings = win32job.QueryInformationJobObject(job, kind)
        settings["BasicLimitInformation"]["LimitFlags"] |= win32job.JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE
        win32job.SetInformationJobObject(job, kind, settings)
    except Exception:
        job.Close()
        raise
    return job


def run(args: list[str], log: Path, timeout: int) -> int:
    log = log.resolve()
    target = ROOT / "target"
    if target.resolve() != target or not log.is_relative_to(target) or log.exists():
        raise ValueError("Choose a new log under target/")
    executable = shutil.which(args[0])
    if not executable:
        raise FileNotFoundError(args[0])
    env = dict(os.environ)
    env["TMP"] = env["TEMP"] = env["TMPDIR"] = str(log.parent)
    env["PYTHONDONTWRITEBYTECODE"] = "1"
    log.parent.mkdir(parents=True, exist_ok=True)
    job = private_job()
    handles = [job]
    try:
        start = win32process.STARTUPINFO()
        start.dwFlags = win32con.STARTF_USESTDHANDLES
        access = win32security.SECURITY_ATTRIBUTES()
        access.bInheritHandle = True
        start.hStdOutput = start.hStdError = win32file.CreateFile(
            str(log), win32con.GENERIC_WRITE, win32con.FILE_SHARE_READ,
            access, win32con.CREATE_NEW, win32con.FILE_ATTRIBUTE_NORMAL, None)
        handles.append(start.hStdOutput)
        start.hStdInput = win32file.CreateFile("NUL", win32con.GENERIC_READ,
                                              win32con.FILE_SHARE_READ | win32con.FILE_SHARE_WRITE,
                                              access, win32con.OPEN_EXISTING, 0, None)
        handles.append(start.hStdInput)
        with private_desktop() as desktop:
            start.lpDesktop = desktop
            proc, thread, _, _ = win32process.CreateProcess(
                executable, subprocess.list2cmdline(args), None, None, True,
                win32con.CREATE_NO_WINDOW | win32con.CREATE_UNICODE_ENVIRONMENT | win32con.CREATE_SUSPENDED,
                env, str(ROOT), start)
            handles.extend([thread, proc])
            try:
                win32job.AssignProcessToJobObject(job, proc)
            except Exception:
                win32api.TerminateProcess(proc, 1)
                raise
            win32process.ResumeThread(thread)
            if win32event.WaitForSingleObject(proc, timeout * 1000) != win32event.WAIT_OBJECT_0:
                raise TimeoutError(log)
            return win32process.GetExitCodeProcess(proc)
    finally:
        for handle in reversed(handles):
            handle.Close()


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--log", type=Path, required=True)
    cli.add_argument("--timeout", type=int, default=240)
    cli.add_argument("command", nargs=argparse.REMAINDER)
    options = cli.parse_args()
    command = options.command
    if command[:1] == ["--"]:
        command = command[1:]
    if not command or not 1 <= options.timeout <= 3600:
        cli.error("Supply a command and a timeout from 1 to 3600 seconds")
    sys.exit(run(command, options.log, options.timeout))
