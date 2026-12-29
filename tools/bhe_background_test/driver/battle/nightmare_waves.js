'use strict';
// A separate audit for NIGHTMARE 201..256. Never count prepared CUnits in
// 86CE20: 5E1CF0 walks the deployed CMeka chain at 86CE58 instead.
function isNightmareWaves(p) {
  if(!p||p.row<200||p.row>=256||p.slot!==p.row-99||p.script!=='HellEX'+p.slot) return false;
  const count=p.opening?.length,waves=p.waves?.length;
  // Five PS2 formations have fewer than eight enemies. Hell 13 reserves
  // its fifth pilot; the duel and the three boss fights have no queue.
  const source={113:[510,4,1],117:[511,1,0],129:[512,2,0],130:[513,2,0],135:[509,3,0]}[p.slot];
  const mirror=source&&p.mapId===source[0]&&count===source[1]&&waves===source[2];
  return (mirror||count===4&&waves===4)&&p.waves.every(w=>
    w.remaining===3&&w.delay===0&&w.enemies?.length===1);
}

class NightmareWaves {
  constructor(plan,counter,actors,emit=()=>{}) {
    this.emit=emit;
    this.reserveCount=plan.waves.length;
    this.expected=new Map();
    plan.opening.forEach((unit,i)=>this.expected.set(i+1,unit.mekaId));
    plan.waves.forEach((wave,i)=>this.expected.set(100+i,wave.enemies[0].mekaId));
    this.live=new Map();
    this.removed=[];
    this.problems=new Set();
    this.report={stage:plan.row+1,frames:0,firstCounter:counter,lastCounter:null,largestFrameGap:0,
      queueTicks:0,eligibleTicks:0,pausedTicks:0,peakActive:0,peakCounted:0,remaining:0,pending:this.reserveCount,
      units:[],refills:[],violations:[]};
    this.sync(counter,actors);
    if(this.live.size!==plan.opening.length) this.flag('opening_count',counter);
  }

  flag(kind,counter,detail={}) {
    // Unexpected actors or an overfull queue should remain in the evidence,
    // not abort a multi-stage run or generate an unbounded stream of events.
    if(this.problems.has(kind)) return;
    this.problems.add(kind);
    const issue={kind,counter,active:Array.from(this.live.values(),u=>[u.slot,u.meka]),...detail};
    this.report.violations.push(issue);
    this.emit('nightmare_wave_violation',{stage:this.report.stage,...issue});
  }

  life(slot,actor,counter,exiting) {
    const unit=this.live.get(slot);
    if(!unit||unit.actor!==actor) return;
    if(unit.zero===null) {
      unit.zero=counter;
      this.dirty=true;
    }
    if(exiting&&unit.exit===null) {
      unit.exit=counter;
      this.dirty=true;
    }
  }

  sync(counter,actors) {
    const enemies=actors.filter(a=>a.team===2);
    const now=new Map(enemies.map(a=>[a.slot,a]));
    if(now.size!==enemies.length) this.flag('duplicate_slot',counter);
    for(const [slot,old] of this.live) {
      if(now.get(slot)?.actor===old.actor&&now.get(slot).meka===old.meka) continue;
      old.left=counter;
      this.live.delete(slot);
      this.removed.push(old);
    }
    let counted=0;
    for(const a of enemies) {
      let unit=this.live.get(a.slot);
      if(!unit) {
        unit={slot:a.slot,meka:a.meka,actor:a.actor,appeared:counter,zero:null,exit:null,left:null};
        if(this.report.units.length<24) this.report.units.push(unit);
        this.live.set(a.slot,unit);
        if(this.expected.get(a.slot)!==a.meka) this.flag('unexpected_unit',counter,{slot:a.slot,meka:a.meka});
        if(a.slot>=100&&this.arriving?.slot!==a.slot) this.flag('unobserved_spawn',counter,{slot:a.slot});
      }
      if(a.hp<=0) this.life(a.slot,a.actor,counter,false);
      // The physical chain and the scheduler's count are distinct. 5E1CF0
      // excludes a zero-HP unit only for CUnit flag 0x20, via vtable +130h.
      if(a.hp>0||!(a.unitFlags&0x20)) ++counted;
    }
    this.counted=counted;
    const r=this.report;
    r.remaining=enemies.length;
    r.peakActive=Math.max(r.peakActive,r.remaining);
    r.peakCounted=Math.max(r.peakCounted,counted);
    if(r.remaining>4) this.flag('over_cap',counter,{count:r.remaining});
  }

  frame(counter) {
    const r=this.report;
    if(r.lastCounter!==null) r.largestFrameGap=Math.max(r.largestFrameGap,counter-r.lastCounter);
    r.lastCounter=counter;
    ++r.frames;
  }

  tick(counter,paused) {
    const r=this.report;
    ++r.queueTicks;
    if(paused) ++r.pausedTicks;
    const due=paused?0:Math.min(r.pending,Math.max(0,4-this.counted));
    if(due>0) ++r.eligibleTicks;
    this.update={counter,due,countBefore:this.counted,start:r.refills.length};
  }

  endTick(counter) {
    const t=this.update;
    if(!t) return;
    const added=this.report.refills.length-t.start;
    if(added!==t.due||this.counted!==t.countBefore+added) {
      this.flag('refill_count',counter,{expected:t.due,added,before:t.countBefore,after:this.counted});
    }
    this.update=null;
  }

  before(counter,row) {
    const r=this.report;
    if(row.prepared!==1||row.delay!==0||row.remaining!==3||row.slot!==100+r.refills.length)
      this.flag('queue_entry',counter,{row});
    if(this.counted>3||r.pending===0) this.flag('no_vacancy',counter,{slot:row.slot});
    this.arriving={slot:row.slot,counter,tick:r.queueTicks,before:r.remaining,countedBefore:this.counted};
  }

  after(counter,slot) {
    const r=this.report,unit=this.live.get(slot),prior=this.removed.shift();
    const item={...this.arriving,meka:unit?.meka??null,actor:unit?.actor??null,after:r.remaining,
      countedAfter:this.counted,removedSlot:prior?.slot??null,zero:prior?.zero??null,
      exit:prior?.exit??null,left:prior?.left??null};
    if(prior) item.framesSinceLeft=item.counter-prior.left;
    if(!unit||unit.appeared!==counter||slot!==item.slot||this.counted!==item.countedBefore+1) {
      this.flag('spawn_identity',counter,{slot});
    }
    if(!prior) this.flag('missing_departure',counter,{slot});
    if(r.refills.length<8) {
      r.refills.push(item);
      this.emit('nightmare_wave_refill',{stage:r.stage,...item});
    }
    r.pending=Math.max(0,this.reserveCount-r.refills.length);
    this.arriving=null;
  }

  finish() {
    if(this.arriving||this.update) this.flag('incomplete_update',this.report.lastCounter);
    return this.report;
  }
}

if(typeof module!=='undefined') module.exports={isNightmareWaves,NightmareWaves};

let nightmareMonitor=null;
function bgNightmareError(error) {
  if(nightmareMonitor) nightmareMonitor.flag('observation_error',bgU32(0x870CA0),{reason:String(error)});
}
function bgNightmareRefresh(counter,force=false) {
  const w=nightmareMonitor;
  // Every frame and queue entry check just the size and tail. A new CMeka
  // is appended at the tail by 61FB45. Full reads occur on transitions,
  // at both ends of a spawn and periodically as an independent cross-check.
  const count=bgU32(0x86CE70),tail=bgPointer(0x86CE6C).add(4).readPointer();
  if(!force&&!w.dirty&&w.count===count&&w.tail?.equals(tail)) return;
  const actors=bgHellReadActors();
  for(const a of actors) {
    if(a.team===2) a.unitFlags=ptr(a.actor).add(0x158).readPointer().add(24).readU32();
  }
  w.sync(counter,actors);
  w.count=count;
  w.tail=tail;
  w.dirty=false;
}
function bgNightmareFrame(plan,result,counter) {
  if(!nightmareMonitor) {
    if(!isNightmareWaves(plan)) return;
    nightmareMonitor=new NightmareWaves(plan,counter,result.initial,bgEmit);
  }
  try {
    nightmareMonitor.frame(counter);
    bgNightmareRefresh(counter,nightmareMonitor.report.frames%60===0);
  } catch(error) { bgNightmareError(error); }
}
function bgNightmareLife(actor,exiting) {
  if(!nightmareMonitor) return;
  try {
    if(actor.add(0x1594).readS32()!==2||actor.add(0x161C).readS32()>0) return;
    nightmareMonitor.life(actor.add(0x1590).readS32(),actor.toString(),bgU32(0x870CA0),exiting);
  } catch(error) { bgNightmareError(error); }
}
function bgNightmareFinish(result) {
  if(!nightmareMonitor) return;
  result.nightmareWaves=nightmareMonitor.finish();
  nightmareMonitor=null;
}
function bgNightmareObserve() {
  if(!backgroundPlan.stages.some(isNightmareWaves)) return;
  bgListeners.push(Interceptor.attach(bgAddr('stage_queue_tick'),{
    onEnter() {
      if(!nightmareMonitor||bgStats.stage!=='stage_battle') return;
      try {
        this.waves=nightmareMonitor;
        const counter=bgU32(0x870CA0);
        bgNightmareRefresh(counter);
        this.waves.tick(counter,bgGlobal(0x86CD4C).readS32()>0);
      } catch(error) { bgNightmareError(error); }
    },
    onLeave() {
      if(!this.waves||this.waves!==nightmareMonitor) return;
      try { this.waves.endTick(bgU32(0x870CA0)); }
      catch(error) { bgNightmareError(error); }
    }
  }));
  bgListeners.push(Interceptor.attach(bgAddr('stage_spawn'),{
    onEnter() {
      if(!nightmareMonitor||bgStats.stage!=='stage_battle') return;
      try {
        const row=this.context.ecx,counter=bgU32(0x870CA0);
        this.waves=nightmareMonitor;
        this.slot=row.add(36).readS32();
        bgNightmareRefresh(counter,true);
        this.waves.before(counter,{prepared:row.add(4).readS32(),delay:row.add(8).readS32(),
          remaining:row.add(12).readS32(),slot:this.slot});
      } catch(error) { bgNightmareError(error); }
    },
    onLeave() {
      if(!this.waves||this.waves!==nightmareMonitor) return;
      try {
        const counter=bgU32(0x870CA0);
        bgNightmareRefresh(counter,true);
        this.waves.after(counter,this.slot);
      } catch(error) { bgNightmareError(error); }
    }
  }));
}
