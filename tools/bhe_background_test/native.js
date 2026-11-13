'use strict';
// Only this injected test process: audio/window policy and normal replay lifecycle.
const bgBase = Process.mainModule.base;
const bgListeners = [], bgReplacements = [], bgBuffers = new Map(), bgHooked = new Set();
const bgStats = {stage:'boot', foregroundSamples:0, ownForegroundSamples:0,
  blockedWindowCalls:0, buffers:0, plays:0, mutedPlays:0, volumeWrites:0};
let bgFailed=false, bgBusy=false, bgPractice=false, bgStable=0, bgLastStatus=0;
let bgTitleConfirmed=false, bgHellSelected=false, bgExitStarted=0;
const bgStarted=Date.now();
function bgEmit(type, fields={}) { send({type,...fields}); }
function bgFail(message) { if(!bgFailed) { bgFailed=true; bgEmit('background_error',{message,stats:bgStats}); } }
function bgAddr(name) { return bgBase.add(backgroundPlan.hooks[name].rva); }
function bgGlobal(va) { return bgBase.add(va-0x400000); }
function bgU32(va) { return bgGlobal(va).readU32(); }
function bgPointer(va) { return bgGlobal(va).readPointer(); }
function bgU8(va) { return bgGlobal(va).readU8(); }
function bgExport(module,name) { return Process.getModuleByName(module).getExportByName(name); }
for(const [name,h] of Object.entries(backgroundPlan.hooks)) {
  const actual=Array.from(new Uint8Array(bgBase.add(h.rva).readByteArray(16))).map(x=>x.toString(16).padStart(2,'0')).join('');
  if(actual!==h.expected) throw new Error('Background instruction mismatch: '+name);
}
const bgForeground=new NativeFunction(bgExport('user32.dll','GetForegroundWindow'),'pointer',[],'stdcall');
const bgWindowPid=new NativeFunction(bgExport('user32.dll','GetWindowThreadProcessId'),'uint32',['pointer','pointer'],'stdcall');
const bgQuitAddress=bgExport('user32.dll','PostQuitMessage');
const bgTerminateSelf=new NativeFunction(bgExport('kernel32.dll','TerminateProcess'),'int',['pointer','uint32'],'stdcall');
const bgTaskSlot=Memory.alloc(4), bgOriginalLoop=Memory.alloc(4), bgNativePages=[];
bgTaskSlot.writePointer(ptr(0)); bgOriginalLoop.writePointer(ptr(0));
function bgLE(value) { value=typeof value==='number'?value>>>0:value.toUInt32();return [value&255,(value>>>8)&255,(value>>>16)&255,value>>>24]; }
function bgCode(bytes) { const p=Memory.alloc(Process.pageSize);p.writeByteArray(bytes);Memory.protect(p,Process.pageSize,'r-x');bgNativePages.push(p);return p; }
function bgQueueNative(kind,sys,argument) {
  if(!bgTaskSlot.readPointer().isNull()&&kind!=='quit') throw new Error('Native command already queued');
  let code;
  if(kind==='command') code=[0x68,...bgLE(argument),0x68,...bgLE(sys),0xB8,...bgLE(bgAddr('command')),0xFF,0xD0,0xC3];
  else if(kind==='load') code=[0x68,...bgLE(argument),0xB9,...bgLE(sys),0xB8,...bgLE(bgAddr('load')),0xFF,0xD0,0xC3];
  else if(kind==='quit') code=[0x68,...bgLE(argument),0xB8,...bgLE(bgQuitAddress),0xFF,0xD0,0xC3];
  else throw new Error('Unknown native command');
  bgTaskSlot.writePointer(bgCode(code));
}
function bgQuit(code) { bgQueueNative('quit',ptr(0),code); }
const bgGetPidBuffer=Memory.alloc(4);
function bgCheckForeground() {
  const h=bgForeground(); bgGetPidBuffer.writeU32(0); bgWindowPid(h,bgGetPidBuffer);
  bgStats.foregroundSamples++;
  if(bgGetPidBuffer.readU32()===Process.id) { bgStats.ownForegroundSamples++; bgFail('Test window became foreground'); }
  return h.toString();
}
const bgInitialForeground=bgCheckForeground();
for(const name of ['mci_play','dshow_play']) {
  const callback=new NativeCallback(function(){ bgFail('Movie audio path is outside replay-test mute support: '+name); return 0; },'int',['pointer','int','pointer'],'thiscall');
  bgReplacements.push(callback); Interceptor.replace(bgAddr(name),callback);
}

// Do not grab the user's cursor, keyboard focus or window z-order.
for(const name of ['SetActiveWindow','SetFocus','SetForegroundWindow','BringWindowToTop','ClipCursor','ShowCursor','SetCursorPos']) {
  const address=bgExport('user32.dll',name);
  const signature=name==='SetCursorPos'?['int','int']:[name==='ShowCursor'?'int':'pointer'];
  const retType=(name==='SetActiveWindow'||name==='SetFocus')?'pointer':'int';
  const callback=new NativeCallback(function(){ bgStats.blockedWindowCalls++; return retType==='pointer'?ptr(0):1; },retType,signature,'stdcall');
  bgReplacements.push(callback); Interceptor.replace(address,callback);
}
for(const name of ['MessageBoxA','MessageBoxW']) {
  const callback=new NativeCallback(function(){ bgFail('Native dialog requested; background run aborted'); return 2; },'int',['pointer','pointer','pointer','uint32'],'stdcall');
  bgReplacements.push(callback); Interceptor.replace(bgExport('user32.dll',name),callback);
}
for(const name of ['CreateWindowExA','CreateWindowExW']) bgListeners.push(Interceptor.attach(bgExport('user32.dll',name),{
  onEnter(args) { args[0]=ptr((args[0].toUInt32()|0x08000000)>>>0); }
}));
for(const name of ['ShowWindow','ShowWindowAsync']) bgListeners.push(Interceptor.attach(bgExport('user32.dll',name),{
  onEnter(args) { const c=args[1].toInt32(); if(c!==0) args[1]=ptr(c===2||c===6||c===7||c===11?7:4); }
}));
bgListeners.push(Interceptor.attach(bgExport('user32.dll','SetWindowPos'),{
  onEnter(args) { args[6]=ptr((args[6].toUInt32()|0x14)>>>0); }
}));

function bgAttachOnce(address,kind,callbacks) {
  const key=kind+address.toString();
  return backgroundAttachOnce(bgHooked,bgListeners,key,()=>Interceptor.attach(address,callbacks));
}
function bgRegisterBuffer(buffer,flags) {
  if(buffer.isNull()) throw new Error('Null successful buffer');
  const v=buffer.readPointer();
  if(flags===null) {
    const caps=Memory.alloc(20); caps.writeU32(20);
    const getCaps=new NativeFunction(v.add(12).readPointer(),'int',['pointer','pointer'],'stdcall');
    const hr=getCaps(buffer,caps); if(hr<0) throw new Error('GetCaps failed: '+hr); flags=caps.add(4).readU32();
  }
  bgBuffers.set(buffer.toString(),flags); bgStats.buffers++;
  bgEmit('background_audio_buffer',{buffer:buffer.toString(),flags});
  if((flags&1)!==0) return; // Primary buffer has no CTRLVOLUME; actual sound uses secondary buffers.
  if((flags&0x80)===0) throw new Error('Secondary buffer lacks volume control');
  const setAddress=v.add(60).readPointer(), playAddress=v.add(48).readPointer();
  bgAttachOnce(setAddress,'volume',{
    onEnter(args) { args[1]=ptr((-10000)>>>0); bgStats.volumeWrites++; }
  });
  const key='play'+playAddress.toString();
  backgroundAttachOnce(bgHooked,bgListeners,key,()=>Interceptor.attach(playAddress,{onEnter(args) {
      try {
        const self=args[0];
        const table=self.readPointer();
        const setVolume=new NativeFunction(table.add(60).readPointer(),'int',['pointer','int'],'stdcall');
        const getVolume=new NativeFunction(table.add(24).readPointer(),'int',['pointer','pointer'],'stdcall');
        const value=Memory.alloc(4); value.writeS32(0);
        const setResult=setVolume(self,-10000), getResult=getVolume(self,value);
        bgStats.plays++;
        if(setResult<0||getResult<0||value.readS32()!==-10000) {
          bgFail('Mute verification failed before Play'); bgTerminateSelf(ptr(-1),0xE0000002); return;
        }
        bgStats.mutedPlays++;
        this.checked=true;
        if(bgStats.plays<=12) bgEmit('background_audio_play',{buffer:self.toString(),setResult,getResult,volume:value.readS32()});
      } catch(e) { bgFail('Audio Play: '+e.message); bgTerminateSelf(ptr(-1),0xE0000002); }
    },onLeave(result) { if(this.checked) { bgStats.successfulPlays=(bgStats.successfulPlays||0)+(result.toInt32()>=0?1:0); if(result.toInt32()<0) bgEmit('background_audio_play_failed',{result:result.toInt32()}); } }}));
  bgAttachOnce(v.readPointer(),'bufferQI',{
    onEnter(args) {
      this.output=args[2];
      const iid=Array.from(new Uint8Array(args[1].readByteArray(16))).map(x=>x.toString(16).padStart(2,'0')).join('');
      this.allowed=backgroundBufferQueryAllowed(bgBuffers.has(args[0].toString()),iid);
    },
    onLeave(ret) { if(this.allowed&&ret.toInt32()>=0) try { bgRegisterBuffer(this.output.readPointer(),null); } catch(e) { bgAbortBuffer(this.output,ret,'Buffer alias: '+e.message); } }
  });
}
function bgAbortBuffer(output,result,message) {
  bgFail(message);
  const buffer=output.readPointer(); output.writePointer(ptr(0)); result.replace(ptr(0x80004005));
  if(!buffer.isNull()) {
    const release=new NativeFunction(buffer.readPointer().add(8).readPointer(),'uint32',['pointer'],'stdcall');
    release(buffer);
  }
}
function bgRegisterDevice(device) {
  const v=device.readPointer();
  bgAttachOnce(v.add(12).readPointer(),'createBuffer',{
    onEnter(args) { this.output=args[2]; this.flags=args[1].add(4).readU32(); },
    onLeave(ret) { if(ret.toInt32()>=0) try { bgRegisterBuffer(this.output.readPointer(),this.flags); } catch(e) { bgAbortBuffer(this.output,ret,'Create buffer: '+e.message); } }
  });
  bgAttachOnce(v.add(20).readPointer(),'duplicateBuffer',{
    onEnter(args) { this.output=args[2]; },
    onLeave(ret) { if(ret.toInt32()>=0) try { bgRegisterBuffer(this.output.readPointer(),null); } catch(e) { bgAbortBuffer(this.output,ret,'Duplicate buffer: '+e.message); } }
  });
}
bgListeners.push(Interceptor.attach(bgAddr('dsound'),{
  onEnter(args) { this.output=args[1]; },
  onLeave(ret) { if(ret.toInt32()>=0) try { bgRegisterDevice(this.output.readPointer()); } catch(e) { bgAbortBuffer(this.output,ret,'DirectSound: '+e.message); } }
}));

function bgCommand(sys,command) { bgQueueNative('command',sys,command); }
function bgLoad(sys,slot) { bgQueueNative('load',sys,slot); }
bgListeners.push(Interceptor.attach(bgAddr('input'),{
  onLeave() {
    if(bgFailed||bgStats.stage!=='boot'||bgTitleConfirmed) return;
    try {
      const manager=bgPointer(0xBF23B8);
      if(manager.isNull()||!manager.readPointer().equals(bgBase.add(0x41FBEC))) return;
      const selected=manager.add(0x100).readPointer();
      const state={uiState:bgU32(0x879A10),selectorMatches:true,visible:!selected.isNull()&&selected.add(0xE0).readU8()!==0&&selected.add(0x672).readU8()!==0,objectId:manager.add(0x10C).readS32(),alreadyConfirmed:bgTitleConfirmed};
      if(backgroundTitleConfirmAllowed(state)) {
        // One ordinary confirm pulse at the global input boundary, before UI dispatch.
        bgGlobal(0x876F78).writeU32(0x100); bgGlobal(0x876F74).writeU32(0x100);
        bgTitleConfirmed=true; bgEmit('background_ui_input',{edge:0x100,held:0x100,objectId:80,stage:'title'});
      }
    } catch(e) { bgFail('Title input: '+e.message); }
  }
}));
function bgButtonAvailable(command) {
  const begin=bgPointer(0xBF228C), end=bgPointer(0xBF2290);
  if(begin.isNull()||end.sub(begin).toInt32()<12*(command+1)) return false;
  const button=begin.add(command*12).readPointer(); if(button.isNull()) return false;
  if(command===789 && button.add(0x198).readU8()!==0) return false;
  const table=button.readPointer();
  const get=(offset)=>new NativeFunction(table.add(offset).readPointer(),offset===0xBC?'uint8':'int',['pointer'],'thiscall')(button);
  return get(0xBC)!==0 && get(0xD0)===0 && (get(0xD8)&bgU32(0x879A10))!==0 && (get(0xDC)&bgU32(0x876F50))!==0;
}
function bgTrainingReady() {
  const manager=bgPointer(0x86CE14);
  return bgPractice && bgU32(0x86CD58)===2 && !manager.isNull() &&
    manager.readPointer().equals(bgBase.add(0x3F015C)) && manager.add(0x100).readU32()===0 &&
    !bgPointer(0x86CE00).isNull() && !bgPointer(0x86CF70).isNull() && !bgPointer(0x86CF88).isNull() &&
    bgU8(0x86CD23)===0 && [0xBE90D0,0xBE90DC,0xBE90C4,0x8757AC].every(a=>bgU32(a)===0);
}
bgListeners.push(Interceptor.attach(bgAddr('practice'),{onLeave(){bgPractice=true;bgEmit('background_practice_created');}}));
function bgStatus(extra={}) {
  bgEmit('background_status',{...bgStats,...extra,windowActive:bgU8(0x867BF4),backgroundEnabled:bgU32(0x879578),displayMode:bgU32(0x87958C),uiState:bgU32(0x879A10),mode:bgU32(0x86CD58),outerMode:bgU32(0x86CD5C),replayMode:bgU8(0x86CD28),replayActive:bgU8(0x870C9D),counter:bgU32(0x870CA0),buttons:{14:bgButtonAvailable(14),43:bgButtonAvailable(43),789:bgButtonAvailable(789),155:bgButtonAvailable(155),167:bgButtonAvailable(167)},titleState:bgU32(0xCA9904),menu:bgGlobal(0x876F58).readU64().toString(),selector:bgPointer(0xBF23B8).toString()});
}
bgListeners.push(Interceptor.attach(bgAddr('input'),{
  onLeave() {
    if(bgBusy) return;
    bgBusy=true;
    try {
      bgCheckForeground();
      if(bgFailed) { bgStats.stage='failed'; bgQuit(1); return; }
      const now=Date.now(), sys=bgPointer(0x879A0C);
      if(now-bgLastStatus>=1000) { bgLastStatus=now; bgStatus(); }
      if(now-bgStarted>120000) throw new Error('Background lifecycle timeout');
      if(sys.isNull()) return;
      if(bgU32(0x879578)===0||bgU32(0x87958C)===0) throw new Error('Private settings do not permit windowed background updates');
      if(bgStats.stage==='boot') {
        if(bgTrainingReady()) { bgStats.stage='training'; bgStable=0; }
        else if((bgButtonAvailable(14)||bgButtonAvailable(43)) && [0xBE90D0,0xBE90DC,0xBE90C4,0xBF2478,0xBF240C].every(a=>bgU32(a)===0)) {
          if(++bgStable>=3) { const command=bgButtonAvailable(14)?14:43; bgStats.stage='entering_training'; bgCommand(sys,command); bgEmit('background_command',{command}); }
        } else if(!bgHellSelected&&bgButtonAvailable(789)) {
          if(++bgStable>=3) { bgHellSelected=true; bgStable=0; bgCommand(sys,789); bgEmit('background_command',{command:789}); }
        } else bgStable=0;
      } else if(bgStats.stage==='entering_training' && bgTrainingReady()) { bgStats.stage='training'; bgStable=0; }
      else if(bgStats.stage==='training' && bgButtonAvailable(155)) {
        if(++bgStable>=3) { bgCommand(sys,155); bgStats.stage='recording'; bgEmit('background_command',{command:155}); }
      } else if(bgStats.stage==='recording' && bgU8(0x86CD28)===1 && bgU8(0x870C9C)===1) {
        bgLoad(sys,backgroundPlan.replay_slot-1); bgStats.stage='loading'; bgEmit('background_load',{slot:backgroundPlan.replay_slot});
      } else if(bgStats.stage==='loading' && bgU8(0x870C9D)===1) {
        const start=bgPointer(0x86F718), end=bgPointer(0x86F71C), size=end.sub(start).toInt32();
        if(size!==backgroundPlan.frames*8) throw new Error('Loaded input length mismatch');
        const hash=Checksum.compute('sha256',start.readByteArray(size));
        if(hash!==backgroundPlan.input_sha256) throw new Error('Loaded input hash mismatch');
        bgStats.stage='playing'; bgEmit('background_playback_started',{frames:backgroundPlan.frames,inputSha256:hash,foreground:bgForeground().toString()});
      } else if(bgStats.stage==='playing' && bgU32(0x870CA0)>=backgroundPlan.frames && bgU8(0x870C9D)===0) {
        const player=bgPointer(0x86CF88), manager=bgPointer(0x86CE14), target=manager.add(0x144).readPointer();
        bgStats.stage='finishing';
        bgStats.result={playerHp:player.add(0x161C).readS32(),targetHp:target.add(0x161C).readS32()};
        bgStatus({playerHp:player.add(0x161C).readS32(),targetHp:target.add(0x161C).readS32(),initialForeground:bgInitialForeground,finalForeground:bgForeground().toString()});
        bgExitStarted=now;
      } else if(bgStats.stage==='finishing' && bgButtonAvailable(167)) {
        bgCommand(sys,167); bgEmit('background_command',{command:167}); bgStats.stage='verifying_exit';
      } else if(bgStats.stage==='verifying_exit' && bgU8(0x86CD28)===0 && bgU8(0x870C9C)===0 && bgU8(0x870C9D)===0) {
        bgStats.stage='completed';
        bgStatus({replayLifecycleExited:true,initialForeground:bgInitialForeground,finalForeground:bgForeground().toString()});
        bgEmit('background_complete',{...bgStats,frames:backgroundPlan.frames});
        bgQuit(0);
      }
      if(bgExitStarted && now-bgExitStarted>5000 && bgStats.stage!=='completed') throw new Error('Native replay exit did not complete');
    } catch(e) { bgFail(e.message); bgQuit(1); }
    finally { bgBusy=false; }
  }
}));
// Native x86 wrapper: finish the real frame, then consume one queued ordinary
// lifecycle call outside JS interception callbacks. Nested NativeFunction calls
// suppress the file hooks in the measured runtime, so they cannot load replays.
const bgLoopCode=bgCode([
  0xA1,...bgLE(bgOriginalLoop),0xFF,0xD0, // call original ECX-only thiscall frame
  0x9C,0x60, // preserve the frame result, registers and flags
  0xA1,...bgLE(bgTaskSlot),
  0xC7,0x05,...bgLE(bgTaskSlot),0,0,0,0,
  0x85,0xC0,0x74,0x02,0xFF,0xD0,
  0x61,0x9D,0xC3
]);
// Install at the normal message-pump entry, after the application's vtable is
// initialized. Keep the original frame's code untouched: no relocated prologue.
bgListeners.push(Interceptor.attach(bgAddr('message_loop'),{onEnter(){
  try {
    const application=this.context.ecx, original=application.readPointer();
    if(!original.add(8).readPointer().equals(bgAddr('loop'))) throw new Error('Unexpected application frame vtable');
    const table=Memory.alloc(64); table.writeByteArray(original.readByteArray(64)); bgNativePages.push(table);
    bgOriginalLoop.writePointer(bgAddr('loop')); table.add(8).writePointer(bgLoopCode); application.writePointer(table);
    bgEmit('background_native_dispatch_ready',{application:application.toString(),frame:bgAddr('loop').toString(),wrapper:bgLoopCode.toString(),originalVtable:original.toString()});
  } catch(e) { bgFail('Native frame dispatch: '+e.message); }
}}));
bgEmit('background_ready',{replaySlot:backgroundPlan.replay_slot,frames:backgroundPlan.frames,initialForeground:bgInitialForeground,policy:'test process muted; no activation/cursor changes; ordinary native replay lifecycle only'});
