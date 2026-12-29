'use strict';
// Capture the target once per ordinary follow tick, after scaling but before
// native easing. No hooks on the per-sprite path or the renderer.
function cameraNativeTarget(distance) {
  return distance<0?256:Math.min(320,Math.max(192,512-Math.trunc(40*distance/100)));
}
if(typeof module!=='undefined') module.exports={cameraNativeTarget};

let bgCameraPoll=0;
function bgCameraObserve() {
  bgListeners.push(Interceptor.attach(bgAddr('camera_follow'),function() {
    if(bgFailed||!['stage_battle','survival_battle'].includes(bgStats.stage)) return;
    try {
      const cam=this.context.edi,actor=bgPointer(0x86CF88),scene=bgPointer(0x879a0c),map=bgPointer(0x86cf70);
      if(actor.isNull()||map.isNull()||scene.isNull()||!cam.equals(bgPointer(0x86cf7c))) return;
      if(actor.add(0x161c).readS32()<=0) return;
      const distance=cam.add(296).readS32(),native=cameraNativeTarget(distance);
      const target=this.context.esi.toInt32(),temporary=cam.add(292).readS32();
      const height=actor.add(0xa8).readS32(),tick=bgU32(0x870ca0);
      const manager=bgPointer(0x86ce14);
      if(++bgCameraPoll%8!==1&&height<100) return;
      const read=(obj,at)=>obj.add(at).readS32();
      bgEmit('camera_sample',{tick,distance,native,target,temporary,outer:bgU32(0x86cd5c),mode:bgU32(0x86cd58),
        phase:manager.isNull()?-1:read(manager,256),player:actor.toString(),
        owner:cam.add(256).readPointer().toString(),
        x:read(actor,160),y:read(actor,164),height,action:read(actor,0x18dc),hp:read(actor,0x161c),
        axes:[read(scene,716),read(scene,744),read(scene,1016),read(scene,1044)],
        viewport:[268,272,276,280].map(at=>read(cam,at)),
        limits:[3088,3096].map(at=>read(map,at)),
        flags:Array.from({length:4},(_,i)=>bgU32(0x8755c0+i*4))});
    } catch(e) { bgFail('Combat camera observation: '+e.message); }
  }));
}
if(typeof backgroundPlan!=='undefined'&&backgroundPlan.camera) bgCameraObserve();
