'use strict';
// A camera trial sends only native direction / confirm / cancel pulses.
// The four flags remain owned by the ordinary Plug-In screen.
const cameraGoals={wide:3,wider:5,combined:13,air:8,edge:8,off:0,restart:0,default:0,groupOff:4};
function cameraMask(flags) {
  if(flags.length!==4||!flags.every(v=>Number.isInteger(v)&&[0x26,0x2a].includes(v&63)))
    throw new Error('Uninitialized camera controls');
  return flags.reduce((mask,v,i)=>mask|((v&4)?1<<i:0),0);
}
function cameraNext(flags,mode) {
  const state=cameraMask(flags),goal=cameraGoals[mode];
  if(goal===undefined) throw new Error('Unknown camera trial');
  if((state&6)===6) throw new Error('Two camera presets enabled');
  if(state===goal) return null;
  if((goal&1)&&!(state&1)) return 311;
  // Switch directly, without disabling the old choice by hand.
  if((goal&2)&&!(state&2)) return 312;
  if((goal&4)&&!(state&4)) return 313;
  if((state^goal)&2) return 312;
  if((state^goal)&4) return 313;
  if((state^goal)&1) return 311;
  return 314;
}
if(typeof module!=='undefined') module.exports={cameraGoals,cameraMask,cameraNext};

let bgCameraMenu=null;
function bgCameraSettings() {
  const bank=address=>Array.from({length:4},(_,i)=>bgU32(address+i*4));
  return {live:bank(0x8755c0),saved:bank(0x872f68),coins:bgGlobal(0x875f78).readS32(),
    paid:bank(0x8755b0),earlyExit:bgU32(0x8755ac)};
}
function bgCameraStatus() {
  return {camera:{...bgCameraSettings(),cursor:bgCameraMenu?.cursor??null,
    pending:bgCameraMenu?.pending?.id??null}};
}
function bgCameraUi(sys,now) {
  if(bgCameraMenu?.done||bgStats.stage!=='hell_setup_wait') return false;
  const mode=backgroundPlan.camera,goal=cameraGoals[mode];
  const setup=()=>bgHellMenuIs(0x100000000)&&bgU32(0xCA9904)===20;
  if(!bgCameraMenu) {
    if(!setup()) return true;
    const cmd=[13,42].find(bgButtonAvailable);
    if(cmd===undefined) return true;
    const list=bgPointer(0xBE8864),records=bgPointer(0xBE881C);
    stageAssert(!list.isNull()&&!records.isNull()&&bgPointer(0xBE8868).sub(list).toInt32()===311*4&&
      bgPointer(0xBE8820).sub(records).toInt32()===315*80,'Wrong camera plug-in tables');
    const order=Array.from({length:311},(_,i)=>list.add(i*4).readS32());
    const from=order.indexOf(45);
    stageAssert(from>0&&[45,311,312,313,314,46].every((id,i)=>order[from+i]===id)&&
      [2,3,3,1].every((type,i)=>records.add(80*(311+i)).readS32()===type),'Wrong distance or air groups');
    const before=bgCameraSettings();
    bgCameraMenu={order,before,wait:38,changes:0,deadline:now+120000,done:false,pending:null};
    bgEmit('camera_open',{mode,before});
    if(['default','restart'].includes(mode)) {
      stageAssert(cameraMask(before.live)===0&&cameraMask(before.saved)===0,'Camera enabled before opening the menu');
      bgEmit('camera_close',{after:before});
      bgCameraMenu.done=true;
      return false;
    }
    bgCommand(sys,cmd);
    return true;
  }
  const m=bgCameraMenu;
  stageAssert(now<m.deadline,'Camera menu deadline at '+m.cursor);
  stageAssert(bgPointer(0xBF240C).isNull()&&bgPointer(0xBF2478).isNull(),'Unexpected camera dialog');
  if(m.wait>0){--m.wait;return true;}
  const menu=bgPointer(0xBE84A8);
  if(m.closing) {
    if(!menu.isNull()||!setup()||!(bgButtonAvailable(3)||bgButtonAvailable(32))) return true;
    const after=bgCameraSettings();
    stageAssert(cameraMask(after.live)===goal&&cameraMask(after.saved)===goal,'Camera choice not saved');
    stageAssert(after.coins===m.before.coins&&after.earlyExit===m.before.earlyExit&&
      after.paid.every((v,i)=>v===m.before.paid[i]),'Unexpected debit or unrelated plug-in change');
    bgEmit('camera_close',{after});
    m.done=true;
    return true;
  }
  if(menu.isNull()||!bgHellMenuIs(128)) return true;
  stageAssert(menu.add(528).readPointer().equals(bgGlobal(0x8750e4)),'Expected normal plug-ins');
  const focus=sys.add(0x24).readPointer();
  if(focus.isNull()||focus.add(0x148).readS32()!==44) return true;
  const id=focus.add(2016).readS32(),here=m.order.indexOf(id);
  stageAssert(here>=0,'Unknown menu row');
  m.cursor=id;
  const state=bgCameraSettings();
  if(m.pending) {
    const p=m.pending;
    if(cameraMask(state.live)===cameraMask(p.before.live)) return true;
    stageAssert(++m.changes<=5,'Camera toggles did not converge');
    stageAssert((cameraMask(state.live)&6)!==6,'Native group failed to disarm the other distance');
    bgEmit('camera_change',{id:p.id,parent:p.parent,before:p.before,after:state});
    m.pending=null;
  }
  const action=cameraNext(state.live,mode);
  let mask=0x200;
  if(action===null) {
    m.closing=true;
    m.wait=8;
  } else if(id!==action) {
    mask=here<m.order.indexOf(action)?0x10:0x01;
    m.wait=5;
  } else {
    let parent=null;
    if(id===312||id===313) {
      const row=focus.add(396).readPointer();
      stageAssert(!row.isNull()&&row.add(2016).readS32()===311,'Native camera parent not found');
      parent=311;
    }
    m.pending={id,parent,before:state};
    mask=0x100;
    m.wait=32;
  }
  bgHellPulse(mask,()=>bgPointer(0xBE84A8).equals(menu)&&sys.add(0x24).readPointer().equals(focus)&&
    focus.add(2016).readS32()===id,'hell_setup_wait',now);
  return true;
}
