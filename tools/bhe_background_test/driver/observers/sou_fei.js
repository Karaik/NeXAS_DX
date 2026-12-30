'use strict';
// A passive training sample for the Sou FEI trials. Only report a complete
// bounded native list. Missing samples cannot establish a projectile launch.
let bgSouLastRound=-1,bgSouLastCounter=-1;
function bgSouFeiSample(round,counter) {
  // Include a tail sample so an idle deployable must still have the same identity.
  if(round.player_meka!==113||counter%5!==0||
     (counter>300&&counter<round.frames-15)) return;
  if(bgSouLastRound===round.round_id&&counter===bgSouLastCounter) return;
  bgSouLastRound=round.round_id;
  bgSouLastCounter=counter;
  const count=bgU32(0x86ce8c);
  if(count>64) return;
  const head=bgPointer(0x86ce88),objects=[],charge=[];
  if(head.isNull()) return;
  let node=head.readPointer();
  while(!node.isNull()&&!node.equals(head)&&objects.length<count) {
    const object=node.add(8).readPointer();
    if(object.isNull()) return;
    const group=object.add(0x15b8).readU32(),skill=object.add(0x15bc).readU32();
    objects.push([group,skill,object.add(0x15c4).readU32()]);
    // 63FAF0 reads the attacking object's signed damage modifier, not the pilot's heat.
    if(group===5&&[343,344,505,522].includes(skill)) charge.push([skill,object.add(0x17b4).readS32()]);
    node=node.readPointer();
  }
  if(node.equals(head)&&objects.length===count) {
    const snapshot=bgCombatSnapshot(true);
    const playerCharge=bgPointer(0x86cf88).add(0x17b4).readS32();
    bgEmit('sou_fei_sample',{roundId:round.round_id,...snapshot,objects,charge,playerCharge});
  }
}
