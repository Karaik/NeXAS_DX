"""Bounded passive Nagi22 condition calls, attached to one existing managed case.

No game functions are called and no registers, results, caches or actor fields are
changed. Supports normal 1x replay only. Entry/leave snapshots are observations,
not gameplay acceptance.
"""
import sys
sys.dont_write_bytecode = True

import argparse
import hashlib
import json
from pathlib import Path
import struct
import threading
import time

import bhe_runtime_observer as legacy
from bhe_runtime_sampler import (NativeProcess, Reader, load_case, markers,
                                 output_path, read_case_state,
                                 require_running_state, verify_identity,
                                 write_exclusive)
from bhe_runtime_session import case_temp_environment, utc_now


HOOKS = (
    ("evaluate", 0x26EA50, "5355568bf18b46508b4e4c575033ed55"),
    ("current_hit", 0x26B0F0, "568bf18b4e5433c085c90f84ff000000"),
    ("compare", 0x26B480, "535556578bf98b774c8b46302b462c33"),
)
MAX_OUTPUT_BYTES = 8 * 1024 * 1024


def profile_for_exe(path):
    # The existing profile validates the exact SHA, PE32, base and legacy sites.
    original = legacy.profile_for_exe(path)
    data = Path(path).read_bytes()
    if hashlib.sha256(data).hexdigest() != original["exeSha256"]:
        raise ValueError("Executable changed between condition profile reads")
    pe, = struct.unpack_from("<I", data, 0x3C)
    count, = struct.unpack_from("<H", data, pe + 6)
    optional_size, = struct.unpack_from("<H", data, pe + 20)
    table = pe + 24 + optional_size
    hooks = []
    for name, rva, expected in HOOKS:
        offsets = []
        for index in range(count):
            _, va, raw_size, raw = struct.unpack_from("<IIII", data, table + index * 40 + 8)
            if va <= rva and rva + 16 <= va + raw_size:
                offsets.append(raw + rva - va)
        if len(offsets) != 1 or data[offsets[0]:offsets[0] + 16].hex() != expected:
            raise ValueError(f"Condition entry signature mismatch: {name}")
        hooks.append({"name": name, "rva": rva, "expected": expected})
    return {"exeSha256": original["exeSha256"], "imageBase": original["imageBase"],
            "hooks": hooks, "scope": "passive function-entry/leave observations"}


def render_script(profile, *, max_events=2048, history_size=64):
    if type(max_events) is not int or not 1 <= max_events <= 4096:
        raise ValueError("Condition event budget must be 1..4096")
    if type(history_size) is not int or not 0 <= history_size <= 128:
        raise ValueError("Condition history must be 0..128")
    options = {"profile": profile, "maxEvents": max_events, "historySize": history_size}
    return "(function(){'use strict';\nconst options=" + json.dumps(options) + r''';
if(Process.arch!=='ia32'||Process.pointerSize!==4)throw Error('Condition observer needs ia32');
const base=Process.mainModule.base, listeners=[], history=[], depths=new Map();
const pairs={evaluate:0,current_hit:0,compare:0};
let sequence=0, emitted=0, dropped=0, historyDropped=0, historyFlushed=false, errors=0;
let epoch=null, epochFailure=null, lastMarker=null, epochSealed=false, sealedMarker=null;
function readable(p,size){
  if(p.isNull())throw Error('Null observation pointer');
  const range=Process.findRangeByAddress(p);
  if(range===null||!range.protection.includes('r')||p.add(size).sub(range.base).toUInt32()>range.size)
    throw Error('Unreadable observation span '+p);
  return p;
}
function s32(p){return readable(p,4).readS32();}
function u32(p){return readable(p,4).readU32();}
function pointer(p){return readable(p,4).readPointer();}
function vector(p,beginOffset,endOffset,max){
  const first=pointer(p.add(beginOffset)),last=pointer(p.add(endOffset));
  const a=first.toUInt32(),b=last.toUInt32();
  if(b<a||a%4||b%4||(b-a)%4||(b-a)/4>max)throw Error('Invalid bounded condition vector');
  if(a===b)return [];
  readable(first,b-a);
  return Array.from({length:(b-a)/4},(_,i)=>first.add(i*4).readS32());
}
function actorFields(p){
  if(p.isNull())return null;
  const unit=pointer(p.add(0x158));
  return {actor:p.toString(),meka:unit.isNull()?null:u32(unit.add(0x2c)),
    active:s32(p.add(0x18dc)),group:u32(p.add(0x15b8)),skill:s32(p.add(0x15bc)),
    entry:u32(p.add(0x15c0)),block:u32(p.add(0x15c4)),clock:u32(p.add(0x1480))};
}
function focus(owner){
  if(base.add(0x46f700+0x159d).readU8()!==1)return false;
  const player=pointer(base.add(0x46cf88));
  if(player.isNull())return false;
  if(!owner.equals(player))return false;
  const a=actorFields(player);
  return a.meka===107&&a.active===22&&a.group===114&&a.skill===33&&a.entry===3&&a.clock<=12;
}
function currentHit(actor,slotNumber){
  if(actor.isNull())return {status:'no_object0'};
  const unit=actor.add(0x168+slotNumber*0x44);
  const skill=s32(actor.add(0x15bc)),index=s32(unit.add(0x30)),clock=u32(unit.add(0x3c));
  const result={slotNumber:slotNumber,skill:skill,index:index,localClock:clock};
  if(skill<0||index<0)return Object.assign(result,{status:'no_current'});
  const begin=pointer(unit.add(12)),end=pointer(unit.add(16)),cap=pointer(unit.add(20));
  const a=begin.toUInt32(),b=end.toUInt32(),c=cap.toUInt32();
  if(!a||a%4||b%4||c%4||a>b||b>c||(b-a)%4||index>=(b-a)/4)
    throw Error('Invalid current-Hit vector/index');
  const slot=begin.add(index*4),hit=pointer(slot);
  if(hit.isNull())throw Error('Null current-Hit element');
  const source=pointer(hit.add(4)),remaining=s32(hit.add(0xb4)),original=s32(source.add(0x18));
  if(s32(actor.add(0x15bc))!==skill||s32(unit.add(0x30))!==index||u32(unit.add(0x3c))!==clock||
     !pointer(unit.add(12)).equals(begin)||!pointer(unit.add(16)).equals(end)||
     !pointer(unit.add(20)).equals(cap)||!pointer(slot).equals(hit)||s32(hit.add(0xb4))!==remaining)
    throw Error('Current-Hit identity changed during observation');
  return Object.assign(result,{status:'current',slot:slot.toString(),actor:hit.toString(),
    source:source.toString(),remaining:remaining,originalCount:original});
}
function snapshot(ctx,hook,stage,detailed,argument){
  const term=pointer(ctx.add(0x4c)),owner=pointer(ctx.add(0x50)),object0=pointer(ctx.add(0x54));
  const result={evaluator:ctx.toString(),term:term.toString(),owner:owner.toString(),
    object0:object0.toString(),object1:pointer(ctx.add(0x58)).toString(),
    cacheValue:s32(ctx.add(0x5c)),cacheMaximum:s32(ctx.add(0x60)),
    tick:u32(base.add(0x479a5c)),counter:u32(base.add(0x46f700+0x15a0)),
    replayActive:base.add(0x46f700+0x159d).readU8(),
    objectsArePreResolved:hook==='evaluate'&&stage==='enter',nonAtomic:true};
  if(detailed){
    result.ownerState=actorFields(owner);
    result.termData=term.isNull()?null:{root:s32(term.add(4)),types:vector(term,20,24,16),
      operands:vector(term,44,48,4),notRaw:s32(term.add(104))};
    if(hook==='current_hit'){
      result.hit=argument===0||argument===1?currentHit(object0,41+argument):
        {status:'not_a_counter_query',argument:argument};
      result.hitPurpose='native_query_slot';
    }else if(hook==='compare'){
      result.hit=currentHit(object0,41);result.hitPurpose='diagnostic_slot41_only';
    }
  }
  return result;
}
function emit(value){
  if(emitted>=options.maxEvents){dropped++;return;}
  emitted++;try{send(value);}catch(_){errors++;}
}
function retain(record){
  if(options.historySize===0)return;
  history.push(record);
  if(history.length>options.historySize){history.shift();historyDropped++;}
}
function record(value,focused){
  if(focused){
    if(!historyFlushed||(value.hook==='current_hit'&&value.stage==='enter')){
      historyFlushed=true;emit({type:'condition_history',forCallId:value.callId,
        truncatedRecords:historyDropped,records:history.slice()});}
    emit(value);
  }
  retain(value);
}
function gap(hook,stage,error){
  errors++;
  emit({type:'condition_observer_error',hook:hook,stage:stage,error:String(error)});
}
function replayMarker(){
  return {tick:u32(base.add(0x479a5c)),counter:u32(base.add(0x46f700+0x15a0)),
    player:pointer(base.add(0x46cf88)).toString(),active:base.add(0x46f700+0x159d).readU8()};
}
function inEpoch(allowStopped){
  if(epoch===null||epochFailure!==null||epochSealed)return false;
  const now=replayMarker();
  // 4C2600 advances the replay before 6FDD00 advances the global tick. Allow
  // either native phase (including the final STOP), but reject another run
  // whose counter already caught up. 2x/4x replay is outside this capture scope.
  if(now.player!==epoch.player||now.tick<lastMarker.tick||now.counter<lastMarker.counter||
     Math.abs((now.tick-now.counter)-(epoch.startTick-epoch.startCounter))>1||
     (now.active!==1&&!(allowStopped&&now.active===0))){
    epochFailure='Replay identity, activity or monotonic markers changed';
    gap('epoch','validate',epochFailure);return false;
  }
  lastMarker=now;return true;
}
for(const hook of options.profile.hooks){
  const actual=Array.from(new Uint8Array(base.add(hook.rva).readByteArray(16)),
    x=>x.toString(16).padStart(2,'0')).join('');
  if(actual!==hook.expected)throw Error('Condition runtime signature mismatch: '+hook.name);
}
try{
  for(const hook of options.profile.hooks){
    listeners.push(Interceptor.attach(base.add(hook.rva),{
      onEnter:function(){
        this.conditionCall=null;
        try{
          if(!inEpoch(false))return;
          const ctx=this.context.ecx;
          if(!ctx.equals(pointer(base.add(0x46cdfc))))return;
          const focused=focus(pointer(ctx.add(0x50))),thread=this.threadId,depth=(depths.get(thread)||0)+1;
          const argument=s32(this.context.esp.add(4));
          const value={type:'condition_call',epochId:epoch.id,hook:hook.name,stage:'enter',callId:++sequence,
            threadId:thread,depth:depth,argument:argument,
            snapshot:snapshot(ctx,hook.name,'enter',focused||hook.name!=='evaluate',argument)};
          this.conditionCall={ctx:ctx,value:value,focused:focused};depths.set(thread,depth);
          record(value,focused);
        }catch(error){gap(hook.name,'enter',error);}
      },
      onLeave:function(retval){
        const pending=this.conditionCall;
        if(pending===null)return;
        try{
          if(pending.value.epochId!==epoch.id||!inEpoch(false))return;
          const value=Object.assign({},pending.value,{stage:'leave',result:retval.toInt32(),
            snapshot:snapshot(pending.ctx,hook.name,'leave',pending.focused||hook.name!=='evaluate',pending.value.argument)});
          value.contextIdentityStable=value.snapshot.owner===pending.value.snapshot.owner&&
            value.snapshot.term===pending.value.snapshot.term;
          if(pending.focused)pairs[hook.name]++;
          record(value,pending.focused);
        }catch(error){gap(hook.name,'leave',error);}
        finally{depths.set(pending.value.threadId,pending.value.depth-1);this.conditionCall=null;}
      }
    }));
  }
}catch(error){for(const listener of listeners.reverse()){try{listener.detach();}catch(_){}}throw error;}
rpc.exports={arm:function(tick,counter){
  if(epoch!==null)throw Error('Condition observer already armed; use a new capture for another replay');
  const now=replayMarker(),again=replayMarker();
  if(!Number.isInteger(tick)||!Number.isInteger(counter)||tick<0||counter<0||counter>5||
     JSON.stringify(now)!==JSON.stringify(again)||now.active!==1||now.counter>5||
     now.counter<counter||now.tick<tick||now.tick-tick>5||now.player==='0x0'||
     Math.abs((now.tick-now.counter)-(tick-counter))>1)
    throw Error('Fresh replay start changed before arm: '+JSON.stringify({requestedTick:tick,
      requestedCounter:counter,observed:now,rechecked:again}));
  epoch={id:1,startTick:now.tick,startCounter:now.counter,player:now.player};
  lastMarker=now;
  history.length=0;depths.clear();sequence=0;historyDropped=0;historyFlushed=false;
  for(const name of Object.keys(pairs))pairs[name]=0;
  emit({type:'condition_observer_armed',epoch:Object.assign({},epoch)});
  return Object.assign({},epoch);
},seal:function(tick,counter){
  if(epoch===null||epochFailure!==null||epochSealed)throw Error('Cannot seal an unarmed, invalid or sealed epoch');
  const live=replayMarker();
  if(!Number.isInteger(tick)||!Number.isInteger(counter)||tick<lastMarker.tick||
     counter<lastMarker.counter||live.active!==0||live.player!==epoch.player||
     live.counter!==counter||live.tick<tick||live.tick-tick>5||
     Math.abs((tick-counter)-(epoch.startTick-epoch.startCounter))>1){
    epochFailure='Terminal seal marker mismatch or excessive live delay';
    gap('epoch','seal',epochFailure);throw Error(epochFailure);
  }
  sealedMarker={tick:tick,counter:counter,player:epoch.player,replayActive:0};
  epochSealed=true;
  emit({type:'condition_observer_sealed',epochId:epoch.id,marker:Object.assign({},sealedMarker)});
  return Object.assign({},sealedMarker);
},stats:function(){
  try{if(!epochSealed)inEpoch(true);}catch(error){epochFailure=String(error);gap('epoch','stats',error);}
  return {emittedEvents:emitted,droppedEvents:dropped,
  truncatedHistoryRecords:historyDropped,observationErrors:errors,historyFlushed:historyFlushed,
  epoch:epoch===null?null:Object.assign({},epoch),epochValid:epoch!==null&&epochFailure===null,
  epochFailure:epochFailure,lastMarker:lastMarker,epochSealed:epochSealed,sealedMarker:sealedMarker,
  pairedCallsByHook:Object.assign({},pairs),
  pendingCalls:Array.from(depths.values()).reduce((a,b)=>a+b,0)};}};
emit({type:'condition_observer_ready',profile:options.profile,historySize:options.historySize,
  maxEvents:options.maxEvents,scope:'passive reads; result2 is not a gameplay acceptance claim'});
})();
'''


def finalize_capture(result, *, overflow=False):
    stats = result.get("observerStats", {})
    if stats.get("droppedEvents") or overflow:
        result.update(complete=False, status="output_limit")
    elif result.get("complete"):
        if stats.get("observationErrors") or stats.get("pendingCalls") or any(
                message.get("type") == "error" for message in result["events"]):
            result.update(complete=False, status="observation_gaps")
        elif not stats.get("historyFlushed") or any(
                stats.get("pairedCallsByHook", {}).get(name, 0) < 1 for name, _, _ in HOOKS):
            result.update(complete=False, status="no_target_observations")
        elif (stats.get("epochValid") is not True or not result.get("epoch")
              or stats.get("epoch") != result["epoch"] or stats.get("epochSealed") is not True
              or stats.get("sealedMarker") != result.get("lastObservation")):
            result.update(complete=False, status="replay_epoch_mismatch")
        else:
            messages = [message.get("payload", {}) for message in result["events"]
                        if message.get("type") == "send"]
            if (not any(item.get("type") == "condition_observer_ready" for item in messages)
                    or len(messages) != stats.get("emittedEvents")):
                result.update(complete=False, status="observer_messages_missing")
    return result


def capture(case_arg, output, *, end_counter=800, wait_seconds=600, play_seconds=60,
            max_events=2048, history_size=64):
    if not 1 <= end_counter <= 10000 or not 0 < wait_seconds <= 3600 or not 0 < play_seconds <= 300:
        raise ValueError("Invalid bounded observation timing")
    case, identity = load_case(case_arg)
    destination = output_path(case, output)
    if destination.exists():
        raise FileExistsError(destination)
    profile = profile_for_exe(identity["image"])
    source = render_script(profile, max_events=max_events, history_size=history_size)
    result = {"schema": "nexas.bhe-condition-observer/v1", "at": utc_now(),
              "case": str(case), "process": identity, "profile": profile,
              "requested": {"endCounter": end_counter, "waitSeconds": wait_seconds,
                            "playSeconds": play_seconds, "maxEvents": max_events,
                            "historySize": history_size},
              "complete": False, "started": False, "events": [], "runtimeValidated": False,
              "scope": "entry/leave reads; no actor/cache/register writes or game-function calls"}
    session = script = None
    lock = threading.Lock()
    retained_bytes = 0
    overflow = threading.Event()
    detached = threading.Event()
    closed = threading.Event()

    def on_message(message, data):
        nonlocal retained_bytes
        encoded = json.dumps(message, ensure_ascii=False).encode("utf-8")
        with lock:
            if closed.is_set():
                return
            if len(result["events"]) >= max_events + 8 or retained_bytes + len(encoded) > MAX_OUTPUT_BYTES // 2:
                overflow.set()
                return
            result["events"].append(message)
            retained_bytes += len(encoded)

    with case_temp_environment(case):
        try:
            with NativeProcess(identity) as process:
                import frida
                process.require_live_identity()
                session = frida.attach(identity["pid"])
                session.on("detached", lambda *args: detached.set())
                script = session.create_script(source, name="bhe-nagi-condition-observer")
                script.on("message", on_message)
                script.load()
                print(json.dumps({"status": "condition_observer_ready", "case": str(case)}), flush=True)
                reader = Reader(process.read)
                deadline = time.monotonic() + wait_seconds
                last_counter = None
                while time.monotonic() < deadline:
                    process.require_live_identity()
                    if detached.is_set():
                        result["status"] = "detached_early"
                        break
                    if overflow.is_set():
                        result["status"] = "output_limit"
                        break
                    tick, counter, player, active = markers(reader)
                    if not result["started"]:
                        if active != 1 or counter > 5 or player == 0:
                            time.sleep(.01)
                            continue
                        result["epoch"] = script.exports_sync.arm(tick, counter)
                        if result["epoch"].get("player") != hex(player):
                            raise ValueError("Fresh replay player changed before arm")
                        result["started"] = True
                        deadline = time.monotonic() + play_seconds
                    if last_counter is not None and counter < last_counter:
                        result["status"] = "replay_reset"
                        break
                    last_counter = counter
                    result["lastObservation"] = {"tick": tick, "counter": counter,
                                                 "player": hex(player), "replayActive": active}
                    if active == 0:
                        result.update(status="complete" if counter >= end_counter else "ended_early",
                                      complete=counter >= end_counter)
                        if result["complete"]:
                            script.exports_sync.seal(tick, counter)
                        break
                    time.sleep(.01)
                else:
                    result["status"] = "play_timeout" if result["started"] else "wait_timeout"
                result["observerStats"] = script.exports_sync.stats()
                process.require_live_identity()
                state = read_case_state(case / "state.json")
                require_running_state(state, case)
                verify_identity(identity, state["process"])
        except Exception as error:
            result.update(status="observer_error", complete=False, failure=repr(error))
        finally:
            if script is not None:
                try:
                    script.unload()
                except Exception as error:
                    result.update(complete=False, status="observer_cleanup_error", unloadError=repr(error))
            if session is not None:
                try:
                    session.detach()
                except Exception as error:
                    result.update(complete=False, status="observer_cleanup_error", detachError=repr(error))
    with lock:
        closed.set()
        result["events"] = list(result["events"])
    finalize_capture(result, overflow=overflow.is_set())
    write_exclusive(destination, result, max_bytes=MAX_OUTPUT_BYTES)
    print(json.dumps({"status": result["status"], "complete": result["complete"],
                      "output": str(destination)}), flush=True)
    return 0 if result["complete"] else 1


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--case", required=True)
    parser.add_argument("--output", required=True)
    parser.add_argument("--end-counter", type=int, default=800)
    parser.add_argument("--wait-seconds", type=float, default=600)
    parser.add_argument("--play-seconds", type=float, default=60)
    parser.add_argument("--max-events", type=int, default=2048)
    parser.add_argument("--history-size", type=int, default=64)
    options = vars(parser.parse_args(argv))
    options["case_arg"] = options.pop("case")
    return capture(**options)


if __name__ == "__main__":
    raise SystemExit(main())
