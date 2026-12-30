'use strict';
// A HellStage is selected with a real, enabled menu button. The initial script,
// actor list and native CPU calls are independent observations. Combat defaults to idle.
function stageAssert(ok,message) {
  if(!ok) throw new Error(message);
}
function stageExpectedActors(plan) {
  return [{slot:0,team:1,meka:-1,x:plan.centerX,y:plan.centerY+400},
    ...plan.opening.map((item,index)=>({slot:index+1,team:2,meka:item.mekaId,
      x:plan.centerX+item.x,y:plan.centerY+item.y}))];
}
function stageCheckLoads(loads,plan,previous) {
  // Hell.bin entry 5 first releases the *previous* stage, then preloads
  // the new stage. Entry 6 executes its 1002 combat bank.
  const calls=loads.filter(item=>[1003,1000,1002].includes(item.entry));
  if(previous) {
    const release=calls.shift();
    stageAssert(release&&release.loaded&&release.entry===1003&&release.script===previous.script+'.bin',
      'The previous Hell stage did not relinquish its resources');
  }
  stageAssert(calls.length===2&&calls.every((item,i)=>item.loaded&&item.entry===[1000,1002][i]&&
    item.script===plan.script+'.bin'),'The requested stage did not load at entries 1000 and 1002');
}
function stageCheckWaves(plan,result) {
  const members=plan.waves.flatMap(wave=>wave.enemies.map((enemy,index)=>({meka:enemy.mekaId,
    remaining:index===0?wave.remaining:99,delay:index===0?wave.delay:0})));
  stageAssert(members.length===result.reserves.length&&members.length===result.queue.length,
    'Reserve or MidDeployPreparedMek queue count differs');
  members.forEach((member,index)=>{
    const reserve=result.reserves[index],queued=result.queue[index],slot=index+100;
    stageAssert(reserve.slot===slot&&reserve.team===2&&reserve.meka===member.meka&&
      queued.slot===slot&&queued.remaining===member.remaining&&queued.delay===member.delay&&queued.accepted,
      'Unexpected reserve or queue registration at slot '+slot);
  });
}
function stageCheckScene(plan,result,actors,player,playerMeka,previous) {
  const expected=stageExpectedActors(plan);
  stageAssert(plan.player===null||plan.player===playerMeka,'Wrong selected player');
  stageAssert(result.row===plan.row&&result.rank===plan.level&&result.map===plan.mapId,'Hell scene identity changed');
  stageCheckLoads(result.loads,plan,previous);
  stageCheckWaves(plan,result);
  stageAssert(result.deployments.length===expected.length,'Opening deployment count mismatch');
  for(const item of expected) {
    const deployed=result.deployments.find(row=>row.slot===item.slot);
    stageAssert(deployed&&deployed.accepted&&Object.keys(item).every(key=>deployed[key]===item[key]),
      'Actual InitDeployMek differs at slot '+item.slot+': '+JSON.stringify(deployed));
  }
  result.adjustedPositions=expected.flatMap(item=>{
    const actor=actors.find(a=>a.slot===item.slot);
    return actor&&(actor.xRaw!==item.x||actor.yRaw!==item.y)?[{
      slot:item.slot,x:actor.xRaw,y:actor.yRaw,requestedX:item.x,requestedY:item.y}]:[];
  });
  expected[0].meka=playerMeka;
  hellVerifyActors(actors.filter(a=>a.slot<100),expected,player,plan.script);
}
function stageActivity(slot,meka,actor,firstCounter) {
  return {slot,meka,actor,firstCounter,cpuTicks:0,attackChecks:0,attackChoices:0,nodes:[],starts:0,weapons:[]};
}
function stageSummary(result) {
  const activity=Object.values(result.activity);
  return {...result,activity,
    enemyStarts:activity.reduce((sum,item)=>sum+item.starts,0),
    allOpeningCpuActive:result.initial.filter(a=>a.team===2&&a.slot<100).every(a=>
      activity.some(item=>item.actor===a.actor&&item.slot===a.slot&&item.meka===a.meka&&item.cpuTicks>0))};
}
// 452F30 serializes the first 0x1080 bytes of each 4336-byte record verbatim.
// Only read SET20's numeric IDs for the ten supported pilots. Never read names.
function stagePresetRows(count, read) {
  if(count!==127) return [];
  return Array.from({length:10},(_,i)=>{
    const actor=103+i,offset=actor*4336+0x7C+19*0xD0;
    return {actor,set20:Array.from({length:14},(_,slot)=>read(offset+4*slot))};
  });
}
function stageOrigin(victim, owner) {
  if(!owner || ![1,2].includes(owner.team) || owner.slot<0) return 'unattributed';
  if(owner.team!==victim.team) return 'opponent';
  return owner.slot===victim.slot?'self':'teammate';
}

// 622B20 writes actual HP at 623302. Keep the attacking object separate
// from its owner: traps and reflected rounds need not have the owner's team.
// Refuse to read the function's stack if the exact post-subtract site differs.
function bgStageDamageObserver() {
  const site=bgGlobal(0x623308);
  const bytes=[0x83,0xBE,0x1C,0x16,0,0,0,0x0F,0x8F,0xC4,1,0,0,0x83,0x7C,0x24];
  if(!bytes.every((value,i)=>site.add(i).readU8()===value)) return;
  function actor(address) {
    if(address.isNull()||!address.readPointer().equals(bgGlobal(0x7F12AC))) return null;
    const unit=address.add(0x158).readPointer();
    if(unit.isNull()) return null;
    return {slot:address.add(0x1590).readS32(),team:address.add(0x1594).readS32(),
      meka:unit.add(0x2C).readU32(),active:address.add(0x18DC).readS32()};
  }
  bgListeners.push(Interceptor.attach(site,function() {
    if(bgFailed||bgStats.stage!=='stage_battle') return;
    try {
      const victim=actor(this.context.esi),hp=this.context.esi.add(0x161C).readS32();
      if(!victim) return;
      const stack=this.context.esp;
      const owner=actor(stack.add(0x14).readPointer());
      const hit=stack.add(0x18).readPointer();
      const attacker=stack.add(0x1EC).readPointer().readPointer();
      const source={type:attacker.add(0x158C).readS32(),team:attacker.add(0x1594).readS32(),
        group:attacker.add(0x15B8).readS32(),action:attacker.add(0x15BC).readS32(),
        phase:attacker.add(0x15C0).readS32(),mask:hit.add(8).readU16()};
      bgEmit('background_stage_damage',{slot:bgStagePlan().slot,counter:bgU32(0x870CA0),
        victim,owner,source,origin:stageOrigin(victim,owner),damage:this.context.ecx.toInt32(),hp});
    } catch(error) {
      bgEmit('background_stage_damage_gap',{slot:bgStagePlan().slot,message:error.message});
    }
  }));
}
if(typeof module!=='undefined') module.exports={stageCheckScene,stageExpectedActors,stageSummary,stageActivity,stageRosterStep,stagePresetRows,stageOrigin};

let bgStageIndex=0, bgStageResult=null;
function bgStagePlan() { return backgroundPlan.stages[bgStageIndex]; }
function bgStageText(source,length) {
  stageAssert(length>0&&length<=1024,'Invalid stage text length');
  const wide=Memory.alloc(2*(length+1));
  const count=bgDecode932(932,0,source,length,wide,length+1);
  stageAssert(count>0,'Unable to decode stage text');
  return wide.readUtf16String(count);
}
function bgStageScript() {
  const name=bgGlobal(0xCA6BC8);
  let length=0;
  while(length<64&&name.add(length).readU8()) ++length;
  stageAssert(length<64,'Script basename was not terminated');
  return bgStageText(name,length);
}
// The combat radar is independent of the menu thumbnail. A missing
// R_<map>.spm can leave the rest of the battle fully functional.
function bgStageRadar() {
  const hud=bgPointer(0x86CFB8);
  const flags=bgU32(0x875310);
  const result={enabled:(flags&4)!==0,name:null,visible:false};
  if(hud.isNull()) return result;
  const radar=hud.add(444).readPointer();
  if(radar.isNull()) return result;
  const name=radar.add(268),length=name.add(20).readU32(),capacity=name.add(24).readU32();
  stageAssert(length<=capacity&&length<=64,'Invalid live radar filename');
  if(!length) return result; // PS2 maps can have a native menu thumbnail but no radar.
  result.name=bgStageText(capacity<16?name.add(4):name.add(4).readPointer(),length);
  result.visible=radar.add(144).readS32()===2&&!radar.add(256).readPointer().isNull();
  result.width=radar.add(184).readS32();
  result.height=radar.add(188).readS32();
  return result;
}
function bgStageMenu(menu) {
  const item=bgStagePlan(),row=item.row,count=menu.add(260).readS32();
  const begin=menu.add(428).readPointer(),end=menu.add(432).readPointer();
  stageAssert(!begin.isNull()&&count>row&&end.sub(begin).toInt32()===count*140,'HellConfig row is unavailable');
  const record=begin.add(row*140),capacity=record.add(24).readU32(),length=record.add(20).readU32();
  stageAssert(length<=capacity,'Invalid title string');
  const title=bgStageText(capacity<16?record.add(4):record.add(4).readPointer(),length);
  const rank=record.add(28).readS32(),map=record.add(32).readS32(),unlock=record.add(100).readS32();
  stageAssert(title===item.title&&rank===item.level&&map===item.mapId,
    'Wrong menu record '+JSON.stringify({row,title,rank,map,unlock}));
  // 53FBC0 and 6FF350 index these two native per-player vectors with
  // the actual menu row. Read their extents before letting the menu scroll.
  const players=bgPointer(0x875F54),endPlayers=bgPointer(0x875F58),player=bgU32(0x86CD54);
  stageAssert(!players.isNull()&&endPlayers.sub(players).toInt32()>=(player+1)*4336,'No selected player history');
  if(bgStageIndex===0) {
    const rows=stagePresetRows(endPlayers.sub(players).toInt32()/4336,offset=>players.add(offset).readS32());
    if(rows.length) bgEmit('background_stage_presets',{rows});
  }
  const history=[4224,4248].map(offset=>{
    const vector=players.add(player*4336+offset);
    return vector.add(16).readPointer().sub(vector.add(12).readPointer()).toInt32()/2;
  });
  stageAssert(history.every(length=>length>=count),'Player history cannot represent the stage menu: '+history);
  const readHistory=offset=>{
    const v=players.add(player*4336+offset);
    return v.add(12).readPointer().add(2*row).readU16();
  };
  const perPlayer=[readHistory(4224),readHistory(4248)];
  let totals=null;
  if(row>=139) {
    // Overflow rows have no writable global table. Read both native getters
    // and independently sum the word vectors the game actually persisted.
    const n=endPlayers.sub(players).toInt32()/4336;
    stageAssert(Number.isInteger(n)&&n===127&&count<=256,'Unexpected extended Hell layout');
    totals=[0x6FF190,0x6FF220].map((address,k)=>{
      const getter=new NativeFunction(bgGlobal(address),'uint32',['uint32'],'mscdecl');
      const value=getter(row);
      let expected=0;
      for(let i=0;i<n;i++) {
        const vec=players.add(i*4336+[4224,4248][k]);
        const start=vec.add(12).readPointer(),end=vec.add(16).readPointer();
        if(!start.isNull()&&end.sub(start).toInt32()>row*2) expected+=start.add(row*2).readU16();
      }
      stageAssert(expected===value,'Extended Hell score mismatch at row '+row);
      return value;
    });
  }
  return {row,title,rank,map,unlock,count,history,perPlayer,totals};
}
function bgStageSelect(sys,now) {
  const menu=bgPointer(0xBE8628);
  if(!bgHellMenuIs(0x200000000)||menu.isNull()) return;
  if(bgStageResult===null) {
    const record=bgStageMenu(menu);
    stageAssert(bgStagePlan().player===null||bgStagePlan().player===bgU32(0x86CD54),'Selected player differs from plan');
    bgStageResult={slot:bgStagePlan().slot,menu:record,loads:[],deployments:[],reserves:[],queue:[],
      selectedProfiles:{},activity:{},initial:null,
      firstCounter:null,lastCounter:null,playerMeka:bgU32(0x86CD54),equipment:bgTemplateEquipment(),
      playerHp:null,playerDeathCounter:null,playerExitCounter:null,reinforcements:[],movement:[]};
    bgEmit('background_stage_menu',record);
  }
  const record=bgStageResult.menu;
  const action=hellStageChoice(bgHellStageRows(),bgU32(0x8774CC),
    {stage_row:record.row,stage_unlock_id:record.unlock},record.count);
  if(action===null) return;
  if(action.kind==='row') bgHellFocus(sys,action.command,'hell_stage_focus',now);
  else {
    const command=(action.kind==='previous'?[1,75]:[2,86]).find(bgButtonAvailable);
    if(command!==undefined) {
      bgCommand(sys,command);
      bgEmit('background_command',{command,page:bgU32(0x8774CC)});
    }
  }
}
// Reusing the same visible button after scrolling can leave its highlight bound
// to the previous record. Re-enter through a different, enabled row. No confirm
// is sent to that row. The next frame rechecks the full target identity.
function stageRefocus(rows,page,menu,command,focused,selectedRow) {
  const action=hellStageChoice(rows,page,{stage_row:menu.row,stage_unlock_id:menu.unlock},menu.count);
  if(!action||action.kind!=='row'||action.command!==command) return null;
  if(!focused) return command;
  if(selectedRow===menu.row) return null;
  const other=rows.find(item=>item.command!==command&&item.available&&item.unlockState===0);
  return other?other.command:null;
}
function bgStageConfirm(sys,now) {
  const command=bgHellState.command,{row,unlock}=bgStageResult.menu;
  const selected=()=>{
    const menu=bgPointer(0xBE8628),button=bgTemplateButton(command);
    return bgHellMenuIs(0x200000000)&&!menu.isNull()&&!button.isNull()&&bgTemplateSelected(sys,command)&&
      menu.add(0x100).readS32()===row&&button.add(0x1B8).readS32()===row&&
      button.add(0x1C0).readS32()===unlock&&(unlock===-1||bgHellUnlockState(unlock)===0);
  };
  if(selected()) {
    bgHellPulse(0x100,selected,'hell_wait_battle',now);
    return;
  }
  const menu=bgPointer(0xBE8628);
  if(!bgHellMenuIs(0x200000000)||menu.isNull()) return;
  const record=bgStageResult.menu;
  if(!bgStageResult.refocusAfter) bgStageResult.refocusAfter=now+400;
  if(now<bgStageResult.refocusAfter) return;
  const page=bgU32(0x8774CC),selectedRow=menu.add(0x100).readS32();
  const next=stageRefocus(bgHellStageRows(),page,record,command,bgTemplateSelected(sys,command),selectedRow);
  bgStageResult.refocusAfter=now+350;
  if(next!==null) {
    bgQueueNative('focus',sys,next);
    bgEmit('background_stage_refocus',{row,command,selectedRow,page,next});
  }
}
// Kind 13 asks whether to save the just-finished Hell recording. Only decline.
function bgStageDecline(now) {
  const dialog=bgPointer(0xBF2478);
  if(dialog.isNull()) return;
  stageAssert(bgHellDialogKind()===13,'Unexpected Hell result dialog');
  if(dialog.add(0x90).readS32()!==2) return;
  const selected=dialog.add(0x100).readPointer();
  if(selected.isNull()) return;
  const command=selected.add(0x9C).readS32();
  stageAssert(command===665||command===666,'Unexpected Hell recording answer');
  const check=()=>bgPointer(0xBF2478).equals(dialog)&&bgHellDialogKind()===13&&
    dialog.add(0x90).readS32()===2&&dialog.add(0x100).readPointer().equals(selected)&&
    selected.add(0x9C).readS32()===command;
  bgHellPulse(command===666?0x100:0x04,check,command===666?'stage_return':'stage_result',now);
}
// Shortest routes from actual row/column rings. In particular, do not move
// directly into a missing cell on the short last row or focus by command ID.
function stageRosterStep(count, from, to) {
  stageAssert(Number.isInteger(count)&&count>=70&&count<=94&&
    [from,to].every(n=>Number.isInteger(n)&&n>=0&&n<count),'Invalid selection grid');
  if(from===to) return null;
  const queue=[from],seen=new Map([[from,null]]);
  for(let n=0;n<queue.length;n++) {
    const cell=queue[n],col=cell%10,left=cell-col,right=Math.min(left+9,count-1);
    const bottom=col+10*Math.floor((count-1-col)/10);
    for(const [mask,next] of [[16,cell===bottom?col:cell+10],[1,cell===col?bottom:cell-10],
      [4,cell===right?left:cell+1],[64,cell===left?right:cell-1]]) {
      if(seen.has(next)) continue;
      const first=seen.get(cell)||{mask,next};
      if(next===to) return first;
      seen.set(next,first);
      queue.push(next);
    }
  }
  throw new Error('Unreachable actor '+to);
}

let bgRoster=null,bgRosterPending=null;
function bgStageChooseActor(sys,now) {
  const menu=bgTemplateActorMenu();
  if(menu.isNull()||bgU32(0x879A10)!==64) return;
  const focus=sys.add(0x24).readPointer();
  if(focus.isNull()||!focus.readPointer().equals(bgGlobal(0x7E8194))) return;
  const current=focus.add(0x9C).readS32(),actor=focus.add(0x1A0).readS32();
  if(!bgTemplateSelected(sys,current)) return;
  if(bgRosterPending) {
    if(current===bgRosterPending.from&&now<bgRosterPending.deadline) return;
    stageAssert(current===bgRosterPending.to,'Direction stopped at '+current+', expected '+bgRosterPending.to);
    bgEmit('background_roster_move',{from:bgRosterPending.from,mask:bgRosterPending.mask,to:current,actor});
    bgRosterPending=null;
  }
  if(!bgRoster) {
    const rowCount=menu.add(0x164).readPointer().sub(menu.add(0x160).readPointer()).toInt32()/12;
    const buttons=[];
    for(let command=697;command<=790;command++) {
      const item=bgTemplateButton(command);
      if(item.isNull()||!item.readPointer().equals(bgGlobal(0x7E8194))) break;
      const field=offset=>item.add(offset).readS32();
      buttons.push({command,actor:field(0x1A0),unlock:field(0x1A4),x:field(0xA0),y:field(0xA4),
        group:field(0x148),ready:bgButtonAvailable(command)});
    }
    const matches=buttons.filter(b=>b.actor===bgStagePlan().player);
    stageAssert(matches.length===1,'Actor missing or repeated: '+bgStagePlan().player);
    bgRoster={count:buttons.length,command:matches[0].command};
    bgEmit('background_roster_grid',{rowCount,buttons,current,wanted:bgRoster.command});
  }
  const step=stageRosterStep(bgRoster.count,current-697,bgRoster.command-697);
  if(!step) {
    stageAssert(actor===bgStagePlan().player,'Actor identity changed at '+current);
    bgHellState.command=current;
    bgRoster=null;
    bgHellStage('stage_actor_focus',now,30000);
    return;
  }
  bgRosterPending={from:current,to:step.next+697,mask:step.mask,deadline:now+1500};
  bgHellPulse(step.mask,()=>!bgTemplateActorMenu().isNull()&&bgTemplateSelected(sys,current),'stage_actor_menu',now);
}
function bgStageDecision(sys,now) {
  const stage=bgStats.stage;
  if(backgroundPlan.camera&&bgCameraUi(sys,now)) return;
  if(backgroundPlan.upgrades&&bgUpgradeUi(sys,now)) return;
  stageAssert(bgPointer(0xBF240C).isNull(),'Unexpected native message during Hell stage verification');
  if(backgroundPlan.replay_slot&&bgCrossUi(sys,now)) return;
  if(stage==='boot'||stage==='hell_start_focus') bgHellUiDecision(sys,now);
  else if(stage==='hell_setup_wait') {
    if(backgroundPlan.quickExit&&bgStageOption(sys,now)) return;
    if(!bgHellMenuIs(0x100000000)||bgU32(0xCA9904)!==20) return;
    if(bgStageIndex===backgroundPlan.stages.length) {
      // Only request shutdown once the Hell setup has accepted UI input
      // again. The stage selector and its resources are still being built
      // on the first frame that displays the stage-list bit.
      if(bgButtonAvailable(3)||bgButtonAvailable(32)) bgStageQuit();
      return;
    }
    const wanted=bgStagePlan().player;
    if(wanted!==null&&bgU32(0x86CD54)!==wanted) {
      const command=[10,39].find(bgButtonAvailable);
      if(command!==undefined) {
        bgCommand(sys,command);
        bgEmit('background_command',{command,wanted});
        bgHellStage('stage_actor_menu',now,30000);
      }
      return;
    }
    const command=hellStartCommand([3,32].filter(bgButtonAvailable));
    if(command!==null) bgHellFocus(sys,command,'hell_start_focus',now);
  } else if(stage==='stage_actor_menu') {
    bgStageChooseActor(sys,now);
  } else if(stage==='stage_actor_focus') {
    const command=bgHellState.command;
    const selected=()=>!bgTemplateActorMenu().isNull()&&bgTemplateSelected(sys,command)&&
      bgTemplateButton(command).add(0x1A0).readS32()===bgStagePlan().player;
    if(selected()) bgHellPulse(0x100,selected,'stage_actor_wait',now);
  } else if(stage==='stage_actor_wait') {
    if(bgTemplateActorMenu().isNull()&&bgU32(0x86CD54)===bgStagePlan().player)
      bgHellStage('hell_setup_wait',now,60000);
  } else if(stage==='stage_back') {
    const ready=()=>bgHellMenuIs(0x200000000)&&!bgPointer(0xBE8628).isNull()&&
      bgPointer(0xBF2478).isNull()&&bgHellStageRows().some(row=>row.available);
    if(ready()) bgHellPulse(0x200,ready,'hell_setup_wait',now);
  } else if(stage==='hell_stage_wait') bgStageSelect(sys,now);
  else if(stage==='hell_stage_focus') bgStageConfirm(sys,now);
  else if(stage==='stage_result') bgStageDecline(now);
}
function bgStageUiTick(sys,now) {
  const frame=bgFrameCount.readU32();
  if(frame!==bgHellState.decisionFrame&&bgTaskSlot.readPointer().isNull()&&bgInputSlot.readU32()===0) {
    bgHellState.decisionFrame=frame;
    bgStageDecision(sys,now);
  }
  bgHellApplyUiInput();
}
function bgStageActivity(actor) {
  if(bgFailed||bgStats.stage!=='stage_battle'||actor.isNull()||actor.add(0x1594).readS32()!==2) return null;
  // A just-freed opening enemy address may be recycled for a reserve.
  const key=actor.add(0x1590).readS32()+'@'+actor.toString(),result=bgStageResult;
  if(!result.activity[key]) {
    const item=bgHellActor(actor);
    result.activity[key]=stageActivity(item.slot,item.meka,actor.toString(),bgU32(0x870CA0));
  }
  return result.activity[key];
}
function bgStageCpu(cpu) {
  const actor=cpu.add(4).readPointer(),item=bgStageActivity(actor);
  if(item) stageAssert(actor.add(0x183C).readPointer().equals(cpu)&&!cpu.add(24).readPointer().isNull(),
    'CCpu and its live actor are no longer paired');
  if(item) {
    const profile=cpu.add(20).readS32();
    if(item.profile===undefined) {
      item.profile=profile;
      const selected=bgStageResult.selectedProfiles[item.slot];
      stageAssert(selected===undefined||selected===profile,'CPU ignored the selected AI profile at slot '+item.slot);
    }
    if(item.profile!==profile) item.lastProfile=profile;
  }
  return item;
}
function bgStageObserve() {
  // 79E265 is the CallScript call site. A load succeeds only if 6E8450
  // located the requested entry, after the filename was resolved at 77FC86.
  bgListeners.push(Interceptor.attach(bgAddr('stage_load'),{
    onEnter() {
      if(bgStats.stage==='hell_wait_battle'&&this.returnAddress.equals(bgGlobal(0x79E26A)))
        this.entry=this.context.edi.toInt32();
    },
    onLeave(result) {
      if(this.entry===undefined) return;
      try {
        const load={entry:this.entry,loaded:(result.toInt32()&255)===1,script:bgStageScript()};
        bgStageResult.loads.push(load);
        bgEmit('background_stage_load',load);
        if([1000,1002,1003].includes(this.entry))
          stageAssert(load.loaded&&bgU32(0xCA95F0)===this.entry,
            'Wrong Hell script or entry '+JSON.stringify(load));
      } catch(error) { bgFail(error.message); }
    }
  }));
  bgListeners.push(Interceptor.attach(bgAddr('stage_deploy'),{
    onEnter(args) {
      if(bgStats.stage!=='hell_wait_battle') return;
      const [slot,team,meka,flags,x,y,z,angle]=Array.from({length:8},(_,i)=>args[i].toInt32());
      this.item={slot,team,meka,flags,x,y,z,angle};
    },
    onLeave(result) {
      if(!this.item) return;
      this.item.accepted=(result.toInt32()&255)===1;
      bgStageResult.deployments.push(this.item);
      bgEmit('background_stage_deploy',this.item);
    }
  }));
  bgListeners.push(Interceptor.attach(bgAddr('stage_reserve'),{
    onEnter(args) {
      if(bgStats.stage!=='hell_wait_battle') return;
      const [slot,team,meka,flags]=Array.from({length:4},(_,i)=>args[i].toInt32());
      bgStageResult.reserves.push({slot,team,meka,flags});
    }
  }));
  bgListeners.push(Interceptor.attach(bgAddr('stage_queue'),{
    onEnter(args) {
      if(bgStats.stage!=='hell_wait_battle') return;
      const [remaining,delay,slot]=Array.from({length:3},(_,i)=>args[i].toInt32());
      this.item={remaining,delay,slot};
    },
    onLeave(result) {
      if(this.item) bgStageResult.queue.push({...this.item,accepted:!result.isNull()});
    }
  }));
  // Script opcode 573 calls 677F70 -> 62CB80(CUnit, profile).
  bgListeners.push(Interceptor.attach(bgAddr('stage_profile'),{
    onEnter(args) {
      if(bgStats.stage!=='hell_wait_battle') return;
      try {
        const unit=this.context.ecx;
        if(unit.add(40).readS32()===2) bgStageResult.selectedProfiles[unit.add(32).readS32()]=args[0].toInt32();
      } catch(error) { bgFail('CPU profile: '+error.message); }
    }
  }));
  // A fast KO can remove the player before the next input sample. Read
  // HP where the game tests the timer and independently observe final
  // removal *after* the revival check. Never change combat state.
  bgListeners.push(Interceptor.attach(bgAddr('stage_death'),function() {
    try {
      if(bgStats.stage!=='stage_battle') return;
      const actor=this.context.esi,r=bgStageResult;
      if(typeof bgNightmareLife==='function') bgNightmareLife(actor,false);
      if(r.playerDeathCounter!==null||!actor.equals(bgPointer(0x86CF88))||
         actor.toString()!==r.player||actor.add(0x161C).readS32()!==0) return;
      r.playerHp=0;
      r.playerDeathCounter=bgU32(0x870CA0);
      bgEmit('background_stage_zero',{counter:r.playerDeathCounter,timer:this.context.eax.toInt32()});
    } catch(error) { bgFail('Player zero HP: '+error.message); }
  }));
  bgListeners.push(Interceptor.attach(bgAddr('stage_exit'),{
    onEnter() {
      try {
        if(bgStats.stage!=='stage_battle') return;
        const actor=this.context.ecx,r=bgStageResult;
        if(typeof bgNightmareLife==='function') bgNightmareLife(actor,true);
        if(!actor.equals(bgPointer(0x86CF88))||actor.toString()!==r.player) return;
        if(actor.add(0x161C).readS32()!==0) return;
        stageAssert(r.playerDeathCounter!==null,'Removed player without a zero-HP observation');
        r.playerExitCounter=bgU32(0x870CA0);
        bgEmit('background_stage_exit',{counter:r.playerExitCounter,zero:r.playerDeathCounter});
      } catch(error) { bgFail('Player removal: '+error.message); }
    }
  }));
  // 61BCB0 calls the actual CCpu update at 6604C0. Type 2 at 660120
  // selects an attack node; an accepted choice need not become a START.
  bgListeners.push(Interceptor.attach(bgAddr('stage_cpu'),{
    onEnter() {
      try {
        const item=bgStageCpu(this.context.ecx);
        if(item) ++item.cpuTicks;
      } catch(error) { bgFail('CPU update: '+error.message); }
    }
  }));
  bgListeners.push(Interceptor.attach(bgAddr('stage_choose'),{
    onEnter(args) {
      if(args[0].toInt32()!==2) return;
      try { this.item=bgStageCpu(this.context.ecx); }
      catch(error) { bgFail('CPU choice: '+error.message); }
    },
    onLeave(result) {
      const item=this.item;
      if(!item) return;
      ++item.attackChecks;
      const node=result.toInt32();
      if(node<0) return;
      ++item.attackChoices;
      if(!item.nodes.includes(node)) item.nodes.push(node);
    }
  }));
  // 620A66 committed the active id, independently of the AI's intent.
  // This is an instruction inside 6208D0. Only use Frida's instruction
  // probe form here: a function hook would track a non-return stack slot.
  bgListeners.push(Interceptor.attach(bgAddr('stage_start'),function() {
      try {
        const actor=this.context.esi;
        if(bgStats.stage==='hell_wait_battle'&&bgStageResult&&actor.add(0x1594).readS32()===2) {
          const early=bgStageResult.beforeControl??=[];
          if(early.length<16) early.push({slot:actor.add(0x1590).readS32(),weapon:this.context.ebx.toInt32(),counter:bgU32(0x870CA0)});
        }
        const item=bgStageActivity(actor);
        if(!item) return;
        const weapon=this.context.ebx.toInt32(),counter=bgU32(0x870CA0);
        stageAssert(weapon>=0&&actor.add(0x18DC).readS32()===weapon,'Unexpected enemy START');
        if(++item.starts===1) item.firstStart=counter;
        // Count actual committed actions, including repeated use of the same
        // weapon. Distance here is a launch distance, not proof of a hit.
        const target=bgPointer(0x86CF88);
        if(counter-bgStageResult.firstCounter<=600&&!target.isNull()) {
          const dx=actor.add(0xA0).readS32()-target.add(0xA0).readS32();
          const dy=actor.add(0xA4).readS32()-target.add(0xA4).readS32();
          item.openingStarts=(item.openingStarts||0)+1;
          if(dx*dx+dy*dy>=250*250) item.distantStarts=(item.distantStarts||0)+1;
        }
        if(!item.weapons.includes(weapon)) {
          item.weapons.push(weapon);
          bgEmit('background_stage_start',{slot:item.slot,meka:item.meka,weapon,counter,actor:item.actor});
        }
      } catch(error) { bgFail('Enemy START: '+error.message); }
  }));
}
// Reading the combat stream object verifies the actual game lookup, separate
// from the command that requested the track. Audio stays muted throughout.
function bgStageMusic() {
  const cue=bgGlobal(0xCA9764).readS32(),owner=bgPointer(0xBE88E4);
  const table=bgPointer(0xCB6C04),length=bgPointer(0xCB6C08).sub(table).toInt32()/64;
  const report={cue,length,stream:false};
  if(cue<0||cue>=length||table.isNull()||owner.isNull()) return report;
  const row=table.add(cue*64),size=row.add(20).readU32(),cap=row.add(24).readU32();
  if(size>0&&size<=64&&size<=cap) report.file=bgStageText(cap<16?row.add(4):row.add(4).readPointer(),size);
  report.loop=row.add(56).readS32();
  report.playerCue=owner.add(156).readS32();
  const stream=owner.add(256).readPointer();
  report.stream=!stream.isNull()&&!stream.add(28).readPointer().isNull();
  return report;
}
function bgStageInput() {
  if(bgFailed) return;
  if((backgroundPlan.waveTrial||backgroundPlan.scoreTrial)&&bgHellState.victory&&['stage_back','hell_stage_wait'].includes(bgStats.stage)) {
    bgWaveVictoryInput(bgHellState.victory,Date.now());
    return;
  }
  if(!['hell_wait_battle','stage_battle'].includes(bgStats.stage)) return;
  try {
    if(bgStats.stage==='hell_wait_battle'&&typeof bgOpeningSample==='function')
      bgOpeningSample(bgStagePlan(),bgStageResult);
    if(!bgHellBattleReady()) return;
    const r=bgStageResult,p=bgStagePlan(),counter=bgU32(0x870CA0),map=bgPointer(0x86CE00);
    if(r.lastCounter===counter) return;
    stageAssert(!map.isNull()&&bgU32(0xCA7538)===p.row&&bgU32(0xCA7540)===p.level&&
      map.add(0x38).readS32()===p.mapId,'Selected stage, rank or actual battle map changed');
    if(r.initial===null) {
      const actors=bgHellReadActors(),player=bgPointer(0x86CF88).toString();
      Object.assign(r,{row:bgU32(0xCA7538),rank:bgU32(0xCA7540),map:map.add(0x38).readS32(),
        initial:actors,player,firstCounter:counter,
        replayMode:bgU32(0x86CD24),replayExitTag:bgU32(0x8701D4),liveExitFlags:bgU32(0x8755AC)});
      if(backgroundPlan.upgrades) bgUpgradeReadback(r);
      bgEmit('background_stage_initial',{...r});
      stageCheckScene(p,r,actors,player,r.playerMeka,backgroundPlan.stages[bgStageIndex-1]);
      bgHellStage('stage_battle',Date.now(),540000);
    }
    stageAssert(counter>r.lastCounter||r.lastCounter===null,'Recording counter moved backwards');
    r.lastCounter=counter;
    if(typeof bgNightmareFrame==='function') bgNightmareFrame(p,r,counter);
    if(backgroundPlan.waveTrial||backgroundPlan.scoreTrial) bgWaveTrial(r,counter);
    if(typeof bgAirTrial==='function') bgAirTrial(r,counter);
    if(typeof bgStrikeTrial==='function') bgStrikeTrial(r,counter);
    if(!r.radar&&counter-r.firstCounter>=60) {
      if(p.bgm!==undefined) {
        r.music=bgStageMusic();
        bgEmit('background_stage_music',{slot:p.slot,counter,expected:p.bgm,...r.music});
      }
      r.radar=bgStageRadar();
      bgEmit('background_stage_radar',{slot:p.slot,counter,...r.radar});
    }
    const own=bgPointer(0x86CF88);
    if(own.isNull()) {
      stageAssert(r.playerDeathCounter!==null,'Lost live Hell player');
      return;
    }
    stageAssert(own.toString()===r.player,'Hell player changed');
    r.playerHp=own.add(0x161C).readS32();
    if(r.firstDamageCounter===undefined&&r.playerHp<r.initial.find(a=>a.actor===r.player).hp)
      r.firstDamageCounter=counter;
    if(counter-r.firstCounter===600) r.hpAt600=r.playerHp;
    if(r.playerHp===0&&r.playerDeathCounter===null) r.playerDeathCounter=counter;
    if((counter-r.firstCounter)%15===0) {
      const actors=bgHellReadActors();
      for(const actor of actors.filter(a=>a.team===2)) {
        const first=r.initial.find(a=>a.slot===actor.slot&&a.actor===actor.actor);
        if(!first&&!r.reinforcements.some(a=>a.slot===actor.slot&&a.actor===actor.actor))
          r.reinforcements.push({...actor,counter});
        if(first&&!r.movement.some(a=>a.actor===actor.actor)&&(actor.xRaw!==first.xRaw||actor.yRaw!==first.yRaw))
          r.movement.push({slot:actor.slot,actor:actor.actor,counter,xRaw:actor.xRaw,yRaw:actor.yRaw});
      }
      if((counter-r.firstCounter)%120===0) bgEmit('background_stage_sample',{slot:p.slot,counter,actors});
    }
  } catch(error) { bgFail('Hell stage observation: '+error.message); }
}
function bgStageQuit() {
  bgStats.stage='completed';
  bgEmit('background_complete',{...bgStats,stageCount:bgStageIndex});
  bgQuit(0);
}
function bgStageFinish(reason) {
  if(typeof bgNightmareFinish==='function') bgNightmareFinish(bgStageResult);
  const result=stageSummary({...bgStageResult,reason});
  bgEmit('background_stage_result',{result});
  if(backgroundPlan.waveTrial||backgroundPlan.scoreTrial) {
    const w=result.nightmareWaves;
    const scored=backgroundPlan.scoreTrial&&result.score?.populations.some(p=>p.present<3);
    // The disabled result overlay also appears after partial kills on a loss.
    const cleared=result.playerHp>0&&w&&w.refills.length===result.reserves.length&&w.remaining===0;
    bgHellState.victory=scored||cleared
      ? {slot:result.slot,after:Date.now()+2500,pulses:0} : null;
  }
  bgStageResult=null;
  ++bgStageIndex;
  if(reason==='sample') {
    bgStageQuit();
    return;
  }
  const done=bgStageIndex===backgroundPlan.stages.length;
  const change=done||bgStagePlan().player!==null&&bgStagePlan().player!==bgU32(0x86CD54);
  bgHellStage(bgHellMenuIs(0x100000000)?'hell_setup_wait':change?'stage_back':'hell_stage_wait',Date.now(),90000);
}
function bgStagePoll(now) {
  if(bgStats.stage==='completed') return;
  stageAssert(now<bgHellState.deadline,'Hell stage timeout at '+bgStats.stage);
  if(backgroundPlan.replay_slot&&bgCrossPoll(now)) return;
  if(bgStats.stage==='stage_battle') {
    const r=bgStageResult;
    if(backgroundPlan.frames>0&&r.lastCounter-r.firstCounter>=backgroundPlan.frames) {
      bgStageFinish('sample');
      return;
    }
    if(bgU8(0x870C9C)===0) {
      r.endCounter=bgU32(0x870CA0);
      bgHellStage('stage_result',now,90000);
    }
  }
  if(['stage_result','stage_return'].includes(bgStats.stage)&&bgPointer(0xBF2478).isNull()&&
     (bgHellMenuIs(0x100000000)||bgHellMenuIs(0x200000000))) bgStageFinish('returned_to_menu');
}
if(typeof backgroundPlan!=='undefined'&&backgroundPlan.mode==='hell_stages') {
  bgHellState={deadline:bgStarted+120000,decisionFrame:-1,command:-1,inputCheck:null};
  bgStageObserve();
  if(typeof bgNightmareObserve==='function') bgNightmareObserve();
  bgStageDamageObserver();
  if(backgroundPlan.replay_slot) bgCrossObserve();
}
