'use strict';
// Verified original Hell scenes: pure decisions below, the existing native UI glue follows.
function hellStartCommand(available) {
  return [3,32].find(command=>available.includes(command))??null;
}
function hellStageChoice(rows,pageStart,target={stage_row:6,stage_unlock_id:157},count=100) {
  if(!Number.isInteger(count)||!Number.isInteger(pageStart)||pageStart<0||pageStart>=count) throw new Error('Invalid Hell stage page');
  // 541DD0 rebuilds record identities after a native scroll; wait for that work.
  if(rows.some(row=>row.row!==pageStart+row.command-668)) return null;
  const wanted=target.stage_row,unlockId=target.stage_unlock_id;
  const matches=rows.filter(row=>row.row===wanted);
  if(matches.length>1) throw new Error('Hell stage identity is ambiguous');
  if(matches.length===1) {
    const row=matches[0];
    if(row.unlockId!==unlockId) throw new Error('Hell stage record identity changed');
    if(row.unlockState!==0) throw new Error('Hell stage unlock state is '+row.unlockState+'; no purchase or bypass');
    return row.available?{kind:'row',command:row.command,row:wanted}:null;
  }
  return wanted<pageStart?{kind:'previous'}:wanted>=pageStart+8?{kind:'next'}:null;
}
function hellWalkMekaList(head,count,readNode) {
  if(!Number.isInteger(count)||count<0||count>64) throw new Error('Invalid native CMeka count');
  const first=readNode(head,true),actors=[],seen=new Set();
  let node=first.next,previous=head;
  while(node!==head) {
    if(seen.has(node)||actors.length>=count) throw new Error('Native CMeka count or chain cycle changed');
    seen.add(node);
    const item=readNode(node,false);
    if(item.previous!==previous) throw new Error('Native CMeka backward link mismatch');
    actors.push(item.actor);previous=node;node=item.next;
  }
  if(actors.length!==count) throw new Error('Native CMeka count does not match the closed chain');
  if(first.previous!==previous) throw new Error('Native CMeka head link mismatch');
  return actors;
}
function hellVerifyActors(actors,expected,player,label='Hell554') {
  if(actors.length!==expected.length) throw new Error(label+' initial CMeka count mismatch');
  const pointers=new Set(),slots=new Set();
  for(const actor of actors) {
    if(!actor.actor||actor.actor==='0x0'||pointers.has(actor.actor)||slots.has(actor.slot))
      throw new Error(label+' requires distinct CMeka pointers and slots');
    pointers.add(actor.actor);slots.add(actor.slot);
    const identity=expected.find(item=>item.slot===actor.slot);
    if(!identity||identity.team!==actor.team||identity.meka!==actor.meka||actor.hp<=0)
      throw new Error(label+' actual actor, team, meka or alive state mismatch');
    if(actor.slot===0&&actor.actor!==player) throw new Error(label+' player pointer mismatch');
  }
}
function hellRecordingReady(state) {
  return state.outerMode===4&&state.mode===6&&state.uiState===1&&state.menu==='0'&&
    state.replayMode===1&&state.record===1&&state.play===0&&state.preview===0&&state.phase===0&&state.managerMatches===true;
}
function hellApproachFriend(actors,player) {
  const own=actors.find(actor=>actor.actor===player);
  if(!own||own.hp<=0) return 0;
  const friends=actors.filter(actor=>actor.actor!==player&&actor.team===own.team&&actor.hp>0);
  friends.sort((a,b)=>(a.xRaw-own.xRaw)**2+(a.yRaw-own.yRaw)**2-(b.xRaw-own.xRaw)**2-(b.yRaw-own.yRaw)**2);
  const friend=friends[0];
  // CMeka getters 42CE90/42CE80/42CDE0 expose integer world positions here.
  if(!friend||Math.abs(friend.zRaw-own.zRaw)>80) return 0;
  const dx=friend.xRaw-own.xRaw,dy=friend.yRaw-own.yRaw;
  if(dx*dx+dy*dy<=48**2) return 0;
  return (Math.abs(dx)>24?(dx>0?4:64):0)|(Math.abs(dy)>24?(dy>0?16:1):0);
}
function hellEnemySituation(actors,player,targetCount=2,preferTarget=()=>false) {
  const own=actors.find(actor=>actor.actor===player),empty={ready:false,held:0,targets:[],outsideCount:0};
  if(!own||own.hp<=0) return {...empty,reason:'player_unavailable'};
  const distance=a=>(a.xRaw-own.xRaw)**2+(a.yRaw-own.yRaw)**2;
  const enemies=actors.filter(a=>a.actor!==player&&a.team!==own.team&&a.hp>0);
  const eligible=enemies.filter(a=>Math.abs(a.zRaw-own.zRaw)<=80).sort((a,b)=>distance(a)-distance(b));
  const preferred=targetCount===1?eligible.find(preferTarget):null;
  const pair=preferred?[preferred]:eligible.slice(0,targetCount);
  const targets=pair.map(a=>({actor:a.actor,slot:a.slot,meka:a.meka,
    hp:a.hp,xRaw:a.xRaw,yRaw:a.yRaw,zRaw:a.zRaw,distance:Math.sqrt(distance(a))}));
  const outsideCount=enemies.filter(a=>distance(a)>320**2||Math.abs(a.zRaw-own.zRaw)>320).length;
  if(pair.length<targetCount) return {...empty,targets,outsideCount,
    reason:targetCount===1?'no_grounded_enemy':'fewer_than_two_grounded_enemies'};
  if(own.active!==-1||own.control!==0) return {...empty,targets,outsideCount,reason:'player_busy'};
  if(pair.every(a=>distance(a)<=170**2)) return {ready:true,held:0,targets,outsideCount,reason:'in_range_ready'};
  const other=pair[pair.length-1];
  const dx=(pair[0].xRaw+other.xRaw)/2-own.xRaw,dy=(pair[0].yRaw+other.yRaw)/2-own.yRaw;
  const held=(Math.abs(dx)>16?(dx>0?4:64):0)|(Math.abs(dy)>16?(dy>0?16:1):0);
  return {ready:false,held,targets,outsideCount,reason:held?'approaching':'targets_separated'};
}
class HellInputSchedule {
  constructor(startCounter=0,scenario='hell554',attackWeapon=135,pairMeka=null) {
    if(!Number.isInteger(startCounter)||startCounter<0) throw new Error('Invalid input start counter');
    if(!['hell554','snow-pair','snow-group'].includes(scenario)) throw new Error('Unknown Hell input scenario');
    this.startCounter=startCounter;this.counter=startCounter-1;this.previousHeld=0;this.cached={edge:0,held:0};
    this.scenario=scenario;this.attempts=[];this.availableAt=startCounter;this.holdUntil=-1;this.settleSince=null;
    this.attackWeapon=attackWeapon;
    this.pairMeka=pairMeka;
    this.enemyMotion=new Map();
    this.nextObservationAt=startCounter+180;this.dashUntil=-1;this.dashRetryAt=startCounter;
    this.observedAttackCounters=[];this.previousActive=null;this.retryAt=startCounter;this.attemptState=null;
  }
  rememberEnemyMotion(counter,actors,player) {
    const own=actors.find(a=>a.actor===player),seen=new Set();
    if(!own) {this.enemyMotion.clear();return;}
    for(const actor of actors.filter(a=>a.actor!==player&&a.team!==own.team&&a.hp>0)) {
      const key=[actor.actor,actor.slot,actor.meka].join('/');seen.add(key);
      const points=(this.enemyMotion.get(key)||[]).filter(p=>counter-p.counter<=15);
      points.push({counter,x:actor.xRaw,y:actor.yRaw,z:actor.zRaw});this.enemyMotion.set(key,points);
    }
    for(const key of this.enemyMotion.keys()) if(!seen.has(key)) this.enemyMotion.delete(key);
  }
  movementWitness(targets,counter) {
    let witness=null;
    for(const actor of targets) {
      const points=this.enemyMotion.get([actor.actor,actor.slot,actor.meka].join('/'))||[];
      if(points.length<2) continue;
      const now=points[points.length-1],previous=points[points.length-2];
      const step=(now.x-previous.x)**2+(now.y-previous.y)**2;
      if(now.counter!==counter||previous.counter!==counter-1||step<=0) continue;
      for(const point of points) {
        const distance=(now.x-point.x)**2+(now.y-point.y)**2;
        if(distance<8**2||witness&&distance<=witness.distanceSquared) continue;
        witness={actor:actor.actor,slot:actor.slot,meka:actor.meka,fromCounter:point.counter,toCounter:counter,
          from:[point.x,point.y,point.z],to:[now.x,now.y,now.z],previousCounter:previous.counter,
          previous:[previous.x,previous.y,previous.z],distanceSquared:distance,stepDistanceSquared:step};
      }
    }
    return witness;
  }
  snowHeld(counter,actors,player) {
    if(this.attackWeapon===134&&this.attempts.length===0) {
      // The carrier follows Sou through the 36-frame windup. Throw before the two enemies close.
      if(counter<this.startCounter+4) return 0;
      const own=actors.find(a=>a.actor===player),situation=hellEnemySituation(actors,player);
      const sent=Boolean(own&&own.hp>0&&own.active===-1&&own.control===0&&situation.targets.length===2);
      this.attempts.push({attempt:1,counter,sent,requestedWeapon:134,targets:situation.targets,
        outsideCount:situation.outsideCount,reason:sent?'opening_throw':'opening_throw_unavailable'});
      this.availableAt=counter+420;
      if(sent) this.holdUntil=counter+4;
      return sent?0x100:0;
    }
    if(counter<this.holdUntil) return 0x100;
    if(this.attempts.length>=2||counter<this.availableAt) return 0;
    const situation=hellEnemySituation(actors,player);
    if(!situation.ready) this.settleSince=null;
    else if(this.settleSince===null) this.settleSince=counter;
    const sent=situation.ready&&counter-this.settleSince>=6&&counter-this.availableAt>=30;
    if(sent||counter-this.availableAt>=180) {
      this.attempts.push({attempt:this.attempts.length+1,counter,sent,requestedWeapon:this.attackWeapon,
        reason:situation.reason,targets:situation.targets,outsideCount:situation.outsideCount});
      this.availableAt=counter+420;this.settleSince=null;
      if(sent) {this.holdUntil=counter+4;return 0x100;}
      return 0;
    }
    return situation.held;
  }
  groupHeld(counter,actors,player) {
    if(counter<this.holdUntil) return 0x100;
    if(this.observedAttackCounters.length>=2||counter<this.availableAt) return 0;
    const own=actors.find(a=>a.actor===player);
    const situation=hellEnemySituation(actors,player,1,a=>this.movementWitness([a],counter)!==null);
    const free=own&&own.hp>0&&own.active===-1&&own.control===0;
    if(!free) this.attemptState=null;
    if(this.dashUntil>=0) {
      if(counter<this.dashUntil&&free&&!situation.ready) return 0x800;
      this.dashUntil=-1;this.dashRetryAt=counter+60;
      if(this.previousHeld&0x800) return 0;
    }
    const moving=this.movementWitness(situation.targets,counter);
    if(situation.ready&&!moving) situation.reason='no_recent_enemy_motion';
    const retryReady=counter>=this.retryAt||free&&own.state!==this.attemptState&&counter>this.holdUntil;
    const sent=situation.ready&&moving!==null&&counter-this.startCounter>=30&&retryReady;
    if(sent||counter>=this.nextObservationAt) {
      this.attempts.push({attempt:this.attempts.length+1,counter,sent,requestedWeapon:this.attackWeapon,
        reason:situation.reason,targets:situation.targets,outsideCount:situation.outsideCount,movementWitness:moving});
      this.nextObservationAt=counter+180;
      if(sent) {
        this.retryAt=counter+30;this.attemptState=own.state;this.holdUntil=counter+4;return 0x100;
      }
    }
    if(free&&![3,4].includes(own.state)&&situation.reason==='approaching'&&
       situation.targets[0].distance>220&&counter>=this.dashRetryAt) {
      this.dashUntil=counter+18;return 0x800;
    }
    return situation.held;
  }
  summary() {
    return {scenario:this.scenario,requestedWeapon:this.scenario==='hell554'?null:this.attackWeapon,
      ...(this.scenario==='snow-group'?{observed135Counters:[...this.observedAttackCounters]}:{}),
      attempts:this.attempts.map(x=>({...x,targets:x.targets.map(a=>({...a}))}))};
  }
  forCounter(counter,actors,player) {
    if(!Number.isInteger(counter)||counter<0) throw new Error('Invalid native recording counter');
    if(counter<this.startCounter) throw new Error('Native recording counter is before the input start');
    if(counter<this.counter) throw new Error('Native recording counter moved backward');
    if(this.counter>=0&&counter>this.counter+1) throw new Error('Native recording counter skipped an input decision');
    if(counter===this.counter) return {...this.cached};
    const own=actors.find(a=>a.actor===player);
    // BFE actors can attack one mobile target even if the second enemy is far away.
    const followOne=this.scenario==='snow-group'||(this.scenario==='snow-pair'&&own&&
      this.pairMeka!==null&&this.pairMeka===own.meka);
    if(followOne) {
      if(own&&own.active===this.attackWeapon&&this.previousActive!==null&&this.previousActive!==this.attackWeapon) {
        this.observedAttackCounters.push(counter);this.availableAt=counter+420;
        this.nextObservationAt=this.availableAt+180;
      }
      if(own) this.previousActive=own.active;
      if(this.observedAttackCounters.length<2) this.rememberEnemyMotion(counter,actors,player);
    }
    const relative=counter-this.startCounter,phase=relative%600;
    // The first pass leaves early Cool Gain free of B/C followups and later approach input.
    let held;
    if(this.scenario==='hell554') {
      held=relative<600?(phase>=30&&phase<=74?0x100:0):
        phase>=30&&phase<=33?0x200:phase>=90&&phase<=134?0x100:phase>=150&&phase<=153?0x400:0;
      if(held===0&&(phase<24||relative>=600&&phase>=180&&phase<270)) held=hellApproachFriend(actors,player);
      if(relative>=3600&&(phase>=300&&phase<=303||phase>=420&&phase<=423)) held=0x400;
    } else held=followOne?this.groupHeld(counter,actors,player):this.snowHeld(counter,actors,player);
    this.cached={edge:(held&~this.previousHeld)>>>0,held};
    this.previousHeld=held;this.counter=counter;
    return {...this.cached};
  }
  neutralForCounter(counter) {
    this.forCounter(counter,[],null);
    this.previousHeld=0;this.cached={edge:0,held:0};
    return {...this.cached};
  }
}
if(typeof module!=='undefined') module.exports={hellStartCommand,hellStageChoice,hellWalkMekaList,
  hellVerifyActors,hellRecordingReady,hellApproachFriend,hellEnemySituation,HellInputSchedule};

// The native adapter uses only shared UI buffers, pinned reads and the existing
// frame-after-return command queue. No actor, seed, recorder or native gate writes.
let bgHellState=null;
if(typeof backgroundPlan!=='undefined'&&backgroundPlan.mode==='hell_friendlies') {
  bgHellState={deadline:bgStarted+120000,decisionFrame:-1,command:-1,inputCheck:null,
    player:null,initial:null,schedule:new HellInputSchedule(),lastCounter:-1,row:null,
    file:null,fileStable:0,promptAccepted:false,saveAccepted:false,finalCounter:null,
    playerDeathObserved:false,playerDeathCounter:null,playerDepartureObserved:false,
    previousActive:null,observedWeaponActivations:[],observed135Activations:[],recordEndObjects:null};
}
function bgHellIsSnow() { return backgroundPlan.scenario==='snow-pair'||backgroundPlan.scenario==='snow-group'; }
function bgHellAttackWeapon() { return backgroundPlan.attack_weapon??135; }
function bgHellObjectCounts() { return {meka:bgU32(0x86CE70),tama:bgU32(0x86CE8C),script:bgU32(0x86CEA8)}; }
function bgHellMenuIs(value) { return bgGlobal(0x876F58).readU64().toString()===String(value); }
function bgHellStage(stage,now,budget) {
  bgStats.stage=stage;bgHellState.deadline=now+budget;
  bgEmit('background_hell_stage',{stage,counter:bgU32(0x870CA0)});
}
function bgHellRequireLoadout() {
  if(bgU32(0x86CD54)!==backgroundPlan.player_meka||
     bgTemplateEquipment().some((value,index)=>value!==backgroundPlan.equipment_ids[index]))
    throw new Error('Hell loadout requires actor '+backgroundPlan.player_meka+' and the complete planned 14-slot equipment');
}
function bgHellActor(address) {
  if(address.isNull()||!address.readPointer().equals(bgGlobal(0x7F12AC))||address.add(0x158C).readS32()!==0)
    throw new Error('Hell actor is not the pinned CMeka type');
  const unit=address.add(0x158).readPointer();
  if(unit.isNull()) throw new Error('Hell CMeka unit is unavailable');
  const result={actor:address.toString(),slot:address.add(0x1590).readS32(),team:address.add(0x1594).readS32(),
    meka:unit.add(0x2C).readU32(),hp:address.add(0x161C).readS32(),
    xRaw:address.add(0xA0).readS32(),yRaw:address.add(0xA4).readS32(),zRaw:address.add(0xA8).readS32(),
    heatRaw:address.add(0x1910).readS32(),active:address.add(0x18DC).readS32()};
  if(bgHellIsSnow()) Object.assign(result,{state:address.add(0x188C).readS32(),control:address.add(0x18EC).readS32(),
    group:address.add(0x15B8).readS32(),skill:address.add(0x15BC).readS32(),
    entry:address.add(0x15C0).readS32(),block:address.add(0x15C4).readS32(),slot71Clock:address.add(0x1480).readS32()});
  return result;
}
function bgHellReadActors() {
  const container=bgGlobal(0x86CE58),proxy=container.readPointer(),head=bgPointer(0x86CE6C),count=bgU32(0x86CE70);
  if(proxy.isNull()||!proxy.readPointer().equals(container)||head.isNull())
    throw new Error('Native CMeka container identity mismatch');
  const actors=hellWalkMekaList(head.toString(),count,(key,sentinel)=>{
    const node=ptr(key);
    return {next:node.readPointer().toString(),previous:node.add(4).readPointer().toString(),
      actor:sentinel?null:bgHellActor(node.add(8).readPointer())};
  });
  if(!head.equals(bgPointer(0x86CE6C))||count!==bgU32(0x86CE70))
    throw new Error('Native CMeka list changed during observation');
  if(new Set(actors.map(actor=>actor.actor)).size!==actors.length)
    throw new Error('Native CMeka list repeats an actor pointer');
  return actors;
}
function bgHellBattleReady() {
  const manager=bgPointer(0x86CE14);
  return hellRecordingReady({outerMode:bgU32(0x86CD5C),mode:bgU32(0x86CD58),uiState:bgU32(0x879A10),
    menu:bgGlobal(0x876F58).readU64().toString(),replayMode:bgU8(0x86CD28),record:bgU8(0x870C9C),play:bgU8(0x870C9D),
    preview:bgU8(0x86CD23),phase:manager.isNull()?-1:manager.add(0x100).readS32(),
    managerMatches:!manager.isNull()&&manager.readPointer().equals(bgGlobal(0x7F0024))});
}
function bgHellRequireScene() {
  const map=bgPointer(0x86CE00);
  if(bgU32(0xCA7538)!==backgroundPlan.stage_row||bgU32(0xCA7540)!==backgroundPlan.stage_rank||
     map.isNull()||map.add(0x38).readS32()!==backgroundPlan.map)
    throw new Error('Actual Hell stage, rank or map does not match the requested scene');
  bgHellRequireLoadout();
}
function bgHellRecordingInput() {
  if(bgHellState===null||bgFailed||!['hell_wait_battle','hell_recording'].includes(bgStats.stage)) return;
  try {
    const record=bgU8(0x870C9C);
    if(bgHellState.initial!==null&&record===0) return;
    const counter=bgU32(0x870CA0),currentPlayer=bgPointer(0x86CF88),player=currentPlayer.toString();
    let neutral=bgHellState.playerDeathObserved;
    if(bgHellState.initial!==null) {
      if(currentPlayer.isNull()) {
        if(!bgHellState.playerDeathObserved) throw new Error('Hell player NULL without an observed HP0');
        bgHellState.playerDepartureObserved=true;
      } else if(bgHellState.playerDepartureObserved||player!==bgHellState.player)
        throw new Error('Hell player pointer changed or returned after departure during recording');
      else if(!bgHellState.playerDeathObserved) {
        const observed=bgHellActor(currentPlayer);
        if(observed.slot!==0||observed.meka!==backgroundPlan.player_meka)
          throw new Error('Hell player identity changed during recording');
        neutral=observed.hp<=0;
        if(observed.hp===0) {
          bgHellState.playerDeathObserved=true;bgHellState.playerDeathCounter=counter;
          bgEmit('background_hell_player_death',{player:bgHellState.player,counter,actor:observed});
        }
      }
    }
    if(neutral) {
      // Death can enter a native transition before recording stops. Keep the
      // recorder and scene identity without requiring an actionable battle UI.
      if(record!==1||bgU32(0x86CD5C)!==4||bgU32(0x86CD58)!==6||
         bgU8(0x86CD28)!==1||bgU8(0x870C9D)!==0)
        throw new Error('Hell recording context changed after player death');
      bgHellRequireScene();
    } else {
      if(!bgHellBattleReady()) return;
      bgHellRequireScene();
    }
    if(counter>=backgroundPlan.max_record_frames) throw new Error('Hell recording reached its finite frame budget without normal completion');
    let actors=[];
    if(bgHellState.initial===null) {
      actors=bgHellReadActors();
      hellVerifyActors(actors,backgroundPlan.expected_actors,player,backgroundPlan.scenario||'Hell554');
      bgHellState.player=player;
      const pairMeka=backgroundPlan.bfe_voice_groups?.[backgroundPlan.player_meka]!==undefined
        ?backgroundPlan.player_meka:null;
      if(pairMeka!==null&&backgroundPlan.scenario==='snow-pair') {
        // The passive recorder may bind only after native scene and actor validation.
        const enemies=Object.fromEntries(actors.filter(a=>a.team===2).map(a=>[a.actor,a.meka]));
        globalThis.bheHellPair=Object.freeze({player,meka:pairMeka,enemies:Object.freeze(enemies)});
      }
      bgHellState.schedule=new HellInputSchedule(counter,backgroundPlan.scenario||'hell554',bgHellAttackWeapon(),pairMeka);
      bgHellState.previousActive=actors.find(actor=>actor.actor===player).active;
      bgHellState.initial={stageRow:bgU32(0xCA7538),stageRank:bgU32(0xCA7540),map:backgroundPlan.map,
        player,equipment:bgTemplateEquipment(),actors,counter,inputStartCounter:counter};
      bgEmit('background_hell_initial',bgHellState.initial);
      bgHellStage('hell_recording',Date.now(),backgroundPlan.timeout_ms-120000);
    }
    if(!neutral&&counter!==bgHellState.schedule.counter&&actors.length===0) actors=bgHellReadActors();
    const attemptsBefore=bgHellState.schedule.attempts.length;
    if(bgHellIsSnow()&&!neutral&&counter!==bgHellState.lastCounter) {
      const own=actors.find(actor=>actor.actor===player);
      const weapon=bgHellAttackWeapon();
      if(own&&own.active===weapon&&bgHellState.previousActive!==weapon) {
        const observed={counter,actor:player,active:weapon,group:own.group,skill:own.skill};
        bgHellState.observedWeaponActivations.push(observed);bgEmit('background_hell_weapon_activation',observed);
        if(weapon===135) {
          bgHellState.observed135Activations.push(observed);bgEmit('background_hell_135_activation',observed);
        }
      }
      if(own) bgHellState.previousActive=own.active;
    }
    const masks=neutral?bgHellState.schedule.neutralForCounter(counter):bgHellState.schedule.forCounter(counter,actors,player);
    if(bgHellIsSnow()&&bgHellState.schedule.attempts.length!==attemptsBefore) {
      const attempts=bgHellState.schedule.summary().attempts;
      bgEmit('background_hell_input_attempt',attempts[attempts.length-1]);
    }
    bgGlobal(0x876F78).writeU32(masks.edge);bgGlobal(0x876F74).writeU32(masks.held);
    if(counter!==bgHellState.lastCounter) {
      bgHellState.lastCounter=counter;
      const interval=bgHellIsSnow()?15:120;
      if(counter%interval===0) bgEmit('background_hell_record_sample',
        {counter,actors,...(bgHellIsSnow()?{objects:bgHellObjectCounts()}:{})});
    }
  } catch(error) { bgFail('Hell recording input: '+error.message); }
}
function bgHellFocus(sys,command,nextStage,now) {
  bgQueueNative('focus',sys,command);bgHellState.command=command;
  bgHellStage(nextStage,now,30000);bgEmit('background_focus',{command,stage:nextStage});
}
function bgHellPulse(mask,check,nextStage,now) {
  if(bgHellState.inputCheck||bgInputSlot.readU32()!==0) throw new Error('Hell UI input already pending');
  bgHellState.inputCheck=check;bgQueueNative('input',ptr(0),mask);
  bgHellStage(nextStage,now,90000);
}
function bgHellApplyUiInput() {
  const mask=bgInputSlot.readU32();
  if(mask===0) return;
  bgInputSlot.writeU32(0);
  const check=bgHellState.inputCheck;bgHellState.inputCheck=null;
  if(!check||!check()) throw new Error('Hell UI changed before the ordinary input pulse');
  bgGlobal(0x876F78).writeU32(mask);bgGlobal(0x876F74).writeU32(mask);
  bgEmit('background_ui_input',{edge:mask,held:mask,stage:bgStats.stage});
}
function bgHellUnlockState(id) {
  const begin=bgPointer(0x875F88),end=bgPointer(0x875F8C),count=end.sub(begin).toInt32()/4;
  if(begin.isNull()||!Number.isInteger(count)||id<0||id>=count||count>4096)
    throw new Error('Hell unlock table does not contain the requested record');
  const flags=begin.add(id*4).readU32();
  return flags&1?2:(~flags>>>1)&1;
}
function bgHellStageRows() {
  const rows=[];
  for(let command=668;command<=675;command++) {
    const button=bgTemplateButton(command);
    if(button.isNull()) continue;
    const row=button.add(0x1B8).readS32(),unlockId=button.add(0x1C0).readS32();
    rows.push({command,row,unlockId,unlockState:unlockId===-1?0:bgHellUnlockState(unlockId),available:bgButtonAvailable(command)});
  }
  return rows;
}
function bgHellDialogKind() {
  const dialog=bgPointer(0xBF2478);
  if(dialog.isNull()) return null;
  if(!dialog.readPointer().equals(bgGlobal(0x7DE0A4))) throw new Error('Unexpected Hell confirmation vtable');
  return dialog.add(0x9C).readS32();
}
function bgHellConfirm(sys,kind,nextStage,now) {
  const dialog=bgPointer(0xBF2478);
  if(dialog.isNull()) return false;
  if(bgHellDialogKind()!==kind) throw new Error('Unexpected Hell dialog kind; expected '+kind);
  if(dialog.add(0x90).readS32()!==2) return false;
  const selected=dialog.add(0x100).readPointer();if(selected.isNull()) return false;
  const command=selected.add(0x9C).readS32();
  const check=()=>{
    const current=bgPointer(0xBF2478);
    return current.equals(dialog)&&current.readPointer().equals(bgGlobal(0x7DE0A4))&&
      current.add(0x90).readS32()===2&&current.add(0x9C).readS32()===kind&&
      current.add(0x100).readPointer().equals(selected)&&
      (kind!==0||sys.add(0x150).readS32()===backgroundPlan.replay_slot-1&&
        sys.add(0x154).readS32()===bgHellState.row.relative);
  };
  if(command!==665) {
    if(command!==666&&command!==667) throw new Error('Unexpected Hell confirmation selection');
    bgHellPulse(command===666?0x40:0x10,check,bgStats.stage,now);return false;
  }
  if(!check()) throw new Error('Hell save confirmation identity changed');
  bgHellPulse(0x100,check,nextStage,now);return true;
}
function bgHellUiDecision(sys,now) {
  const stage=bgStats.stage;
  if(!bgPointer(0xBF240C).isNull()) throw new Error('Unexpected native message in Hell route');
  if(stage==='boot') {
    if(bgButtonAvailable(789)&&!bgHellSelected) {
      bgHellSelected=true;bgCommand(sys,789);bgEmit('background_command',{command:789});
      bgHellStage('hell_setup_wait',now,60000);
    }
  } else if(stage==='hell_setup_wait') {
    if(!bgHellMenuIs(0x100000000)||bgU32(0xCA9904)!==20) return;
    bgHellRequireLoadout();
    if((bgU32(0x8750E4+305*4)&4)===0) throw new Error('Native Hell replay plugin305 is not enabled');
    const command=hellStartCommand([3,32].filter(bgButtonAvailable));
    if(command!==null) bgHellFocus(sys,command,'hell_start_focus',now);
  } else if(stage==='hell_start_focus') {
    const command=bgHellState.command;
    if(bgHellMenuIs(0x100000000)&&bgTemplateSelected(sys,command))
      bgHellPulse(0x100,()=>bgHellMenuIs(0x100000000)&&bgTemplateSelected(sys,command),'hell_stage_wait',now);
  } else if(stage==='hell_stage_wait') {
    if(!bgHellMenuIs(0x200000000)||bgPointer(0xBE8628).isNull()) return;
    const action=hellStageChoice(bgHellStageRows(),bgU32(0x8774CC),backgroundPlan);
    if(action===null) return;
    if(action.kind==='row') bgHellFocus(sys,action.command,'hell_stage_focus',now);
    else {
      const command=(action.kind==='previous'?[1,75]:[2,86]).find(bgButtonAvailable);
      if(command!==undefined) { bgCommand(sys,command);bgEmit('background_command',{command}); }
    }
  } else if(stage==='hell_stage_focus') {
    const command=bgHellState.command,check=()=>{
      const menu=bgPointer(0xBE8628),button=bgTemplateButton(command);
      return bgHellMenuIs(0x200000000)&&!menu.isNull()&&!button.isNull()&&bgTemplateSelected(sys,command)&&
        menu.add(0x100).readS32()===backgroundPlan.stage_row&&button.add(0x1B8).readS32()===backgroundPlan.stage_row&&
        button.add(0x1C0).readS32()===backgroundPlan.stage_unlock_id&&(!bgHellIsSnow()||bgButtonAvailable(command))&&
        (backgroundPlan.stage_unlock_id===-1||bgHellUnlockState(backgroundPlan.stage_unlock_id)===0);
    };
    if(check()) bgHellPulse(0x100,check,'hell_wait_battle',now);
  } else if(['hell_recording','hell_wait_prompt'].includes(stage)) {
    const kind=bgHellDialogKind();
    if(kind===null) return;
    if(kind!==13||bgHellState.initial===null||bgU8(0x870C9C)!==0)
      throw new Error('Hell did not reach the expected native post-battle save question');
    if(bgHellConfirm(sys,13,'hell_save_wait',now)) bgHellState.promptAccepted=true;
  } else if(stage==='hell_save_wait') {
    if(!bgHellState.promptAccepted||!bgHellMenuIs(0x8000)) return;
    const action=backgroundReplayRowAction(bgU32(0x8776E8),backgroundPlan.replay_slot-1);
    if(action.kind==='row') { bgHellState.row=action;bgHellFocus(sys,action.command,'hell_save_focus',now); }
    else {
      const command=(action.kind==='previous'?[1,75]:[2,86]).find(bgButtonAvailable);
      if(command!==undefined) { bgCommand(sys,command);bgEmit('background_command',{command}); }
    }
  } else if(stage==='hell_save_focus') {
    const command=bgHellState.command;
    if(bgHellMenuIs(0x8000)&&bgTemplateSelected(sys,command))
      bgHellPulse(0x100,()=>bgHellMenuIs(0x8000)&&bgTemplateSelected(sys,command),'hell_save_confirm',now);
  } else if(stage==='hell_save_confirm') {
    if(sys.add(0x150).readS32()!==backgroundPlan.replay_slot-1||
       sys.add(0x154).readS32()!==bgHellState.row.relative) throw new Error('Hell save selector chose a different slot');
    if(bgHellState.saveAccepted) return;
    if(bgU32(0x87954C)===0) bgHellState.saveAccepted=true;
    else if(bgHellConfirm(sys,0,'hell_save_confirm',now)) bgHellState.saveAccepted=true;
  } else if(stage==='hell_save_exit'&&bgHellMenuIs(0x8000)&&bgPointer(0xBF2478).isNull()) {
    bgHellPulse(0x200,()=>bgHellMenuIs(0x8000)&&bgPointer(0xBF2478).isNull(),'hell_wait_save_exit',now);
  }
}
function bgHellUiTick(sys,now) {
  if(bgHellState===null) return;
  if(bgU32(0x879A10)===32) return;
  const frame=bgFrameCount.readU32();
  if(frame!==bgHellState.decisionFrame&&bgTaskSlot.readPointer().isNull()&&
     bgNativeRunning.readU32()===0&&bgInputSlot.readU32()===0) {
    bgHellState.decisionFrame=frame;bgHellUiDecision(sys,now);
  }
  bgHellApplyUiInput();
}
function bgHellPoll(sys,now) {
  if(bgHellState===null) throw new Error('Hell scene component is unavailable');
  if(now>bgHellState.deadline) throw new Error('Hell native stage timeout: '+bgStats.stage);
  if(['hell_wait_battle','hell_recording'].includes(bgStats.stage)&&bgHellState.initial!==null&&bgU8(0x870C9C)===0) {
    bgHellState.finalCounter=bgU32(0x870CA0);
    if(bgHellIsSnow()) bgHellState.recordEndObjects=bgHellObjectCounts();
    bgEmit('background_hell_recording_ended',{counter:bgHellState.finalCounter,lastPlannedCounter:bgHellState.lastCounter,
      playerDeathObserved:bgHellState.playerDeathObserved,playerDeathCounter:bgHellState.playerDeathCounter});
    bgHellStage('hell_wait_prompt',now,90000);
  }
  if(bgStats.stage==='hell_wait_battle'&&!bgHellMenuIs(0x200000000)&&bgPointer(0xBE8628).isNull()&&
     bgU32(0xCA7538)!==backgroundPlan.stage_row) throw new Error('Normal Hell selection returned a different stage');
  if(bgStats.stage==='hell_save_confirm'&&bgHellState.saveAccepted) {
    let bytes=null;try { bytes=File.readAllBytes(backgroundPlan.output_path); } catch(_) {}
    if(bytes!==null) {
      if(bytes.byteLength<8||bytes.byteLength>8*1024*1024) throw new Error('Game-written Hell output has an invalid size');
      const actual={bytes:bytes.byteLength,sha256:Checksum.compute('sha256',bytes)};
      bgHellState.fileStable=bgHellState.file&&actual.bytes===bgHellState.file.bytes&&actual.sha256===bgHellState.file.sha256?bgHellState.fileStable+1:1;
      bgHellState.file=actual;
      if(bgHellState.fileStable>=2&&bgPointer(0xBF2478).isNull()) {
        bgEmit('background_hell_file_saved',{path:backgroundPlan.output_path,...actual,readbackRequired:true});
        bgHellStage('hell_save_exit',now,30000);
      }
    }
  }
  if(bgStats.stage==='hell_wait_save_exit'&&!bgHellMenuIs(0x8000)&&bgPointer(0xBF2478).isNull()) {
    bgStats.stage='completed';
    bgStats.result={stageRow:backgroundPlan.stage_row,stageRank:backgroundPlan.stage_rank,initial:bgHellState.initial,recordCounter:bgHellState.finalCounter,
      lastPlannedCounter:bgHellState.lastCounter,playerDeathObserved:bgHellState.playerDeathObserved,
      playerDeathCounter:bgHellState.playerDeathCounter,
      path:backgroundPlan.output_path,observedFile:bgHellState.file,readbackRequired:true};
    if(bgHellIsSnow()) Object.assign(bgStats.result,{scenario:backgroundPlan.scenario,inputPlan:bgHellState.schedule.summary(),
      observedWeaponActivations:bgHellState.observedWeaponActivations,
      observed135Activations:bgHellState.observed135Activations,recordEndObjects:bgHellState.recordEndObjects,
      sceneExitObjects:bgHellObjectCounts()});
    bgEmit('background_complete',{...bgStats});bgQuit(0);
  }
}
