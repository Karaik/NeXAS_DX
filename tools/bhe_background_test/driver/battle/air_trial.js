'use strict';
// A separate real-input check at the north side of the PS2 arena. The only
// writes are ordinary controller pulses in this isolated test process.
function airButtons(elapsed, y, health) {
  if(elapsed<4||health<=0) return 0;
  if(y>290&&elapsed%162<108) {
    // Approach the edge in short boosts, allowing the button to reset.
    return elapsed%34<23?0x801:0x01;
  }
  // Alternate A, B and C after releasing the movement input. Press the
  // direction and boost again if the actual attacks carry the pilot away.
  const part=elapsed%54;
  if(part%9>=3) return 0;
  return [0x100,0x200,0x400,0x100,0x400,0x200][Math.trunc(part/9)];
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
