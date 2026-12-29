'use strict';
// A Hell test may opt into the actual Plug-In menu. Only ordinary command
// and direction/confirm/cancel inputs are sent. The two flag banks are read-only.
function pluginChoice(order,current,enabled,requested) {
  const target=order.indexOf(306),index=order.indexOf(current);
  const tail=order[target+1]===307?[307,308,309,310,37]:[37];
  if(target<1||order[target-1]!==36||!tail.every((v,i)=>order[target+1+i]===v)||
      order.lastIndexOf(306)!==target||index<0)
    throw new Error('Unrecognized quick-exit menu order');
  if(current!==306) return index<target?0x10:0x01;
  return enabled===requested?0x200:0x100;
}
if(typeof module!=='undefined') module.exports={pluginChoice};

let bgOption=null;
function bgStageOption(sys,now,requested=backgroundPlan.quickExit==='on') {
  if(bgOption&&bgOption.done) return false;
  const setup=()=>bgHellMenuIs(0x100000000)&&bgU32(0xCA9904)===20;
  const menu=bgPointer(0xBE84A8);
  const flag=address=>{
    const f=bgU32(address);
    stageAssert((f&12)===4||(f&12)===8,'Missing explicit quick-exit state');
    return (f&4)!==0;
  };
  if(!bgOption) {
    if(!setup()) return true;
    const cmd=[13,42].find(bgButtonAvailable);
    if(cmd===undefined) return true;
    const start=bgPointer(0xBE8864),end=bgPointer(0xBE8868);
    const rows=bgPointer(0xBE8820).sub(bgPointer(0xBE881C)).toInt32()/80;
    stageAssert([307,311,315].includes(rows)&&!start.isNull()&&end.sub(start).toInt32()===(rows-4)*4,
      'Quick-exit DATs are not mounted');
    const order=Array.from({length:rows-4},(_,i)=>start.add(4*i).readS32());
    bgOption={order,requested,before:flag(0x8755AC),
      overKiller:bgU32(0x875174),changed:false,closing:false,wait:38,deadline:now+30000};
    bgCommand(sys,cmd);
    return true;
  }
  const test=bgOption;
  stageAssert(now<test.deadline,'Quick-exit menu timed out');
  if(test.wait>0) { --test.wait;return true; }
  if(test.closing) {
    if(!menu.isNull()||!setup()||!(bgButtonAvailable(3)||bgButtonAvailable(32))) return true;
    const active=flag(0x8755AC),saved=flag(0x872F54),overKiller=bgU32(0x875174);
    stageAssert(active===test.requested&&saved===active&&overKiller===test.overKiller,
      'Quick exit was not saved independently of Over Killer');
    bgStats.quickExit={before:test.before,changed:test.changed,active,saved,overKiller};
    bgEmit('background_stage_option',bgStats.quickExit);
    test.done=true;
    return true;
  }
  if(menu.isNull()||!bgHellMenuIs(128)) return true;
  stageAssert(menu.add(528).readPointer().equals(bgGlobal(0x8750E4)),'Unexpected alternate Plug-In menu');
  const focus=sys.add(0x24).readPointer();
  if(focus.isNull()||focus.add(0x148).readS32()!==44) return true;
  const id=focus.add(2016).readS32();
  const mask=pluginChoice(test.order,id,flag(0x8755AC),test.requested);
  if(mask===0x100) {
    stageAssert(!test.changed,'Quick-exit toggle did not take effect');
    test.changed=true;
  }
  test.closing=mask===0x200;
  test.wait=mask===0x100?32:5;
  bgHellPulse(mask,()=>bgPointer(0xBE84A8).equals(menu)&&sys.add(0x24).readPointer().equals(focus)&&
    focus.add(2016).readS32()===id,'hell_setup_wait',now);
  return true;
}
