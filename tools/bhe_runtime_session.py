"""Prepare and observe one isolated BSDX session. No UI automation or EXE patches."""

import sys
sys.dont_write_bytecode = True

import argparse
import ctypes
from ctypes import wintypes
from contextlib import contextmanager, ExitStack
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import queue
import re
import shutil
import subprocess
import tempfile
import threading
import time
import uuid

if __package__:
    from .bhe_background_test.responsiveness import PreviewBudget, blocks, io_limited, wait_for_gpu
else:
    from bhe_background_test.responsiveness import PreviewBudget, blocks, io_limited, wait_for_gpu


PROJECT_ROOT = Path(__file__).resolve().parents[1]
RUNTIME_ROOT = PROJECT_ROOT / "target" / "bhe-playable-runtime"
CRT_OFFSET = 0x2789F8
SAVE_SUFFIX = Path("GIGA/BALDRSKY_DIVEX/Save")
LEGACY_OVERLAYS = frozenset(f"update{i}.pac" for i in range(3, 8))
# 01 is the complete BHE build or the historical base with its 02 delta.
# A full Tooru 03 needs no BHE layer. The optional cumulative 05 includes the reserve voice group.
BHE_LAYOUTS = (frozenset({"config.pac", "01modbhe.pac"}),
               frozenset({"config.pac", "01modbhe.pac", "02modbhe.pac"}))
NAMED_LAYOUTS = set(BHE_LAYOUTS) | {
    foundation | {"03modbfe.pac"} | extras
    for foundation in (*BHE_LAYOUTS, frozenset({"config.pac"}))
    for extras in (set(), {"05modbfe.pac"})
}
NVIDIA_DRS_SOURCE = Path(os.environ.get("ProgramData", r"C:\ProgramData")) / "NVIDIA Corporation/Drs"
NVIDIA_DRS_COPY = Path("driver-cache/Drs")
AMD_DX9_CACHE_COPY = Path("driver-cache/DX9Cache")
NVIDIA_CAPTURE_LOG_SOURCE = Path(r"C:\ProgramData\NVIDIA Corporation\ShadowPlay\CaptureCore.log")
NVIDIA_CAPTURE_LOG_COPY = Path("driver-cache/ShadowPlay/CaptureCore.log")
CRYPTNET_CACHE_SOURCE = Path(r"C:\Users\30250\AppData\LocalLow\Microsoft\CryptnetUrlCache")
CRYPTNET_CACHE_COPY = Path("driver-cache/CryptnetUrlCache")
CRYPTNET_METADATA_FILES = ("329B6147266C1E26CD774EA22B79EC2E", "1A374813EDB1A6631387E414D3E73232")
SETUPAPI_INF_SOURCE = Path(os.environ.get("SystemRoot", r"C:\Windows")) / "INF"
SETUPAPI_CACHE_COPY = Path("driver-cache/SetupAPI")
SETUPAPI_CACHE_FILES = ("input.PNF", "keyboard.PNF", "msmouse.PNF", "oem31.PNF", "mtconfig.PNF")


def utc_now():
    return datetime.now(timezone.utc).isoformat()


def setupapi_source_records():
    """Only the complete cache paths actually requested in case20/21."""
    source = check_no_links(SETUPAPI_INF_SOURCE)
    return {name: file_record(source / name) for name in SETUPAPI_CACHE_FILES}


def check_no_links(path):
    """Reject junctions/symlinks, including an existing ancestor of an output."""
    path = Path(os.path.abspath(path))
    for item in (path, *path.parents):
        if item.is_symlink() or (item.exists() and
                                getattr(item.lstat(), "st_file_attributes", 0) & 0x400):
            raise ValueError(f"Reparse point/symlink is not allowed: {item}")
    return path.resolve()


def file_record(path):
    path = check_no_links(path)
    if not path.is_file():
        raise ValueError(f"Not a regular file: {path}")
    with path.open("rb") as stream:
        if io_limited():
            digest = hashlib.sha256()
            for chunk in blocks(stream):
                digest.update(chunk)
        else:
            digest = hashlib.file_digest(stream, "sha256")
    return {"size": path.stat().st_size, "sha256": digest.hexdigest()}


def _copy_private_input(source, destination):
    """The preview runner owns a new directory. Never overwrite an unexpected file."""
    source = check_no_links(source)
    destination = check_no_links(destination)
    with source.open("rb") as reader, destination.open("xb") as writer:
        for chunk in blocks(reader, copying=True):
            writer.write(chunk)
    shutil.copystat(source, destination)
    return destination


def tree_manifest(directory):
    directory = check_no_links(directory)
    if not directory.is_dir():
        raise ValueError(f"Missing directory: {directory}")
    result = {}
    for current, dirs, files in os.walk(directory, followlinks=False):
        for name in dirs + files:
            check_no_links(Path(current) / name)
        for name in sorted(files):
            path = Path(current) / name
            result[path.relative_to(directory).as_posix()] = file_record(path)
    return dict(sorted(result.items()))


def manifest_difference(actual, expected):
    added = sorted(actual.keys() - expected.keys())
    removed = sorted(expected.keys() - actual.keys())
    changed = sorted(key for key in actual.keys() & expected.keys() if actual[key] != expected[key])
    return {"unchanged": not (added or removed or changed), "added": added,
            "removed": removed, "changed": changed}


def compare_manifest(directory, expected):
    return manifest_difference(tree_manifest(directory), expected)


def require_unchanged(directory, expected, label):
    result = compare_manifest(directory, expected)
    if not result["unchanged"]:
        raise ValueError(f"{label} changed: {result}")
    return result


def check_crt(exe_path):
    with Path(exe_path).open("rb") as stream:
        if stream.read(2) != b"MZ":
            raise ValueError("EXE has no MZ signature")
        stream.seek(CRT_OFFSET)
        actual = stream.read(2)
    if actual != b"\x8b\xff":
        raise ValueError(f"Refusing global CRT bypass/unknown profile at 0x2789F8: {actual.hex()}")
    return actual.hex()


def case_path(runtime_root, case_name):
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_-]{0,63}", case_name):
        raise ValueError("Case name must be 1-64 ASCII letters, digits, underscores or hyphens")
    if case_name.upper() in {"CON", "PRN", "AUX", "NUL", *[f"COM{i}" for i in range(10)],
                             *[f"LPT{i}" for i in range(10)]}:
        raise ValueError("Windows device names are not valid case names")
    root = check_no_links(runtime_root)
    expected_root = check_no_links(PROJECT_ROOT / "target" / "bhe-playable-runtime")
    if root != expected_root:
        raise ValueError("Runtime output must be the repository target/bhe-playable-runtime")
    path = check_no_links(root / case_name)
    if path.parent != root:
        raise ValueError("Case must be a direct child of the runtime root")
    return path


@contextmanager
def case_temp_environment(case):
    """Configure launcher/Frida/child temporary writes before importing Frida."""
    case = check_no_links(case)
    if case != case_path(PROJECT_ROOT / "target" / "bhe-playable-runtime", case.name):
        raise ValueError("Temporary output is outside the managed case")
    temp = check_no_links(case / "tmp")
    temp.mkdir(parents=True, exist_ok=True)
    if os.environ.get("LOCALAPPDATA"):
        check_no_links(case / AMD_DX9_CACHE_COPY).mkdir(parents=True, exist_ok=True)
    keys = ("TEMP", "TMP", "TMPDIR", "PYTHONDONTWRITEBYTECODE")
    previous = {key: os.environ.get(key) for key in keys}
    previous_temp = tempfile.tempdir
    for key in ("TEMP", "TMP", "TMPDIR"):
        os.environ[key] = str(temp)
    os.environ["PYTHONDONTWRITEBYTECODE"] = "1"
    tempfile.tempdir = str(temp)
    try:
        yield temp
    finally:
        tempfile.tempdir = previous_temp
        for key, value in previous.items():
            if value is None:
                os.environ.pop(key, None)
            else:
                os.environ[key] = value


def _shared_artifact_lock(stream, acquire):
    stream.seek(0)
    if os.name == "nt":
        import msvcrt

        class Offset(ctypes.Structure):
            _fields_ = [("internal", ctypes.c_size_t), ("internal_high", ctypes.c_size_t),
                        ("offset", wintypes.DWORD), ("offset_high", wintypes.DWORD),
                        ("event", wintypes.HANDLE)]

        kernel = ctypes.WinDLL("kernel32", use_last_error=True)
        handle = wintypes.HANDLE(msvcrt.get_osfhandle(stream.fileno()))
        offset = Offset()
        if acquire:
            function = kernel.LockFileEx
            function.argtypes = [wintypes.HANDLE, wintypes.DWORD, wintypes.DWORD,
                                 wintypes.DWORD, wintypes.DWORD, ctypes.POINTER(Offset)]
            function.restype = wintypes.BOOL
            # FAIL_IMMEDIATELY, without EXCLUSIVE: compatible with other runtime readers.
            result = function(handle, 1, 0, 1, 0, ctypes.byref(offset))
        else:
            function = kernel.UnlockFileEx
            function.argtypes = [wintypes.HANDLE, wintypes.DWORD, wintypes.DWORD,
                                 wintypes.DWORD, ctypes.POINTER(Offset)]
            function.restype = wintypes.BOOL
            result = function(handle, 0, 1, 0, ctypes.byref(offset))
        if not result:
            raise ctypes.WinError(ctypes.get_last_error())
    else:
        import fcntl
        fcntl.lockf(stream.fileno(), (fcntl.LOCK_SH | fcntl.LOCK_NB) if acquire else fcntl.LOCK_UN,
                    1, 0, os.SEEK_SET)


def _managed_artifact_roots(paths):
    project = check_no_links(PROJECT_ROOT)
    target = check_no_links(project / "target")
    roots = {}
    for path in paths:
        source = check_no_links(path)
        if not source.is_relative_to(target):
            continue  # Explicit external inputs are read-only; never create locks beside them.
        for parent in (source, *source.parents):
            if parent == target or not parent.is_relative_to(target):
                break
            marker = parent / ".bhe-playable-owned.json"
            if not marker.is_file():
                continue
            check_no_links(marker)
            raw = marker.read_bytes()
            owner = json.loads(raw.decode("utf-8"))
            if (owner.get("schema") != "nexas.bhe-playable-managed/v1"
                    or not isinstance(owner.get("projectRoot"), str) or not owner["projectRoot"]
                    or not isinstance(owner.get("buildsRoot"), str) or not owner["buildsRoot"]
                    or check_no_links(owner.get("projectRoot", "")) != project
                    or check_no_links(owner.get("buildsRoot", "")) != parent.parent
                    or owner.get("runName") != parent.name or not owner.get("runId")
                    or owner.get("state") != "COMPLETE"):
                raise ValueError("Source belongs to an unverified managed build: " + str(parent))
            try:
                uuid.UUID(owner["runId"])
            except (ValueError, TypeError, AttributeError) as error:
                raise ValueError("Managed artifact has an invalid owner identity") from error
            roots[parent] = raw
            break
    return roots


@contextmanager
def artifact_use_leases(paths):
    """Lock existing managed inputs for this process; prepared metadata covers the CLI gap."""
    roots = _managed_artifact_roots(paths)
    with ExitStack() as stack:
        for root, marker in sorted(roots.items(), key=lambda item: str(item[0])):
            lock = check_no_links(root / ".artifact-use.lock")
            if not lock.is_file() or lock.read_bytes() != b"\x00":
                raise ValueError("Managed artifact has no valid use lock: " + str(root))
            stream = stack.enter_context(lock.open("rb", buffering=0))
            _shared_artifact_lock(stream, True)
            stack.callback(_shared_artifact_lock, stream, False)
            if (root / ".bhe-playable-owned.json").read_bytes() != marker:
                raise ValueError("Managed artifact changed while its use lock was acquired")
        yield


def write_json(path, value):
    """Only used for owned session files; replacement is atomic for status readers."""
    path = Path(path)
    temporary = path.with_name(path.name + ".new")
    with temporary.open("w", encoding="utf-8", newline="\r\n") as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
        stream.write("\n")
    # Ordinary Windows readers may briefly deny delete-sharing on state.json.
    # Reuse the fully written temp; retry only transient replacement errors.
    deadline = time.monotonic() + 1.0
    for attempt in range(41):
        try:
            temporary.replace(path)
            return
        except OSError as exc:
            if getattr(exc, "winerror", None) not in (5, 32, 33) or attempt == 40:
                raise
            remaining = deadline - time.monotonic()
            if remaining <= 0:
                raise
            time.sleep(min(0.025, remaining))


def _running_snapshot(state):
    """Keep live series polling bounded. Final and interrupted states retain the full chains."""
    if state.get('status') != 'running' or 'menus' not in state.get('background_plan', {}):
        return state
    counts = {}
    last = None
    for row in state['menu_previews']:
        status = row['status']
        counts[status] = counts.get(status, 0) + 1
        if status != 'pending':
            last = row
    # The full plan is already in background-plan.json. Rewriting all START / READY
    # chains once a second during a long series would generate gigabytes of writes.
    snapshot = {key: state[key] for key in ('status', 'case', 'started_at', 'resumed_at', 'launcher_pid',
                                           'process', 'manifest_sha256', 'runtime_seconds', 'resource_budget',
                                           'background', 'external_write_count', 'guard_violations') if key in state}
    snapshot['preview_progress'] = {
        'total': len(state['menu_previews']), 'counts': counts,
        'last': {k: last[k] for k in ('meka', 'weapon', 'status')} if last else None,
    }
    return snapshot


def check_named_config(path):
    """The original and renamed configuration archives have the same filename."""
    import struct
    import zlib
    if __package__:
        from .bfe_delivery.pac import Archive
    else:
        from bfe_delivery.pac import Archive
    try:
        with ExitStack() as stack:
            config = Archive(check_no_links(path), stack)
            data = config.read("system.dat")
    except (KeyError, OSError, ValueError, struct.error, zlib.error) as error:
        raise ValueError(f"Cannot read Config.pac system.dat: {path}") from error
    names = b"Update\0Update2\x0001ModBhe\x0002ModBhe\x0003ModBfe\x0004ModBfe\x0005ModBfe\0"
    if (b"\0" + data).count(b"\0" + names) != 1:
        raise ValueError(f"Expected Config.pac with the named MOD table: {path}")


def overlay_exclusions(base, pacs, *, prepared=False):
    """Only an explicit named layout can supersede the legacy overlays in a private copy."""
    names = frozenset(path.name.casefold() for path in pacs)
    named = names in NAMED_LAYOUTS
    if len(names) != len(pacs) or not (named or names <= LEGACY_OVERLAYS):
        raise ValueError("Select unique legacy Update3..7 PACs or Config.pac with 01, 01+02, or full 03. "
                         "BHE may add 03, and only 03 may add 05.")
    if named:
        config = next(path for path in pacs if path.name.casefold() == "config.pac")
        check_named_config(base / config.name if prepared else config)
    excluded = set()
    for path in base.iterdir():
        key = path.name.casefold()
        if named and (key in names or (not prepared and key in LEGACY_OVERLAYS)):
            if not check_no_links(path).is_file():
                raise ValueError(f"Expected a regular base PAC: {path}")
            excluded.add(path.name)
        elif key not in names and (key in LEGACY_OVERLAYS or re.fullmatch(r"[0-9]+mod(?:bhe|bfe)\.pac", key)):
            raise ValueError(f"Unselected overlay in base could mask current output: {path}")
    return excluded


def prepare_case(*, base_dir, exe_path, pac_paths, save_dir, case_name, runtime_root=RUNTIME_ROOT, vanilla=False,
                 fresh_save=False, save_seed_dir=None, app_manifest_path=None, native_driver_state=False,
                 game_batch=None):
    case_path(runtime_root, case_name)  # Reject external output before touching any input or creating directories.
    if native_driver_state:
        raise ValueError("Native driver-state writes are disabled by the repository-only policy")
    pac_paths = tuple(pac_paths)
    inputs = [base_dir, exe_path, save_dir, *pac_paths,
              *([save_seed_dir] if save_seed_dir is not None else []),
              *([app_manifest_path] if app_manifest_path is not None else [])]
    with artifact_use_leases(inputs):
        return _prepare_case(base_dir=base_dir, exe_path=exe_path, pac_paths=pac_paths,
                             save_dir=save_dir, case_name=case_name, runtime_root=runtime_root,
                             vanilla=vanilla, fresh_save=fresh_save, save_seed_dir=save_seed_dir,
                             app_manifest_path=app_manifest_path, native_driver_state=False, game_batch=game_batch)


def _prepare_case(*, base_dir, exe_path, pac_paths, save_dir, case_name, runtime_root, vanilla,
                  fresh_save, save_seed_dir, app_manifest_path, native_driver_state, game_batch=None):
    case = case_path(runtime_root, case_name)
    if case.exists():
        raise FileExistsError(f"Case already exists; nothing removed: {case}")
    base = check_no_links(base_dir)
    exe = check_no_links(exe_path)
    save = check_no_links(save_dir)
    if fresh_save and save_seed_dir is not None:
        raise ValueError("fresh_save and save_seed_dir are mutually exclusive")
    seed_mode = "fresh" if fresh_save else ("provided" if save_seed_dir is not None else "original")
    seed_source = None if fresh_save else check_no_links(save_seed_dir if save_seed_dir is not None else save)
    app_manifest = check_no_links(app_manifest_path) if app_manifest_path is not None else None
    driver_source = check_no_links(NVIDIA_DRS_SOURCE)
    driver_mode = "native" if native_driver_state else "private"
    pacs = [check_no_links(path) for path in pac_paths]
    if not base.is_dir() or not save.is_dir():
        raise ValueError("A base directory and save seed directory are required")
    if (vanilla and pacs) or (not vanilla and not pacs):
        raise ValueError("Choose vanilla with no additional PACs, or select at least one PAC")
    if [part.casefold() for part in save.parts[-3:]] != ["giga", "baldrsky_divex", "save"]:
        raise ValueError("Save seed must end with GIGA/BALDRSKY_DIVEX/Save")
    extra_sources = [path for path in (seed_source, app_manifest) if path is not None]
    for source in (base, exe, save, driver_source, *pacs):
        if source == case.parent or source.is_relative_to(case.parent) or case.parent.is_relative_to(source):
            raise ValueError(f"Runtime root and input overlap: {source}")
    for source in extra_sources:
        if source == case or source.is_relative_to(case) or case.is_relative_to(source):
            raise ValueError(f"Case and diagnostic input overlap: {source}")
    excluded = overlay_exclusions(base, pacs)
    check_crt(exe)
    source_base = tree_manifest(base)
    source_save = tree_manifest(save)
    source_seed = {} if seed_source is None else (source_save if seed_source == save else tree_manifest(seed_source))
    source_files = {str(path): file_record(path) for path in (exe, *pacs, *([app_manifest] if app_manifest is not None else []))}
    documents = case / "docs"
    if not str(documents).isascii() or len(str(documents)) + len(str(SAVE_SUFFIX)) + 2 >= 260:
        raise ValueError("Isolated Documents must be ASCII and fit the game's MAX_PATH buffer")
    case.mkdir(parents=True, exist_ok=False)
    state = {"status": "preparing", "case": str(case), "created_at": utc_now(),
             "owned_directory": str(case), "source_files_deleted": False,
             # A full private copy may take seconds. Publish the exact leased
             # inputs first so unrelated builds need not wait for manifest.json.
             "preparing_inputs": list(map(str, (base, exe, save, *pacs, *extra_sources))),
             "fresh_save": bool(fresh_save), "seed_mode": seed_mode,
             "driver_state_mode": driver_mode,
             "seed_source": str(seed_source) if seed_source is not None else None,
             "app_manifest_source": str(app_manifest) if app_manifest is not None else None}
    write_json(case / "state.json", state)
    try:
        # Check the volatile caches before creating a multi-gigabyte private game copy.
        driver_copy = case / NVIDIA_DRS_COPY
        driver_before = tree_manifest(driver_source)
        if native_driver_state:
            driver_after = tree_manifest(driver_source)
            state["driver_state_prepare_audit"] = {
                "source": str(driver_source), "before": driver_before, "after": driver_after,
                "difference": manifest_difference(driver_after, driver_before),
                "attribution": "not_determined_external_writers_possible"}
            write_json(case / "state.json", state)
        else:
            state["driver_state_copy_check"] = {"source": str(driver_source), "before": driver_before}
            write_json(case / "state.json", state)
            shutil.copytree(driver_source, driver_copy)
            driver_after = tree_manifest(driver_source)
            driver_copied = tree_manifest(driver_copy)
            source_check = manifest_difference(driver_after, driver_before)
            copy_check = manifest_difference(driver_copied, driver_before)
            state["driver_state_copy_check"].update(after=driver_after, copy=driver_copied,
                                                  source_check=source_check, copy_check=copy_check)
            write_json(case / "state.json", state)
            if not source_check["unchanged"] or not copy_check["unchanged"]:
                raise ValueError("NVIDIA Drs tree changed during copying or copied bytes differ; evidence retained")
        # The observed FILE_OPEN requires an existing file. Never read or copy the C: log.
        capture_log = case / NVIDIA_CAPTURE_LOG_COPY
        capture_log.parent.mkdir(parents=True, exist_ok=True)
        with capture_log.open("xb"):
            pass
        # Cryptnet's observed metadata request is redirected to fresh private storage.
        # No original cache content is read or copied.
        for directory in ("MetaData", "Content"):
            (case / CRYPTNET_CACHE_COPY / directory).mkdir(parents=True, exist_ok=False)
        inf_before = setupapi_source_records()
        inf_copy = case / SETUPAPI_CACHE_COPY
        inf_copy.mkdir(parents=True, exist_ok=False)
        for name in SETUPAPI_CACHE_FILES:
            shutil.copy2(check_no_links(SETUPAPI_INF_SOURCE / name), inf_copy / name)
        inf_after = setupapi_source_records()
        inf_copied = tree_manifest(inf_copy)
        state["setupapi_cache_copy_check"] = {
            "before": inf_before, "after": inf_after, "copy": inf_copied,
            "source_check": manifest_difference(inf_after, inf_before),
            "copy_check": manifest_difference(inf_copied, inf_before)}
        write_json(case / "state.json", state)
        if inf_before != inf_after or inf_copied != inf_before:
            raise ValueError("Observed PNF caches changed during copying; evidence retained")
        game = case / "game"
        # Resolve all overlays before taking a previous case. Only the game
        # directory moves. Driver, Documents and all other state remain local.
        expected_game = {name: record for name, record in source_base.items() if name not in excluded}
        spelling = {name.casefold(): name for name in expected_game if "/" not in name}
        destination_exe = game / spelling.get("baldrsky.exe", "BaldrSky.exe")
        additions = {destination_exe.name: exe}
        app_manifest_name = None
        if app_manifest is not None:
            app_manifest_name = spelling.get("baldrsky.exe.manifest", destination_exe.name + ".manifest")
            additions[app_manifest_name] = app_manifest
        for pac in pacs:
            additions[spelling.get(pac.name.casefold(), pac.name)] = pac
        expected_game.update({name: source_files[str(path)] for name, path in additions.items()})
        # A failed Save copy must not consume a previous case's private game.
        if seed_source is None:
            (documents / SAVE_SUFFIX).mkdir(parents=True)
        else:
            shutil.copytree(seed_source, documents / SAVE_SUFFIX)
        manifest = {"schema": 1, "case": str(case), "created_at": utc_now(), "vanilla": bool(vanilla),
                    "fresh_save": bool(fresh_save), "seed_mode": seed_mode,
                    "seed_source": str(seed_source) if seed_source is not None else None,
                    "app_manifest_source": str(app_manifest) if app_manifest is not None else None,
                    "app_manifest_name": app_manifest_name,
                    "base_dir": str(base), "exe_source": str(exe), "pac_sources": [str(p) for p in pacs],
                    "excluded_base_pacs": sorted(excluded),
                    "exe_name": destination_exe.name, "original_save": str(save),
                    "original_documents": str(save.parents[2]), "isolated_documents": str(documents),
                    "original_save_files": source_save, "save_seed_files": source_seed, "base_files": source_base,
                    "source_files": source_files, "game_files": expected_game, "crt_bytes": "8bff",
                    "capture_log": {"source": str(NVIDIA_CAPTURE_LOG_SOURCE),
                                    "relative_path": NVIDIA_CAPTURE_LOG_COPY.as_posix()},
                    "cryptnet_cache": {"source": str(CRYPTNET_CACHE_SOURCE),
                                       "relative_path": CRYPTNET_CACHE_COPY.as_posix(),
                                       "metadata_files": list(CRYPTNET_METADATA_FILES)},
                    "setupapi_cache": {"source": str(check_no_links(SETUPAPI_INF_SOURCE)),
                                       "relative_path": SETUPAPI_CACHE_COPY.as_posix(), "files": inf_before},
                    "driver_state": {"source": str(driver_source), "mode": driver_mode,
                                     "relative_path": None if native_driver_state else NVIDIA_DRS_COPY.as_posix(),
                                     "files": driver_before, "file_count": len(driver_before),
                                     "total_bytes": sum(item["size"] for item in driver_before.values())}}
        reused = game_batch.take(case, manifest) if game_batch is not None else False
        if not reused:
            skip = excluded | set(additions)
            if game_batch is not None:
                # The batch has exclusively created this exact directory and
                # pinned its file identity, even if a copy fails midway.
                if any(game_batch.require_pending(case).iterdir()):
                    raise ValueError("Batch game directory must be empty")
            copy_input = _copy_private_input if io_limited() else shutil.copy2
            shutil.copytree(base, game, ignore=lambda directory, names: skip if Path(directory) == base else (),
                            dirs_exist_ok=game_batch is not None, copy_function=copy_input)
            for name, path in additions.items():
                copy_input(path, game / name)
        require_unchanged(game, expected_game, "Copied game")
        require_unchanged(documents / SAVE_SUFFIX, source_seed, "Private save seed")
        require_unchanged(base, source_base, "Original base")
        require_unchanged(save, source_save, "Original save")
        if seed_source is not None:
            require_unchanged(seed_source, source_seed, "Save seed source")
        for path, record in source_files.items():
            if file_record(path) != record:
                raise ValueError(f"Input changed during copy: {path}")
        if game_batch is None:
            write_json(case / "manifest.json", manifest)
        state.pop("preparing_inputs")
        state.update(status="prepared", manifest_sha256=file_record(case / "manifest.json")["sha256"])
        write_json(case / "state.json", state)
        return case
    except BaseException as exc:
        state.update(status="prepare_failed", error=repr(exc), finished_at=utc_now())
        write_json(case / "state.json", state)
        raise


def verify_prepared(case_dir, runtime_root=RUNTIME_ROOT):
    case = check_no_links(case_dir)
    if case != case_path(runtime_root, case.name):
        raise ValueError("Case is outside the configured runtime root")
    manifest = json.loads((case / "manifest.json").read_text(encoding="utf-8"))
    if manifest.get("schema") != 1 or manifest.get("case") != str(case):
        raise ValueError("Manifest does not belong to this case")
    if manifest["isolated_documents"] != str(case / "docs"):
        raise ValueError("Manifest redirects Documents outside this case")
    if Path(manifest["exe_name"]).name != manifest["exe_name"] or manifest["exe_name"].casefold() != "baldrsky.exe":
        raise ValueError("Unexpected launch executable")
    save = check_no_links(manifest["original_save"])
    if save.parents[2] != Path(manifest["original_documents"]) or save.is_relative_to(case):
        raise ValueError("Original save root is inconsistent")
    require_unchanged(case / "game", manifest["game_files"], "Prepared game")
    # The private game must contain only explicitly selected overlays. In
    # particular it may not inherit a parked 04 or any superseded Update3..7.
    overlay_exclusions(case / "game", [Path(path) for path in manifest["pac_sources"]], prepared=True)
    require_unchanged(save, manifest["original_save_files"], "Original save")
    seed_files = manifest.get("save_seed_files", manifest["original_save_files"])
    seed_source = manifest.get("seed_source", manifest["original_save"])
    if seed_source is not None:
        require_unchanged(seed_source, seed_files, "Save seed source")
    require_unchanged(case / "docs" / SAVE_SUFFIX, seed_files, "Isolated save seed")
    app_manifest_source = manifest.get("app_manifest_source")
    if app_manifest_source is not None:
        if file_record(app_manifest_source) != manifest["source_files"].get(app_manifest_source):
            raise ValueError("Application manifest source changed after preparation")
    driver = manifest.get("driver_state")
    if not isinstance(driver, dict) or driver.get("source") != str(check_no_links(NVIDIA_DRS_SOURCE)):
        raise ValueError("Missing or unexpected driver state tree; prepare a fresh case")
    driver_mode = driver.get("mode", "private")
    if (driver_mode not in ("native", "private") or
            driver.get("relative_path") != (None if driver_mode == "native" else NVIDIA_DRS_COPY.as_posix())):
        raise ValueError("Unexpected driver state mode or copy path; prepare a fresh case")
    if driver_mode != "private":
        raise ValueError("Only private driver-state cases may be launched")
    if driver_mode == "private":
        require_unchanged(case / NVIDIA_DRS_COPY, driver["files"], "Copied driver state tree")
        observed = tree_manifest(driver["source"])
        # The OS owns this source tree and may update it independently. Audit its
        # drift without rewriting the preparation baseline or replacing the copy.
        manifest["driver_state_preflight"] = {
            "preparation_baseline": driver["files"], "observed": observed,
            "difference": manifest_difference(observed, driver["files"]),
            "attribution": "not_determined_external_writers_possible"}
    if manifest.get("capture_log") != {"source": str(NVIDIA_CAPTURE_LOG_SOURCE),
                                       "relative_path": NVIDIA_CAPTURE_LOG_COPY.as_posix()}:
        raise ValueError("Unexpected CaptureCore.log alias; prepare a fresh case")
    if file_record(case / NVIDIA_CAPTURE_LOG_COPY) != {"size": 0, "sha256": hashlib.sha256(b"").hexdigest()}:
        raise ValueError("Private CaptureCore.log changed before launch")
    if manifest.get("cryptnet_cache") != {"source": str(CRYPTNET_CACHE_SOURCE),
                                          "relative_path": CRYPTNET_CACHE_COPY.as_posix(),
                                          "metadata_files": list(CRYPTNET_METADATA_FILES)}:
        raise ValueError("Unexpected Cryptnet cache alias; prepare a fresh case")
    cache = check_no_links(case / CRYPTNET_CACHE_COPY)
    if not cache.is_dir() or {item.name for item in cache.iterdir()} != {"MetaData", "Content"}:
        raise ValueError("Private Cryptnet cache must contain only its two empty directories")
    for directory in ("MetaData", "Content"):
        target = check_no_links(cache / directory)
        if not target.is_dir() or any(target.iterdir()):
            raise ValueError("Private Cryptnet cache is missing or nonempty before launch")
    inf_cache = manifest.get("setupapi_cache")
    if (not isinstance(inf_cache, dict) or set(inf_cache) != {"source", "relative_path", "files"}
            or inf_cache["source"] != str(check_no_links(SETUPAPI_INF_SOURCE))
            or inf_cache["relative_path"] != SETUPAPI_CACHE_COPY.as_posix()
            or not isinstance(inf_cache["files"], dict) or set(inf_cache["files"]) != set(SETUPAPI_CACHE_FILES)):
        raise ValueError("Unexpected observed PNF cache mapping; prepare a fresh case")
    require_unchanged(case / SETUPAPI_CACHE_COPY, inf_cache["files"], "Private observed PNF caches")
    check_crt(case / "game" / manifest["exe_name"])
    for source, expected in manifest["source_files"].items():
        if file_record(source) != expected:
            raise ValueError("Source input changed after preparation: " + source)
    return manifest


def _verified_copy_root(case_dir, manifest, state, runtime_root):
    case = check_no_links(case_dir)
    if case != case_path(runtime_root, case.name) or manifest.get("case") != str(case):
        raise ValueError("Copy cleanup does not belong to the managed case")
    if (state.get("launcher_pid") != os.getpid()
            or state.get("owned_process_exit_confirmed") is not True
            or state.get("guard_cleanup_complete") is not True
            or state.get("cleanup_pending") is not False):
        raise ValueError("Owned process/guard cleanup is not confirmed; input copies retained")
    if file_record(case / "manifest.json")["sha256"] != state.get("manifest_sha256"):
        raise ValueError("Manifest changed; input copies retained")
    game = check_no_links(case / "game")
    if game.parent != case:
        raise ValueError("Game copies escape their managed case")
    return game


class PrivateGameBatch:
    """One launcher owns one private game tree. Never resume from persisted state."""

    def __init__(self, runtime_root=RUNTIME_ROOT):
        self.root = runtime_root
        self.owner = (os.getpid(), threading.get_ident())
        self.held = None
        self.pending = None
        self.transfers = 0
        self.active = False

    def _require_owner(self):
        if not self.active or self.owner != (os.getpid(), threading.get_ident()):
            raise ValueError("No active game batch on this thread")

    def __enter__(self):
        if self.active or self.held is not None or self.pending is not None:
            raise ValueError("Game batch is already active")
        self.active = True
        return self

    def park(self, case, manifest, state):
        self._require_owner()
        _verified_copy_root(case, manifest, state, self.root)
        bg = state.get("background") or {}
        if (self.held is not None or state.get("status") != "exited" or state.get("exit_code") != 0
                or state.get("failure") or state.get("background_complete") is not True
                or state.get("guard_violations") or state.get("external_write_count") != 0
                or state.get("case") != str(case) or not state.get("source_files_check")
                or not all(state["source_files_check"].values())
                or not state.get("original_base_check", {}).get("unchanged")
                or not state.get("original_save_check", {}).get("unchanged")
                or not bg.get("foregroundSamples") or bg.get("ownForegroundSamples") != 0
                or not bg.get("plays") or bg.get("plays") != bg.get("mutedPlays")
                or state.get("game_files") != manifest["game_files"]
                or state.get("game_files_after") != manifest["game_files"]):
            raise ValueError("Unverified runtime result, not reusable")
        state["input_copy_cleanup"] = {"batch_pending": True}
        self.held = (case, manifest, state)

    @staticmethod
    def _check_transfer(game, expected):
        require_unchanged(game, expected, "Reusable private game")
        # Reject links and extra directories before moving anything.
        parents = {parent for name in expected for parent in Path(name).parents}
        for path in game.rglob("*"):
            check_no_links(path)
            if path.is_dir() and path.relative_to(game) in parents:
                continue
            if (not path.is_file() or path.stat().st_nlink != 1
                    or path.relative_to(game).as_posix() not in expected):
                raise ValueError("Unexpected batch game member: " + str(path))

    def take(self, case, manifest):
        """Reserve a fresh case. Keep the donor eligible for rollback until launch."""
        self._require_owner()
        if (self.pending is not None or case != case_path(self.root, case.name)
                or manifest["case"] != str(case) or os.path.lexists(case / "game")):
            raise ValueError("Game batch destination is not a fresh case")
        if self.held is not None:
            old, previous, state = self.held
            game = _verified_copy_root(old, previous, state, self.root)
            if case == old or manifest["game_files"] != previous["game_files"]:
                raise ValueError("Game batch destination or payload changed")
            if json.loads(check_no_links(old / "state.json").read_bytes()) != state:
                raise ValueError("Runtime state changed before batch transfer")
            self._check_transfer(game, manifest["game_files"])
            manifest["game_reused_from"] = old.name
        # Claim before the handoff so no standalone launcher can start the
        # recipient while preparation or preflight is still in progress.
        with (case / "launch.lock").open("x", encoding="utf-8", newline="\r\n") as stream:
            json.dump({"launcher_pid": os.getpid(), "created_at": utc_now(), "batch": uuid.uuid4().hex}, stream)
            stream.write("\n")
        write_json(case / "manifest.json", manifest)
        receipt = self._receipt(case)
        destination = case / "game"
        if self.held is not None:
            game.rename(destination)
        else:
            destination.mkdir()
        self.pending = (case, manifest, receipt, destination.stat())
        return self.held is not None

    @staticmethod
    def _receipt(case):
        return tuple(file_record(case / name)["sha256"] for name in ("launch.lock", "manifest.json"))

    def require_pending(self, case):
        self._require_owner()
        if (not self.pending or case != self.pending[0] or case != case_path(self.root, case.name)
                or self._receipt(case) != self.pending[2]):
            raise ValueError("Unverified batch reservation or manifest changed")
        game = check_no_links(case / "game")
        if not game.is_dir() or not os.path.samestat(game.stat(), self.pending[3]):
            raise ValueError("Batch game directory changed")
        return game

    def begin_launch(self, case):
        """Transfer cleanup responsibility to _launch_case inside its guarded try."""
        self.require_pending(case)
        self.pending = None
        if self.held is None:
            return
        old, manifest, state = self.held
        self.held = None
        self.transfers += 1
        state["input_copy_cleanup"] = {"removed": [], "removed_bytes": 0, "transferred_to": case.name,
                                       "transferred_bytes": sum(item["size"] for item in manifest["game_files"].values()),
                                       "retained_changed_or_unique": [], "errors": []}
        write_json(old / "state.json", state)

    def _abort_prelaunch(self):
        # We still hold the exclusive reservation and never reached OwnedProcess.
        # This is not a launched or successfully tested case.
        case, manifest, _, _ = self.pending
        game = self.require_pending(case)
        current = json.loads(check_no_links(case / "state.json").read_bytes())
        if (current.get("case") != str(case) or current.get("process") is not None or
                current.get("status") not in {"preparing", "prepare_failed", "prepared", "launching"}):
            raise ValueError("Unexpected launch state, retaining private game")
        if self.held is not None:
            old, previous, state = self.held
            original = _verified_copy_root(old, previous, state, self.root)
            if os.path.lexists(original) or json.loads(check_no_links(old / "state.json").read_bytes()) != state:
                raise ValueError("Donor changed, retaining private game")
            self._check_transfer(game, previous["game_files"])
            game.rename(original)
            current["game_returned_to"] = old.name
        else:
            with artifact_use_leases([manifest["base_dir"], *manifest["source_files"]]):
                current["input_copy_cleanup"] = _remove_reproducible_files(game, manifest)
        self.pending = None
        if current["status"] != "prepare_failed":
            current.update(status="cancelled_before_launch", finished_at=utc_now())
        write_json(case / "state.json", current)

    def __exit__(self, *exc):
        self._require_owner()
        try:
            if self.pending is not None:
                self._abort_prelaunch()
        finally:
            self.active = False
            # A failed status write must not strand a tree already returned
            # to its verified owner. Never touch a disputed pending handoff.
            if self.pending is None and self.held is not None:
                self._release_held()

    def _release_held(self):
        case, manifest, state = self.held
        sources = [manifest["base_dir"], *manifest["source_files"]]
        with artifact_use_leases(sources):
            result = remove_verified_input_copies(case, manifest, state, self.root)
        state["input_copy_cleanup"] = result
        write_json(case / "state.json", state)
        self.held = None
        if result["errors"]:
            raise ValueError("Private batch cleanup failed, inspect " + str(case))


def game_copies_reclaimed(case_dir, state, runtime_root=RUNTIME_ROOT):
    """Trace real handoffs to the final deletion. Missing receipts or cycles fail closed."""
    case = check_no_links(case_dir)
    expected = state["game_files"]
    seen = set()
    while case not in seen:
        if case != case_path(runtime_root, case.name) or str(case) != state.get("case"):
            return False
        seen.add(case)
        cleanup = state.get("input_copy_cleanup") or {}
        if (state.get("cleanup_pending") is not False or not state.get("owned_process_exit_confirmed")
                or not state.get("guard_cleanup_complete") or cleanup.get("batch_pending")
                or cleanup.get("errors") or cleanup.get("retained_changed_or_unique")
                or state.get("game_files") != expected or state.get("game_files_after") != expected
                or state.get("manifest_sha256") != file_record(case / "manifest.json")["sha256"]):
            return False
        next_case = cleanup.get("transferred_to")
        game = check_no_links(case / "game")
        if not next_case:
            return (sorted(cleanup.get("removed", [])) == sorted(expected)
                    and cleanup.get("removed_bytes") == sum(f["size"] for f in expected.values())
                    and not any(p.is_file() for p in game.rglob("*")))
        if (game.exists() or cleanup.get("removed") or not isinstance(next_case, str)
                or cleanup.get("transferred_bytes") != sum(f["size"] for f in expected.values())):
            return False
        receiver = case_path(runtime_root, next_case)
        if receiver in seen or not receiver.is_dir():
            return False
        received = json.loads(check_no_links(receiver / "manifest.json").read_bytes())
        if received.get("game_reused_from") != case.name or received.get("game_files") != expected:
            return False
        case = receiver
        state = json.loads(check_no_links(case / "state.json").read_bytes())
    return False


def remove_verified_input_copies(case_dir, manifest, state, runtime_root=RUNTIME_ROOT):
    """Remove only this launcher's unchanged, still reproducible input copies after exit."""
    game = _verified_copy_root(case_dir, manifest, state, runtime_root)
    return _remove_reproducible_files(game, manifest)


def _remove_reproducible_files(game, manifest):
    case = game.parent
    result = {"removed": [], "removed_bytes": 0, "retained_changed_or_unique": [], "errors": []}
    candidates = []
    pac_sources = {Path(p).name.casefold(): Path(p) for p in manifest["pac_sources"]}
    for name, expected in manifest["game_files"].items():
        if not isinstance(name, str):
            raise ValueError("Copied input name must be text")
        raw_parts = name.replace("\\", "/").split("/")
        if any(part in ("", ".", "..") or ":" in part for part in raw_parts):
            raise ValueError("Unexpected copied input path: " + name)
        relative = Path(name)
        if relative.is_absolute() or relative.drive:
            raise ValueError("Unexpected copied input path: " + name)
        target = check_no_links(game / relative)
        if not target.is_relative_to(game):
            raise ValueError("Copied input escapes game directory")
        if name.casefold() == manifest["exe_name"].casefold():
            original = Path(manifest["exe_source"])
        elif name.casefold() == str(manifest.get("app_manifest_name") or "").casefold():
            original = Path(manifest["app_manifest_source"])
        elif name.casefold() in pac_sources:
            original = pac_sources[name.casefold()]
        else:
            original = Path(manifest["base_dir"]) / relative
        try:
            original = check_no_links(original)
            if original.is_relative_to(case):
                raise ValueError("Original input overlaps copied game")
            if (not target.is_file() or not original.is_file() or target.stat().st_nlink != 1
                    or file_record(target) != expected or file_record(original) != expected):
                result["retained_changed_or_unique"].append(name)
                continue
            candidates.append((target, original, name, expected))
        except OSError as error:
            result["retained_changed_or_unique"].append(name)
            result["errors"].append({"file": name, "error": repr(error)})
    # All paths are validated before any deletion. Fresh hashes close the ordinary change window.
    for target, original, name, expected in candidates:
        try:
            check_no_links(target)
            check_no_links(original)
            if target.stat().st_nlink != 1 or file_record(target) != expected or file_record(original) != expected:
                result["retained_changed_or_unique"].append(name)
                continue
            target.unlink()
            result["removed"].append(name)
            result["removed_bytes"] += expected["size"]
        except OSError as error:
            result["errors"].append({"file": name, "error": repr(error)})
    return result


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


def isolation_policy(config):
    """The same pure JavaScript path policy is executed by offline boundary tests."""
    return "const config = " + json.dumps(config) + ";\n" + r'''
function canonicalPath(value) {
  let s = value.replace(/\//g, '\\');
  if (s.startsWith('\\\\?\\')) s = s.slice(4);
  if (s.startsWith('\\??\\')) s = s.slice(4);
  const parts = [];
  for (const part of s.split('\\')) {
    if (part === '.') continue;
    if (part === '..') { parts.pop(); continue; }
    parts.push(part);
  }
  return parts.join('\\').replace(/\\+$/, '');
}
function normalize(value) { return canonicalPath(value).toLowerCase(); }
const allowed = config.allowed.map(normalize);
const protectedRoots = (config.protected || []).map(normalize);
const repositoryRoots = (config.repository || []).map(normalize);
const driverRoots = [
  ...(config.driverStateSources || []).map(source => [normalize(source), config.driverStateTarget]),
  ...(config.dx9CacheSources || []).map(source => [normalize(source), config.dx9CacheTarget])
];
function writeScope(path) {
  if (typeof path !== 'string' || path.length === 0 || path.includes('\0')) return 'unresolved';
  let raw = path.replace(/\//g, '\\');
  if (raw.startsWith('\\\\?\\') || raw.startsWith('\\??\\')) raw = raw.slice(4);
  const p = normalize(path);
  const dos = /^[a-z]:\\/i.test(raw) && /^[a-z]:(?:\\|$)/i.test(p);
  const volume = /^\\device\\harddiskvolume\d+(?:\\|$)/i.test(raw) &&
    /^\\device\\harddiskvolume\d+(?:\\|$)/i.test(p);
  if (!dos && !volume) return 'unresolved';
  if (protectedRoots.some(root => p === root || p.startsWith(root + '\\') || p.startsWith(root + ':')))
    return 'protected_input';
  if (allowed.some(root => p === root || p.startsWith(root + '\\'))) return 'case';
  if (repositoryRoots.some(root => p === root || p.startsWith(root + '\\') || p.startsWith(root + ':')))
    return 'repository';
  return 'external';
}
function permitted(path) { return writeScope(path) === 'case'; }
function metadataOpenOnly(access, options, disposition, existingDirectory) {
  // Opening an existing directory for attributes/MAXIMUM_ALLOWED is not a
  // data write. Actual metadata mutation still goes through the write guard.
  return existingDirectory && disposition === 1 && (options & 0x1000) === 0 &&
    (access & 0x500d0056) === 0;
}
function directoryCreateCollision(options, disposition, existingDirectory) {
  return disposition === 2 && (options & 1) !== 0 && (options & 0x40) === 0 && existingDirectory;
}
function hidDeviceOpen(path, disposition, options) {
  // DirectInput's observed HID interface namespace is a device, not a disk file.
  // No create/overwrite, directory, delete-on-close, or general Device exemption.
  return disposition === 1 && (options & 0x1001) === 0 &&
    /^\\\?\?\\hid#[^\\/#]+#[^\\/#]+#\{4d1e55b2-f16f-11cf-88cb-001111000030\}(?:\\kbd)?$/i.test(path);
}
function mmcssDeviceOpen(path, access, disposition, options) {
  // The audio scheduler opens this kernel object with disposition 0, not a disk file.
  // Accept only observed read rights, no directory/delete-on-close or other devices.
  return typeof path === 'string' && path.toLowerCase() === '\\device\\mmcss\\mmthread' &&
    (disposition === 0 || disposition === 1) && (options & 0x1001) === 0 &&
    (access & ~0x00120089) === 0;
}
function aliasSavePath(path) {
  const canonical = canonicalPath(path);
  const lower = canonical.toLowerCase();
  for (const source of config.saveAliasSources || []) {
    const root = normalize(source);
    if (lower === root || lower.startsWith(root + '\\'))
      return config.saveAliasTarget + canonical.slice(root.length);
  }
  return null;
}
function aliasDriverState(path) {
  const canonical = canonicalPath(path);
  const name = canonical.toLowerCase();
  for (const [root, target] of driverRoots) {
    if (name === root || name.startsWith(root + '\\'))
      return target + canonical.slice(root.length);
  }
  return null;
}
function aliasCaptureLog(path) {
  const name = normalize(path);
  for (const source of config.captureLogSources || [])
    if (name === normalize(source)) return config.captureLogTarget;
  return null;
}
function aliasCryptnetCache(path) {
  if (typeof path !== 'string' || path.includes('\0')) return null;
  let raw = path.replace(/\//g, '\\');
  if (raw.startsWith('\\\\?\\') || raw.startsWith('\\??\\')) raw = raw.slice(4);
  if (raw.split('\\').some(part => part === '.' || part === '..')) return null;
  for (const file of config.cryptnetMetadataFiles || []) {
    const suffix = '\\MetaData\\' + file;
    for (const source of config.cryptnetCacheSources || [])
      if (raw.toLowerCase() === normalize(source) + suffix.toLowerCase())
        return config.cryptnetCacheTarget + suffix;
  }
  return null;
}
function aliasSetupApiCache(path) {
  if (typeof path !== 'string' || path.includes('\0')) return null;
  let raw = path.replace(/\//g, '\\');
  if (raw.startsWith('\\\\?\\') || raw.startsWith('\\??\\')) raw = raw.slice(4);
  if (raw.split('\\').some(part => part === '.' || part === '..')) return null;
  for (const file of config.setupApiFiles || [])
    if (file.sources.some(source => raw.toLowerCase() === normalize(source))) return file.target;
  return null;
}
function redirectDocuments(pidls, pidl, succeeded, gameCall, readPath, writePath) {
  if (!succeeded || !gameCall || !pidls.has(pidl)) return false;
  const actual = readPath();
  if (normalize(actual) !== normalize(config.documents))
    throw new Error('CSIDL_PERSONAL returned unexpected Documents: ' + actual);
  writePath(config.redirect);
  pidls.delete(pidl); // Only consume after the outer game call was successfully redirected.
  return true;
}
'''


def isolation_structures():
    """Native structures are cloned; caller-owned pointers/buffers stay untouched."""
    return r'''
function cloneObjectAttributes(attributes, target, ps) {
  const size = ps === 4 ? 24 : 48;
  if (attributes.readU32() !== size) throw new Error('Unsupported OBJECT_ATTRIBUTES length');
  const byteLength = target.length * 2;
  if (byteLength > 65532) throw new Error('Redirected name exceeds UNICODE_STRING capacity');
  const text = Memory.allocUtf16String(target);
  const unicode = Memory.alloc(ps === 4 ? 8 : 16);
  unicode.writeByteArray(new Uint8Array(ps === 4 ? 8 : 16));
  unicode.writeU16(byteLength);
  unicode.add(2).writeU16(byteLength + 2);
  unicode.add(ps === 4 ? 4 : 8).writePointer(text);
  const out = Memory.alloc(size);
  Memory.copy(out, attributes, size);
  out.add(ps === 4 ? 4 : 8).writePointer(ptr(0)); // absolute NT target, no inherited RootDirectory
  out.add(ps === 4 ? 8 : 16).writePointer(unicode);
  return {pointer: out, keepalive: [out, unicode, text]};
}
function cloneRenameInformation(information, length, target, ps) {
  const nameStart = ps * 2 + 4;
  if (length < nameStart || information.add(ps * 2).readU32() > length - nameStart)
    throw new Error('Invalid rename/link information length');
  const text = Memory.allocUtf16String(target);
  const bytes = target.length * 2;
  const out = Memory.alloc(nameStart + bytes);
  Memory.copy(out, information, nameStart); // preserve flags/ReplaceIfExists and padding
  out.add(ps).writePointer(ptr(0));
  out.add(ps * 2).writeU32(bytes);
  Memory.copy(out.add(nameStart), text, bytes);
  return {pointer: out, length: nameStart + bytes, keepalive: [out, text]};
}
function completeDirectoryCollision(handle, ioStatus, ps) {
  if (!handle.isNull()) handle.writePointer(ptr(0));
  if (!ioStatus.isNull()) {
    ioStatus.writePointer(ptr(0xc0000035));
    ioStatus.add(ps).writePointer(ptr(4)); // FILE_EXISTS
  }
  return -1073741771; // STATUS_OBJECT_NAME_COLLISION; original create is not called.
}
'''


def exception_observer():
    """Record loaded-module metadata and raw context without invoking symbol services."""
    return r'''
function exceptionAddressEvidence(address, errors, label) {
  const out = {address: address.toString()};
  try {
    const module = Process.findModuleByAddress(address);
    out.module = module === null ? null : {name: module.name, path: module.path,
      base: module.base.toString(), offset: address.sub(module.base).toString()};
  } catch(e) { errors.push(label + ' module: ' + e.message); }
  return out;
}
// DiveX 1.08 can fail in the first pixel of a scaled shadow. Only on that
// exact fault, read the fixed arguments of 74EC40 and its caller. Do not hook
// a renderer, resolve symbols, collect a stack dump or handle the exception.
function observeShadowSource(details) {
  if (details.type !== 'access-violation' || Process.arch !== 'ia32' ||
      Process.mainModule.name.toLowerCase() !== 'baldrsky.exe' ||
      !details.address.equals(Process.mainModule.base.add(0x34ecb1))) return undefined;
  const frame = new DataView(details.context.esp.readVolatile(0xb0));
  const word = i => frame.getUint32(i, true);
  const number = i => frame.getInt32(i, true);
  const va = i => '0x'+word(i).toString(16);
  const info = {caller:va(0x14), source:va(4), width:number(0x1c), height:number(0x20),
    xBytes:number(0x28), alpha:number(0x34)};
  try {
    if (word(0x14) !== 0x75eb93) return info;
    info.scalerCaller = va(0x94);
    info.sourceRect = [0x54,0x58,0x5c,0x60].map(number);
    info.flags = va(0xa4);
    info.surface = {};
    if (word(4) >= 0x10000) {
      const src = new DataView(ptr(word(4)).readVolatile(60));
      info.surface = {vtable:ptr(src.getUint32(0,true)).toString(), zeroBits:src.getUint32(28,true)===0,
        pitch:src.getInt32(52,true)};
    }
    // ESP here is below the 75E510 local frame. Follow just the known
    // surface → optional memory adapter → SPM → battle-object draw call.
    let bp=word(0x3c), site=word(0x94);
    const stack=details.context.esp.toUInt32();
    const valid=p=>p>=stack+0x50 && p<=stack+0x1000 && p%4===0;
    if(site===0x6e76e8 && valid(bp)) {
      const parent=new DataView(ptr(bp).readVolatile(8));
      bp=parent.getUint32(0,true);
      site=parent.getUint32(4,true);
    }
    if(![0x768abb,0x768a71].includes(site) || !valid(bp)) return info;
    const local=(bp-(bp%8))-0x50;
    const data=new DataView(ptr(local).readVolatile(0x80));
    const read=i=>data.getUint32(i,true);
    const top=bp-local;
    info.sprite={returnTo:ptr(read(top+4)).toString(),page:read(top+12),
                 chip:read(0x14),flags:read(top+0x20),alpha:read(top+0x24)};
    if(read(top+4)!==0x60b7e7 || read(4)<0x10000) return info;
    const object=ptr(read(4)),who=new DataView(object.readVolatile(0x48));
    const vtable=who.getUint32(0,true);
    if(who.getUint32(0x44,true)!==read(0x10) || vtable<0x7da000 || vtable>=0x860000) return info;
    const draw=new DataView(object.add(0x158c).readVolatile(0xb4));
    const field=i=>draw.getInt32(i-0x158c,true);
    info.battleObject={vtable:ptr(vtable).toString(),type:field(0x158c),slot:field(0x1590),
                       team:field(0x1594),group:field(0x15b8),skill:field(0x15bc),
                       phase:field(0x15c0),page:field(0x1638)};
    // Page and image vectors belong to the same validated SPM instance.
    function member(base, offset, index, stride) {
      const span=new DataView(base.add(offset).readVolatile(8));
      const a=span.getUint32(0,true),b=span.getUint32(4,true);
      if(a<0x10000 || b<=a || (b-a)%stride || index>=(b-a)/stride) return null;
      return ptr(a+index*stride);
    }
    const bank=ptr(read(0x10));
    const page=member(bank,0x18,info.sprite.page,0x58);
    const piece=page&&member(page,0x10,info.sprite.chip,0x38);
    if(!piece) return info;
    const chip=new DataView(piece.readVolatile(36));
    info.sprite.chipRect=[5,6,7,8].map(i=>chip.getInt32(i*4,true));
    info.sprite.image=chip.getUint32(0,true);
    const file=member(bank,0x48,info.sprite.image,0x28);
    if(file) {
      const key=new DataView(file.readVolatile(28));
      const length=key.getUint32(20,true),cap=key.getUint32(24,true);
      if(length>0 && length<=128 && length<=cap) {
        const first=cap<16 ? file.add(4) : ptr(key.getUint32(4,true));
        info.sprite.cp932=Array.from(new Uint8Array(first.readVolatile(length)));
      }
    }
    return info;
  } catch (error) {
    info.incomplete = error.message;
    return info;
  }
}
function observeException(details) {
  const payload = {classification: 'unclassified_observed_exception', diagnostic_errors: [],
    backtrace: {status: 'unavailable', reason: 'no_symbol_resolution'}};
  try {
    payload.exceptionType = details.type;
    payload.address = details.address.toString();
    payload.memory = details.memory || null;
    payload.context = details.context;
    payload.location = exceptionAddressEvidence(details.address, payload.diagnostic_errors, 'exception');
    const shadow = observeShadowSource(details);
    if (shadow !== undefined) payload.shadow = shadow;
  } catch(e) { payload.diagnostic_errors.push('observer: ' + e.message); }
  try { announce('exception', payload); } catch (_) { /* A failed observer must not handle the original exception. */ }
  return false;
}
'''


def protected_input_paths(manifest):
    driver = manifest["driver_state"]
    paths = [manifest["original_save"], manifest["base_dir"],
             *([driver["source"]] if driver.get("mode", "private") == "private" else []),
              manifest["exe_source"], *manifest["pac_sources"], str(NVIDIA_CAPTURE_LOG_SOURCE),
              str(CRYPTNET_CACHE_SOURCE)]
    paths.extend(str(check_no_links(SETUPAPI_INF_SOURCE / name)) for name in SETUPAPI_CACHE_FILES)
    paths.extend(path for path in (manifest.get("seed_source"), manifest.get("app_manifest_source")) if path is not None)
    return list(dict.fromkeys(paths))


def isolation_script(case, manifest):
    # Verified sub_764FA0 calls: keep return-address gating specific to this build.
    with (case / "game" / manifest["exe_name"]).open("rb") as stream:
        for offset, expected in ((0x3643B9, bytes.fromhex("ff1560a27d00")),
                                 (0x3643CD, bytes.fromhex("ff1574a27d00"))):
            stream.seek(offset)
            if stream.read(len(expected)) != expected:
                raise ValueError(f"Unknown Documents call site at file offset 0x{offset:X}")
    driver_source = manifest["driver_state"]["source"]
    native_driver = manifest["driver_state"].get("mode", "private") == "native"
    protected = protected_input_paths(manifest)
    config = {"documents": manifest["original_documents"], "redirect": str(case / "docs"),
              "allowed": [str(case), native_path(case)], "originalSave": manifest["original_save"],
              "repository": [str(PROJECT_ROOT), native_path(PROJECT_ROOT)],
              "protected": protected + [native_path(path) for path in protected],
              "saveAliasSources": [manifest["original_save"], native_path(manifest["original_save"])],
              "saveAliasTarget": "\\??\\" + str(case / "docs" / SAVE_SUFFIX),
              "driverStateSources": [] if native_driver else [driver_source, native_path(driver_source)],
              "driverStateTarget": None if native_driver else "\\??\\" + str(case / NVIDIA_DRS_COPY),
              "captureLogSources": [str(NVIDIA_CAPTURE_LOG_SOURCE), native_path(NVIDIA_CAPTURE_LOG_SOURCE)],
              "captureLogTarget": "\\??\\" + str(case / NVIDIA_CAPTURE_LOG_COPY),
              "cryptnetCacheSources": [str(CRYPTNET_CACHE_SOURCE), native_path(CRYPTNET_CACHE_SOURCE)],
              "cryptnetCacheTarget": "\\??\\" + str(case / CRYPTNET_CACHE_COPY),
              "cryptnetMetadataFiles": CRYPTNET_METADATA_FILES,
              "setupApiFiles": [{"sources": [str(SETUPAPI_INF_SOURCE / name), native_path(SETUPAPI_INF_SOURCE / name)],
                                 "target": "\\??\\" + str(case / SETUPAPI_CACHE_COPY / name)}
                                for name in SETUPAPI_CACHE_FILES]}
    if local_data := os.environ.get("LOCALAPPDATA"):
        dx9_cache = check_no_links(Path(local_data) / "AMD/DX9Cache")
        config.update(dx9CacheSources=[str(dx9_cache), native_path(dx9_cache)],
                      dx9CacheTarget="\\??\\" + str(case / AMD_DX9_CACHE_COPY))
    return isolation_policy(config) + isolation_structures() + exception_observer() + r'''
const hooks = [];
const pidls = new Set();
const retained = [];
const ps = Process.pointerSize;
const main = Process.mainModule;
const locationReturn = main.base.add(0x364fbf);
const pathReturn = main.base.add(0x364fd3);
function announce(type, data) { send(Object.assign({type: type}, data)); }
function inspectWrite(api, path, details) {
  const scope = writeScope(path);
  if (scope === 'external') {
    try { announce('external_write', Object.assign({api: api, path: path,
      observation: 'blocked external disk-write request; actual disk mutation not asserted'}, details || {})); }
    catch (_) { /* Optional observation must not turn normal OS I/O into a failure. */ }
  }
  return scope;
}
function exp(module, name) { return Process.getModuleByName(module).getExportByName(name); }
const fileType = new NativeFunction(exp('kernel32.dll', 'GetFileType'), 'uint32', ['pointer'], 'stdcall');
function ipcPath(path) {
  const p = normalize(path);
  return p.startsWith('\\device\\namedpipe\\') || p.startsWith('pipe\\') ||
    p.startsWith('\\\\.\\pipe\\');
}
function ipcHandle(handle) { return [2, 3].includes(fileType(handle)); }
const finalPath = new NativeFunction(exp('kernel32.dll', 'GetFinalPathNameByHandleW'),
  'uint32', ['pointer', 'pointer', 'uint32', 'uint32'], 'stdcall');
const queryAttributes = new NativeFunction(exp('ntdll.dll', 'NtQueryAttributesFile'),
  'int32', ['pointer', 'pointer'], 'stdcall');
function existingDirectory(attributes) {
  const basic = Memory.alloc(40);
  return queryAttributes(attributes, basic) === 0 && (basic.add(32).readU32() & 0x10) !== 0;
}
function handlePath(handle) {
  const out = Memory.alloc(65536);
  const n = finalPath(handle, out, 32768, 0);
  if (n === 0 || n >= 32768) throw new Error('Cannot resolve file handle ' + handle);
  return out.readUtf16String(n);
}
function objectPath(attributes) {
  if (attributes.isNull()) throw new Error('Missing OBJECT_ATTRIBUTES');
  const root = attributes.add(ps === 4 ? 4 : 8).readPointer();
  const u = attributes.add(ps === 4 ? 8 : 16).readPointer();
  if (u.isNull()) throw new Error('Missing object name');
  const length = u.readU16();
  const buffer = u.add(ps === 4 ? 4 : 8).readPointer();
  let name = buffer.readUtf16String(length / 2);
  if (!root.isNull()) name = handlePath(root) + '\\' + name;
  return name;
}
function saveObjectRoute(attributes) {
  const from = objectPath(attributes);
  const saveTarget = aliasSavePath(from);
  const driverTarget = saveTarget === null ? aliasDriverState(from) : null;
  const captureTarget = saveTarget === null && driverTarget === null ? aliasCaptureLog(from) : null;
  const cryptnetTarget = saveTarget === null && driverTarget === null && captureTarget === null ? aliasCryptnetCache(from) : null;
  const to = saveTarget !== null ? saveTarget : (driverTarget !== null ? driverTarget :
    (captureTarget !== null ? captureTarget : (cryptnetTarget !== null ? cryptnetTarget : aliasSetupApiCache(from))));
  if (to === null) return {attributes: attributes, path: from, from: from, to: null, keepalive: []};
  const copy = cloneObjectAttributes(attributes, to, ps);
  return {attributes: copy.pointer, path: to, from: from, to: to, keepalive: copy.keepalive,
    kind: saveTarget !== null ? 'save' : (driverTarget !== null ? 'driver' :
      (captureTarget !== null ? 'capture_log' : (cryptnetTarget !== null ? 'cryptnet_cache' : 'setupapi_cache')))};
}
function reportSaveRoute(api, route, result) {
  if (route.to !== null) announce(route.kind === 'driver' ? 'driver_state_redirected' :
    (route.kind === 'capture_log' ? 'capture_log_redirected' :
      (route.kind === 'cryptnet_cache' ? 'cryptnet_cache_redirected' :
        (route.kind === 'setupapi_cache' ? 'setupapi_cache_redirected' : 'save_path_redirected'))),
    {api: api, from: route.from, to: route.to,
    status: '0x' + (result >>> 0).toString(16), succeeded: result >= 0});
  // Keep all nested native allocations reachable until the original call returns.
  route.keepalive.length;
  return result;
}
function deny(api, path, reason, status, details) {
  announce('guard_violation', Object.assign({api: api, path: path, reason: reason}, details || {}));
  if (status && !status.isNull()) {
    try { status.writeU32(0xc0000022); status.add(ps).writePointer(ptr(0)); } catch (_) {}
  }
  return -1073741790; // STATUS_ACCESS_DENIED, never execute the original operation.
}
function writable(access, options, disposition) {
  return (access & 0x520d0116) !== 0 || (options & 0x1000) !== 0 || disposition !== 1;
}
function replace(name, types, callback) {
  const address = exp('ntdll.dll', name);
  const original = new NativeFunction(address, 'int32', types, 'stdcall');
  const replacement = new NativeCallback(function (...args) {
    return callback(original, args, this && this.returnAddress ? this.returnAddress.toString() : null);
  },
    'int32', types, 'stdcall');
  retained.push(original, replacement);
  Interceptor.replace(address, replacement);
  hooks.push(name);
}
replace('NtCreateFile', ['pointer','uint32','pointer','pointer','pointer','uint32','uint32','uint32','uint32','pointer','uint32'],
  function(original, a, caller) {
    let path = null;
    const details = {access: '0x' + a[1].toString(16), options: '0x' + a[8].toString(16),
      disposition: a[7], caller: caller};
    try {
      const route = saveObjectRoute(a[2]);
      a[2] = route.attributes;
      path = route.path;
      if (a[7] === 2 && (a[8] & 1) !== 0 && directoryCreateCollision(a[8], a[7], existingDirectory(a[2]))) {
        const result = completeDirectoryCollision(a[0], a[3], ps);
        announce('directory_create_collision', Object.assign({api: 'NtCreateFile', path: path,
          status: '0xc0000035', nativeCreateCalled: false}, details));
        return reportSaveRoute('NtCreateFile', route, result);
      }
      const hid = hidDeviceOpen(path, a[7], a[8]);
      if (hid) announce('hid_device_open', Object.assign({api: 'NtCreateFile', path: path}, details));
      const mmcss = mmcssDeviceOpen(path, a[1], a[7], a[8]);
      if (mmcss) announce('mmcss_device_open', Object.assign({api: 'NtCreateFile', path: path}, details));
      if (writable(a[1], a[8], a[7]) && !hid && !mmcss && !ipcPath(path)) {
        const scope = inspectWrite('NtCreateFile', path, details);
        if (scope !== 'case') {
          if (scope === 'unresolved' || !metadataOpenOnly(a[1], a[8], a[7], existingDirectory(a[2])))
            return deny('NtCreateFile', path, 'write rejected: ' + scope, a[3], details);
          announce('directory_metadata_open', Object.assign({api: 'NtCreateFile', path: path}, details));
        }
      }
      return reportSaveRoute('NtCreateFile', route, original(...a));
    } catch (e) { return deny('NtCreateFile', path, e.message, a[3], details); }
  });
replace('NtOpenFile', ['pointer','uint32','pointer','pointer','uint32','uint32'], function(original, a, caller) {
  let path = null;
  const details = {access: '0x' + a[1].toString(16), options: '0x' + a[5].toString(16),
    disposition: 1, caller: caller};
  try {
    const route = saveObjectRoute(a[2]);
    a[2] = route.attributes;
    path = route.path;
    const hid = hidDeviceOpen(path, 1, a[5]);
    if (hid) announce('hid_device_open', Object.assign({api: 'NtOpenFile', path: path}, details));
    const mmcss = mmcssDeviceOpen(path, a[1], 1, a[5]);
    if (mmcss) announce('mmcss_device_open', Object.assign({api: 'NtOpenFile', path: path}, details));
    if (writable(a[1], a[5], 1) && !hid && !mmcss && !ipcPath(path)) {
      const scope = inspectWrite('NtOpenFile', path, details);
      if (scope !== 'case') {
        if (scope === 'unresolved' || !metadataOpenOnly(a[1], a[5], 1, existingDirectory(a[2])))
          return deny('NtOpenFile', path, 'write rejected: ' + scope, a[3], details);
        announce('directory_metadata_open', Object.assign({api: 'NtOpenFile', path: path}, details));
      }
    }
    return reportSaveRoute('NtOpenFile', route, original(...a));
  } catch (e) { return deny('NtOpenFile', path, e.message, a[3], details); }
});
replace('NtDeleteFile', ['pointer'], function(original, a) {
  let path = null;
  try {
    const route = saveObjectRoute(a[0]);
    a[0] = route.attributes;
    path = route.path;
    const scope = inspectWrite('NtDeleteFile', path);
    if (!permitted(path)) return deny('NtDeleteFile', path, 'delete rejected: ' + scope);
    return reportSaveRoute('NtDeleteFile', route, original(...a));
  }
  catch (e) { return deny('NtDeleteFile', path, e.message); }
});
for (const name of ['NtQueryAttributesFile', 'NtQueryFullAttributesFile']) {
  replace(name, ['pointer','pointer'], function(original, a) {
    try {
      const route = saveObjectRoute(a[0]);
      a[0] = route.attributes;
      return reportSaveRoute(name, route, original(...a));
    } catch(e) { return deny(name, null, e.message); }
  });
}
replace('NtWriteFile', ['pointer','pointer','pointer','pointer','pointer','pointer','uint32','pointer','pointer'], function(original, a) {
  if (ipcHandle(a[0])) return original(...a);
  let path = null;
  try {
    path = handlePath(a[0]);
    const scope = inspectWrite('NtWriteFile', path, {bytesRequested: a[6]});
    if (!permitted(path)) return deny('NtWriteFile', path, 'write rejected: ' + scope, a[4]);
  }
  catch (e) { return deny('NtWriteFile', path, e.message, a[4]); }
  return original(...a);
});
replace('NtSetInformationFile', ['pointer','pointer','pointer','uint32','uint32'], function(original, a) {
  if (a[4] === 14) return original(...a); // FilePositionInformation only moves a read/write cursor.
  if (ipcHandle(a[0])) return original(...a);
  let path = null;
  try {
    path = handlePath(a[0]);
    const scope = inspectWrite('NtSetInformationFile', path, {informationClass: a[4]});
    if (!permitted(path)) return deny('NtSetInformationFile', path, 'metadata write rejected: ' + scope, a[1]);
    // Rename/link destinations can escape even when the source handle is inside.
    if ([10,11,56,57,65,66,72,73].includes(a[4])) {
      if (a[3] < ps * 2 + 4) throw new Error('Truncated rename/link information');
      const root = a[2].add(ps).readPointer();
      const lengthOffset = ps * 2;
      const n = a[2].add(lengthOffset).readU32();
      if (n > a[3] - lengthOffset - 4) throw new Error('Invalid rename/link name length');
      let destination = a[2].add(lengthOffset + 4).readUtf16String(n / 2);
      if (!root.isNull()) destination = handlePath(root) + '\\' + destination;
      else if (!destination.includes(':') && !destination.startsWith('\\'))
        destination = path.slice(0, path.lastIndexOf('\\') + 1) + destination;
      const saveTarget = aliasSavePath(destination);
      const aliased = saveTarget === null ? aliasDriverState(destination) : saveTarget;
      if (aliased !== null) {
        if (!permitted(aliased)) return deny('NtSetInformationFile', aliased, 'invalid Save alias target', a[1]);
        const copy = cloneRenameInformation(a[2], a[3], aliased, ps);
        a[2] = copy.pointer;
        a[3] = copy.length;
        return reportSaveRoute('NtSetInformationFile', {from: destination, to: aliased, keepalive: copy.keepalive,
          kind: saveTarget === null ? 'driver' : 'save'}, original(...a));
      }
      const destinationScope = inspectWrite('NtSetInformationFile', destination, {operation: 'rename/link target'});
      if (!permitted(destination)) return deny('NtSetInformationFile', destination, 'rename/link rejected: ' + destinationScope, a[1]);
    }
  } catch(e) { return deny('NtSetInformationFile', path, e.message, a[1]); }
  return original(...a);
});
replace('NtCreateUserProcess', ['pointer','pointer','uint32','uint32','pointer','pointer','uint32','uint32','pointer','pointer','pointer'],
  function(original, a) {
    return deny('NtCreateUserProcess', null, 'child processes would not inherit the isolation hooks');
  });
Interceptor.attach(exp('shell32.dll', 'SHGetSpecialFolderLocation'), {
  onEnter(args) {
    this.personal = (args[1].toUInt32() & 0xff) === 5;
    this.gameCall = this.returnAddress.equals(locationReturn);
    this.output = args[2];
    this.caller = this.returnAddress.toString();
    if (this.personal || this.gameCall)
      announce('documents_location_enter', {csidl: args[1].toUInt32(), caller: this.caller, gameCall: this.gameCall});
  },
  onLeave(result) {
    if (!this.personal && !this.gameCall) return;
    const pidl = result.toInt32() === 0 ? this.output.readPointer().toString() : null;
    if (this.personal && this.gameCall && pidl !== null) pidls.add(pidl);
    announce('documents_location_result', {result: result.toInt32(), pidl: pidl,
      caller: this.caller, gameCall: this.gameCall});
  }
});
hooks.push('SHGetSpecialFolderLocation');
for (const name of ['SHGetPathFromIDListA', 'SHGetPathFromIDListW']) {
  Interceptor.attach(exp('shell32.dll', name), {
    onEnter(args) {
      this.pidl = args[0].toString(); this.output = args[1];
      this.gameCall = name === 'SHGetPathFromIDListA' && this.returnAddress.equals(pathReturn);
      this.caller = this.returnAddress.toString();
    },
    onLeave(result) {
      if (!pidls.has(this.pidl) && !this.gameCall) return;
      try {
        const wide = name.endsWith('W');
        const succeeded = result.toInt32() !== 0;
        const actual = succeeded ? (wide ? this.output.readUtf16String() : this.output.readAnsiString()) : null;
        announce('documents_path_result', {api: name, result: result.toInt32(), pidl: this.pidl,
          tracked: pidls.has(this.pidl), gameCall: this.gameCall, caller: this.caller, path: actual});
        const redirected = redirectDocuments(pidls, this.pidl, succeeded, this.gameCall, () => actual, value => {
          if (wide) this.output.writeUtf16String(value);
          else this.output.writeUtf8String(value); // validated ASCII, MAX_PATH bounded
        });
        if (redirected) announce('documents_redirected', {api: name, from: actual, to: config.redirect, caller: this.caller});
      } catch(e) { announce('isolation_error', {api: name, error: e.message}); }
    }
  });
  hooks.push(name);
}
Process.setExceptionHandler(observeException);
Interceptor.flush();
announce('hook_ready', {hooks: hooks, module: main.path, base: main.base.toString(),
  pointerSize: ps, repository: config.repository, protectedInputs: config.protected,
  documentsLocationReturn: locationReturn.toString(),
  documentsPathReturn: pathReturn.toString(), saveAliasSources: config.saveAliasSources, saveAliasTarget: config.saveAliasTarget,
  driverStateSources: config.driverStateSources, driverStateTarget: config.driverStateTarget,
   captureLogSources: config.captureLogSources, captureLogTarget: config.captureLogTarget,
   cryptnetCacheSources: config.cryptnetCacheSources, cryptnetCacheTarget: config.cryptnetCacheTarget,
   cryptnetMetadataFiles: config.cryptnetMetadataFiles,
   setupApiFiles: config.setupApiFiles,
  policy: 'repository-only case writes; external disk writes and original inputs protected; exceptions never handled'});
'''


def _record_guard_event(state, payload):
    """Return a fatal reason for the host, or count an already denied graphics probe."""
    kind = payload["type"]
    path = payload.get("path")
    # QueryDosDevice identified both names as graphics devices. The driver asks to open
    # the existing non-directory object synchronously, with read/write and attribute access.
    # NtCreateFile has already returned STATUS_ACCESS_DENIED for this request.
    if (kind == "guard_violation" and payload.get("api") == "NtCreateFile"
            and path in (r"\??\AmdLog", r"\??\NvAdminDevice")
            and payload.get("reason") == "write rejected: unresolved"
            and payload.get("disposition") == 1 and payload.get("options") == "0x60"
            and payload.get("access") == "0xc0100080"):
        counts = state.setdefault("denied_graphics_probes", {})
        counts[path] = counts.get(path, 0) + 1
        return None
    state["guard_violations"].append(payload)
    return kind


def _collected_combat_closed(snapshot, *, death=None):
    if not isinstance(snapshot, dict):
        raise ValueError('Missing replay combat snapshot')
    counters = (snapshot.get('tama'), snapshot.get('script'))
    actors = (snapshot.get('player'), snapshot.get('target'))
    removed = (death is not None and snapshot.get('targetPresent') is False and 'target' in snapshot
               and snapshot['target'] is None and snapshot.get('targetKoObservation') == death)
    if removed:
        actors = actors[:1]
    if (any(type(value) is not int or value < 0 for value in counters)
            or any(not isinstance(actor, dict) or type(actor.get('active')) is not int
                   or type(actor.get('control')) is not int for actor in actors)):
        raise ValueError('Missing replay combat snapshot fields')
    return not removed and counters == (0, 0) and all(actor['active'] == -1 and actor['control'] == 0 for actor in actors)


def apply_background_batch_event(state, payload, plan):
    """Check delivery and lifecycle receipts for each planned replay round."""
    if not plan or plan.get('mode') != 'replay_batch':
        return
    planned_rounds = plan['rounds']
    collect_all = plan.get('collect_all') is True
    rounds = state.setdefault('background_rounds', [])
    evidence = state.setdefault('background_round_evidence', {})
    kind = payload.get('type')
    if collect_all and kind == 'exception' and payload.get('exceptionType') == 'access-violation':
        raise ValueError('Replay collection stopped on access-violation')
    if kind == 'gameplay_observer_error':
        raise ValueError('Replay batch has an observer gap: ' + str(payload.get('error')))
    if kind == 'background_complete':
        if (not rounds or len(rounds) != len(planned_rounds) or payload.get('rounds') != rounds
                or state.get('background_batch_error') or not all(item.get('lifecycleExited') is True for item in rounds)):
            raise ValueError('Replay batch cannot complete before all planned rounds exit')
        all_closed = all(item.get('naturallyClosed') is True for item in rounds)
        if collect_all:
            state['all_rounds_naturally_closed'] = all_closed
        elif not all_closed:
            raise ValueError('Replay batch cannot complete before all planned rounds close')
        state['background_complete'] = True
        return
    number = payload.get('roundId')
    if number is None:
        return
    if type(number) is not int or not 1 <= number <= len(planned_rounds):
        raise ValueError('Unexpected replay round identity')
    item = planned_rounds[number - 1]
    key = str(number)
    identity = {'roundId': number, 'replaySlot': item['replay_slot'],
                'replaySha256': item['replay_sha256'], 'inputSha256': item['input_sha256'],
                'seedSha256': item['seed_sha256']}
    if kind == 'replay_round_armed':
        epoch = payload.get('epoch', {})
        if (number != len(rounds) + 1 or key in evidence
                or any(payload.get(name) != value for name, value in identity.items())
                or epoch.get('startCounter') != 0 or epoch.get('player') in (None, '0x0')
                or epoch.get('consumer') in (None, '0x0')):
            raise ValueError('Replay arm receipt does not match the next planned round')
        evidence[key] = {'armed': payload, 'events': 0, 'sealed': None}
    elif 'roundEventSeq' in payload:
        current = evidence.get(key)
        if (current is None or current['sealed'] is not None
                or type(payload['roundEventSeq']) is not int or payload['roundEventSeq'] != current['events'] + 1):
            raise ValueError('Replay round events are missing, duplicated, stale or out of order')
        current['events'] += 1
        if (collect_all and item.get('player_meka') in (121, 122) and item.get('enemy_cpu') == 0
                and kind in ('combat_damage', 'combat_reaction_applied') and payload.get('role') == 'enemy'
                and payload.get('meka') == item['enemy_meka'] and type(payload.get('hp')) is int
                and payload.get('actor') not in (None, '0x0') and payload.get('tick') == payload.get('replayReadTick')
                and payload.get('lastReplayConsumer') == current['armed']['epoch']['consumer']
                and type(payload.get('lastReplayFrame')) is int and 0 <= payload['lastReplayFrame'] < item['frames']):
            if payload['hp'] > 0:
                current.pop('knockout', None)
            elif (kind == 'combat_damage' and payload.get('damage', 0) > 0
                  and payload.get('hpAfter') == payload['hp']):
                current.setdefault('knockout', dict(actor=payload['actor'], meka=payload['meka'],
                                   frame=payload['lastReplayFrame'], hp=payload['hp'], seq=payload['roundEventSeq']))
    elif kind == 'replay_round_sealed':
        current = evidence.get(key)
        terminal = payload.get('terminal', {})
        epoch = payload.get('epoch', {})
        if (current is None or current['sealed'] is not None or payload.get('valid') is not True
                or any(payload.get(name) != value for name, value in identity.items())
                or epoch != current['armed']['epoch'] or payload.get('eventCount') != current['events']
                or payload.get('inputFrames') != item['frames'] or terminal.get('counter') != item['frames']
                or terminal.get('active') != 0 or terminal.get('player') != epoch.get('player')
                or terminal.get('consumer') != epoch.get('consumer')
                or abs((terminal.get('tick', -10000) - terminal.get('counter', 0))
                       - (epoch.get('startTick', 0) - epoch.get('startCounter', 0))) > 1):
            raise ValueError('Replay seal receipt does not match the delivered epoch')
        current['sealed'] = {name: value for name, value in payload.items() if name != 'type'}
    elif collect_all and kind == 'background_round_natural_end':
        current = evidence.get(key)
        natural_end = payload.get('naturalEnd')
        if (current is None or current['sealed'] is None or 'naturalEnd' in current
                or number != len(rounds) + 1 or payload.get('replaySlot') != item['replay_slot']
                or payload.get('observer') != current['sealed'] or payload.get('lifecycleExited') is not False
                or not isinstance(natural_end, dict) or payload.get('naturallyClosed') is not
                _collected_combat_closed(natural_end, death=current.get('knockout'))):
            raise ValueError('Natural end does not match the sealed replay round')
        current['naturalEnd'] = natural_end
    elif kind == 'background_round_complete':
        current = evidence.get(key)
        end = payload.get('naturalEnd', {})
        closed = (end.get('tama') == 0 and end.get('script') == 0
                  and all(isinstance(end.get(role), dict) and end[role].get('active') == -1 and end[role].get('control') == 0
                          for role in ('player', 'target')))
        if (number != len(rounds) + 1 or current is None or current['sealed'] is None
                or payload.get('replaySlot') != item['replay_slot']
                or payload.get('observer') != current['sealed'] or payload.get('lifecycleExited') is not True
                or payload.get('naturallyClosed') is not closed):
            raise ValueError('Replay round completion does not preserve its sealed natural end')
        if collect_all:
            exit_state = payload.get('exitState')
            if (current.get('naturalEnd') != end or not _collected_combat_closed(exit_state)
                    or exit_state.get('flagsExited') is not True or exit_state.get('trainingReady') is not True):
                raise ValueError('Replay exit cleanup or pre-exit natural-end evidence is missing or changed')
        rounds.append({name: value for name, value in payload.items() if name != 'type'})


def launch_case(case_dir, *, timeout=0, ready_timeout=30, runtime_root=RUNTIME_ROOT,
                observe_gameplay=False, observe_combat=False, background_plan=None, game_batch=None):
    if observe_combat and not observe_gameplay:
        raise ValueError("Combat observation requires gameplay observation")
    case = check_no_links(case_dir)
    if case != case_path(runtime_root, case.name):
        raise ValueError("Launch case is outside the managed runtime root")
    if game_batch is not None:
        game_batch.require_pending(case)
    manifest = json.loads((case / "manifest.json").read_text(encoding="utf-8"))
    inputs = [manifest["base_dir"], manifest["original_save"], *manifest["source_files"],
              *([manifest["seed_source"]] if manifest.get("seed_source") is not None else [])]
    with artifact_use_leases(inputs):
        verified = verify_prepared(case, runtime_root)
        with case_temp_environment(case):
            return _launch_case(case, timeout=timeout, ready_timeout=ready_timeout,
                                runtime_root=runtime_root, prepared_manifest=verified,
                                observe_gameplay=observe_gameplay, observe_combat=observe_combat,
                                **({'game_batch': game_batch} if game_batch is not None else {}),
                                **({'background_plan': background_plan} if background_plan is not None else {}))


def _launch_case(case_dir, *, timeout=0, ready_timeout=30, runtime_root=RUNTIME_ROOT,
                 prepared_manifest, observe_gameplay=False, observe_combat=False, background_plan=None, game_batch=None):
    if observe_combat and not observe_gameplay:
        raise ValueError("Combat observation requires gameplay observation")
    if os.name != "nt":
        raise RuntimeError("Launching is supported only on Windows")
    case = check_no_links(case_dir)
    manifest = prepared_manifest
    # Opt-in observation validates/generates both scripts before creating a process.
    # The default isolation-only mode keeps its established lifecycle unchanged.
    script_source = None
    if observe_gameplay:
        from bhe_runtime_observer import observer_script
        observer_options = {"observe_combat": observe_combat}
        if background_plan is not None and background_plan.get("mode") == "replay_batch":
            observer_options["replay_batch"] = True
        if background_plan is not None and background_plan.get("mode") == "menu_preview":
            observer_options["menu_actor"] = (tuple(m['player_meka'] for m in background_plan['menus'])
                                              if 'menus' in background_plan else background_plan['player_meka'])
        script_source = (observer_script(case / "game" / manifest["exe_name"], **observer_options) + "\n" +
                         isolation_script(case, manifest))
    preview_evidence = None
    templates_mode = background_plan is not None and background_plan.get('mode') == 'create_templates'
    if background_plan is not None:
        preview_mode = background_plan.get('mode') == 'menu_preview'
        # Stage verification installs dedicated CCpu/CMeka observers instead of replay hooks.
        stage_mode = background_plan.get('mode') == 'hell_stages'
        if not observe_gameplay or (not preview_mode and not stage_mode and not observe_combat):
            raise ValueError('Background replay requires gameplay and combat observation')
        from bhe_background_test.controller import script_for_case
        replay = None
        if not preview_mode and not templates_mode and not stage_mode:
            replay_slot = (background_plan['rounds'][0]['replay_slot']
                           if background_plan.get('mode') == 'replay_batch' else background_plan['replay_slot'])
            replay_prefix = 'HellReplay' if background_plan.get('mode') == 'hell_friendlies' else 'Replay'
            replay = case / 'docs' / SAVE_SUFFIX / ('%s%03d.dat' % (replay_prefix, replay_slot))
        extension = script_for_case(case / 'game' / manifest['exe_name'], replay, background_plan)
        script_source += '\n' + extension
        if preview_mode:
            if 'menus' in background_plan:
                from bhe_background_test.preview_series import SeriesEvidence
                preview_evidence = SeriesEvidence(background_plan)
            else:
                from bhe_background_test.preview import PreviewEvidence
                preview_evidence = PreviewEvidence(background_plan)
    import frida
    driver_mode = manifest["driver_state"].get("mode", "private")
    stop_file = case / "STOP"
    if stop_file.exists():
        raise ValueError("STOP already exists; prepare a fresh case")
    if game_batch is None:
        lock = case / "launch.lock"
        with lock.open("x", encoding="utf-8", newline="\r\n") as stream:
            json.dump({"launcher_pid": os.getpid(), "created_at": utc_now()}, stream)
            stream.write("\n")
    else:
        game_batch.require_pending(case)
    state = {"status": "launching", "started_at": utc_now(), "case": str(case),
             "fresh_save": manifest.get("fresh_save", False), "seed_mode": manifest.get("seed_mode", "original"),
             "driver_state_mode": driver_mode,
             "seed_source": manifest.get("seed_source", manifest["original_save"]),
             "app_manifest_source": manifest.get("app_manifest_source"),
             "launcher_pid": os.getpid(), "manifest_sha256": file_record(case / "manifest.json")["sha256"],
             "game_files": manifest["game_files"], "original_save": manifest["original_save"],
             "process": None, "hook_ready": False, "redirect_count": 0, "exception_count": 0,
             "save_path_redirect_count": 0, "save_path_redirect_success_count": 0,
             "driver_state_redirect_count": 0, "driver_state_redirect_success_count": 0,
             "external_write_count": 0,
             "guard_violations": [], "stop_reason": None, "exit_code": None,
             "closed_handles": [], "frida_detached": False, "runtime_acceptance": "not_evaluated"}
    if background_plan is not None:
        state['background_ready'] = False
        state['background_plan'] = background_plan
        state['background_controller_sha256'] = hashlib.sha256(extension.encode('utf-8')).hexdigest()
    if templates_mode:
        state['template_readbacks'] = []
    # Only managed, muted test sessions receive a process cap. Manual play is
    # never put in the job. Guard stage, survival and training launches too.
    budget = PreviewBudget() if background_plan is not None else None
    if preview_evidence is not None:
        state['menu_previews'] = preview_evidence.results
    events = queue.Queue()
    cancel = threading.Event()
    attachment = {}
    child = None
    worker = None
    failure = None
    write_json(case / "state.json", state)
    log = (case / "events.jsonl").open("x", encoding="utf-8", newline="\r\n", buffering=1)

    def record(event):
        event = {"at": utc_now(), **event}
        log.write(json.dumps(event, ensure_ascii=False, default=str) + "\n")
        return event

    def on_message(message, data):
        events.put({"event": "frida_message", "message": message})

    def install():
        session = None
        try:
            if cancel.is_set():
                return
            child.require_identity()
            session = frida.attach(child.pid)
            attachment["session"] = session
            session.on("detached", lambda reason, crash: events.put(
                {"event": "frida_detached", "reason": reason, "crash": str(crash) if crash else None}))
            if cancel.is_set():
                return
            script = session.create_script(script_source if script_source is not None else
                                           isolation_script(case, manifest), name="bhe-save-isolation")
            attachment["script"] = script
            script.on("message", on_message)
            script.load()
            events.put({"event": "hooks_loaded"})
        except BaseException as exc:
            events.put({"event": "isolation_install_failed", "error": repr(exc)})

    def consume(*, draining=False):
        nonlocal failure
        # A burst of observations must not starve STOP, the desktop monitor or the
        # host deadline. Once the process is gone, retain all remaining evidence.
        watching = budget is not None and not draining
        count = 0
        while True:
            if watching and count % 64 == 0:
                budget.check()
                if stop_file.exists():
                    raise InterruptedError("STOP requested")
            try:
                event = events.get_nowait()
                count += 1
            except queue.Empty:
                break
            record(event)
            message = event.get("message", {})
            payload = message.get("payload", {}) if message.get("type") == "send" else {}
            kind = payload.get("type")
            if templates_mode and kind == 'background_template_exited':
                from bhe_background_test.controller import accept_template_output
                ack = {'index': payload.get('index'), 'replaySlot': payload.get('replaySlot'), 'ok': True}
                try:
                    accept_template_output(case / 'docs' / SAVE_SUFFIX, background_plan, state['template_readbacks'], payload)
                except (KeyError, TypeError, OSError, ValueError) as error:
                    state['template_error'] = str(error)
                    ack.update(ok=False, error=str(error))
                attachment['script'].post({'type': 'template-readback', 'payload': ack})
            if templates_mode and kind == 'background_complete' and (
                    state.get('template_error') or len(state['template_readbacks']) != len(background_plan['templates'])):
                failure = 'Incomplete normal UI template readbacks'
                continue
            if watching:
                budget.observe(payload)
            if preview_evidence is not None:
                ack = preview_evidence.consume(payload)
                if ack is not None and not draining:
                    attachment['script'].post({'type': 'preview-result', 'payload': ack})
            if background_plan is not None and background_plan.get('mode') == 'replay_batch':
                try:
                    apply_background_batch_event(state, payload, background_plan)
                except (KeyError, TypeError, ValueError) as error:
                    failure = 'background_batch_evidence_failed: ' + str(error)
                    state['background_batch_error'] = str(error)
                    if kind != 'exception':
                        continue  # Exception counters and the original AV are recorded below.
            if kind == "hook_ready":
                state["hook_ready"] = True
                state["hooks"] = payload
            elif kind == 'background_ready':
                state['background_ready'] = True
                state['background'] = payload
            elif kind in ('background_status', 'background_complete'):
                state['background'] = payload
                if kind == 'background_complete':
                    state['background_complete'] = True
            elif kind == 'background_error':
                state['background_error'] = payload
                failure = 'background_controller_failed'
            elif kind == "documents_redirected":
                state["redirect_count"] += 1
            elif kind == "save_path_redirected":
                state["save_path_redirect_count"] += 1
                if payload.get("succeeded"):
                    state["save_path_redirect_success_count"] += 1
            elif kind == "driver_state_redirected":
                state["driver_state_redirect_count"] += 1
                if payload.get("succeeded"):
                    state["driver_state_redirect_success_count"] += 1
            elif kind == "external_write":
                state["external_write_count"] += 1
            elif kind == "exception":
                state["exception_count"] += 1
                state["last_exception"] = payload
            elif kind in ("guard_violation", "isolation_error"):
                failure = _record_guard_event(state, payload) or failure
            if message.get("type") == "error" or event["event"] == "isolation_install_failed":
                failure = "isolation_install_failed"
            if event["event"] == "frida_detached":
                state["frida_detached"] = True
                state["detach_reason"] = event.get("reason")
                if (event.get("reason") != "process-terminated" and child and child.process_handle
                        and child.poll() is None):
                    failure = "frida_detached_while_process_alive"

    try:
        if game_batch is not None:
            game_batch.begin_launch(case)
        if budget is not None and os.environ.get("NEXAS_TEST_GPU_IDLE") == "1":
            def gpu_status(sample):
                state["gpu_admission"] = sample
                record({"event": "prelaunch_gpu_sample", **sample})
                write_json(case / "state.json", state)
            wait_for_gpu(stop_file, gpu_status)
        # Recheck immediately before creating a process; no shared source is copied at launch.
        require_unchanged(manifest["original_save"], manifest["original_save_files"], "Original save")
        state["original_setupapi_cache_before"] = setupapi_source_records()
        state["original_driver_state_preparation_baseline"] = manifest["driver_state"]["files"]
        state["original_driver_state_before"] = tree_manifest(manifest["driver_state"]["source"])
        state["original_driver_state_prelaunch_check"] = manifest_difference(
            state["original_driver_state_before"], state["original_driver_state_preparation_baseline"])
        state["original_driver_state_prelaunch_check"]["attribution"] = "not_determined_external_writers_possible"
        record({"event": "original_driver_state_prelaunch_audit",
                "difference": state["original_driver_state_prelaunch_check"]})
        write_json(case / "state.json", state)
        if budget is not None:
            budget.allow_load_gap = preview_evidence is None
            budget.preflight()
            state["resource_budget"] = budget.snapshot()
            if stop_file.exists():
                raise InterruptedError("STOP requested before process creation")
        child = OwnedProcess(case / "game" / manifest["exe_name"], case / "game")
        state["process"] = child.identity
        state["status"] = "suspended_installing_hooks"
        record({"event": "created_suspended", "process": child.identity})
        if budget is not None:
            budget.limit(child.process_handle)
            budget.check()
            state["resource_budget"] = budget.snapshot()
            record({"event": "preview_limits_verified", "limits": state["resource_budget"]})
        write_json(case / "state.json", state)
        worker = threading.Thread(target=install, name="frida-isolation-installer", daemon=True)
        worker.start()
        deadline = time.monotonic() + ready_timeout
        while not state["hook_ready"] or (background_plan is not None and not state['background_ready']):
            consume()
            if failure or child.poll() is not None:
                raise RuntimeError(failure or "Process exited before isolation was ready")
            if time.monotonic() >= deadline:
                raise TimeoutError("Isolation hook_ready deadline exceeded; primary thread was not resumed")
            if stop_file.exists():
                raise InterruptedError("STOP requested before resume")
            time.sleep(0.1)
        consume()
        if failure:
            raise RuntimeError(failure)
        if budget is not None:
            budget.arm()
        child.resume()
        state.update(status="running", resumed_at=utc_now())
        record({"event": "resumed", "process": child.identity})
        write_json(case / "state.json", state)
        print(json.dumps({"status": "running", "pid": child.pid, "state": str(case / "state.json")}), flush=True)
        start = last_status = time.monotonic()
        while child.poll() is None:
            consume()
            if failure:
                raise RuntimeError(failure)
            elapsed = time.monotonic() - start
            if stop_file.exists():
                state["stop_reason"] = "STOP_file"
                break
            if preview_evidence is not None:
                preview_evidence.check_deadline(time.monotonic())
            if timeout > 0 and elapsed >= timeout:
                state["stop_reason"] = "timeout"
                break
            if time.monotonic() - last_status >= 1:
                state["runtime_seconds"] = round(elapsed, 3)
                if budget is not None:
                    state["resource_budget"] = budget.snapshot()
                write_json(case / "state.json", _running_snapshot(state))
                last_status = time.monotonic()
            time.sleep(0.1)
        consume()
    except KeyboardInterrupt:
        state["stop_reason"] = "keyboard_interrupt"
    except InterruptedError:
        state["stop_reason"] = "STOP_file"
    except BaseException as exc:
        if isinstance(exc, OwnedProcessIdentityError):
            child = exc.process
            state["process"] = {"pid": child.pid, "thread_id": child.tid,
                                "image": str(child.executable), "identity_verified": False}
        failure = failure or repr(exc)
        try:
            record({"event": "launcher_error", "error": repr(exc)})
        except BaseException as log_exc:
            state["cleanup_log_error"] = repr(log_exc)
    finally:
        cancel.set()

        def cleanup_record(event):
            # Logging is best effort; it must never skip termination or release a guard.
            try:
                record(event)
            except BaseException as exc:
                state["cleanup_log_error"] = repr(exc)

        retained_state_written = False

        def publish_retained_state():
            nonlocal retained_state_written
            if retained_state_written:
                return
            if budget is not None:
                state["resource_budget"] = budget.snapshot()
            state.update(status="failed", failure=failure, cleanup_pending=True,
                         retained_handles={"process": child.process_handle, "thread": child.thread_handle},
                         guard_session_retained=attachment.get("session") is not None)
            try:
                write_json(case / "state.json", state)
                retained_state_written = True
            except BaseException as exc:
                state["cleanup_state_error"] = repr(exc)

        # Keep the guard installed until the owned process is confirmed dead.
        if child is not None:
            if (background_plan is not None and child.resumed and state.get('background_error')
                    and child.poll() is None):
                # The controller posted the native quit message. Keep isolation while
                # allowing the game's normal shutdown/Config save to finish first.
                grace_deadline = time.monotonic() + 5
                while child.poll() is None and time.monotonic() < grace_deadline:
                    time.sleep(.05)
            stop_requested = False
            wait_seconds = 1
            while state["exit_code"] is None:
                try:
                    if child.poll() is None and not stop_requested:
                        # One shutdown request per case, even if Windows reports access denied.
                        # Keep the guard and original handles until the process is signalled.
                        stop_requested = True
                        cleanup_record({"event": "terminating_owned_process", "process": state["process"],
                                        "reason": failure or state["stop_reason"] or "launcher_cleanup"})
                        child.terminate()
                    state["exit_code"] = child.poll()
                    if state["exit_code"] is None:
                        raise RuntimeError("Owned process exit is still unconfirmed")
                except BaseException as exc:
                    failure = failure or repr(exc)
                    state.setdefault("cleanup_error", repr(exc))
                    publish_retained_state()
                    # No more process operations besides checking the original handle. The
                    # launcher must not progress to another actor or recycle the game folder.
                    try:
                        time.sleep(wait_seconds)
                        wait_seconds = min(30, wait_seconds * 2)
                    except BaseException as wait_exc:
                        state["cleanup_wait_error"] = repr(wait_exc)
            if worker:
                # A late attach/load still belongs to this owner. Wait for it
                # before the single detach and before releasing the PID's handle.
                while worker.is_alive():
                    try:
                        worker.join(timeout=0.25)
                    except BaseException as exc:
                        failure = failure or repr(exc)
                        state["cleanup_error"] = repr(exc)
                    if worker.is_alive():
                        publish_retained_state()
                state["installer_thread_alive"] = worker.is_alive()
            state["cleanup_pending"] = False
            if state["exit_code"] is not None:
                session = attachment.get("session")
                if session:
                    try:
                        session.detach()
                        state["frida_detached"] = True
                    except Exception as exc:
                        state["detach_note"] = repr(exc)
                try:
                    child.close()
                except Exception as exc:
                    failure = failure or repr(exc)
                    state["handle_close_error"] = repr(exc)
                state["closed_handles"] = child.closed
            try:
                consume(draining=True)
            except BaseException as exc:
                failure = failure or repr(exc)
                state["cleanup_log_error"] = repr(exc)
        if budget is not None:
            # Release the anonymous job only after the owned process has exited.
            budget.close()
            state["resource_budget"] = budget.snapshot()
            if state["resource_budget"]["desktopAlarm"]:
                failure = failure or state["resource_budget"]["desktopAlarm"]
            record_limits = {"event": "preview_limits_final", "limits": state["resource_budget"]}
            cleanup_record(record_limits)
            if child is not None and child.resumed and state["exit_code"] is not None:
                # The game no longer owns any handles. Throttled input checks can still
                # take minutes, and should not look like a frozen game to status readers.
                state.update(status="checking_inputs", failure=failure, process_exited_at=utc_now())
                try:
                    write_json(case / "state.json", state)
                except OSError as exc:
                    state["cleanup_state_error"] = repr(exc)
        try:
            state["original_save_check"] = compare_manifest(manifest["original_save"], manifest["original_save_files"])
            if not state["original_save_check"]["unchanged"]:
                failure = "original_save_changed"
        except BaseException as exc:
            failure = failure or repr(exc)
        try:
            state["original_setupapi_cache_after"] = setupapi_source_records()
            before = state.get("original_setupapi_cache_before")
            state["original_setupapi_cache_runtime_check"] = (
                manifest_difference(state["original_setupapi_cache_after"], before) if before is not None else
                {"unchanged": None, "error": "No prelaunch PNF snapshot; process may not have started"})
            state["original_setupapi_cache_runtime_check"]["attribution"] = "not_determined_external_writers_possible"
        except Exception as exc:
            state["original_setupapi_cache_runtime_check"] = {"unchanged": None, "error": repr(exc),
                "attribution": "not_determined_external_writers_possible"}
        try:
            driver = manifest["driver_state"]
            try:
                state["original_driver_state_after"] = tree_manifest(driver["source"])
                state["original_driver_state_check"] = manifest_difference(
                    state["original_driver_state_after"], driver["files"])
                state["original_driver_state_check"]["attribution"] = "not_determined_external_writers_possible"
                if "original_driver_state_before" in state:
                    state["original_driver_state_runtime_check"] = manifest_difference(
                        state["original_driver_state_after"], state["original_driver_state_before"])
                    state["original_driver_state_runtime_check"]["attribution"] = "not_determined_external_writers_possible"
                else:
                    state["original_driver_state_runtime_check"] = {"unchanged": None,
                        "error": "run-before snapshot unavailable; process creation may not have started",
                        "attribution": "not_determined_external_writers_possible"}
            except Exception as exc:
                state["original_driver_state_check"] = {"unchanged": None, "error": repr(exc),
                    "attribution": "not_determined_external_writers_possible"}
                state["original_driver_state_runtime_check"] = {"unchanged": None, "error": repr(exc),
                    "attribution": "not_determined_external_writers_possible"}
            if driver_mode == "private":
                try:
                    state["driver_state_copy_after"] = tree_manifest(case / NVIDIA_DRS_COPY)
                except Exception as exc:
                    state["driver_state_copy_after"] = {"error": repr(exc)}
            state["game_files_after"] = tree_manifest(case / "game")
            payload_names = manifest["game_files"].keys() | state["game_files_after"].keys()
            changed_payload = sorted(name for name in payload_names
                                     if name.lower().endswith((".exe", ".pac", ".manifest")) and
                                     state["game_files_after"].get(name) != manifest["game_files"].get(name))
            if changed_payload:
                failure = "runtime_payload_changed"
                state["changed_payload"] = changed_payload
        except BaseException as exc:
            failure = failure or repr(exc)
        try:
            state["original_base_check"] = compare_manifest(manifest["base_dir"], manifest["base_files"])
            state["source_files_check"] = {path: file_record(path) == expected
                                           for path, expected in manifest["source_files"].items()}
            if not state["original_base_check"]["unchanged"] or not all(state["source_files_check"].values()):
                failure = failure or "original_inputs_changed"
        except BaseException as exc:
            failure = failure or repr(exc)
            state["source_files_check_error"] = repr(exc)
        state["owned_process_exit_confirmed"] = child is None or state["exit_code"] is not None
        session = attachment.get("session")
        state["guard_cleanup_complete"] = ((worker is None or not worker.is_alive())
                                             and (session is None or state.get("frida_detached") is True))
        state["cleanup_pending"] = not (state["owned_process_exit_confirmed"]
                                        and state["guard_cleanup_complete"])
        state["guard_session_retained"] = not state["guard_cleanup_complete"]
        if not failure and not state["stop_reason"]:
            if not state["hook_ready"] or (state["redirect_count"] == 0 and state["save_path_redirect_success_count"] == 0):
                failure = "documents_or_successful_save_io_redirection_was_not_observed"
            elif state["exit_code"] != 0:
                failure = f"abnormal_exit_{state['exit_code']}"
        state.update(status="failed" if failure else ("stopped" if state["stop_reason"] else "exited"),
                     failure=failure, finished_at=utc_now())
        if preview_evidence is not None:
            preview_evidence.interrupt(failure or state['stop_reason'] or 'Game exited before item completion')
            state['preview_menu_exited'] = preview_evidence.menu_exited
        try:
            reusable = game_batch is not None and state["status"] == "exited" and all(
                row.get("status") in ("passed", "lingering") for row in state.get("menu_previews", []))
            if reusable:
                try:
                    game_batch.park(case, manifest, state)
                except ValueError as exc:
                    reusable = False
                    failure = "batch_rejected: " + str(exc)
            if not reusable and (game_batch is None or game_batch.pending is None):
                state["input_copy_cleanup"] = remove_verified_input_copies(case, manifest, state, runtime_root)
                if state["input_copy_cleanup"]["errors"]:
                    failure = failure or "input_copy_cleanup_failed"
        except BaseException as exc:
            state["input_copy_cleanup_error"] = repr(exc)
            failure = failure or repr(exc)
        if failure:
            state.update(status="failed", failure=failure)
        cleanup_record({"event": "finished", "status": state["status"], "failure": failure})
        write_json(case / "state.json", state)
        log.close()
    print(json.dumps({"status": state["status"], "failure": failure, "state": str(case / "state.json")}), flush=True)
    return 1 if failure else (2 if state["stop_reason"] else 0)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    prepare = sub.add_parser("prepare", help="Copy explicit inputs into a new, never-reused case")
    prepare.add_argument("--case", required=True)
    prepare.add_argument("--base", type=Path, required=True)
    prepare.add_argument("--exe", type=Path, required=True)
    mode = prepare.add_mutually_exclusive_group(required=True)
    mode.add_argument("--pac", type=Path, action="append")
    mode.add_argument("--vanilla", action="store_true", help="Use the explicit base/EXE without additional PACs")
    prepare.add_argument("--save-dir", type=Path, required=True)
    seed_mode = prepare.add_mutually_exclusive_group()
    seed_mode.add_argument("--fresh-save", action="store_true", help="Create only an empty private Save; preserve the real --save-dir")
    seed_mode.add_argument("--save-seed-dir", type=Path, help="Copy this independent seed while preserving the real --save-dir")
    prepare.add_argument("--app-manifest", type=Path, help="Copy the explicitly supplied application manifest into this case")
    prepare.add_argument("--native-driver-state", action="store_true",
                         help="Unsupported: repository-only output policy requires private driver state")
    launch = sub.add_parser("launch", help="Start one prepared case with isolation installed before resume")
    launch.add_argument("--case", required=True)
    launch.add_argument("--timeout", type=float, default=0, help="Seconds; 0 waits for exit, Ctrl+C or case/STOP")
    launch.add_argument("--ready-timeout", type=float, default=30)
    launch.add_argument("--observe-gameplay", action="store_true",
                        help="Passively observe native requests/START/READY for the exact known EXE")
    launch.add_argument("--observe-combat", action="store_true",
                        help="Add passive combat/input observations; requires --observe-gameplay")
    args = parser.parse_args(argv)
    try:
        if args.command == "prepare":
            result = prepare_case(base_dir=args.base, exe_path=args.exe, pac_paths=args.pac or [],
                                  save_dir=args.save_dir, case_name=args.case, vanilla=args.vanilla,
                                  fresh_save=args.fresh_save, save_seed_dir=args.save_seed_dir,
                                  app_manifest_path=args.app_manifest, native_driver_state=args.native_driver_state)
            print(json.dumps({"status": "prepared", "case": str(result)}))
            return 0
        if args.timeout < 0 or args.ready_timeout <= 0 or args.ready_timeout > 60:
            raise ValueError("timeout must be >= 0; ready-timeout must be in (0, 60]")
        if args.observe_combat and not args.observe_gameplay:
            raise ValueError("Combat observation requires gameplay observation")
        return launch_case(case_path(RUNTIME_ROOT, args.case), timeout=args.timeout,
                           ready_timeout=args.ready_timeout, observe_gameplay=args.observe_gameplay,
                           observe_combat=args.observe_combat)
    except Exception as exc:
        print(json.dumps({"status": "refused", "error": repr(exc)}), file=sys.stderr)
        return 1


def run_cli(entry):
    """Release the CLI's device manager while it can still reclaim its helper files."""
    try:
        return entry()
    finally:
        frida = sys.modules.get("frida")
        if frida is not None:
            frida.shutdown()


if __name__ == "__main__":
    raise SystemExit(run_cli(main))
