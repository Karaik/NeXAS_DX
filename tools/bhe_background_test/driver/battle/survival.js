'use strict';
// Standard Survival (outerMode 1). Read the naturally generated wave table,
// then choose an already unlocked stage using only ordinary private UI input.
function survivalAssert(ok,message) {
  if(!ok) throw new Error(message);
}
function survivalRow(page,highest) {
  survivalAssert(Number.isInteger(page)&&page>=0&&Number.isInteger(highest)&&highest>=6&&page<highest,
    'Stage 6 needs an existing Survival record');
  return page>5?null:623+5-page;
}
// Command 0 pages up if the private neutral pointer is above the thumb.
// This is the game's 7A5320 -> 467340 -> 799920 path. The row arrow only
// scrolls two floors, causing hundreds of portrait rebuilds on a late save.
function survivalPageUp(page,scroll,visible,thumb,pointerY) {
  return page>5&&scroll===page&&visible>=6&&visible<=32&&thumb>=0&&pointerY<0;
}
function survivalScene(mode,index,map,wanted,actual,enemies) {
  survivalAssert(mode===1&&index===5&&map===373,'Expected ordinary Survival stage 6 on BHE map 373');
  survivalAssert(wanted===actual,'Selected Survival unit did not reach combat');
  survivalAssert(enemies.length===1&&enemies[0].team===2&&enemies[0].meka===103,
    'Expected the new Akao enemy in the native Survival wave');
}
const survivalState={selected:[],grid:null,prepared:false,wave:null,first:null,enemyActor:null,
  cpuTicks:0,starts:0,profile:null,firstAttack:null,scroll:null};
function survivalStatus() {
  return {survival:{highest:bgU32(0x874ED4),current:bgU32(0x86CD54),row:bgGlobal(0xCA7514).readS32(),
    page:bgU32(0x8774E8),selected:survivalState.selected.length,dialog:bgPointer(0xBF2478).toString(),
    buttons:[5,10,34,39,623,628,790].filter(bgButtonAvailable)}};
}
function survivalPlayer() { return backgroundPlan.players[survivalState.selected.length]; }
function survivalSetup() {
  return bgU32(0x86CD5C)===1&&bgHellMenuIs(0x4000000)&&(bgU32(0xCA9904)&2)!==0;
}
function survivalRoster(sys,now) {
  if(bgTemplateActorMenu().isNull()||bgU32(0x879A10)!==64) return;
  const actors=[];
  for(let id=697+70;id<=790;id++) {
    const b=bgTemplateButton(id);
    if(b.isNull()||!b.readPointer().equals(bgGlobal(0x7E8194))) return;
    actors.push(b.add(0x1A0).readS32());
  }
  survivalAssert(actors.every((actor,index)=>actor===103+index),'Incorrect Survival roster');
  if(!survivalState.grid) {
    survivalState.grid=actors;
    bgEmit('survival_roster',{actors});
  }
  const command=697+70+actors.indexOf(survivalPlayer());
  bgHellFocus(sys,command,'survival_actor_focus',now);
}
function survivalWave(index) {
  // 602EF0 writes floor records of 32 bytes. At +20/+24 is the range
  // of 20-byte [actor, CPU level, reserve count, AI, voice] rows.
  const begin=bgPointer(0x8760A4),end=bgPointer(0x8760A8);
  const bytes=end.sub(begin).toInt32();
  survivalAssert(!begin.isNull()&&bytes%32===0&&bytes/32>index,'Missing generated Survival floor');
  const row=begin.add(32*index),a=row.add(20).readPointer(),b=row.add(24).readPointer();
  const length=b.sub(a).toInt32()/20;
  survivalAssert(!a.isNull()&&Number.isInteger(length)&&length>0&&length<=16,'Invalid Survival wave length');
  return {floor:index+1,mapId:row.readS32(),bgm:row.add(4).readS32(),
    generated:Array.from({length},(_,i)=>Array.from({length:5},(_,k)=>a.add(i*20+4*k).readS32()))};
}
// The menu may generate more floors than are currently unlocked. Record
// at most one 492-map rotation. These are generated lineups, not claims
// that the corresponding battles have all been played through.
function survivalRotation() {
  const start=bgPointer(0x8760A4),end=bgPointer(0x8760A8);
  const total=end.sub(start).toInt32()/32;
  survivalAssert(!start.isNull()&&Number.isInteger(total)&&total>=6,'Invalid Survival rotation');
  const maps=[],firstSeen={},incomplete=[];
  const floors=Math.min(total,492*5);
  for(let n=0;n<floors;n++) {
    const row=start.add(32*n),map=row.readS32();
    if(n%5===0) maps.push(map);
    else if(maps[maps.length-1]!==map) incomplete.push(n+1);
    const a=row.add(20).readPointer(),b=row.add(24).readPointer();
    const count=b.sub(a).toInt32()/20;
    if(a.isNull()||!Number.isInteger(count)||count<=0||count>64) {
      incomplete.push(n+1);
      continue;
    }
    for(let i=0;i<count;i++) {
      const actor=a.add(20*i).readS32();
      if(actor>=103&&actor<=126&&firstSeen[actor]===undefined) firstSeen[actor]=n+1;
    }
  }
  return {total,floors,maps,firstSeen,incomplete};
}
function survivalSelectFloor(sys,now) {
  const menu=bgPointer(0xBE8598);
  if(!bgHellMenuIs(0x8000000000)||menu.isNull()||bgU32(0x879A10)!==64) return;
  const highest=menu.add(280).readS32(),page=bgU32(0x8774E8);
  if(survivalState.scroll!==null) {
    if(page===survivalState.scroll) return;
    survivalAssert(page<survivalState.scroll,'Survival page moved in the wrong direction');
    survivalState.scroll=null;
  }
  const command=survivalRow(page,highest);
  if(command===null) {
    const bar=bgPointer(0xBE9124);
    const full=!bar.isNull()&&survivalPageUp(page,bar.add(396).readS32(),bar.add(400).readS32(),
      bar.add(384).readS32(),bgGlobal(0x876F88).readS32());
    const previous=full?0:[1,75].find(bgButtonAvailable);
    if(previous!==undefined) {
      survivalState.scroll=page;
      bgCommand(sys,previous);
      bgEmit('background_command',{command:previous,page});
    }
    return;
  }
  const button=bgTemplateButton(command);
  if(button.isNull()||button.add(536).readS32()!==6||!bgButtonAvailable(command)) return;
  const generated=survivalWave(5);
  bgEmit('survival_floor',{...generated,page,command,highest,rotation:survivalRotation()});
  survivalAssert(generated.mapId===373&&generated.generated.length===1&&generated.generated[0][0]===103,
    'The game did not load the expected new floor 6');
  bgHellFocus(sys,command,'survival_floor_focus',now);
}
function survivalDecision(sys,now) {
  const stage=bgStats.stage;
  if(stage==='completed'||stage==='survival_battle'||stage==='survival_enter') return;
  survivalAssert(bgPointer(0xBF240C).isNull(),'Unexpected Survival message');
  if(stage==='boot') {
    // SelectGameMode.dat row 5 = ordinary Survival. The same command ID
    // doubles as the last roster button; never confuse those two widgets.
    const button=bgTemplateButton(790);
    if(!button.isNull()&&!button.readPointer().equals(bgGlobal(0x7E8194))&&
        button.add(0x198).readU8()===0&&bgButtonAvailable(790)) {
      bgCommand(sys,790);
      bgEmit('background_command',{command:790});
      bgHellStage('survival_setup',now,60000);
    }
  } else if(stage==='survival_setup') {
    if(!survivalSetup()) return;
    survivalAssert(bgU32(0x874ED4)>=6,'The isolated save has not reached Survival floor 6');
    if(survivalPlayer()!==undefined) {
      const command=[10,39].find(bgButtonAvailable);
      if(command!==undefined) {
        bgCommand(sys,command);
        bgEmit('background_command',{command,wanted:survivalPlayer()});
        bgHellStage('survival_actor',now,30000);
      }
    } else {
      const start=[5,34].find(bgButtonAvailable);
      if(start!==undefined) bgHellFocus(sys,start,'survival_start_focus',now);
    }
  } else if(stage==='survival_actor') {
    survivalRoster(sys,now);
  } else if(stage==='survival_actor_focus') {
    const command=bgHellState.command;
    const selected=()=>!bgTemplateActorMenu().isNull()&&bgTemplateSelected(sys,command)&&
      bgTemplateButton(command).add(0x1A0).readS32()===survivalPlayer();
    if(selected()) bgHellPulse(0x100,selected,'survival_actor_wait',now);
  } else if(stage==='survival_actor_wait') {
    if(!bgTemplateActorMenu().isNull()||!survivalSetup()||bgU32(0x86CD54)!==survivalPlayer()) return;
    const actor=bgU32(0x86CD54);
    survivalState.selected.push(actor);
    bgEmit('survival_selected',{actor});
    bgHellStage('survival_setup',now,30000);
  } else if(stage==='survival_start_focus') {
    const selected=()=>survivalSetup()&&bgTemplateSelected(sys,bgHellState.command);
    if(selected()) bgHellPulse(0x100,selected,'survival_floor_menu',now);
  } else if(stage==='survival_floor_menu') {
    if(!bgPointer(0xBF2478).isNull()) throw new Error('Use an isolated Config.dat without a suspended run');
    survivalSelectFloor(sys,now);
  } else if(stage==='survival_floor_focus') {
    const command=bgHellState.command;
    const selected=()=>bgHellMenuIs(0x8000000000)&&!bgPointer(0xBE8598).isNull()&&
      bgTemplateSelected(sys,command)&&bgTemplateButton(command).add(536).readS32()===6&&bgU32(0xCA7514)===5;
    if(selected()) bgHellPulse(0x100,selected,'survival_confirm',now);
  } else if(stage==='survival_confirm') {
    // Kind 22 only. Price is computed by 5D1C80 as five coins per preceding
    // floor; the game consumes 25 coins from its isolated copy only.
    if(bgHellDialogKind()===null) return;
    survivalAssert(bgU32(0xCA7514)===5&&bgU32(0x86CD5C)===1&&bgU32(0x876F54)===0x200000,
      'Unexpected Survival restart context');
    if(bgHellConfirm(sys,22,'survival_enter',now)) bgEmit('survival_confirm',{kind:22,floor:6});
  }
}
function bgStageUiTick(sys,now) {
  const frame=bgFrameCount.readU32();
  if(frame!==bgHellState.decisionFrame&&bgTaskSlot.readPointer().isNull()&&bgInputSlot.readU32()===0) {
    bgHellState.decisionFrame=frame;
    survivalDecision(sys,now);
  }
  bgHellApplyUiInput();
}
function survivalObserve() {
  bgListeners.push(Interceptor.attach(bgAddr('survival_wave'),{onEnter(args) {
    if(bgStats.stage!=='survival_enter') return;
    const index=args[0].toInt32();
    if(index!==5) { bgFail('Unexpected native Survival stage '+index);return; }
    survivalState.wave=index;
    bgEmit('survival_wave',{index});
  }}));
  bgListeners.push(Interceptor.attach(bgAddr('stage_cpu'),{onEnter() {
    if(bgStats.stage!=='survival_battle') return;
    try {
      const cpu=this.context.ecx,actor=cpu.add(4).readPointer();
      if(actor.toString()!==survivalState.enemyActor) return;
      survivalAssert(actor.add(0x183C).readPointer().equals(cpu)&&!cpu.add(24).readPointer().isNull(),
        'Survival CPU is disconnected');
      const profile=cpu.add(20).readS32();
      survivalAssert(profile===0,'Survival selected a non-default CPU');
      survivalState.profile=profile;
      survivalState.cpuTicks++;
    } catch(e) { bgFail('Survival CPU: '+e.message); }
  }}));
  bgListeners.push(Interceptor.attach(bgAddr('stage_start'),function() {
    if(bgStats.stage!=='survival_battle') return;
    try {
      const actor=this.context.esi;
      if(actor.toString()!==survivalState.enemyActor) return;
      const weapon=this.context.ebx.toInt32();
      survivalAssert(weapon>=0&&actor.add(0x18DC).readS32()===weapon,'Survival START mismatch');
      if(++survivalState.starts===1) survivalState.firstAttack={weapon,counter:bgU32(0x870CA0)};
    } catch(e) { bgFail('Survival attack: '+e.message); }
  }));
}
function bgStageInput() {
  if(bgFailed||bgStats.stage!=='survival_enter'||survivalState.wave!==5) return;
  try {
    const player=bgPointer(0x86CF88),map=bgPointer(0x86CE00);
    if(player.isNull()||map.isNull()||bgU32(0x86CE70)<2||!bgPointer(0xBE8598).isNull()) return;
    const actors=bgHellReadActors(),own=actors.find(a=>a.actor===player.toString()&&a.team===1);
    const enemies=actors.filter(a=>a.team===2);
    if(!own||enemies.length===0) return;
    const mode=bgU32(0x86CD5C),index=bgU32(0xCA7514),mapId=map.add(0x38).readS32();
    survivalScene(mode,index,mapId,survivalState.selected[survivalState.selected.length-1],own.meka,enemies);
    const first={outerMode:mode,floor:index+1,mapId,player:own.meka,actors,
      hpMax:player.add(0x1618).readS32(),boosterMax:player.add(0x192C).readS32(),
      plugins:Array.from({length:5},(_,i)=>bgU32(0x8755AC+4*i)),
      frame:bgFrameCount.readU32(),counter:bgU32(0x870CA0)};
    survivalState.first=first;
    survivalState.enemyActor=enemies[0].actor;
    bgEmit('survival_initial',first);
    bgHellStage('survival_battle',Date.now(),60000);
  } catch(e) { bgFail('Survival scene: '+e.message); }
}
function bgStagePoll(now) {
  if(bgStats.stage==='completed') return;
  survivalAssert(now<bgHellState.deadline,'Survival timeout at '+bgStats.stage);
  if(bgStats.stage!=='survival_battle') return;
  const s=survivalState,frames=(bgFrameCount.readU32()-s.first.frame)>>>0;
  if(frames<backgroundPlan.frames) return;
  const map=bgPointer(0x86CE00);
  survivalAssert(bgU32(0x86CD5C)===1&&!map.isNull()&&map.add(0x38).readS32()===373,
    'Survival changed scene during the sample');
  survivalAssert(s.cpuTicks>0&&s.profile===0,'Expected live Survival CPU ticks');
  const result={player:s.first.player,floor:6,mapId:373,frames,enemy:103,enemyActor:s.enemyActor,
    profile:s.profile,cpuTicks:s.cpuTicks,starts:s.starts,firstAttack:s.firstAttack,counter:bgU32(0x870CA0)};
  bgEmit('survival_result',result);
  bgStats.stage='completed';
  bgEmit('background_complete',{...bgStats,survival:result});
  bgQuit(0);
}
if(typeof backgroundPlan!=='undefined'&&backgroundPlan.survival===true) {
  bgHellState={deadline:bgStarted+120000,decisionFrame:-1,command:-1,inputCheck:null};
  survivalObserve();
}
