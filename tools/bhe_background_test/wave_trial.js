'use strict';
// A separate optional smoke test. Attack using Ren's regular gamepad inputs.
// Never write HP, FC, combat objects, the spawn queue or the system keyboard.
function waveButtons(elapsed, distance, fc, hp) {
  if(hp<=0||!Number.isFinite(distance)||elapsed<4) return 0;
  if(fc>=10000&&distance<=285) return elapsed%8<3?0x300:0;
  const phase=elapsed%72;
  if(distance>280&&phase<14) return 0x800;
  if(phase%12>=3) return 0;
  return [0x100,0x200,0x400,0x200,0x100,0x400][Math.floor(phase/12)];
}
function bgWaveTrial(result, counter) {
  if(!nightmareMonitor||result.playerMeka!==122||result.equipment[12]!==12)
    throw new Error('Expected the four-reserve sample and Ren with her first FC');
  const actors=bgHellReadActors(),own=actors.find(a=>a.actor===result.player);
  if(!own||own.hp<=0) return;
  const nearest=actors.filter(a=>a.team===2&&a.hp>0).reduce((d,a)=>
    Math.min(d,Math.hypot(a.xRaw-own.xRaw,a.yRaw-own.yRaw)),Infinity);
  const fc=ptr(own.actor).add(0x1934).readS32();
  const state=result.waveTrial??={attempts:0,previous:0,peakFC:0,activations:[],active:-1};
  const held=waveButtons(counter-result.firstCounter,nearest,fc,own.hp);
  const edge=(held&~state.previous)>>>0;
  state.previous=held;
  state.peakFC=Math.max(fc,state.peakFC);
  if(own.active!==state.active&&own.active>=0&&state.activations.length<120)
    state.activations.push([counter,own.active]);
  state.active=own.active;
  if(edge) {
    ++state.attempts;
    bgEmit('nightmare_trial_input',{counter,edge,fc,nearest:Math.round(nearest),hp:own.hp});
  }
  bgGlobal(0x876F78).writeU32(edge);
  bgGlobal(0x876F74).writeU32(held);
}
if(typeof module!=='undefined') module.exports={waveButtons};
