'use strict';
// Capture the engine's interpolators and the actual actor positions together.
// The opening runs before the first frame accepted by bgHellBattleReady.
// This observer is read-only and stays off the rendering and audio paths.
function bgOpeningSample(plan,result) {
  if(!result||!plan||plan.row<100||result.deployments?.length!==plan.opening.length+1) return;
  const frame=(result.openingPolls??0)+1;
  result.openingPolls=frame;
  if(frame>480||frame%4!==1) return;
  const camera=bgPointer(0x86CF7C),scene=bgPointer(0x879A0C);
  if(camera.isNull()||scene.isNull()||bgU32(0x86CE70)<plan.opening.length+1) return;
  const actors=bgHellReadActors().filter(a=>a.slot>=0&&a.slot<=plan.opening.length);
  if(actors.length!==plan.opening.length+1) return;
  const vector=(address,count)=>Array.from({length:count},(_,i)=>address.add(i*4).readS32());
  bgEmit('background_stage_camera',{slot:plan.slot,frame,counter:bgU32(0x870CA0),
    viewport:vector(camera.add(268),8),
    axes:[692,720,992,1020].map(offset=>vector(scene.add(offset),7)),
    units:actors.map(a=>[a.slot,a.meka,a.xRaw,a.yRaw,a.zRaw])});
}
