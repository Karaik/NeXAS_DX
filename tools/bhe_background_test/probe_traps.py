"""Read-only native interception probe in an owned Python child, without a game/window."""
import sys
sys.dont_write_bytecode = True
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import json
import os
import subprocess
import tempfile
from bhe_runtime_session import PROJECT_ROOT


def main():
    root = PROJECT_ROOT / 'target/bhe-tmp'
    root.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=root) as temporary:
        before = {k: os.environ.get(k) for k in ('TEMP','TMP','TMPDIR')}
        old_temp = tempfile.tempdir
        child = session = None
        try:
            for k in before:
                os.environ[k] = temporary
            tempfile.tempdir = temporary
            import frida
            env = dict(os.environ, PYTHONDONTWRITEBYTECODE='1')
            source = 'import sys,ctypes\nk=ctypes.WinDLL("kernel32")\nprint("ready",flush=True)\nfor line in sys.stdin:\n k.Sleep(1)\n print("done",flush=True)\n'
            child = subprocess.Popen([sys.executable,'-B','-c',source],stdin=subprocess.PIPE,stdout=subprocess.PIPE,
                                     text=True,env=env,creationflags=subprocess.CREATE_NO_WINDOW)
            if child.stdout.readline().strip() != 'ready':
                raise RuntimeError('Probe child did not initialize')
            session = frida.attach(child.pid)
            messages = []
            code = r'''
const nt=Process.getModuleByName('ntdll.dll'), k=Process.getModuleByName('kernel32.dll');
let mode='outside',counts={};
for(const name of ['NtQueryAttributesFile','NtQueryFullAttributesFile','NtCreateFile','NtOpenFile','NtQueryInformationByName'])
  if(nt.findExportByName(name)) Interceptor.attach(nt.getExportByName(name),{onEnter(){counts[mode]=(counts[mode]||0)+1;}});
const path=Memory.allocUtf16String(PATH_VALUE);
const abi=Process.arch==='ia32'?'stdcall':'win64';
const types=['pointer','uint32','uint32','pointer','uint32','uint32','pointer'];
const defaultCall=new NativeFunction(k.getExportByName('CreateFileW'),'pointer',types,abi);
const allCall=new NativeFunction(k.getExportByName('CreateFileW'),'pointer',types,{abi,traps:'all'});
const close=new NativeFunction(k.getExportByName('CloseHandle'),'int',['pointer'],abi);
let once=false;
const pages=[];
const sleepListener=Interceptor.attach(k.getExportByName('Sleep'),{onEnter(){
 if(once)return;once=true;
 mode='default';const a=defaultCall(path,0x80000000,1,ptr(0),3,0,ptr(0));close(a);
 mode='all';const b=allCall(path,0x80000000,1,ptr(0),3,0,ptr(0));close(b);
 mode='outside';send({source:'nested',a,b,counts});
}});
rpc.exports={result(){return counts;},installNativeWrapper(){
 sleepListener.detach();Interceptor.flush();
 const slot=Memory.alloc(Process.pointerSize);slot.writePointer(ptr(0));pages.push(slot);
 const page=Memory.alloc(Process.pageSize);pages.push(page);Memory.protect(page,Process.pageSize,'rwx');
 const w=new X86Writer(page,{pc:page});
 if(Process.arch!=='x64')throw new Error('This probe thunk currently targets x64 Python');
 w.putSubRegImm('rsp',40);w.putMovRegAddress('rax',slot);w.putMovRegRegPtr('rax','rax');w.putCallReg('rax');w.putAddRegImm('rsp',40);
 const regs=['rax','rcx','rdx','r8','r9','r10','r11'];
 w.putPushfx();for(const r of regs)w.putPushReg(r);w.putSubRegImm('rsp',72);
 w.putMovRegAddress('rcx',path);w.putMovRegU64('rdx',0x80000000);w.putMovRegU64('r8',1);w.putMovRegU64('r9',0);
 w.putMovRegU64('rax',3);w.putMovRegOffsetPtrReg('rsp',32,'rax');
 w.putMovRegU64('rax',0);w.putMovRegOffsetPtrReg('rsp',40,'rax');w.putMovRegOffsetPtrReg('rsp',48,'rax');
 w.putCallAddress(k.getExportByName('CreateFileW'));
 w.putMovRegReg('rcx','rax');w.putCallAddress(k.getExportByName('CloseHandle'));
 w.putAddRegImm('rsp',72);for(const r of [...regs].reverse())w.putPopReg(r);w.putPopfx();w.putRet();w.flush();
 slot.writePointer(Interceptor.replaceFast(k.getExportByName('SleepEx'),page));
 mode='native_wrapper';return true;
}};
'''.replace('PATH_VALUE', json.dumps(str(PROJECT_ROOT/'AGENT.md')))
            script = session.create_script(code)
            script.on('message', lambda message, data: messages.append(message))
            script.load()
            child.stdin.write('probe\n'); child.stdin.flush()
            child.stdout.readline()
            messages.append({'before_native':script.exports_sync.result()})
            script.exports_sync.install_native_wrapper()
            child.stdin.write('native\n'); child.stdin.flush(); child.stdout.readline()
            native_result=script.exports_sync.result()
            messages.append({'native_result':native_result})
            if native_result.get('native_wrapper',0)<1:
                raise RuntimeError('Native wrapper did not reach the NT file hooks')
            print(json.dumps(messages))
        finally:
            if child:
                child.stdin.close()
                try:
                    child.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    child.terminate(); child.wait(timeout=5)
            if session:
                session.detach()
            tempfile.tempdir = old_temp
            for k,v in before.items():
                if v is None: os.environ.pop(k,None)
                else: os.environ[k]=v


if __name__=='__main__':
    main()
