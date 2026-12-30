'use strict';
// Only this injected test process: audio/window policy and normal replay lifecycle.
const bgBase = Process.mainModule.base;
const bgBatchMode=backgroundPlan.mode==='replay_batch';
const bgStageMode=backgroundPlan.mode==='hell_stages';
const bgHellMode=backgroundPlan.mode==='hell_friendlies'||bgStageMode;
const bgPreviewMode=backgroundPlan.mode==='menu_preview';
const bgTemplateBatchMode=backgroundPlan.mode==='create_templates';
const bgUsesTemplateUi=backgroundPlan.mode==='create_template'||bgTemplateBatchMode||bgPreviewMode;
let bgTemplateIndex=0,bgTemplateReadback=null;
let bgCurrentTemplate=bgTemplateBatchMode?backgroundPlan.templates[0]:bgPreviewMode?bgPreviewPlan():backgroundPlan;
let bgBatch=null,bgBatchNatural=null,bgBatchInitial=null,bgBatchObservedFrame=-1;
const bgListeners = [], bgReplacements = [], bgBuffers = new Map(), bgHooked = new Set();
let bgVoicePlayback = null;
// A machine-code address does not keep a NativeCallback alive after this IIFE.
if(bgBatchMode) globalThis.__nexasBheBackgroundNativeCallbacks=bgReplacements;
const bgStats = {stage:'boot', foregroundSamples:0, ownForegroundSamples:0,
  blockedWindowCalls:0, buffers:0, plays:0, mutedPlays:0, volumeWrites:0};
let bgFailed=false, bgBusy=false, bgPractice=false, bgStable=0, bgLastStatus=0;
let bgUiCommandDepth=0;
let bgLastCombatSample=-1;
let bgTitleConfirmed=false, bgHellSelected=false, bgExitStarted=0;
const bgStarted=Date.now();
let bgTemplateStarted=bgStarted;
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
const bgTaskSlot=Memory.alloc(4), bgOriginalLoop=Memory.alloc(4), bgInputSlot=Memory.alloc(4), bgFrameCount=Memory.alloc(4), bgNativeRunning=Memory.alloc(4), bgNativePages=[];
bgTaskSlot.writePointer(ptr(0)); bgOriginalLoop.writePointer(ptr(0)); bgInputSlot.writeU32(0); bgFrameCount.writeU32(0); bgNativeRunning.writeU32(0);
function bgLE(value) { value=typeof value==='number'?value>>>0:value.toUInt32();return [value&255,(value>>>8)&255,(value>>>16)&255,value>>>24]; }
function bgCode(bytes) { const p=Memory.alloc(Process.pageSize);p.writeByteArray(bytes);Memory.protect(p,Process.pageSize,'r-x');bgNativePages.push(p);return p; }
function bgQueueNative(kind,sys,argument) {
  if(!bgTaskSlot.readPointer().isNull()&&kind!=='quit') throw new Error('Native command already queued');
  let code;
  if(kind==='command') code=[0x68,...bgLE(argument),0x68,...bgLE(sys),0xB8,...bgLE(bgAddr('command')),0xFF,0xD0,0xC3];
  else if(kind==='focus') code=[0x6A,0,0x68,...bgLE(argument),0xB9,...bgLE(sys),0xB8,...bgLE(bgAddr('focus')),0xFF,0xD0,0xC3];
  else if(kind==='input') code=[0xC7,0x05,...bgLE(bgInputSlot),...bgLE(argument),0xC3];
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
        this.voice=bgVoicePlayback && bgVoicePlayback.current(this.threadId);
        if(this.voice) this.voiceBuffer=self.toString();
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
    },onLeave(result) {
      if(!this.checked) return;
      bgStats.successfulPlays=(bgStats.successfulPlays||0)+(result.toInt32()>=0?1:0);
      if(result.toInt32()<0) bgEmit('background_audio_play_failed',{result:result.toInt32()});
      if(this.voice) bgVoicePlayback.result(this.voice,this.voiceBuffer,result.toInt32(),-10000);
    }}));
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
// Same x86 actor layout as the passive combat observer; this only reads the final state.
function bgActorResult(actor) {
  return {meka:actor.add(0x158).readPointer().add(0x2C).readU32(),hp:actor.add(0x161C).readS32(),
    active:actor.add(0x18DC).readS32(),state:actor.add(0x188C).readU32(),control:actor.add(0x18EC).readS32(),
    group:actor.add(0x15B8).readU32(),skill:actor.add(0x15BC).readU32(),
    entry:actor.add(0x15C0).readU32(),block:actor.add(0x15C4).readU32(),
    slot71Clock:actor.add(0x1480).readU32(),nextState:actor.add(0x1890).readS32(),sdBudgetRaw:actor.add(0x1928).readS32(),
    xRaw:actor.add(0xA0).readS32(),yRaw:actor.add(0xA4).readS32(),zRaw:actor.add(0xA8).readS32(),
    heatRaw:actor.add(0x1910).readS32(),normalGate:actor.add(0x1900).readS32(),sdGate:actor.add(0x1904).readS32(),
    fcRaw:actor.add(0x1934).readS32()};
}
function bgBatchObserver() {
  if(!globalThis.bheReplayObserver) throw new Error('Batch replay observer was not installed');
  return globalThis.bheReplayObserver;
}
// Lethal training FCs can remove the stationary victim before the last
// replay frame. Only accept that disappearance for a bound, observed KO.
// A missing opponent is never evidence that both actors are idle.
let bgBatchVictim=null;
function bgBindBatchVictim(round) {
  delete globalThis.bheSingleReplayEnemyHp;
  bgBatchVictim=null;
  if(!backgroundPlan.collect_all||![121,122].includes(round.player_meka)||round.enemy_cpu!==0) return;
  const manager=bgPointer(0x86CE14),player=bgPointer(0x86CF88);
  const target=manager.add(0x144).readPointer(),unit=target.add(0x158).readPointer();
  const bound={manager,player,target,unit,ko:null,missing:false};
  bgBatchVictim=bound;
  globalThis.bheSingleReplayEnemyHp=event=>{
    if(event.roundId!==round.round_id||event.role!=='enemy'||event.actor!==target.toString()||
       event.meka!==round.enemy_meka||event.lastReplayConsumer!==bgGlobal(0x86F700).toString()||
       !Number.isInteger(event.lastReplayFrame)||event.lastReplayFrame<0||event.lastReplayFrame>=round.frames||
       event.tick!==event.replayReadTick||!Number.isInteger(event.hp)) return;
    if(event.hp>0) bound.ko=null;
    else if(event.type==='combat_damage'&&event.damage>0&&bound.ko===null)
      bound.ko={actor:event.actor,meka:event.meka,frame:event.lastReplayFrame,hp:event.hp,seq:event.roundEventSeq};
  };
}
function bgCombatSnapshot(allowDeparture=false) {
  const player=bgPointer(0x86CF88),manager=bgPointer(0x86CE14);
  if(player.isNull()||manager.isNull()) throw new Error('Replay terminal actors are unavailable');
  const target=manager.add(0x144).readPointer();
  const bound=allowDeparture?bgBatchVictim:null;
  const data={tick:bgU32(0x879A5C),counter:bgU32(0x870CA0),player:bgActorResult(player),
    tama:bgU32(0x86CE8C),script:bgU32(0x86CEA8)};
  if(bound&&(!manager.equals(bound.manager)||!player.equals(bound.player)))
    throw new Error('Training replay manager or player changed');
  if(target.isNull()) {
    if(!bound||!bound.ko||bound.ko.frame>data.counter) throw new Error('Replay terminal target is unavailable');
    bound.missing=true;
    return {...data,target:null,targetPresent:false,targetKoObservation:bound.ko};
  }
  if(bound&&(bound.missing||!bound.target.equals(target)||!target.add(0x158).readPointer().equals(bound.unit)))
    throw new Error('Training replay opponent changed');
  data.target=bgActorResult(target);
  if(bound&&data.target.hp>0) bound.ko=null;
  return data;
}
// Single play binds its training opponent only after the planned replay input was verified.
let bgSingleEnemy=null;
function bgBindSingleEnemy() {
  const manager=bgPointer(0x86CE14),player=bgPointer(0x86CF88);
  if(manager.isNull()||player.isNull()) throw new Error('Single replay player or manager is unavailable');
  const target=manager.add(0x144).readPointer();
  if(target.isNull()) throw new Error('Single replay starts without a training target');
  const unit=target.add(0x158).readPointer(),playerUnit=player.add(0x158).readPointer();
  if(unit.isNull()||playerUnit.isNull()||unit.add(0x2C).readU32()!==backgroundPlan.enemy_meka||
     playerUnit.add(0x2C).readU32()!==backgroundPlan.player_meka)
    throw new Error('Loaded single replay actor identity differs from the plan');
  bgSingleEnemy={manager,player,playerUnit,target,unit,hp:target.add(0x161C).readS32(),ko:null,departed:false};
  globalThis.bheSingleReplayEnemyHp=event=>{
    if(bgStats.stage!=='playing'||event.role!=='enemy'||event.actor!==target.toString()||
       event.meka!==backgroundPlan.enemy_meka||event.lastReplayConsumer!==bgGlobal(0x86F700).toString()||
       !Number.isInteger(event.lastReplayFrame)||event.lastReplayFrame<0||event.lastReplayFrame>=backgroundPlan.frames||
       !Number.isInteger(event.hp)||event.replayReadTick!==event.tick||event.tick!==bgU32(0x879A5C)) return;
    if(bgSingleEnemy.departed||!bgPointer(0x86CF88).equals(player)||!bgPointer(0x86CE14).equals(manager)||
       !manager.add(0x144).readPointer().equals(target)||
       !target.add(0x158).readPointer().equals(unit)) return;
    bgSingleEnemyHp(event.hp,{source:event.type,tick:event.tick,inputFrame:event.lastReplayFrame});
  };
}
function bgSingleEnemyHp(hp,observation) {
  if(hp>0) bgSingleEnemy.ko=null;
  else if(bgSingleEnemy.ko===null||hp!==bgSingleEnemy.hp) bgSingleEnemy.ko={hp,...observation};
  bgSingleEnemy.hp=hp;
}
function bgSingleReplayTick(now) {
  const bound=bgSingleEnemy,player=bgPointer(0x86CF88),manager=bgPointer(0x86CE14);
  if(!player.equals(bound.player)||!manager.equals(bound.manager)||!player.add(0x158).readPointer().equals(bound.playerUnit))
    throw new Error('Single replay player or training manager changed');
  const target=manager.add(0x144).readPointer(),counter=bgU32(0x870CA0),tick=bgU32(0x879A5C);
  if(target.isNull()) {
    if(bound.ko===null) throw new Error('Single replay target disappeared without an observed KO');
    if(!bound.departed) bound.departed={tick,counter};
  } else {
    if(bound.departed||!target.equals(bound.target)||!target.add(0x158).readPointer().equals(bound.unit)||
       bound.unit.add(0x2C).readU32()!==backgroundPlan.enemy_meka) throw new Error('Single replay target identity changed');
    const hp=target.add(0x161C).readS32();
    if(hp!==bound.hp||hp<=0&&bound.ko===null) bgSingleEnemyHp(hp,{source:'live_target',tick,counter});
  }
  const active=bgU8(0x870C9D);
  const terminal=counter>=backgroundPlan.frames&&active===0;
  if(!terminal&&(active===0||counter===bgLastCombatSample||counter%60!==0)) return;
  const liveTarget=bound.departed?null:bgActorResult(target);
  const snapshot={tick,counter,player:bgActorResult(player),target:liveTarget,targetPresent:!bound.departed,
    targetHp:liveTarget===null?null:liveTarget.hp,lastObservedTargetHp:bound.hp,tama:bgU32(0x86CE8C),script:bgU32(0x86CEA8)};
  if(bound.departed) {
    snapshot.originalTarget={actor:bound.target.toString(),unit:bound.unit.toString(),meka:backgroundPlan.enemy_meka};
    snapshot.targetKoObservation=bound.ko;
    snapshot.targetFirstAbsent=bound.departed;
  }
  if(terminal) {
    delete globalThis.bheSingleReplayEnemyHp;
    bgStats.result={...snapshot,playerHp:snapshot.player.hp};
    bgStats.stage='finishing';
    bgStatus({playerHp:snapshot.player.hp,targetHp:snapshot.targetHp,targetPresent:snapshot.targetPresent,
      initialForeground:bgInitialForeground,finalForeground:bgForeground().toString()});
    bgExitStarted=now;
  } else {
    bgLastCombatSample=counter;
    bgEmit('background_combat_sample',snapshot);
  }
}
function bgBatchInitialized(pending) {
  const round=bgBatch.round;
  const start=bgPointer(0x86F718),end=bgPointer(0x86F71C),size=end.sub(start).toInt32();
  if(size!==round.frames*8) throw new Error('Batch loaded input length mismatch');
  const inputHash=Checksum.compute('sha256',start.readByteArray(size));
  const seedHash=Checksum.compute('sha256',bgGlobal(0x86F72C).readByteArray(2732));
  if(inputHash!==round.input_sha256||seedHash!==round.seed_sha256) throw new Error('Batch loaded input/seed identity mismatch');
  bgBatchInitial=bgCombatSnapshot();
  bgBindBatchVictim(round);
  const equipment=Array.from({length:14},(_,i)=>bgGlobal(0x8757C4+i*4).readS32());
  if(bgBatchInitial.player.meka!==round.player_meka||bgBatchInitial.target.meka!==round.enemy_meka||
     bgU32(0x874EF4)!==round.map||bgU32(0x874EEC)!==round.enemy_cpu||equipment.some((value,i)=>value!==round.equipment_ids[i]))
    throw new Error('Batch native replay actor, map, CPU or equipment mismatch');
  bgBatchObserver().arm({roundId:round.round_id,consumer:bgGlobal(0x86F700).toString(),
    replaySha256:pending.replaySha256,inputSha256:inputHash,seedSha256:seedHash});
  bgEmit('background_batch_loaded',{roundId:round.round_id,replaySlot:round.replay_slot,inputSha256:inputHash,seedSha256:seedHash});
}
if(bgBatchMode) bgListeners.push(Interceptor.attach(bgAddr('load'),{
  onEnter(args) {
    this.batchLoad=bgBatch!==null&&bgBatch.stage==='loading'&&bgNativeRunning.readU32()!==0;
    if(!this.batchLoad||bgFailed) return;
    try {
      const slot=args[0].toInt32()+1,round=bgBatch.round;
      if(slot!==round.replay_slot) throw new Error('Unexpected batch replay load slot');
      // Verify before the game's file open. Synchronous initialization can finish
      // before the outer loader closes its handle, so init must not reopen it.
      const path=backgroundPlan.replay_paths[bgBatch.index];
      const hash=Checksum.compute('sha256',File.readAllBytes(path));
      bgBatch.loadEntered(slot,hash);
    } catch(error) { this.batchLoad=false;bgFail('Batch replay load: '+error.message);bgQuit(1); }
  },
  onLeave() {
    if(!this.batchLoad||bgFailed) return;
    bgEmit('background_batch_load_returned',{roundId:bgBatch.round.round_id,
      awaitingInitialization:!bgBatch.pendingLoad.armed,active:bgU8(0x870C9D),counter:bgU32(0x870CA0)});
  }
}));
// 4492D0 is the native final initialization for both immediate and changed-map
// loads (stdcall, three arguments, ret 0xC). Observe its complete return only.
if(bgBatchMode) bgListeners.push(Interceptor.attach(bgAddr('replay_init'),{
  onEnter() {
    this.batchRoundId=bgBatch!==null&&bgBatch.stage==='loading'&&bgBatch.pendingLoad!==null
      &&!bgBatch.pendingLoad.armed?bgBatch.pendingLoad.roundId:null;
  },
  onLeave() {
    if(this.batchRoundId===null||bgFailed||bgBatch===null||bgBatch.pendingLoad===null||
       bgBatch.pendingLoad.roundId!==this.batchRoundId) return;
    try {
      bgBatch.initializationReturned({active:bgU8(0x870C9D),counter:bgU32(0x870CA0)},bgBatchInitialized);
    } catch(error) { bgFail('Batch replay initialization: '+error.message);bgQuit(1); }
  }
}));
function bgBatchTick(sys,now) {
  if(bgBatch===null) bgBatch=new BackgroundReplayBatch(backgroundPlan.rounds,now,backgroundPlan.collect_all);
  const observer=bgBatchObserver(),observed=observer.state(),round=bgBatch.round;
  const flagsExited=[0x86CD28,0x870C9C,0x870C9D].every(address=>bgU8(address)===0);
  const trainingReady=bgTrainingReady();
  const exitState=bgBatch.stage==='verifying_exit'&&flagsExited&&trainingReady?bgCombatSnapshot():null;
  const action=bgBatch.step({now,frame:bgFrameCount.readU32(),
    nativeBusy:!bgTaskSlot.readPointer().isNull()||bgNativeRunning.readU32()!==0||bgUiCommandDepth!==0,
    speed:bgU32(0x874EFC),loop:bgU32(0x874F04),loopPending:bgU8(0x870C9E),trainingReady,flagsExited,
    canRecord:bgButtonAvailable(155),canExit:bgButtonAvailable(167),
    recordingReady:bgU8(0x86CD28)===1&&bgU8(0x870C9C)===1&&bgU8(0x870C9D)===0,
    armed:observed.armed,sealed:observed.sealed,observerFailure:observed.failure,naturalEnd:bgBatchNatural,
    initialState:bgBatchInitial,exitState,exitClean:backgroundNaturalClosure(exitState)});
  bgStats.stage='batch_'+bgBatch.stage;
  if(action!==null) {
    if(action.kind==='command') {
      bgCommand(sys,action.command);bgEmit('background_command',{roundId:round.round_id,command:action.command});
    } else if(action.kind==='load') {
      observer.prepare(action.round);bgLoad(sys,action.loadSlot-1);
      bgEmit('background_load',{roundId:round.round_id,slot:action.loadSlot});
    } else if(action.kind==='started') {
      bgEmit('background_playback_started',{roundId:round.round_id,replaySlot:round.replay_slot,
        frames:round.frames,inputSha256:round.input_sha256,initial:bgBatchInitial});
    } else if(action.kind==='terminal') {
      bgEmit('background_round_natural_end',action.result);
    } else if(action.kind==='round_complete') {
      // Send each round once here and a complete list at background_complete.
      // Re-sending all prior receipts on every heartbeat made long logs quadratic.
      observer.exited();bgStats.completedRounds=bgBatch.results.length;
      bgBatchVictim=null;delete globalThis.bheSingleReplayEnemyHp;
      bgEmit('background_round_complete',action.result);
      if(action.failure) { bgFail(action.failure);bgQuit(1);return; }
      if(action.final) {
        bgStats.stage='completed';bgStatus({replayLifecyclesExited:true});
        bgEmit('background_complete',{...bgStats,rounds:bgBatch.results});bgQuit(0);return;
      }
      bgBatchNatural=null;bgBatchInitial=null;bgLastCombatSample=-1;
    }
  }
  if(bgBatch.stage==='playing'&&bgU8(0x870C9D)!==0) {
    const counter=bgU32(0x870CA0);
    // Ren's suction phase lasts only 42 ticks. Sample both real actors during
    // this FC test so a closing player cannot be mistaken for a pulled victim.
    const watchPull=round.player_meka===122&&round.equipment_ids[12]===12&&counter<=200;
    if(typeof bgStrikeSample==='function'&&counter!==bgLastCombatSample) bgStrikeSample(round,counter);
    if(typeof bgSouFeiSample==='function'&&counter!==bgLastCombatSample) bgSouFeiSample(round,counter);
    if(counter!==bgLastCombatSample&&(watchPull||counter%60===0)) {
      bgLastCombatSample=counter;bgEmit('background_combat_sample',{roundId:round.round_id,...bgCombatSnapshot(true)});
    }
  }
}

// Passive UI boundary diagnostics: these hooks never replace a result or issue an action.
bgListeners.push(Interceptor.attach(bgAddr('command'),{
  onEnter(args) {
    if(!bgUsesTemplateUi&&!bgBatchMode&&!bgHellMode) return;
    this.templateCommand=true; bgUiCommandDepth++;
    if(bgBatchMode) return;
    try {
      bgEmit('background_native_ui_command',{command:args[1].toInt32(),stage:bgStats.stage,
        playerMeka:bgU32(0x86CD54),uiState:bgU32(0x879A10),menu:bgGlobal(0x876F58).readU64().toString()});
    } catch(e) { bgEmit('background_native_ui_command',{diagnosticError:e.message}); }
  },
  onLeave() { if(this.templateCommand) bgUiCommandDepth--; }
}));
bgListeners.push(Interceptor.attach(bgAddr('actor_item_state'),{
  onEnter(args) {
    if(backgroundPlan.mode!=='create_template'&&!bgTemplateBatchMode) return;
    try {
      const button=args[0].readPointer();
      this.item={command:button.add(0x9C).readS32(),actor:button.add(0x1A0).readS32(),item:button.add(0x1A4).readS32()};
    } catch(e) { bgEmit('background_native_actor_item',{diagnosticError:e.message}); }
  },
  onLeave(result) { if(this.item) bgEmit('background_native_actor_item',{...this.item,state:result.toInt32()}); }
}));
const bgDecode932=new NativeFunction(bgExport('kernel32.dll','MultiByteToWideChar'),'int',
  ['uint32','uint32','pointer','int','pointer','int'],'stdcall');
bgListeners.push(Interceptor.attach(bgAddr('info_message'),{onEnter(args) {
  if(backgroundPlan.mode!=='create_template'&&!bgTemplateBatchMode&&!bgHellMode) return;
  try {
    const value=args[0],length=value.add(20).readU32(),capacity=value.add(24).readU32();
    if(length>1024) throw new Error('UI message exceeds diagnostic text bound');
    const source=capacity<16?value.add(4):value.add(4).readPointer(),wide=Memory.alloc((length+1)*2);
    const count=bgDecode932(932,0,source,length,wide,length+1);
    bgEmit('background_native_ui_message',{text:count>0?wide.readUtf16String(count):'',stage:bgStats.stage});
  } catch(e) { bgEmit('background_native_ui_message',{diagnosticError:e.message,stage:bgStats.stage}); }
}}));
bgListeners.push(Interceptor.attach(bgAddr('input'),{
  onLeave() {
    // 5FA990/4C2600 later replace edge/held from Replay, after this device poll.
    bgNeutralUiInput();
    if(typeof bgStageMode!=='undefined'&&bgStageMode) bgStageInput();
    else if(typeof bgHellMode!=='undefined'&&bgHellMode) bgHellRecordingInput();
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
function bgNeutralUiInput() {
  // 728290's ordinary UI polling buffers, including raw keys and mouse buttons/wheel.
  // Keep the private virtual pointer outside the canvas; never move the system cursor.
  for(const address of [0x876F6C,0x876F70,0x876F74,0x876F78,0x876F7C,0x876F80,0x876F84])
    bgGlobal(address).writeU32(0);
  bgGlobal(0x876F88).writeS32(-1);bgGlobal(0x876F8C).writeS32(-1);
  const keys=new ArrayBuffer(256);
  bgGlobal(0x876F90).writeByteArray(keys);bgGlobal(0x877090).writeByteArray(keys);
}
function bgButtonAvailable(command) {
  const begin=bgPointer(0xBF228C), end=bgPointer(0xBF2290);
  if(begin.isNull()||end.sub(begin).toInt32()<12*(command+1)) return false;
  const button=begin.add(command*12).readPointer(); if(button.isNull()) return false;
  if(command===789 && !button.readPointer().equals(bgGlobal(0x7E8194)) && button.add(0x198).readU8()!==0) return false;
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
// This bounded route creates one real UI seed. The only game writes are ordinary
// edge/held input at the existing polling boundary; actor/equipment are read-only.
let bgTemplateInputCheck=null, bgTemplateCleared=false, bgTemplateAction=null;
let bgTemplateCommandId=-1, bgTemplateRecordFrame=null, bgTemplatePage=-1, bgTemplateRow=null;
let bgTemplateConfirmed=false, bgTemplateFile=null, bgTemplateFileStable=0, bgTemplateMissingWeapon=-1;
let bgTemplateDecisionFrame=-1;
let bgTemplateScrollFrom=-1;
function bgTemplateMenu(address,vtable) {
  const menu=bgPointer(address);
  if(!menu.isNull()&&!menu.readPointer().equals(bgGlobal(vtable))) throw new Error('Unexpected template menu vtable');
  return menu;
}
function bgTemplateActorMenu() { return bgTemplateMenu(0xBE8634,0x7E7FD4); }
function bgTemplateEquipmentMenu() { return bgTemplateMenu(0xBE22FC,0x7E0DA4); }
function bgTemplateButton(command) {
  const begin=bgPointer(0xBF228C),end=bgPointer(0xBF2290);
  if(begin.isNull()||end.sub(begin).toInt32()<12*(command+1)) return ptr(0);
  const button=begin.add(command*12).readPointer();
  if(!button.isNull()&&button.add(0x9C).readS32()!==command) throw new Error('Template button registry identity mismatch');
  return button;
}
function bgTemplateFindButton(first,last,accept) {
  const matches=[];
  for(let command=first;command<=last;command++) {
    const button=bgTemplateButton(command);
    if(!button.isNull()&&accept(button)) matches.push(command);
  }
  if(matches.length>1) throw new Error('Template button identity is ambiguous');
  return matches.length===1?matches[0]:null;
}
function bgTemplateSelected(sys,command) {
  const selected=sys.add(0x24).readPointer(),button=bgTemplateButton(command);
  return !button.isNull()&&selected.equals(button)&&bgButtonAvailable(command);
}
function bgTemplateEquipment() { return Array.from({length:14},(_,i)=>bgGlobal(0x8757C4+i*4).readS32()); }
function bgTemplateTrainingReady() { return bgTrainingReady()&&bgU32(0x879A10)===1&&bgGlobal(0x876F58).readU64().toString()==='0'; }
// 4BFA10: record indices map to 96-byte weapon records, with 20 visible rows and 1..3 columns.
function bgTemplateScrollWeapon(sys,weapon,pageStage='template_weapon_page') {
  const list=bgPointer(0xBE84E4); if(list.isNull()) return;
  const begin=list.add(0x488).readPointer(),end=list.add(0x48C).readPointer();
  const records=bgPointer(0x875FA0),recordEnd=bgPointer(0x875FA4),count=end.sub(begin).toInt32()/4;
  const recordCount=recordEnd.sub(records).toInt32()/96;
  const inventory=pageStage==='preview_page'&&bgCurrentTemplate.player_meka===114&&!bgTemplateScrollWeapon.inventorySent?[]:null;
  let index=-1;
  for(let i=0;i<count;i++) {
    const row=begin.add(i*4).readS32();
    const id=row>=0&&row<recordCount?records.add(row*96).readS32():null;
    if(inventory) inventory.push(id);
    if(id===weapon&&index<0) {
      index=i;
      if(!inventory) break;
    }
  }
  if(inventory) {
    bgEmit('background_menu_inventory',{meka:bgCurrentTemplate.player_meka,weapons:inventory});
    bgTemplateScrollWeapon.inventorySent=true;
  }
  if(index<0) {
    if(pageStage==='preview_page') return false;
    throw new Error('Requested weapon is absent from the normal filtered list: '+weapon);
  }
  const scroll=bgU32(0x877454),columns=bgU32(0x877458)+1,first=columns*scroll;
  const commands=index<first?[1,75]:index>=first+20*columns?[2,86]:[];
  if(commands.length===0) return;
  bgTemplateScrollFrom=scroll;
  bgTemplateOpen(sys,commands,pageStage);
}
function bgTemplateRequireLoadout() {
  if(bgU32(0x86CD54)!==bgCurrentTemplate.player_meka||
      bgTemplateEquipment().some((value,i)=>value!==bgCurrentTemplate.equipment_ids[i]))
    throw new Error('Normal UI actor/equipment has not reached the template request');
}
function bgTemplateFocus(sys,command,nextStage) {
  bgQueueNative('focus',sys,command); bgTemplateCommandId=command; bgStats.stage=nextStage;
  bgEmit('background_focus',{command,stage:nextStage});
}
function bgTemplatePulse(mask,check,nextStage) {
  if(bgTemplateInputCheck||bgInputSlot.readU32()!==0) throw new Error('Template input already pending');
  bgTemplateInputCheck=check; bgQueueNative('input',ptr(0),mask); bgStats.stage=nextStage;
}
function bgTemplateApplyInput() {
  if(!bgUsesTemplateUi||['boot','entering_training'].includes(bgStats.stage)) return false;
  // Neutralize only this test process's ordinary input, never OS input or actor data.
  bgGlobal(0x876F78).writeU32(0); bgGlobal(0x876F74).writeU32(0);
  if(bgU32(0x879A10)===32) return false;
  const mask=bgInputSlot.readU32();
  if(mask===0) return false;
  bgInputSlot.writeU32(0);
  const check=bgTemplateInputCheck; bgTemplateInputCheck=null;
  if(!check||!check()) throw new Error('Template UI changed before its ordinary input pulse');
  bgGlobal(0x876F78).writeU32(mask); bgGlobal(0x876F74).writeU32(mask);
  bgEmit('background_ui_input',{edge:mask,held:mask,stage:bgStats.stage,...(bgPreviewMode?bgPreviewScope():{})});
  return true;
}
// 7AAB80 calls 7207F0 at 7AAC44, then tests AL at 7AAC49. Only inject after
// that real busy check succeeds; the caller's menu-initialization gate ran first.
bgListeners.push(Interceptor.attach(bgAddr('ui_ready'),{
  onEnter() { this.templateUi=(bgHellMode||bgUsesTemplateUi)&&bgNativeRunning.readU32()===0&&bgUiCommandDepth===0&&this.returnAddress.equals(bgAddr('ui_ready_return')); },
  onLeave(result) {
    if(!this.templateUi||(result.toUInt32()&0xFF)!==0||bgFailed||bgBusy||bgNativeRunning.readU32()!==0||bgUiCommandDepth!==0) return;
    bgBusy=true;
    try {
      if(backgroundPlan.mode==='hell_stages') { bgStageUiTick(bgPointer(0x879A0C),Date.now()); return; }
      if(bgHellMode) { bgHellUiTick(bgPointer(0x879A0C),Date.now()); return; }
      if(!['boot','entering_training','finishing','verifying_exit','completed','failed'].includes(bgStats.stage))
        bgTemplateTick(bgPointer(0x879A0C),Date.now());
      bgTemplateApplyInput();
    } catch(e) { bgFail('Template UI input: '+e.message); }
    finally { bgBusy=false; }
  }
}));
function bgTemplateOpen(sys,candidates,nextStage) {
  const command=candidates.find(bgButtonAvailable);
  if(command===undefined) return;
  bgCommand(sys,command); bgStats.stage=nextStage; bgEmit('background_command',{command});
}
function bgTemplateSaveMenu() { return (bgU32(0x876F58)&0x800)!==0; }
function bgTemplateReadSavedFile() {
  let bytes;
  try { bytes=File.readAllBytes(bgCurrentTemplate.output_path); } catch(_) { return false; }
  if(bytes.byteLength<8) return false;
  if(bytes.byteLength>8*1024*1024) throw new Error('Template file exceeds replay format limit');
  const actual={bytes:bytes.byteLength,sha256:Checksum.compute('sha256',bytes)};
  bgTemplateFileStable=bgTemplateFile&&bgTemplateFile.bytes===actual.bytes&&bgTemplateFile.sha256===actual.sha256?bgTemplateFileStable+1:1;
  bgTemplateFile=actual;
  if(bgTemplateFileStable<2) return false;
  // This comparison only waits for the game writer; host-side parsing decides validity.
  if(bgTemplateFileStable===2) {
    bgEmit('background_template_file_saved',{path:bgCurrentTemplate.output_path,...actual});
    bgStats.result={templatePath:bgCurrentTemplate.output_path,observedFile:actual,readbackRequired:true};
  }
  return true;
}
function bgTemplateBatchAfterExit(now) {
  if(!bgTemplateTrainingReady()||!bgTaskSlot.readPointer().isNull()||bgInputSlot.readU32()!==0||bgTemplateInputCheck!==null)
    return false;
  const index=bgTemplateIndex+1,slot=bgCurrentTemplate.replay_slot;
  if(bgTemplateReadback===null) {
    if(bgTemplateFileStable<2||!bgTemplateFile) throw new Error('Recording exited before its file was stable');
    bgExitStarted=0;
    bgTemplateReadback={reply:null};
    recv('template-readback',message=>{bgTemplateReadback.reply=message.payload;});
    bgEmit('background_template_exited',{index,replaySlot:slot,lifecycleExited:true,observedFile:bgTemplateFile});
    return false;
  }
  const reply=bgTemplateReadback.reply;
  if(reply===null) return false;
  if(reply.index!==index||reply.replaySlot!==slot||reply.ok!==true)
    throw new Error(reply.error||'Invalid template readback acknowledgement');
  if(index===backgroundPlan.templates.length) return true;
  bgTemplateIndex=index;
  bgCurrentTemplate=backgroundPlan.templates[index];
  if(typeof bgClearOpponentTrial==='function') bgClearOpponentTrial();
  bgTemplateReadback=null;
  bgTemplateCleared=false;
  bgTemplateAction=null;
  bgTemplateCommandId=-1;
  bgTemplateRecordFrame=null;
  bgTemplatePage=-1;
  bgTemplateRow=null;
  bgTemplateConfirmed=false;
  bgTemplateFile=null;
  bgTemplateFileStable=0;
  bgTemplateMissingWeapon=-1;
  bgTemplateScrollFrom=-1;
  bgTemplateStarted=now;
  delete bgStats.result;
  bgStats.stage='training';
  return false;
}

function bgTemplateTick(sys,now) {
  if(!bgTaskSlot.readPointer().isNull()||bgNativeRunning.readU32()!==0) return;
  const frame=bgFrameCount.readU32();
  if(frame===bgTemplateDecisionFrame) return;
  bgTemplateDecisionFrame=frame;
  if(bgInputSlot.readU32()!==0) return;
  // 7882D0 completes this transition to UI64 after the dispatcher in the same frame.
  if(bgU32(0x879A10)===32) return;
  const stage=bgStats.stage;
  if(!bgPointer(0xBF240C).isNull()) throw new Error('Unexpected message during template UI route');
  if(backgroundPlan.mode==='menu_preview'&&(stage==='template_equipment_menu'||stage.startsWith('preview_'))) {
    bgPreviewTick(sys,now);
    return;
  }
  if(stage.startsWith('template_opponent_')) {
    bgTemplateOpponentTick(sys,stage);
    return;
  }
  if(stage==='training') {
    if(bgButtonAvailable(10)||bgButtonAvailable(39)) bgTemplateOpen(sys,[10,39],'template_actor_menu');
    else if(bgTemplateTrainingReady()) bgTemplateOpen(sys,[74],'training');
  } else if(stage==='template_actor_menu') {
    if(bgTemplateActorMenu().isNull()) return;
    const command=bgTemplateFindButton(697,790,button=>button.readPointer().equals(bgGlobal(0x7E8194))&&button.add(0x1A0).readS32()===bgCurrentTemplate.player_meka);
    if(command===null) return;
    bgTemplateFocus(sys,command,'template_actor_focus');
  } else if(stage==='template_actor_focus') {
    const command=bgTemplateCommandId;
    if(!bgTemplateActorMenu().isNull()&&bgTemplateSelected(sys,command))
      bgTemplatePulse(0x100,()=>!bgTemplateActorMenu().isNull()&&bgTemplateSelected(sys,command),'template_actor_wait');
  } else if(stage==='template_actor_wait') {
    if(bgU32(0x86CD54)===bgCurrentTemplate.player_meka&&bgTemplateActorMenu().isNull()) {
      if(bgButtonAvailable(9)||bgButtonAvailable(38)) bgTemplateOpen(sys,[9,38],'template_equipment_menu');
      else if(bgTemplateTrainingReady()) bgTemplateOpen(sys,[74],'template_actor_wait');
    }
  } else if(stage==='template_equipment_menu') {
    const menu=bgTemplateEquipmentMenu(); if(menu.isNull()) return;
    if(menu.add(0x180).readS32()>=0) throw new Error('Unexpected pending equipment selection');
    const action=backgroundTemplateEquipmentAction(bgTemplateEquipment(),bgCurrentTemplate.equipment_ids,bgTemplateCleared);
    if(action===null) {
      bgTemplateRequireLoadout();
      bgTemplatePulse(0x200,()=>!bgTemplateEquipmentMenu().isNull(),'template_equipment_exit');
    } else if(action.kind==='cleared') {
      bgTemplateCleared=true; bgEmit('background_template_equipment_cleared',{equipment:bgTemplateEquipment()});
    } else {
      bgTemplateAction=action;
      const command=action.kind==='clear'?355+action.slot:bgTemplateFindButton(374,433,
        button=>button.add(0x3C0).readS32()===action.weapon&&!button.add(0x3BC).readPointer().isNull());
      if(command===null) {
        if(bgTemplateMissingWeapon!==action.weapon) {
          bgTemplateMissingWeapon=action.weapon;
          const listed=[];
          for(let id=374;id<=433;id++) { const button=bgTemplateButton(id); if(!button.isNull()) listed.push({command:id,weapon:button.add(0x3C0).readS32()}); }
          bgEmit('background_template_weapon_wait',{weapon:action.weapon,listed,uiState:bgU32(0x879A10),scroll:bgU32(0x877454),layout:bgU32(0x877458),filter:bgU32(0x8723B8)});
        }
        bgTemplateScrollWeapon(sys,action.weapon);
        return;
      }
      bgTemplateMissingWeapon=-1;
      bgTemplateFocus(sys,command,action.kind==='clear'?'template_clear_focus':'template_weapon_focus');
    }
  } else if(stage==='template_weapon_page') {
    if(!bgTemplateEquipmentMenu().isNull()&&bgU32(0x877454)!==bgTemplateScrollFrom) bgStats.stage='template_equipment_menu';
  } else if(stage==='template_clear_focus') {
    const command=bgTemplateCommandId;
    if(!bgTemplateEquipmentMenu().isNull()&&bgTemplateSelected(sys,command))
      bgTemplatePulse(0x400,()=>!bgTemplateEquipmentMenu().isNull()&&bgTemplateSelected(sys,command),'template_equipment_wait');
  } else if(stage==='template_weapon_focus') {
    const command=bgTemplateCommandId;
    if(!bgTemplateEquipmentMenu().isNull()&&bgTemplateSelected(sys,command))
      bgTemplatePulse(0x100,()=>!bgTemplateEquipmentMenu().isNull()&&bgTemplateSelected(sys,command),'template_weapon_pending');
  } else if(stage==='template_weapon_pending') {
    const menu=bgTemplateEquipmentMenu(); if(menu.isNull()) throw new Error('Equipment menu closed before slot selection');
    const button=bgTemplateButton(bgTemplateCommandId);
    if(menu.add(0x180).readS32()===bgTemplateCommandId&&menu.add(0x118).readPointer().equals(button.add(0x3BC).readPointer()))
      bgTemplateFocus(sys,355+bgTemplateAction.slot,'template_slot_focus');
  } else if(stage==='template_slot_focus') {
    const command=bgTemplateCommandId;
    if(!bgTemplateEquipmentMenu().isNull()&&bgTemplateSelected(sys,command))
      bgTemplatePulse(0x100,()=>!bgTemplateEquipmentMenu().isNull()&&bgTemplateSelected(sys,command),'template_equipment_wait');
  } else if(stage==='template_equipment_wait') {
    const menu=bgTemplateEquipmentMenu(); if(menu.isNull()) throw new Error('Equipment menu closed before readback');
    const expected=bgTemplateAction.kind==='clear'?-1:bgTemplateAction.weapon;
    if(bgTemplateEquipment()[bgTemplateAction.slot]===expected&&menu.add(0x180).readS32()<0) {
      bgEmit('background_template_equipment',{action:bgTemplateAction,equipment:bgTemplateEquipment()});
      bgStats.stage='template_equipment_menu';
    }
  } else if(stage==='template_equipment_exit') {
    if(bgTemplateEquipmentMenu().isNull()&&bgTemplateTrainingReady()) {
      if(backgroundPlan.mode==='menu_preview') {
        bgPreviewReturned();
      } else if(bgCurrentTemplate.training_opponent) {
        bgStats.stage='template_opponent_check';
      } else {
        bgTemplateRequireLoadout(); bgTemplateOpen(sys,[155],'template_recording');
      }
    } else if(bgTemplateEquipmentMenu().isNull()&&(bgButtonAvailable(14)||bgButtonAvailable(43))) {
      bgTemplateOpen(sys,[14,43],'template_equipment_exit');
    } else if(bgTemplateEquipmentMenu().isNull()&&[32,64].includes(bgU32(0x879A10))&&bgGlobal(0x876F58).readU64().toString()==='16') {
      bgTemplatePulse(0x200,()=>bgTemplateEquipmentMenu().isNull()&&[32,64].includes(bgU32(0x879A10))&&bgGlobal(0x876F58).readU64().toString()==='16','template_equipment_exit');
    }
  } else if(stage==='template_recording') {
    if(bgU8(0x86CD28)!==1||bgU8(0x870C9C)!==1||bgU8(0x870C9D)!==0) return;
    bgTemplateRequireLoadout();
    if(bgCurrentTemplate.training_opponent) bgVerifyRecordingOpponent();
    if(bgTemplateRecordFrame===null) bgTemplateRecordFrame=bgFrameCount.readU32();
    if(((bgFrameCount.readU32()-bgTemplateRecordFrame)>>>0)>=bgCurrentTemplate.neutral_frames)
      bgTemplateOpen(sys,[165],'template_save_menu');
  } else if(stage==='template_save_menu') {
    if(!bgTemplateSaveMenu()) return;
    const action=backgroundReplayRowAction(bgU32(0x877500),bgCurrentTemplate.replay_slot-1);
    if(action.kind==='row') {
      bgTemplateRow=action; bgTemplateFocus(sys,action.command,'template_save_focus');
    } else {
      bgTemplatePage=bgU32(0x877500);
      bgTemplateOpen(sys,action.kind==='next'?[2,86]:[1,75],'template_save_page');
    }
  } else if(stage==='template_save_page') {
    if(bgTemplateSaveMenu()&&bgU32(0x877500)!==bgTemplatePage) bgStats.stage='template_save_menu';
  } else if(stage==='template_save_focus') {
    const command=bgTemplateCommandId;
    if(bgTemplateSaveMenu()&&bgTemplateSelected(sys,command))
      bgTemplatePulse(0x100,()=>bgTemplateSaveMenu()&&bgTemplateSelected(sys,command),'template_save_wait');
  } else if(stage==='template_save_wait') {
    if(sys.add(0x150).readS32()!==bgCurrentTemplate.replay_slot-1||sys.add(0x154).readS32()!==bgTemplateRow.relative)
      throw new Error('Normal save selector did not choose planned replay slot '+bgCurrentTemplate.replay_slot);
    const dialog=bgPointer(0xBF2478);
    if(!dialog.isNull()&&!bgTemplateConfirmed&&bgU32(0x87954C)!==0) {
      // CCheckWindow +0x90 is animation state; +0x9C is the logical kind (0=save).
      if(!dialog.readPointer().equals(bgGlobal(0x7DE0A4))||dialog.add(0x9C).readS32()!==0)
        throw new Error('Unexpected confirmation while saving replay slot '+bgCurrentTemplate.replay_slot);
      if(dialog.add(0x90).readS32()!==2) return;
      const selected=dialog.add(0x100).readPointer(); if(selected.isNull()) return;
      const command=selected.add(0x9C).readS32();
      if(command!==665) {
        if(command!==666&&command!==667) throw new Error('Unexpected save confirmation selection');
        bgTemplatePulse(command===666?0x40:0x10,()=>{
          const current=bgPointer(0xBF2478);
          return current.equals(dialog)&&current.add(0x90).readS32()===2&&current.add(0x9C).readS32()===0&&
            current.add(0x100).readPointer().equals(selected);
        },'template_save_wait');
        return;
      }
      const check=()=>{
        const current=bgPointer(0xBF2478);
        if(current.isNull()) return false;
        const selected=current.add(0x100).readPointer();
        return backgroundTemplateSaveConfirmAllowed({dialogMatches:current.readPointer().equals(bgGlobal(0x7DE0A4)),
          dialogState:current.add(0x90).readS32(),dialogKind:current.add(0x9C).readS32(),selectedCommand:selected.isNull()?-1:selected.add(0x9C).readS32(),
          slotIndex:sys.add(0x150).readS32(),expectedSlotIndex:bgCurrentTemplate.replay_slot-1,
          relative:sys.add(0x154).readS32(),expectedRelative:bgTemplateRow.relative,
          confirmationEnabled:bgU32(0x87954C)!==0});
      };
      if(!check()) throw new Error('Save confirmation is not the expected selected Yes button');
      bgTemplateConfirmed=true; bgTemplatePulse(0x100,check,'template_save_wait'); return;
    }
    if(bgTemplateReadSavedFile()) {
      if(!dialog.isNull()) return;
      if(bgTemplateSaveMenu()&&dialog.isNull())
        bgTemplatePulse(0x200,()=>bgTemplateSaveMenu()&&bgPointer(0xBF2478).isNull(),'template_save_exit');
      else { bgStats.stage='finishing'; bgExitStarted=now; }
    }
  } else if(stage==='template_save_exit'&&!bgTemplateSaveMenu()&&bgPointer(0xBF2478).isNull()) {
    bgStats.stage='finishing'; bgExitStarted=now;
  }
}

bgListeners.push(Interceptor.attach(bgAddr('practice'),{onLeave(){bgPractice=true;bgEmit('background_practice_created');}}));
function bgTitleSelection() {
  try {
    const manager=bgPointer(0xBF23B8);if(manager.isNull()) return null;
    const selected=manager.add(0x100).readPointer();
    return {table:manager.readPointer().toString(),objectId:manager.add(0x10C).readS32(),selected:selected.toString(),
      visible:!selected.isNull()&&selected.add(0xE0).readU8()!==0,enabled:!selected.isNull()&&selected.add(0x672).readU8()!==0};
  } catch(error) { return {diagnosticError:String(error)}; }
}
function bgStatus(extra={}) {
  // This independent frame counter is diagnostic only. Never gate input on it here.
  extra = {...extra, renderedLoopCount: bgFrameCount.readU32()};
  if(backgroundPlan.survival===true) extra = {...extra,...survivalStatus()};
  if(backgroundPlan.camera&&!backgroundPlan.survival) extra = {...extra,...bgCameraStatus()};
  if(backgroundPlan.upgrades===true) extra = {...extra,...bgUpgradeStatus()};
  bgEmit('background_status',{...bgStats,...extra,windowActive:bgU8(0x867BF4),backgroundEnabled:bgU32(0x879578),displayMode:bgU32(0x87958C),uiState:bgU32(0x879A10),mode:bgU32(0x86CD58),outerMode:bgU32(0x86CD5C),replayMode:bgU8(0x86CD28),replayActive:bgU8(0x870C9D),counter:bgU32(0x870CA0),buttons:Object.fromEntries([9,10,14,38,39,43,74,155,165,167,789].map(id=>[id,bgButtonAvailable(id)])),titleState:bgU32(0xCA9904),menu:bgGlobal(0x876F58).readU64().toString(),selector:bgPointer(0xBF23B8).toString(),titleSelection:bgTitleSelection()});
}
bgListeners.push(Interceptor.attach(bgAddr('input'),{
  onLeave() {
    if(bgBusy||bgNativeRunning.readU32()!==0||bgUiCommandDepth!==0) return;
    bgBusy=true;
    try {
      bgCheckForeground();
      if(bgFailed) { bgStats.stage='failed'; bgQuit(1); return; }
      const now=Date.now(), sys=bgPointer(0x879A0C);
      if(now-bgLastStatus>=1000) { bgLastStatus=now; bgStatus(); }
      if(bgTemplateBatchMode&&now-bgTemplateStarted>120000) throw new Error('Normal UI template timed out: '+bgCurrentTemplate.replay_slot);
      if(now-bgStarted>((bgBatchMode||bgHellMode||bgPreviewMode||bgTemplateBatchMode)?backgroundPlan.timeout_ms:120000)) throw new Error('Background lifecycle timeout');
      if(sys.isNull()) return;
      if(bgU32(0x879578)===0||bgU32(0x87958C)===0) throw new Error('Private settings do not permit windowed background updates');
      if(backgroundPlan.mode==='hell_stages') { bgStagePoll(now); return; }
      if(bgHellMode) { bgHellPoll(sys,now); return; }
      if(bgBatchMode&&!['boot','entering_training'].includes(bgStats.stage)) { bgBatchTick(sys,now);return; }
      if(bgUsesTemplateUi&&!['boot','entering_training'].includes(bgStats.stage)) {
        bgGlobal(0x876F78).writeU32(0); bgGlobal(0x876F74).writeU32(0);
      }
      if(bgUsesTemplateUi&&!['boot','entering_training','finishing','verifying_exit','completed'].includes(bgStats.stage)) return;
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
        bgBindSingleEnemy();
        bgStats.stage='playing'; bgEmit('background_playback_started',{frames:backgroundPlan.frames,inputSha256:hash,foreground:bgForeground().toString()});
      } else if(bgStats.stage==='finishing' && bgButtonAvailable(167)) {
        bgCommand(sys,167); bgEmit('background_command',{command:167}); bgStats.stage='verifying_exit';
      } else if(bgStats.stage==='verifying_exit' && bgU8(0x86CD28)===0 && bgU8(0x870C9C)===0 && bgU8(0x870C9D)===0) {
        if(bgTemplateBatchMode&&!bgTemplateBatchAfterExit(now)) return;
        bgStats.stage='completed';
        bgStatus({replayLifecycleExited:true,initialForeground:bgInitialForeground,finalForeground:bgForeground().toString()});
        bgEmit('background_complete',{...bgStats,frames:backgroundPlan.frames});
        bgQuit(0);
      }
      if(bgStats.stage==='playing') bgSingleReplayTick(now);
      if(bgExitStarted && now-bgExitStarted>5000 && bgStats.stage!=='completed') throw new Error('Native replay exit did not complete');
    } catch(e) { bgFail(e.message); bgQuit(1); }
    finally { bgBusy=false; }
  }
}));
// Native x86 wrapper: finish the real frame, then consume one queued ordinary
// lifecycle call outside JS interception callbacks. Nested NativeFunction calls
// suppress the file hooks in the measured runtime, so they cannot load replays.
const bgBatchFrameObserver=bgBatchMode?new NativeCallback(function(){
  if(bgFailed||bgBatch===null||bgNativeRunning.readU32()!==0||bgUiCommandDepth!==0||bgBusy) return;
  const frame=bgFrameCount.readU32();
  if(frame===bgBatchObservedFrame) return;
  bgBatchObservedFrame=frame;
  try {
    const receipt=bgBatchObserver().sealAfterFrame();
    if(receipt!==null) {
      bgBatchNatural=bgCombatSnapshot(true);
      bgEmit('background_batch_frame_sealed',{roundId:receipt.roundId,terminal:receipt.terminal,naturalEnd:bgBatchNatural});
    }
  } catch(error) { bgFail('Batch frame observation: '+error.message);bgQuit(1); }
},'void',[],'stdcall'):null;
if(bgBatchFrameObserver!==null) bgReplacements.push(bgBatchFrameObserver);
const bgLoopCode=bgCode([
  0xA1,...bgLE(bgOriginalLoop),0xFF,0xD0, // call original ECX-only thiscall frame
  0x9C,0x60, // preserve the frame result, registers and flags
  0xFF,0x05,...bgLE(bgFrameCount), // count completed real frames in controller-owned storage
  ...(bgBatchMode?[0xB8,...bgLE(bgBatchFrameObserver),0xFF,0xD0]:[]), // passive seal after the full real frame
  0xA1,...bgLE(bgTaskSlot),
  0xC7,0x05,...bgLE(bgTaskSlot),0,0,0,0,
  0x85,0xC0,0x74,0x16,
  0xC7,0x05,...bgLE(bgNativeRunning),1,0,0,0,
  0xFF,0xD0,
  0xC7,0x05,...bgLE(bgNativeRunning),0,0,0,0,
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
bgEmit('background_ready',{mode:backgroundPlan.mode||'replay',replaySlot:backgroundPlan.replay_slot,frames:backgroundPlan.frames,initialForeground:bgInitialForeground,policy:'test process muted; no activation/cursor changes; ordinary native replay lifecycle only'});
