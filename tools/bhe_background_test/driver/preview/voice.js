'use strict';
// Passive voice request/gate/dispatch/lookup observations. No game function calls.
function createVoiceProbe(env) {
  const focus=new Set(env.focusMeka||[27,29,4,113,114]),requests=new Map(),dispatches=new Map(),plays=new Map();
  const menuGroups=new Set(env.menuGroups||[41]);
  let sequence=0;
  function clock() { try { return env.clock(); } catch(error) { return {clockError:String(error)}; } }
  function emit(type,fields) { try { env.emit(type,{...clock(),...fields}); } catch(_) {} }
  function diagnostic(hook,phase,error,seq=null,location={}) {
    emit('background_voice_diagnostic_error',{hook,phase,voiceSeq:seq,...location,diagnosticError:String(error)});
  }
  function observe(hook,phase,invocation,body) {
    try { body(); }
    catch(error) {
      let location={};
      try { location={threadId:invocation.threadId,ecxRaw:invocation.context.ecx.toString(),returnAddress:invocation.returnAddress.toString()}; } catch(_) {}
      diagnostic(hook,phase,error,invocation.voiceObservation?invocation.voiceObservation.voiceSeq:null,location);
    }
  }
  function snapshot(hook,phase,label,body,seq) {
    try { return body(); }
    catch(error) { diagnostic(hook,phase,label+': '+String(error),seq);return {diagnosticError:String(error)}; }
  }
  function readable(address,size,label) {
    if(address.isNull()||!env.canRead(address,size)) throw new Error(label+' is not readable: '+address);
    return address;
  }
  function words(address,count) {
    readable(address,count*4,'word span');
    return Array.from({length:count},(_,index)=>address.add(index*4).readU32());
  }
  function args(invocation,count) { return words(invocation.context.esp.add(4),count); }
  function actor(address) {
    if(address.isNull()||!env.canRead(address,4)||!address.readPointer().equals(env.global(0x7F12AC))) return null;
    readable(address,0x1974,'CMeka');
    if(address.add(0x158C).readS32()!==0) return null;
    const unit=readable(address.add(0x158).readPointer(),0x30,'CMeka unit');
    return {actor:address.toString(),unit:unit.toString(),meka:unit.add(0x2C).readU32(),
      slot:address.add(0x1590).readS32(),team:address.add(0x1594).readS32(),
      group:address.add(0x15B8).readU32(),skill:address.add(0x15BC).readU32(),
      entry:address.add(0x15C0).readU32(),block:address.add(0x15C4).readU32(),
      active:address.add(0x18DC).readS32()};
  }
  function focused(value) { return value!==null&&!value.diagnosticError&&focus.has(value.meka); }
  function owner(address) {
    readable(address,0x1590,'voice receiver');
    const kind=address.add(0x158C).readS32();
    return kind!==0?address.add(0x14C4).readPointer():address;
  }
  function ownerState(address) {
    readable(address,0x1974,'voice owner');
    const resource=address.add(0x1834).readPointer();
    let table=null,defaultGroup=null;
    if(!resource.isNull()) {
      readable(resource,0xDC,'voice resource');table=resource.add(0xD8).readPointer();
      if(!table.isNull()) defaultGroup=readable(table,0x4C,'voice table').add(0x48).readS32();
    }
    return {resource:resource.toString(),voiceTable:table===null?null:table.toString(),defaultGroup,
      voiceChoice:address.add(0x1970).readS32(),state18a4:address.add(0x18A4).readS32()};
  }
  function requestState(address) {
    const pointer=readable(address,0x155C,'request receiver').add(0x1558).readPointer();
    // The sixth word may contain uninitialized high bytes: preserve all raw bits.
    return {pointer:pointer.toString(),wordsRaw:pointer.isNull()?null:words(pointer,6)};
  }
  function vector(object,offset,stride,label) {
    readable(object,offset+12,label+' header');
    const begin=object.add(offset).readPointer(),end=object.add(offset+4).readPointer(),cap=object.add(offset+8).readPointer();
    const b=begin.toUInt32(),e=end.toUInt32(),c=cap.toUInt32(),count=(e-b)/stride;
    const valid=e>=b&&c>=e&&(e===b||b!==0)&&Number.isInteger(count)&&count<=8192;
    return {begin:begin.toString(),end:end.toString(),cap:cap.toString(),count:valid?count:null,valid};
  }
  function tableState(table,row,category,ordinal) {
    readable(table,0x4C,'dispatch voice table');
    const rows=vector(table,0x3C,4,'voice rows');
    const state={pointer:table.toString(),rows,defaultGroup:table.add(0x48).readS32(),
      rowValid:false,categoryValid:false,ordinalValid:false};
    if(!rows.valid||row<0||row>=rows.count) return state;
    state.rowValid=true;
    const rowPointer=readable(table.add(0x3C).readPointer().add(row*4),4,'voice row slot').readPointer();
    state.rowPointer=rowPointer.toString();
    if(rowPointer.isNull()) return state;
    const categories=vector(rowPointer,0x14,24,'voice categories');state.categories=categories;
    if(!categories.valid||category<0||category>=categories.count) return state;
    state.categoryValid=true;
    const record=rowPointer.add(0x14).readPointer().add(category*24);
    state.categoryRecord=record.toString();state.choices=vector(record,0xC,4,'voice choices');
    state.ordinalValid=state.choices.valid&&ordinal>=0&&ordinal<state.choices.count;
    // Lookup's actual result is observed separately; never speculatively dereference a choice.
    return state;
  }
  function stack(map,thread) { if(!map.has(thread)) map.set(thread,[]);return map.get(thread); }
  function last(map,thread) { const list=stack(map,thread);return list[list.length-1]; }
  function pop(map,thread,seq,hook) {
    const list=stack(map,thread),index=list.findIndex(item=>item.voiceSeq===seq);
    if(index<0) return;
    if(index!==list.length-1) diagnostic(hook,'leave','Observation stack order changed',seq);
    list.splice(index,1);
  }
  function header(invocation,seq) {
    return {voiceSeq:seq,threadId:invocation.threadId,returnAddress:invocation.returnAddress.toString()};
  }
  function requestCallbacks(source,count) {
   return {
    onEnter() { observe('voice_request','enter',this,()=>{
      this.voiceObservation=null;
      const receiver=this.context.ecx,ownerPointer=owner(receiver),identity=actor(ownerPointer);
      if(identity!==null&&!focused(identity)) return;
      const seq=++sequence,raw=args(this,count);
      const saved={...header(this,seq),requestSeq:seq,receiver,ownerPointer,actor:identity,argsRaw:raw,argsSigned:raw.map(value=>value|0)};
      this.voiceObservation=saved;stack(requests,this.threadId).push(saved);
      emit('background_voice_request',{...header(this,seq),source,requestSeq:seq,phase:'enter',receiver:receiver.toString(),
        ownerPointer:ownerPointer.toString(),actor:identity,argsRaw:raw,argsSigned:saved.argsSigned,
        request:snapshot('voice_request','enter','request',()=>requestState(receiver),seq)});
    }); },
    onLeave(result) { observe('voice_request','leave',this,()=>{
      const saved=this.voiceObservation;if(!saved) return;
      try {
        emit('background_voice_request',{voiceSeq:saved.voiceSeq,source,requestSeq:saved.requestSeq,phase:'leave',
          threadId:saved.threadId,returnAddress:saved.returnAddress,receiver:saved.receiver.toString(),
          ownerPointer:saved.ownerPointer.toString(),actor:saved.actor,argsRaw:saved.argsRaw,argsSigned:saved.argsSigned,
          actorAfter:snapshot('voice_request','leave','actor',()=>actor(saved.ownerPointer),saved.voiceSeq),
          request:snapshot('voice_request','leave','request',()=>requestState(saved.receiver),saved.voiceSeq),
          returnedPointer:result.toString()});
      } finally { pop(requests,saved.threadId,saved.voiceSeq,'voice_request'); }
    }); }
   };
  }
  const voice_request=requestCallbacks('table',7),voice_direct=requestCallbacks('direct',6);
  const voice_gate={
    onEnter() { observe('voice_gate','enter',this,()=>{
      this.voiceObservation=null;
      const receiver=this.context.ecx,ownerPointer=owner(receiver),identity=actor(ownerPointer);
      if(identity!==null&&!focused(identity)) return;
      const seq=++sequence,active=last(requests,this.threadId);
      const before=snapshot('voice_gate','enter','owner resource',()=>ownerState(ownerPointer),seq);
      const saved={...header(this,seq),receiver,ownerPointer,owner:identity,before,argsRaw:args(this,1),
        requestSeq:active&&active.receiver.equals(receiver)?active.requestSeq:null};
      this.voiceObservation=saved;
      emit('background_voice_gate',{...header(this,seq),phase:'enter',receiver:receiver.toString(),
        ownerPointer:ownerPointer.toString(),owner:identity,before,argsRaw:saved.argsRaw,requestSeq:saved.requestSeq});
    }); },
    onLeave(result) { observe('voice_gate','leave',this,()=>{
      const saved=this.voiceObservation;if(!saved) return;
      emit('background_voice_gate',{voiceSeq:saved.voiceSeq,phase:'leave',threadId:saved.threadId,
        returnAddress:saved.returnAddress,receiver:saved.receiver.toString(),ownerPointer:saved.ownerPointer.toString(),
        owner:saved.owner,before:saved.before,argsRaw:saved.argsRaw,requestSeq:saved.requestSeq,
        ownerAfter:snapshot('voice_gate','leave','owner identity',()=>actor(saved.ownerPointer),saved.voiceSeq),
        after:snapshot('voice_gate','leave','owner resource',()=>ownerState(saved.ownerPointer),saved.voiceSeq),
        originalAL:result.toUInt32()&0xFF});
    }); }
  };
  const voice_dispatch={
    onEnter() { observe('voice_dispatch','enter',this,()=>{
      this.voiceObservation=null;
      const seq=++sequence,table=this.context.ecx,raw=args(this,7),row=raw[2]|0,category=raw[3]|0,ordinal=raw[4]|0;
      const esiActorCandidate=snapshot('voice_dispatch','enter','ESI candidate',()=>actor(this.context.esi),seq);
      const arg0ActorCandidate=snapshot('voice_dispatch','enter','argument0 candidate',()=>actor(env.pointer(raw[0])),seq);
      const candidates=[esiActorCandidate,arg0ActorCandidate],unresolved=candidates.some(value=>value!==null&&value.diagnosticError);
      if(!unresolved&&candidates.some(value=>value!==null)&&!candidates.some(focused)) return;
      const state=snapshot('voice_dispatch','enter','table bounds',()=>tableState(table,row,category,ordinal),seq);
      const saved={...header(this,seq),dispatchSeq:seq,table,defaultGroup:state.defaultGroup,receiver:raw[0]};
      this.voiceObservation=saved;stack(dispatches,this.threadId).push(saved);
      emit('background_voice_dispatch',{...header(this,seq),dispatchSeq:seq,phase:'enter',tablePointer:table.toString(),
        argsRaw:raw,argsSigned:raw.map(value=>value|0),row,category,ordinal,ordinalIsRandom:ordinal<0,
        esiRaw:this.context.esi.toString(),esiActorCandidate,arg0ActorCandidate,actorAssociation:'candidates_only',
        table:state});
    }); },
    // Cleanup only: no dispatch return-value access and no synthetic result event.
    onLeave() { observe('voice_dispatch','leave',this,()=>{
      const saved=this.voiceObservation;if(saved) pop(dispatches,saved.threadId,saved.voiceSeq,'voice_dispatch');
    }); }
  };
  const voice_lookup={
    onEnter() { observe('voice_lookup','enter',this,()=>{
      this.voiceObservation=null;
      const table=this.context.ecx,active=last(dispatches,this.threadId);
      const seq=++sequence,identity=snapshot('voice_lookup','enter','ESI candidate',()=>actor(this.context.esi),seq);
      if(!active&&!focused(identity)) return;
      const raw=args(this,3),saved={...header(this,seq),table,indicesRaw:raw,indicesSigned:raw.map(value=>value|0),
        esiActorCandidate:identity,dispatchSeq:active?active.dispatchSeq:null,dispatchTableMatches:active?active.table.equals(table):false};
      this.voiceObservation=saved;
      emit('background_voice_lookup',{...header(this,seq),phase:'enter',tablePointer:table.toString(),
        indicesRaw:raw,indicesSigned:saved.indicesSigned,esiActorCandidate:identity,
        dispatchSeq:saved.dispatchSeq,dispatchTableMatches:saved.dispatchTableMatches,
        table:snapshot('voice_lookup','enter','table bounds',()=>tableState(table,raw[0]|0,raw[1]|0,raw[2]),seq)});
    }); },
    onLeave(result) { observe('voice_lookup','leave',this,()=>{
      const saved=this.voiceObservation;if(!saved) return;
      emit('background_voice_lookup',{voiceSeq:saved.voiceSeq,phase:'leave',threadId:saved.threadId,
        returnAddress:saved.returnAddress,tablePointer:saved.table.toString(),indicesRaw:saved.indicesRaw,
        indicesSigned:saved.indicesSigned,esiActorCandidate:saved.esiActorCandidate,dispatchSeq:saved.dispatchSeq,
        dispatchTableMatches:saved.dispatchTableMatches,returnedPointer:result.toString(),returnedNull:result.isNull()});
    }); }
  };
  // Both the direct WAZ and the MEK table path enter 667F30. Its actual file
  // lookup (6660E0) and DirectSound Play are nested on this same thread.
  const voice_play={
    onEnter() { observe('voice_play','enter',this,()=>{
      this.voiceObservation=null;
      const raw=args(this,6),receiver=env.pointer(raw[0]),identity=actor(receiver);
      const dispatch=last(dispatches,this.threadId);
      // ENTER has a null CMeka. Both calls must name the same planned BFE voice group.
      const menu=receiver.isNull()&&dispatch&&dispatch.receiver===0&&
        menuGroups.has(dispatch.defaultGroup)&&raw[2]===dispatch.defaultGroup;
      if(!menu&&!focused(identity)) return;
      const playSeq=++sequence,association=menu?'menu_table':'actor';
      const previousTask=menu?null:readable(env.pointer(identity.unit).add(0x80),4,'prior voice').readPointer().toString();
      const saved={...header(this,playSeq),playSeq,actor:identity,association,dispatchSeq:dispatch?dispatch.dispatchSeq:null,
        priority:raw[1]|0,group:raw[2]|0,voiceNo:raw[3]|0,previousTask};
      this.voiceObservation=saved;
      stack(plays,this.threadId).push(saved);
      emit('background_voice_play',{...saved,phase:'enter'});
    }); },
    onLeave(result) { observe('voice_play','leave',this,()=>{
      const saved=this.voiceObservation;if(!saved) return;
      pop(plays,this.threadId,saved.playSeq,'voice_play');
      emit('background_voice_play',{...saved,phase:'leave',task:result.toString()});
    }); }
  };
  const voice_clip={
    onEnter() { observe('voice_clip','enter',this,()=>{
      const active=last(plays,this.threadId);
      this.voiceObservation=active;
      if(!active) return;
      const record=readable(this.context.ecx,0x58,'BatVoice');
      const size=record.add(0x50).readU32(),capacity=record.add(0x54).readU32();
      if(size===0||size>capacity||size>255) throw new Error('Invalid BatVoice filename length '+size);
      const storage=record.add(0x40),data=capacity<16?storage:storage.readPointer();
      active.fileName=readable(data,size,'BatVoice filename').readUtf8String(size);
    }); },
    onLeave(result) { observe('voice_clip','leave',this,()=>{
      const active=this.voiceObservation;if(!active) return;
      const sample=readable(result,4,'voice sample').readPointer();
      active.sample=sample.toString();
      emit('background_voice_clip',{...active,loaded:!sample.isNull()});
    }); }
  };
  const playback={
    current(thread) { return last(plays,thread)||null; },
    result(active,buffer,hresult,volume) {
      emit('background_voice_audio',{...active,buffer,hresult,volume,played:hresult>=0});
    }
  };
  return {voice_request,voice_direct,voice_gate,voice_dispatch,voice_lookup,voice_play,voice_clip,playback};
}
if(typeof module!=='undefined') module.exports={createVoiceProbe};
if(typeof backgroundPlan!=='undefined'&&backgroundPlan.hooks.voice_request) {
  const bfe=backgroundPlan.bfe_voice_groups;
  const groups={...bfe,...backgroundPlan.initializer_voice_groups};
  const focusMeka=Object.keys(groups).length?Object.keys(groups).map(Number):[27,29,4,113];
  const probe=createVoiceProbe({global:bgGlobal,pointer:ptr,emit:bgEmit,focusMeka,menuGroups:bfe?Object.values(bfe):[],
    canRead:(address,size)=>{
      const region=Process.findRangeByAddress(address);
      return region!==null&&region.protection.includes('r')&&
        address.toUInt32()+size<=region.base.toUInt32()+region.size;
    },
    clock:()=>({tick:bgU32(0x879A5C),recordCounter:bgU32(0x870CA0),stageRow:bgU32(0xCA7538),
      roundId:bgBatchMode&&bgBatch&&bgBatch.round?bgBatch.round.round_id:null,
      stageRank:bgU32(0xCA7540),gameMode:bgU32(0x86CD58),outerMode:bgU32(0x86CD5C),
      replayMode:bgU8(0x86CD28),recordFlag:bgU8(0x870C9C),playFlag:bgU8(0x870C9D),controllerStage:bgStats.stage})});
  const installed=[];
  if(backgroundPlan.hooks.voice_play) bgVoicePlayback=probe.playback;
  for(const [name,callbacks] of Object.entries(probe)) {
    if(!backgroundPlan.hooks[name]) continue;
    try { bgListeners.push(Interceptor.attach(bgAddr(name),callbacks));installed.push(name); }
    catch(error) {
      try { bgEmit('background_voice_diagnostic_error',{hook:name,phase:'install',diagnosticError:String(error)}); } catch(_) {}
    }
  }
  try { bgEmit('background_voice_probe_ready',{hooks:installed,focusMeka,policy:'passive observations only; original calls and results unchanged'}); } catch(_) {}
}
