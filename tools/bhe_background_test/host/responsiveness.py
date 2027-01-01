"""Resource limits and liveness checks for the private Windows preview runner.

The observer uses monotonic host time. It does not change the game's clocks,
renderer, frame counter, thread affinity, system power plan or driver settings.
"""
from contextlib import contextmanager
from contextvars import ContextVar
import ctypes
from ctypes import wintypes
import os
from pathlib import Path
import subprocess
import threading
import time


RATE = 128 * 1024 * 1024  # aggregate bytes read + written per second by the staging/verification thread
_LIMITED = ContextVar("preview_io_limit", default=False)


@contextmanager
def limited_io():
    token = _LIMITED.set(True)
    try:
        yield
    finally:
        _LIMITED.reset(token)


def io_limited():
    return _LIMITED.get()


def blocks(source, *, copying=False):
    """Charge the actual bytes of each chunk. No saved-up burst after an idle spell."""
    while True:
        started = time.monotonic()
        chunk = source.read(1024 * 1024)
        if not chunk:
            return
        yield chunk
        if io_limited():
            seconds = len(chunk) * (2 if copying else 1) / RATE
            left = seconds - (time.monotonic() - started)
            if left > 0:
                time.sleep(left)


def _nvidia_load():
    """Read GPU 0 once, only on the opt-in test host. No driver settings are changed."""
    program = Path(os.environ["SystemRoot"]) / "System32/nvidia-smi.exe"
    command = [str(program), "--id=0", "--query-gpu=utilization.gpu,utilization.encoder,memory.free",
               "--format=csv,noheader,nounits"]
    # On Windows check_output(timeout=...) can wait forever for a pipe reader after killing
    # a probe blocked in the driver. This query emits one short line. Wait for exit before
    # reading it, and do not start a second probe if the first one cannot be reaped.
    probe = subprocess.Popen(command, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                             stderr=subprocess.DEVNULL, creationflags=subprocess.CREATE_NO_WINDOW)
    try:
        try:
            status = probe.wait(timeout=10)
        except subprocess.TimeoutExpired:
            probe.kill()
            try:
                probe.wait(timeout=2)
            except subprocess.TimeoutExpired as stuck:
                raise RuntimeError(f"GPU probe {probe.pid} did not exit. Game launch cancelled.") from stuck
            raise
        if status:
            raise subprocess.CalledProcessError(status, command)
        sample = probe.stdout.read(256).decode("ascii")
    finally:
        probe.stdout.close()
    gpu, encoder, available = map(int, sample.strip().split(","))
    if not (0 <= gpu <= 100 and 0 <= encoder <= 100 and available >= 0):
        raise ValueError("Unexpected GPU sample")
    return gpu, encoder, available


def _system_cpu():
    import psutil
    return psutil.cpu_percent(interval=0.75)


def wait_for_gpu(stop, publish):
    """Wait before process creation during a concurrent video render.

    This is an optional test-host setting, independent of the desktop watchdog.
    Count three consecutive samples to avoid opening the game in a short gap
    between encodes. The normal preflight and all runtime limits still apply.
    """
    start = time.monotonic()
    count = ready = retries = 0
    while True:
        if stop.exists():
            raise InterruptedError("STOP requested before GPU preflight")
        count += 1
        try:
            gpu, encoder, free = _nvidia_load()
        except (subprocess.TimeoutExpired, subprocess.CalledProcessError) as error:
            # A stalled telemetry query is not evidence that the hardware is
            # idle. Restart the quiet window and never reuse a stale reading.
            ready = 0
            retries += 1
            publish(dict(count=count, consecutive=0, probeError=type(error).__name__, retries=retries,
                         elapsedSeconds=round(time.monotonic() - start, 2)))
            if retries >= 3:
                raise
            time.sleep(5)
            continue
        retries = 0
        # A pause between GPU jobs can coincide with a CPU-heavy preparation
        # step. Leave headroom below the desktop alarm before creating a game.
        cpu = _system_cpu()
        ready = ready + 1 if gpu <= 65 and encoder <= 30 and free >= 3072 and cpu <= 80 else 0
        sample = dict(gpu=gpu, encoder=encoder, freeMiB=free, systemCpu=cpu, count=count, consecutive=ready,
                      elapsedSeconds=round(time.monotonic() - start, 2))
        if count == 1 or ready or count % 6 == 0:
            publish(sample)
        if ready == 3:
            return sample
        time.sleep(5)


class Progress:
    """An input-poll sample is a heartbeat, not a graphics frame or a weapon START."""
    FIRST = 10.0
    GAP = 4.0

    def __init__(self, now):
        self.last = None
        self.samples = -1
        self.deadline = now + self.FIRST
        self.max_gap = 0.0
        self.first_delay = None
        self.started = now

    def check(self, now):
        if now >= self.deadline:
            what = "first status" if self.last is None else "progress"
            raise TimeoutError("Preview missing " + what + " within the host deadline")

    def begin_load(self, now):
        # A native confirmation may arrive between two periodic input reports.
        # Anchor the allowance to the last real sample. Repeating events cannot
        # renew it, revive an expired session or delay the desktop monitor.
        self.check(now)
        if self.last is not None:
            self.deadline = self.last + self.FIRST

    def status(self, now, samples, *, loading=False):
        # Check *before* accepting a late report, also when the host missed a scheduling slice.
        self.check(now)
        if type(samples) is not int or samples <= self.samples:
            return
        if self.last is None:
            self.first_delay = now - self.started
        else:
            self.max_gap = max(self.max_gap, now - self.last)
        self.samples = samples
        self.last = now
        self.deadline = now + (self.FIRST if loading else self.GAP)


class DesktopHealth:
    """An alarm remains set until the end of the session, even if a later sample recovers."""
    MAX_SILENCE = 1.0

    def __init__(self, now):
        self.last = now
        self.samples = 0
        self.alarm = None
        self.slow = self.busy = self.low_memory = 0
        self.max_flush = self.max_interval = self.max_cpu = 0
        self.min_memory = None
        self.first_ac = self.last_ac = None

    def update(self, now, flush, cpu, memory_mib, ac_online=None):
        gap = now - self.last
        self.last = now
        self.samples += 1
        self.slow = self.slow + 1 if flush >= .2 else 0
        self.busy = self.busy + 1 if cpu >= 90 else 0
        self.low_memory = self.low_memory + 1 if memory_mib < 3072 else 0
        self.max_flush = max(self.max_flush, flush)
        self.max_interval = max(self.max_interval, gap)
        self.max_cpu = max(self.max_cpu, cpu)
        self.min_memory = memory_mib if self.min_memory is None else min(self.min_memory, memory_mib)
        # A laptop may change its display and GPU policy when power changes.
        # Record the observed transition only. Never set or restore any power plan.
        if type(ac_online) is bool:
            if self.first_ac is None:
                self.first_ac = ac_online
            self.last_ac = ac_online
        if self.alarm:
            return
        if self.first_ac != self.last_ac:
            self.alarm = "Power source changed during preview"
        elif gap >= self.MAX_SILENCE or flush >= .6 or self.slow >= 2:
            self.alarm = "Windows desktop response deteriorated"
        elif self.busy >= 8:
            self.alarm = "Sustained high system CPU usage"
        elif memory_mib < 1024 or self.low_memory >= 3:
            self.alarm = "Insufficient physical memory"

    def check(self, now):
        if now - self.last >= self.MAX_SILENCE and self.alarm is None:
            self.alarm = "Windows desktop probe stalled"
        if self.alarm:
            raise TimeoutError(self.alarm)


def _function(module, name, result, *types):
    api = getattr(module, name)
    api.argtypes, api.restype = types, result
    return api


class _CpuRate(ctypes.Structure):
    _fields_ = [("flags", wintypes.DWORD), ("rate", wintypes.DWORD)]


class _JobLimits(ctypes.Structure):
    """JOBOBJECT_BASIC_LIMIT_INFORMATION. Use the host pointer width, even for an x86 game."""
    _fields_ = [("processTime", ctypes.c_int64), ("jobTime", ctypes.c_int64),
                ("flags", wintypes.DWORD), ("minWorkingSet", ctypes.c_size_t),
                ("maxWorkingSet", ctypes.c_size_t), ("activeProcesses", wintypes.DWORD),
                ("affinity", ctypes.c_size_t), ("priority", wintypes.DWORD),
                ("scheduling", wintypes.DWORD)]


class _ExtendedLimits(ctypes.Structure):
    _fields_ = [("basic", _JobLimits), ("ioCounters", ctypes.c_uint64 * 6),
                ("processLimit", ctypes.c_size_t), ("jobLimit", ctypes.c_size_t),
                ("peakProcess", ctypes.c_size_t), ("peakJob", ctypes.c_size_t)]


_LOAD_PHASES = frozenset(("hell_wait_battle", "stage_return", "entering_training", "template_actor_wait",
                          "survival_enter", "exit_replay_playing"))


class PreviewBudget:
    """One suspended game, one anonymous job. Never reopen a process by PID to apply a limit."""
    RATE = 400  # Job CPU rate is in 1/100 percent of the whole computer
    RATE_INFO = 15
    EXTENDED_LIMITS = 9
    KILL_ON_JOB_CLOSE = 0x2000
    HARD_LIMIT = 0x1 | 0x4
    BELOW_NORMAL = 0x4000

    def __init__(self):
        # The menu-preview path always uses the short deadline, including boot.
        self.allow_load_gap = False
        self.job = None
        self.started = False
        self.stop = threading.Event()
        self.ready = threading.Event()
        self.lock = threading.Lock()
        self.progress = None
        self.desktop = DesktopHealth(time.monotonic())
        self.failed = None
        self.worker = None
        self.completed = False
        self.max_loop = 0
        self.verified = False
        self.peak_commit = 0

    def _probe(self, pulse):
        try:
            import psutil
            psutil.cpu_percent()
            while not self.stop.is_set():
                before = time.monotonic()
                result = pulse()
                elapsed = time.monotonic() - before
                if self.stop.is_set():
                    return
                if result != 0:
                    raise RuntimeError(f"Desktop composition unavailable (HRESULT {result:#x})")
                cpu = psutil.cpu_percent()
                memory = psutil.virtual_memory().available // 1048576
                battery = psutil.sensors_battery()
                ac = battery.power_plugged if battery is not None else None
                with self.lock:
                    self.desktop.update(time.monotonic(), elapsed, cpu, memory, ac)
                    if self.desktop.alarm or self.desktop.samples >= 8:
                        self.ready.set()
                    if self.desktop.alarm:
                        return
                self.stop.wait(.25)
        except Exception as error:
            self.failed = str(error)
            self.ready.set()

    def preflight(self):
        # A blocked compositor must never block the thread that owns the game process.
        if os.name != 'nt' or self.worker is not None:
            raise RuntimeError("Expected a fresh Windows preview budget")
        pulse = _function(ctypes.WinDLL("dwmapi"), "DwmFlush", ctypes.c_long)
        self.desktop = DesktopHealth(time.monotonic())
        self.worker = threading.Thread(target=self._probe, args=(pulse,), name="preview-desktop-check", daemon=True)
        self.worker.start()
        if not self.ready.wait(4):
            raise TimeoutError("Windows desktop probe did not become ready")
        self.check()
        if self.desktop.max_flush >= .2 or self.desktop.max_interval >= .6 or self.desktop.min_memory < 4096:
            raise RuntimeError("Insufficient desktop headroom to start a preview")

    def limit(self, handle):
        if self.job is not None:
            raise RuntimeError("Already assigned a preview job")
        k = ctypes.WinDLL("kernel32", use_last_error=True)
        h, ptr, u, b = wintypes.HANDLE, ctypes.c_void_p, wintypes.DWORD, wintypes.BOOL
        create = _function(k, "CreateJobObjectW", h, ptr, wintypes.LPCWSTR)
        self._release = _function(k, "CloseHandle", b, h)
        assign = _function(k, "AssignProcessToJobObject", b, h, h)
        set_job = _function(k, "SetInformationJobObject", b, h, u, ptr, u)
        query = _function(k, "QueryInformationJobObject", b, h, u, ptr, u, ptr)
        membership = _function(k, "IsProcessInJob", b, h, h, ptr)
        set_priority = _function(k, "SetPriorityClass", b, h, u)
        get_priority = _function(k, "GetPriorityClass", u, h)
        self.job = create(None, None)
        self._query = query
        # The handle is anonymous and not inherited. A crashed host must never
        # leave its private game running after the isolation code disappears.
        requested_limits = _ExtendedLimits()
        requested_limits.basic.flags = self.KILL_ON_JOB_CLOSE
        limits = _ExtendedLimits()
        requested = _CpuRate(self.HARD_LIMIT, self.RATE)
        actual = _CpuRate()
        inside = b()
        if (not self.job or not set_job(self.job, self.RATE_INFO, ctypes.byref(requested), ctypes.sizeof(requested))
                or not set_job(self.job, self.EXTENDED_LIMITS, ctypes.byref(requested_limits), ctypes.sizeof(limits))
                or not assign(self.job, handle) or not membership(handle, self.job, ctypes.byref(inside))
                or not query(self.job, self.EXTENDED_LIMITS, ctypes.byref(limits), ctypes.sizeof(limits), None)
                or not set_priority(handle, self.BELOW_NORMAL)
                or not query(self.job, self.RATE_INFO, ctypes.byref(actual), ctypes.sizeof(actual), None)):
            raise ctypes.WinError(ctypes.get_last_error())
        if (not inside.value or actual.rate != self.RATE or actual.flags != self.HARD_LIMIT
                or not limits.basic.flags & self.KILL_ON_JOB_CLOSE
                or get_priority(handle) != self.BELOW_NORMAL):
            raise RuntimeError("Windows did not apply the requested game limits")
        self.verified = True

    def arm(self):
        if not self.verified or not self.ready.is_set() or self.started:
            raise RuntimeError("Preview cannot start without verified job and desktop monitoring")
        self.check()
        self.progress = Progress(time.monotonic())
        self.started = True

    def observe(self, event):
        if not self.started:
            return
        kind = event.get("type")
        if kind == "background_status" and not self.completed:
            # During synchronous resource loads, DX stops polling input while
            # switching menus. Do not relax the independent desktop watchdog.
            loading = self.allow_load_gap and (
                event.get("uiState") == 32 or event.get("stage") in _LOAD_PHASES)
            self.progress.status(time.monotonic(), event.get("foregroundSamples"), loading=loading)
            self.max_loop = max(self.max_loop, event.get("renderedLoopCount", 0))
        elif self.allow_load_gap and not self.completed and (
                kind == "background_load" or
                kind == "background_hell_stage" and event.get("stage") in _LOAD_PHASES or
                kind == "background_stage_load" and event.get("loaded") and event.get("entry") in (1000, 1003)):
            self.progress.begin_load(time.monotonic())
        elif kind == "background_complete":
            self.progress.check(time.monotonic())
            self.completed = True

    def check(self):
        now = time.monotonic()
        if self.failed:
            raise RuntimeError("Windows desktop probe failed: " + self.failed)
        with self.lock:
            self.desktop.check(now)
        if self.started and not self.completed:
            self.progress.check(now)

    def _record_peak(self):
        if self.job and self.verified:
            limits = _ExtendedLimits()
            if self._query(self.job, self.EXTENDED_LIMITS, ctypes.byref(limits), ctypes.sizeof(limits), None):
                self.peak_commit = max(self.peak_commit, limits.peakJob)

    def snapshot(self):
        self._record_peak()
        with self.lock:
            data = self.desktop
            return dict(belowNormal=self.verified, jobVerified=self.verified,
                        cpuPercentLimit=self.RATE / 100 if self.verified else None,
                        exitOnJobClose=self.verified, peakJobCommitMiB=round(self.peak_commit / 1048576, 2),
                        desktopSamples=data.samples, desktopAlarm=data.alarm or self.failed,
                        firstACOnline=data.first_ac, lastACOnline=data.last_ac,
                        maxDwmFlushMs=round(data.max_flush * 1000, 2),
                        maxDesktopSampleGapMs=round(data.max_interval * 1000, 2),
                        peakSystemCpuPercent=data.max_cpu, minAvailableMiB=data.min_memory,
                        firstReportSeconds=round(self.progress.first_delay, 3)
                        if self.progress and self.progress.first_delay is not None else None,
                        maxReportGapSeconds=round(self.progress.max_gap, 3) if self.progress else None,
                        renderedLoopCount=self.max_loop)

    def close(self):
        self.stop.set()
        if self.worker:
            self.worker.join(timeout=.5)
        if self.job:
            self._record_peak()
            self._release(self.job)
            self.job = None
