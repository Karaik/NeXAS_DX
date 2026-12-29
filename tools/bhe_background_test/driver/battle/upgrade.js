'use strict';
// A test visits the regular Hell Plug-In screen. It only sends menu pulses.
// Currency, profile flags, save records and player values are observation-only.
const upgradePrices=[500,1000,500,1000];
function upgradeMask(flags) {
  if(flags.length!==5||flags.some(v=>!Number.isInteger(v))) throw new Error('Invalid plug-in bank');
  let value=0;
  for(let i=0;i<4;i++) {
    const state=flags[i+1]&0x3f;
    if(![0x1a,0x26,0x2a].includes(state)) throw new Error('Uninitialized upgrade '+(307+i));
    if(state===0x26) value|=1<<i;
  }
  return value;
}
function upgradeNext(flags,desired,coins) {
  const changed=upgradeMask(flags)^desired;
  for(let i=0;i<4;i++) {
    if(!(changed&(1<<i))) continue;
    const locked=(flags[i+1]&0x10)!==0;
    return {id:307+i,kind:locked?(coins>=upgradePrices[i]?'buy':'deny'):'toggle'};
  }
  return null;
}
function bgUpgradeSnapshot() {
  const bank=address=>Array.from({length:5},(_,i)=>bgU32(address+4*i));
  return {live:bank(0x8755ac),saved:bank(0x872f54),coins:bgGlobal(0x875f78).readS32(),
    spent:bgU32(0x873818),forceSpent:bgU32(0x873814),force:bgU32(0x8750dc),overKiller:bgU32(0x875174)};
}
let bgUpgrade=null;
function bgUpgradeStatus() {
  const test=bgUpgrade;
  return {upgrade:{...bgUpgradeSnapshot(),cursor:test?.cursor??null,pending:test?.pending?.id??null,
    dialog:bgPointer(0xBF2478).toString(),message:bgPointer(0xBF240C).toString()}};
}
function bgUpgradeStart(sys,now) {
  if(!bgHellMenuIs(0x100000000)||bgU32(0xCA9904)!==20) return;
  const command=[13,42].find(bgButtonAvailable);
  if(command===undefined) return;
  const begin=bgPointer(0xBE881C),end=bgPointer(0xBE8820);
  const list=bgPointer(0xBE8864),tail=bgPointer(0xBE8868);
  const rows=end.sub(begin).toInt32()/80,tree=rows===315;
  stageAssert(!begin.isNull()&&!list.isNull()&&(tree||rows===311)&&
    tail.sub(list).toInt32()===(rows-4)*4,'The paid extension tables are missing');
  const order=Array.from({length:rows-4},(_,i)=>list.add(i*4).readS32());
  const groups=tree?[[12,13,14,15,309,310,16],[20,21,22,23,24,307,308,25],
    [36,306,37],[42,43,44,45,311,312,313,314,46]]:[[36,306,307,308,309,310,37]];
  stageAssert(groups.every(group=>group.every((id,i)=>order[order.indexOf(group[0])+i]===id))&&
    new Set(order).size===order.length,'Invalid extension order');
  if(tree) stageAssert([307,308,309,310].every(id=>begin.add(id*80).readS32()===3),'Expected native child items');
  const prices=upgradePrices.map((_,i)=>begin.add((307+i)*80+20).readS32());
  stageAssert(prices.every((v,i)=>v===upgradePrices[i]),'Unexpected upgrade prices');
  const before=bgUpgradeSnapshot();
  upgradeMask(before.live);
  bgUpgrade={order,tree,before,deadline:now+90000,wait:38,pending:null,closing:false,done:false,changes:0};
  bgEmit('upgrade_open',{before,prices});
  if(backgroundPlan.upgradeMode==='readback') {
    // Checking a restart must not open the shop or repair the previous run.
    stageAssert(upgradeMask(before.live)===15&&upgradeMask(before.saved)===15,'Saved upgrades missing after restart');
    bgEmit('upgrade_close',{after:before});
    bgUpgrade.done=true;
    return;
  }
  bgCommand(sys,command);
  bgEmit('background_command',{command,upgrades:true});
}
function bgUpgradeCheckChange(test,now) {
  const p=test.pending;
  const dialog=bgPointer(0xBF2478);
  const message=bgPointer(0xBF240C);
  if(p.kind==='deny') {
    stageAssert(dialog.isNull(),'Unexpected purchase despite insufficient coins');
    if(message.isNull()||bgU32(0x879A10)!==16) return true;
    const after=bgUpgradeSnapshot();
    stageAssert(p.before.coins<upgradePrices[p.id-307]&&p.before.coins===after.coins&&
      p.before.spent===after.spent&&JSON.stringify(p.before.live)===JSON.stringify(after.live),
      'Unexpected debit during native refusal');
    bgEmit('upgrade_denied',{id:p.id,before:p.before,after,message:true});
    test.denied=true;
    bgStageQuit();
    return true;
  }
  stageAssert(message.isNull(),'Unexpected native message during extension selection');
  if(!dialog.isNull()) {
    stageAssert(p.kind==='buy'&&bgHellDialogKind()===14&&bgU32(0x876F54)===0x8000,
      'Unexpected upgrade confirmation');
    if(!p.confirmed&&bgHellConfirm(p.sys,14,'hell_setup_wait',now)) {
      p.confirmed=true;
      test.wait=35;
    }
    return true;
  }
  if(p.kind==='buy'&&!p.confirmed) return true;
  if(test.wait>0) { --test.wait; return true; }
  const after=bgUpgradeSnapshot(),flag=after.live[p.id-306]&0x3f;
  if(flag===(p.before.live[p.id-306]&0x3f)) return true;
  const charge=p.kind==='buy'?upgradePrices[p.id-307]:0;
  stageAssert(p.before.coins-after.coins===charge&&after.spent-p.before.spent===charge&&
    after.force===p.before.force&&after.forceSpent===p.before.forceSpent&&
    after.overKiller===p.before.overKiller&&p.payment===-charge,
    'Wrong currency, price or spending ledger for '+p.id);
  stageAssert(p.kind!=='buy'||p.nativeId===p.id,'Purchase did not reach the requested native row');
  stageAssert(p.before.live.every((state,i)=>i===p.id-306||state===after.live[i]),
    'A different upgrade changed unexpectedly');
  stageAssert([0x26,0x2a].includes(flag),'Item was not unlocked');
  bgEmit('upgrade_change',{id:p.id,kind:p.kind,before:p.before,after,confirmed:p.confirmed,payment:p.payment});
  test.pending=null;
  return false;
}
function bgUpgradeUi(sys,now) {
  if(bgUpgrade?.denied) return true;
  if(bgStats.stage!=='hell_setup_wait'||bgUpgrade?.done) return false;
  if(!bgUpgrade) { bgUpgradeStart(sys,now);return true; }
  const t=bgUpgrade;
  stageAssert(now<t.deadline,'Upgrade menu timed out at '+t.cursor);
  if(t.pending&&bgUpgradeCheckChange(t,now)) return true;
  stageAssert(bgPointer(0xBF240C).isNull()&&bgPointer(0xBF2478).isNull(),'Unexpected upgrade dialog');
  if(t.wait>0) { --t.wait;return true; }
  const menu=bgPointer(0xBE84A8);
  if(t.closing) {
    if(!menu.isNull()||!bgHellMenuIs(0x100000000)||!(bgButtonAvailable(3)||bgButtonAvailable(32))) return true;
    const after=bgUpgradeSnapshot();
    stageAssert(upgradeMask(after.live)===backgroundPlan.upgradeMask&&
      upgradeMask(after.saved)===backgroundPlan.upgradeMask&&after.overKiller===t.before.overKiller&&
      after.live[0]===t.before.live[0],'Paid settings were not saved independently');
    bgEmit('upgrade_close',{after});
    t.done=true;
    return true;
  }
  if(menu.isNull()||!bgHellMenuIs(128)) return true;
  // 51FF5E writes just one byte. Three padding bytes are uninitialized.
  const mode=menu.add(520).readU8(),wallet=menu.add(524).readPointer(),bank=menu.add(528).readPointer();
  if (t.cursor===undefined) bgEmit('upgrade_menu',{mode,wallet:wallet.toString(),bank:bank.toString()});
  stageAssert(bank.equals(bgGlobal(0x8750E4))&&wallet.equals(bgGlobal(0x8750DC))&&mode===0,
    'Expected the ordinary Hell Plug-In menu, not a Quest menu');
  const focus=sys.add(0x24).readPointer();
  if(focus.isNull()||focus.add(0x148).readS32()!==44) return true;
  const id=focus.add(2016).readS32(),here=t.order.indexOf(id);
  stageAssert(here>=0,'Unknown plug-in selection');
  const before=bgUpgradeSnapshot(),action=upgradeNext(before.live,backgroundPlan.upgradeMask,before.coins);
  t.cursor=id;
  let mask=0x200;
  if(!action) {
    t.closing=true;
    t.wait=5;
  } else if(id!==action.id) {
    mask=here<t.order.indexOf(action.id)?0x10:0x01;
    t.wait=5;
  } else {
    if(t.tree) {
      const parent=focus.add(396).readPointer();
      stageAssert(!parent.isNull()&&parent.add(2016).readS32()===(id<309?20:12),'Wrong native parent for '+id);
      bgEmit('upgrade_parent',{id,parent:parent.add(2016).readS32()});
    }
    stageAssert(++t.changes<=8,'Repeated upgrade attempt detected');
    t.pending={...action,before,sys,confirmed:false,payment:0,nativeId:null};
    mask=0x100;
    t.wait=30;
  }
  bgHellPulse(mask,()=>bgPointer(0xBE84A8).equals(menu)&&sys.add(0x24).readPointer().equals(focus)&&
    focus.add(2016).readS32()===id,'hell_setup_wait',now);
  return true;
}
function bgUpgradeReadback(r) {
  const player=bgPointer(0x86CF88);
  stageAssert(bgUpgrade?.done&&!player.isNull()&&player.toString()===r.player,'Lost the upgrade test actor');
  const stats={after:bgUpgradeSnapshot(),outerMode:bgU32(0x86CD5C),player:r.playerMeka,
    hpMax:player.add(0x1618).readS32(),boosterMax:player.add(0x192c).readS32()};
  r.upgrade=stats;
  bgEmit('upgrade_combat',stats);
  stageAssert(stats.outerMode===4&&upgradeMask(stats.after.live)===backgroundPlan.upgradeMask,
    'Unexpected upgrade mask during Hell combat');
}
if(typeof backgroundPlan!=='undefined'&&backgroundPlan.upgrades===true) {
  // 51FC30 is the real purchase handler. 452ED0 is the stock wallet debit
  // used by these four rows. Checking both prevents a UI-only false success.
  bgListeners.push(Interceptor.attach(bgAddr('upgrade_purchase'),{onEnter(args) {
    const p=bgUpgrade?.pending;
    if(!p) return;
    try {
      const row=args[0].readPointer().add(2016).readS32();
      stageAssert(p.confirmed&&p.kind==='buy'&&p.id===row&&p.nativeId===null,'Wrong native purchase');
      p.nativeId=row;
    } catch(e) { bgFail('Upgrade purchase: '+e.message); }
  }}));
  bgListeners.push(Interceptor.attach(bgAddr('upgrade_coin'),{onEnter(args) {
    const p=bgUpgrade?.pending;
    if(!p) return;
    try {
      const amount=args[0].toInt32();
      stageAssert(this.context.ecx.equals(bgGlobal(0x870ca8))&&p.kind==='buy'&&p.nativeId===p.id&&
        p.payment===0&&amount===-upgradePrices[p.id-307],'Wrong or repeated native wallet debit');
      p.payment=amount;
    } catch(e) { bgFail('Upgrade wallet: '+e.message); }
  }}));
}
