"""Owned, windowless native-callback GC control. No game or external output."""
import sys
sys.dont_write_bytecode = True
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import datetime
import json
import os
import queue
import subprocess
import tempfile
import threading
from bhe_runtime_session import PROJECT_ROOT, check_no_links

CHILD = r"""
import ctypes, sys
ctypes.WinDLL('kernel32').SetErrorMode(0x8003)
print('ready', flush=True)
for line in sys.stdin:
    try:
        call = ctypes.WINFUNCTYPE(ctypes.c_uint32)(int(line.strip(), 0))
        print('result:' + str(call()), flush=True)
    except BaseException as error:
        print('error:' + repr(error), flush=True)
"""

SCRIPT = r"""
(function(){
'use strict';
if(Process.arch!=='x64')throw new Error('This bounded GC probe uses the existing x64 Python host');
const mode=PROBE_MODE,pages=[];
let calls=0,collected=false;
const callback=new NativeCallback(function(){calls++;send({type:'callback',mode,calls});},'void',[],'win64');
const localKeepalive=[callback];
const weakId=Script.bindWeak(callback,function(){collected=true;send({type:'callback_collected',mode});});
// Both controls first prove the thunk with a live callback. After release the
// local-only control has exactly the IIFE-local array used by the failed code.
globalThis.__nexasProbeTemporary=callback;
if(mode==='global-root') globalThis.__nexasProbeCallbacks=localKeepalive;
function code(bytes){const p=Memory.alloc(Process.pageSize);p.writeByteArray(bytes);
 Memory.protect(p,Process.pageSize,'r-x');pages.push(p);return p;}
const original=code([0xB8,123,0,0,0,0xC3]);
const page=Memory.alloc(Process.pageSize);pages.push(page);Memory.protect(page,Process.pageSize,'rwx');
const w=new X86Writer(page,{pc:page});
 w.putSubRegImm('rsp',40);w.putCallAddress(original);w.putAddRegImm('rsp',40);
 const regs=['rax','rcx','rdx','r8','r9','r10','r11'];
 w.putPushfx();for(const r of regs)w.putPushReg(r);w.putSubRegImm('rsp',40);
 w.putCallAddress(callback);w.putAddRegImm('rsp',40);
 for(const r of [...regs].reverse())w.putPopReg(r);w.putPopfx();w.putRet();
w.flush();Memory.protect(page,Process.pageSize,'r-x');
const address=page.toString();
rpc.exports={
 address(){return address;},
 collect(){delete globalThis.__nexasProbeTemporary;gc();
   const churn=[];for(let i=0;i<4096;i++)churn.push(new Map([['value',i]]));
   gc();return {runtime:Script.runtime,arch:Process.arch,pages:pages.length,calls,collected,weakId};},
 stats(){return {runtime:Script.runtime,arch:Process.arch,pages:pages.length,calls,collected,weakId};}
};
send({type:'ready',mode,runtime:Script.runtime,arch:Process.arch,address});
})();
"""


def run_control(mode):
    import frida
    child = session = script = None
    messages = []
    output = queue.Queue()
    result = {'mode': mode}
    try:
        child = subprocess.Popen([sys.executable, '-B', '-c', CHILD], stdin=subprocess.PIPE,
                                 stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                                 env=dict(os.environ, PYTHONDONTWRITEBYTECODE='1'),
                                 creationflags=subprocess.CREATE_NO_WINDOW)
        def receive():
            for line in child.stdout:
                output.put(line.rstrip())
        threading.Thread(target=receive, daemon=True).start()
        if output.get(timeout=10) != 'ready':
            raise RuntimeError('Owned probe child did not initialize')
        session = frida.attach(child.pid)
        script = session.create_script(SCRIPT.replace('PROBE_MODE', json.dumps(mode)), name='callback-lifetime-probe')
        script.on('message', lambda message, data: messages.append(message))
        script.load()
        address = script.exports_sync.address()
        child.stdin.write(address + '\n'); child.stdin.flush()
        result['before_gc_result'] = output.get(timeout=10)
        result['before_gc'] = script.exports_sync.stats()
        result['after_collect'] = script.exports_sync.collect()
        for _ in range(8):
            result['after_gc'] = script.exports_sync.stats()
            if mode != 'local-array' or result['after_gc']['collected']:
                break
        if mode == 'global-root' and not result['after_gc']['collected']:
            child.stdin.write(address + '\n'); child.stdin.flush()
            result['after_gc_result'] = output.get(timeout=10)
            result['after_gc'] = script.exports_sync.stats()
        else:
            result['after_gc_native_call_skipped'] = True
    except BaseException as error:
        result['probe_error'] = repr(error)
    finally:
        if child is not None:
            if child.stdin:
                try: child.stdin.close()
                except OSError: pass
            try: child.wait(timeout=5)
            except subprocess.TimeoutExpired:
                child.terminate(); child.wait(timeout=5)
            result['child_exit_code'] = child.returncode
            result['owned_process_exit_confirmed'] = child.poll() is not None
        if session is not None:
            try: session.detach()
            except Exception as error: result['detach_note'] = str(error)
        result['messages'] = messages
    return result


def main():
    root = check_no_links(PROJECT_ROOT / 'target/bhe-background-tests')
    root.mkdir(parents=True, exist_ok=True)
    temporary_root = check_no_links(PROJECT_ROOT / 'target/bhe-tmp')
    temporary_root.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='callback-lifetime-', dir=temporary_root) as temporary:
        previous = {key: os.environ.get(key) for key in ('TEMP', 'TMP', 'TMPDIR', 'PYTHONDONTWRITEBYTECODE')}
        previous_temp = tempfile.tempdir
        try:
            for key in ('TEMP', 'TMP', 'TMPDIR'):
                os.environ[key] = temporary
            os.environ['PYTHONDONTWRITEBYTECODE'] = '1'
            tempfile.tempdir = temporary
            results = [run_control(mode) for mode in ('local-array', 'global-root')]
        finally:
            tempfile.tempdir = previous_temp
            for key, value in previous.items():
                if value is None: os.environ.pop(key, None)
                else: os.environ[key] = value
    local, rooted = results
    checks = {
        'local_callback_collected': local.get('after_gc', {}).get('collected') is True,
        'released_callback_not_called': local.get('after_gc_native_call_skipped') is True,
        'rooted_callback_survived_and_called': (rooted.get('after_gc', {}).get('collected') is False
            and rooted.get('after_gc', {}).get('calls') == 2 and rooted.get('after_gc_result') == 'result:123'),
        'native_before_gc_succeeded': all(item.get('before_gc_result') == 'result:123'
            and item.get('before_gc', {}).get('calls') == 1 for item in results),
        'all_children_exited': all(item.get('child_exit_code') == 0
            and item.get('owned_process_exit_confirmed') for item in results),
        'no_probe_or_frida_errors': all('probe_error' not in item and not any(
            message.get('type') == 'error' for message in item.get('messages', [])) for item in results),
    }
    report = {'scope': 'owned windowless host; no game; GC lifetime control is not x86 game integration',
              'checks': checks, 'controls': results}
    stamp = datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%S%f')
    path = root / ('callback-lifetime-' + stamp + '.json')
    with path.open('x', encoding='utf-8', newline='\r\n') as stream:
        json.dump(report, stream, ensure_ascii=False, indent=2);stream.write('\n')
    print(json.dumps({'report': str(path), 'checks': checks, 'controls': results}, ensure_ascii=False))
    return 0 if all(checks.values()) else 1


if __name__ == '__main__':
    raise SystemExit(main())
