'use strict';
// A separate optional smoke test. Attack using Ren's regular gamepad inputs.
// Never write HP, FC, combat objects, the spawn queue or the system keyboard.
function waveButtons(elapsed, distanceSquared, fc, hp) {
  if(hp<=0||distanceSquared<0||elapsed<4) return 0;
  if(fc>=10000&&distanceSquared<=285*285) return elapsed%8<3?0x300:0;
  const phase=elapsed%72;
  if(distanceSquared>280*280&&phase<14) return 0x800;
  if(phase%12>=3) return 0;
  return [0x100,0x200,0x400,0x200,0x100,0x400][Math.floor(phase/12)];
}
// With three Misakis, the script requests two synchronized crossfades.
// Track request and player state independently in case the new stream opens later.
function bgScoreTrace(result,counter,actors) {
  const score=result.score??={requests:[],playing:[],populations:[]};
  const enemies=actors.filter(a=>a.team===2),count=enemies.filter(a=>a.hp>0).length;
  const pop=score.populations[score.populations.length-1];
  if(!pop||pop.live!==count||pop.present!==enemies.length)
    score.populations.push({counter,live:count,present:enemies.length});
  const cue=bgGlobal(0xCA9764).readS32();
  if(![105,113,114].includes(cue)) return;
  const latest=score.requests[score.requests.length-1];
  if(!latest||latest.cue!==cue) {
    score.requests.push({counter,cue,live:count});
    bgEmit('nightmare_score_request',{counter,cue,live:count});
  }
  if(score.playing.some(m=>m.cue===cue)) return;
  const active=bgStageMusic();
  if(active.playerCue===cue&&active.stream) {
    score.playing.push({...active,counter,live:count});
    bgEmit('nightmare_score_active',{...active,counter,live:count});
  }
}
// In the five-enemy Taiji fight a second FC can destroy the reserve
// before it has picked a weapon. Release the player's buttons until the
// actual reserve starts an action, or until the 15-second observation ends.
function waitForAxe(result, state, counter, actors) {
  if(result.slot!==113||result.map!==510||result.reserves?.length!==1||result.reserves[0].meka!==14) return false;
  if(state.resumeAt!==undefined) return false;
  if(state.waitAt===undefined) {
    if(!actors.some(a=>a.team===2&&(a.hp<=0||a.slot===100))) return false;
    state.waitAt=counter;
  }
  const action=Object.values(result.activity).find(a=>a.slot===100&&a.meka===14&&a.starts>0);
  if(!action&&counter-state.waitAt<900) return true;
  state.resumeAt=counter;
  state.reserveStart=action?.firstStart??null;
  return false;
}
function bgWaveTrial(result, counter) {
  const score=result.slot===67&&backgroundPlan.scoreTrial;
  if((!nightmareMonitor&&!score)||result.playerMeka!==122||result.equipment[12]!==12)
    throw new Error('Unexpected combat trial or Ren loadout');
  const actors=bgHellReadActors(),own=actors.find(a=>a.actor===result.player);
  if(score) bgScoreTrace(result,counter,actors);
  if(!own||own.hp<=0) return;
  // Keep distance comparisons in integer world coordinates, as in stage.js.
  // Avoid the x86 runtime's floating-point infinity and hypot path.
  let nearest=-1;
  for(const a of actors) {
    if(a.team!==2||a.hp<=0) continue;
    const dx=a.xRaw-own.xRaw,dy=a.yRaw-own.yRaw,d=dx*dx+dy*dy;
    if(nearest<0||d<nearest) nearest=d;
  }
  const fc=ptr(own.actor).add(0x1934).readS32();
  const state=result.waveTrial??={attempts:0,previous:0,peakFC:0,activations:[],active:-1};
  const elapsed=counter-result.firstCounter;
  if(elapsed===4) bgEmit('nightmare_trial_ready',{counter,nearestSquared:nearest,hp:own.hp,fc});
  if(elapsed>=30&&!state.attempts) throw new Error('No trial input reached a live encounter');
  const held=waitForAxe(result,state,counter,actors)?0:waveButtons(elapsed,nearest,fc,own.hp);
  const edge=(held&~state.previous)>>>0;
  state.previous=held;
  state.peakFC=Math.max(fc,state.peakFC);
  if(own.active!==state.active&&own.active>=0&&state.activations.length<120)
    state.activations.push([counter,own.active]);
  state.active=own.active;
  if(edge) {
    ++state.attempts;
    bgEmit('nightmare_trial_input',{counter,edge,fc,nearestSquared:nearest,hp:own.hp});
  }
  bgGlobal(0x876F78).writeU32(edge);
  bgGlobal(0x876F74).writeU32(held);
}
// A kill can leave the result overlay waiting for confirmation after
// declining the replay. Only advance it while the menu is still disabled.
// Once the selector is interactive, the existing Back route owns input.
function bgWaveVictoryInput(v,now) {
  if(now<v.after||v.pulses>=4||!bgHellMenuIs(0x200000000)||bgU32(0x879A10)!==32||
     !bgPointer(0xBF2478).isNull()||bgU8(0x870C9C)!==0||bgU8(0x870C9D)!==0) return;
  const menu=bgPointer(0xBE8628),message=bgPointer(0xBF240C);
  bgEmit('nightmare_victory_input',{slot:v.slot,pulse:++v.pulses,menu:!menu.isNull(),
    message:!message.isNull(),mode:bgU32(0x876F54)});
  v.after=now+1200;
  bgGlobal(0x876F78).writeU32(0x100);
  bgGlobal(0x876F74).writeU32(0x100);
}
if(typeof module!=='undefined') module.exports={waveButtons};
