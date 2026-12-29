"""Own only the private child process. Validate path, creation time and process ID together."""
import ctypes
from ctypes import wintypes
from pathlib import Path
import subprocess


class OwnedProcessIdentityError(RuntimeError):
    """Transfer ownership of a created suspended process even when identity lookup fails."""

    def __init__(self, process, error):
        super().__init__(f"Created process {process.pid}, but identity lookup failed: {error!r}")
        self.process = process


class OwnedProcess:
    """One Windows process, retained handles and identity; never kills by name/PID lookup."""

    def __init__(self, executable, directory):
        self.executable = Path(executable).resolve()
        self.kernel = ctypes.WinDLL("kernel32", use_last_error=True)
        self.process_handle = None
        self.thread_handle = None
        self.closed = []
        self.resumed = False
        self.termination_requested = False
        self.identity = None

        class StartupInfo(ctypes.Structure):
            _fields_ = [("cb", wintypes.DWORD), ("lpReserved", wintypes.LPWSTR),
                        ("lpDesktop", wintypes.LPWSTR), ("lpTitle", wintypes.LPWSTR),
                        *[(name, wintypes.DWORD) for name in ("dwX", "dwY", "dwXSize", "dwYSize",
                          "dwXCountChars", "dwYCountChars", "dwFillAttribute", "dwFlags")],
                        ("wShowWindow", wintypes.WORD), ("cbReserved2", wintypes.WORD),
                        ("lpReserved2", ctypes.POINTER(ctypes.c_ubyte)),
                        ("hStdInput", wintypes.HANDLE), ("hStdOutput", wintypes.HANDLE),
                        ("hStdError", wintypes.HANDLE)]

        class ProcessInfo(ctypes.Structure):
            _fields_ = [("hProcess", wintypes.HANDLE), ("hThread", wintypes.HANDLE),
                        ("dwProcessId", wintypes.DWORD), ("dwThreadId", wintypes.DWORD)]

        signatures = {
            "CreateProcessW": ([wintypes.LPCWSTR, wintypes.LPWSTR, ctypes.c_void_p, ctypes.c_void_p,
                                wintypes.BOOL, wintypes.DWORD, ctypes.c_void_p, wintypes.LPCWSTR,
                                ctypes.POINTER(StartupInfo), ctypes.POINTER(ProcessInfo)], wintypes.BOOL),
            "GetProcessTimes": ([wintypes.HANDLE, *[ctypes.POINTER(wintypes.FILETIME)] * 4], wintypes.BOOL),
            "QueryFullProcessImageNameW": ([wintypes.HANDLE, wintypes.DWORD, wintypes.LPWSTR,
                                            ctypes.POINTER(wintypes.DWORD)], wintypes.BOOL),
            "GetProcessId": ([wintypes.HANDLE], wintypes.DWORD),
            "ResumeThread": ([wintypes.HANDLE], wintypes.DWORD),
            "WaitForSingleObject": ([wintypes.HANDLE, wintypes.DWORD], wintypes.DWORD),
            "GetExitCodeProcess": ([wintypes.HANDLE, ctypes.POINTER(wintypes.DWORD)], wintypes.BOOL),
            "TerminateProcess": ([wintypes.HANDLE, wintypes.UINT], wintypes.BOOL),
            "CloseHandle": ([wintypes.HANDLE], wintypes.BOOL),
        }
        for name, (args, result) in signatures.items():
            function = getattr(self.kernel, name)
            function.argtypes, function.restype = args, result
        startup, info = StartupInfo(), ProcessInfo()
        startup.cb = ctypes.sizeof(startup)
        command = ctypes.create_unicode_buffer(subprocess.list2cmdline([str(self.executable)]))
        if not self.kernel.CreateProcessW(str(self.executable), command, None, None, False,
                                          0x00000004 | 0x00000200, None, str(directory),
                                          ctypes.byref(startup), ctypes.byref(info)):
            raise ctypes.WinError(ctypes.get_last_error())
        self.process_handle, self.thread_handle = info.hProcess, info.hThread
        self.pid, self.tid = info.dwProcessId, info.dwThreadId
        try:
            self.identity = self.current_identity()
        except BaseException as exc:
            # The caller must retain these exact handles until exit is confirmed.
            # Constructor failure must not hide ownership or close a live process.
            raise OwnedProcessIdentityError(self, exc) from exc

    def current_identity(self):
        creation, exit_time, kernel_time, user_time = [wintypes.FILETIME() for _ in range(4)]
        if not self.kernel.GetProcessTimes(self.process_handle, ctypes.byref(creation), ctypes.byref(exit_time),
                                           ctypes.byref(kernel_time), ctypes.byref(user_time)):
            raise ctypes.WinError(ctypes.get_last_error())
        size = wintypes.DWORD(32768)
        buffer = ctypes.create_unicode_buffer(size.value)
        if not self.kernel.QueryFullProcessImageNameW(self.process_handle, 0, buffer, ctypes.byref(size)):
            raise ctypes.WinError(ctypes.get_last_error())
        ticks = (creation.dwHighDateTime << 32) | creation.dwLowDateTime
        return {"pid": int(self.kernel.GetProcessId(self.process_handle)), "thread_id": self.tid,
                "creation_filetime": ticks, "image": str(Path(buffer.value).resolve())}

    def require_identity(self):
        if self.current_identity() != self.identity or self.identity["image"].casefold() != str(self.executable).casefold():
            raise RuntimeError("Process identity mismatch; refusing process operation")

    def poll(self):
        result = self.kernel.WaitForSingleObject(self.process_handle, 0)
        if result == 258:
            return None
        if result != 0:
            raise ctypes.WinError(ctypes.get_last_error())
        code = wintypes.DWORD()
        if not self.kernel.GetExitCodeProcess(self.process_handle, ctypes.byref(code)):
            raise ctypes.WinError(ctypes.get_last_error())
        return int(code.value)

    def resume(self):
        self.require_identity()
        if self.resumed:
            raise RuntimeError("Primary thread already resumed")
        previous = self.kernel.ResumeThread(self.thread_handle)
        if previous != 1:
            raise RuntimeError(f"Unexpected primary thread suspend count: {previous}")
        self.resumed = True

    def terminate(self):
        if self.poll() is None:
            if self.identity is not None:
                self.require_identity()
            elif self.resumed:
                raise RuntimeError("Cannot terminate a resumed process without verified identity")
            # With no identity, this is the original CreateProcessW handle for a
            # never-resumed child. No PID lookup/reopen can select another process.
            # TerminateProcess is asynchronous. Once accepted, another request can return
            # ERROR_ACCESS_DENIED while the last thread is still waiting in the kernel.
            if not self.termination_requested:
                if not self.kernel.TerminateProcess(self.process_handle, 0xE0000001):
                    raise ctypes.WinError(ctypes.get_last_error())
                self.termination_requested = True
            if self.kernel.WaitForSingleObject(self.process_handle, 10000) != 0:
                raise RuntimeError("Owned process did not terminate within 10 seconds")

    def close(self):
        for name in ("thread_handle", "process_handle"):
            handle = getattr(self, name)
            if handle:
                if self.kernel.CloseHandle(handle):
                    self.closed.append(name)
                    setattr(self, name, None)
                else:
                    raise ctypes.WinError(ctypes.get_last_error())


def native_path(path):
    kernel = ctypes.WinDLL("kernel32", use_last_error=True)
    query = kernel.QueryDosDeviceW
    query.argtypes = [wintypes.LPCWSTR, wintypes.LPWSTR, wintypes.DWORD]
    query.restype = wintypes.DWORD
    path = str(Path(path).resolve())
    buffer = ctypes.create_unicode_buffer(32768)
    if not query(path[:2], buffer, len(buffer)):
        raise ctypes.WinError(ctypes.get_last_error())
    return buffer.value + path[2:]
