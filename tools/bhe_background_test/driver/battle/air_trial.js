'use strict';
// A separate real-input check at the north side of the PS2 arena. The only
// writes are ordinary controller pulses in this isolated test process.
function airButtons(elapsed, y, health) {
  if(elapsed<4||health<=0) return 0;
  const north=0x01, a=0x100, c=0x400, dash=0x800;
  const tick=(elapsed-4)%156;
  // With the ordinary 320 zoom, the top band ends 120 world units from
  // the north edge. Keep moving past it instead of firing at mid-range.
  if(tick<82) {
    if(y<=88) return 0;
    return tick%30<25?(north|dash):north;
  }
  if(tick<86) return 0;
  if(tick<101) {
    // Alternate search dash + A and north dash + C. Kou's test loadout
    // has Boost Upper and Kaiser Kick there. Read actual moves back below.
    const search=Math.trunc((elapsed-4)/156)%2===0;
    const direction=search?0:north;
    const attack=tick>=90?(search?a:c):0;
    return direction|dash|attack;
  }
  if(tick>=117&&tick<121) return a;
  if(tick>=136&&tick<140) return c;
  return 0;
}
if(typeof module!=='undefined') module.exports={airButtons};

let bgEdgeInput=null;
function bgAirTrial(result,counter) {
  stageAssert(result.row===212&&result.map===510&&result.playerMeka===0&&
    backgroundPlan.camera==='edge','Not the requested private Taiji encounter');
  const player=bgPointer(0x86cf88);
  if(player.isNull()) return;
  stageAssert(player.toString()===result.player,'Camera trial player changed');
  const own=bgActorResult(player),state=bgEdgeInput??={held:0,active:-1};
  const held=airButtons(counter-result.firstCounter,own.yRaw,own.hp);
  const edge=(held&~state.held)>>>0;
  if(edge||own.active!==state.active) {
    bgEmit('air_trial_input',{counter,edge,active:own.active,y:own.yRaw,z:own.zRaw,hp:own.hp});
  }
  state.held=held;
  state.active=own.active;
  bgGlobal(0x876f78).writeU32(edge);
  bgGlobal(0x876f74).writeU32(held);
}
