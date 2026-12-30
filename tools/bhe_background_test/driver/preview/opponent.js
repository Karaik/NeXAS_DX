'use strict';
// Per-template training settings. All changes go through existing menu buttons.
let bgEnemyScrollFrom=-1,bgOpponentCpuBefore=-1,bgOpponentConfirmed=null;
const bgOpponentTriedActions=new Set();

function bgClearOpponentTrial() {
  bgEnemyScrollFrom=-1;
  bgOpponentCpuBefore=-1;
  bgOpponentConfirmed=null;
  bgOpponentTriedActions.clear();
}

function bgOpponentLive() {
  const manager=bgPointer(0x86CE14);
  const target=manager.isNull()?manager:manager.add(0x144).readPointer();
  const unit=target.isNull()?target:target.add(0x158).readPointer();
  return {selectedEnemy:bgU32(0x874EF0),liveEnemy:unit.isNull()?null:unit.add(0x2C).readU32(),
    cpu:bgU32(0x874EEC),moveAi:bgU8(0x86CD34),attackAi:bgU8(0x86CD2B)};
}

function bgOpponentMatches(actual,enemy,cpu) {
  // 5FD490 applies the setting to movement/attack AI.
  return actual.selectedEnemy===enemy&&actual.liveEnemy===enemy&&actual.cpu===cpu&&
    actual.moveAi===Number(cpu===1||cpu===3)&&actual.attackAi===Number(cpu===3);
}

function bgVerifyRecordingOpponent() {
  if(bgOpponentConfirmed===null||!bgOpponentMatches(bgOpponentLive(),bgOpponentConfirmed.enemy,bgOpponentConfirmed.cpu))
    throw new Error('Live training opponent changed during template recording');
}

function bgEnemyListAction(sys,enemy) {
  // 4DF920/4E0150: sixty buttons show six entries per scroll row.
  const menu=bgTemplateMenu(0xBE8574,0x7E2A14);
  if(menu.isNull()) return;
  const begin=menu.add(0x3DC).readPointer(),end=menu.add(0x3E0).readPointer();
  if(begin.isNull()) return;
  const count=end.sub(begin).toInt32()/4,page=bgU32(0x87749C);
  if(!Number.isInteger(count)||count<0) throw new Error('Invalid normal enemy list');
  let index=0;
  while(index<count&&begin.add(index*4).readS32()!==enemy) index++;
  if(index===count) throw new Error('Enemy '+enemy+' is absent from the normal enemy list');
  const relative=index-6*page;
  bgStats.opponent.list={count,page,index,relative};
  if(relative<0||relative>=60) {
    bgEnemyScrollFrom=page;
    bgTemplateOpen(sys,relative<0?[1,75]:[2,86],'template_opponent_scroll');
    return;
  }
  const command=519+relative,button=bgTemplateButton(command);
  if(button.isNull()) return;
  if(!button.readPointer().equals(bgGlobal(0x7E2AE4))) throw new Error('Unexpected normal enemy row type');
  if(button.add(0x398).readS32()!==relative||button.add(0x394).readS32()!==enemy) return;
  if(button.add(0x15D).readU8()!==0) throw new Error('Enemy '+enemy+' is locked or disabled in the private Save');
  if(bgButtonAvailable(command)) bgTemplateFocus(sys,command,'template_opponent_focus_enemy');
}

function bgTemplateOpponentTick(sys,stage) {
  const request=bgCurrentTemplate.training_opponent,actual=bgOpponentLive();
  const cpu=request.enemy_cpu,option=175+cpu;
  bgStats.opponent={stage,requested:request,actual};
  if(stage==='template_opponent_list') {
    bgEnemyListAction(sys,request.enemy_meka);
    return;
  }
  if(stage==='template_opponent_scroll') {
    if(bgU32(0x87749C)!==bgEnemyScrollFrom) bgStats.stage='template_opponent_list';
    return;
  }
  if(stage==='template_opponent_focus_enemy') {
    const command=bgTemplateCommandId;
    const selected=()=>{
      const row=bgTemplateButton(command);
      return !row.isNull()&&row.add(0x394).readS32()===request.enemy_meka&&row.add(0x15D).readU8()===0&&bgTemplateSelected(sys,command);
    };
    if(selected()) bgTemplatePulse(0x100,selected,'template_opponent_enemy_applied');
    return;
  }
  if(stage==='template_opponent_enemy_applied') {
    if(!bgTemplateMenu(0xBE8574,0x7E2A14).isNull()||!bgTemplateTrainingReady()) return;
    if(actual.selectedEnemy!==request.enemy_meka) throw new Error('Enemy selector closed with a different Meka ID');
    if(actual.liveEnemy===request.enemy_meka) bgStats.stage='template_opponent_check';
    return;
  }
  if(stage==='template_opponent_focus_action') {
    const command=bgTemplateCommandId;
    const selected=()=>bgTemplateSelected(sys,command);
    if(selected()) bgTemplatePulse(0x100,selected,'template_opponent_action_applied');
    return;
  }
  if(stage==='template_opponent_action_applied') {
    if(actual.cpu!==bgOpponentCpuBefore||bgTemplateCommandId===156&&bgButtonAvailable(option))
      bgStats.stage='template_opponent_check';
    return;
  }
  if(stage!=='template_opponent_check'||!bgTemplateTrainingReady()) return;
  if(request.enemy_meka!==null&&actual.selectedEnemy!==request.enemy_meka) {
    if((bgU8(0x87537C)&8)!==0) throw new Error('Enemy selection is disabled in the training settings');
    bgTemplateOpen(sys,[153],'template_opponent_list');
    return;
  }
  if(actual.liveEnemy===null||actual.liveEnemy!==actual.selectedEnemy) return;
  if(actual.cpu!==cpu) {
    // 4C0D00 constructs 175..178 under 156. 47D8B0/4C05F0
    // cycles the enabled choices when the child buttons are hidden.
    const child=bgTemplateButton(option);
    if((cpu===3&&(bgU8(0x875384)&8)!==0)||(!child.isNull()&&child.add(0x15D).readU8()!==0))
      throw new Error('Enemy action '+cpu+' is disabled in the normal training menu');
    const command=bgButtonAvailable(option)?option:156;
    bgStats.opponent.actionCommand=command;
    if(!bgButtonAvailable(command)) return;
    const attempt=command+'/'+actual.cpu;
    if(bgOpponentTriedActions.has(attempt)) throw new Error('Enemy action cycle did not reach '+cpu);
    bgOpponentTriedActions.add(attempt);
    bgOpponentCpuBefore=actual.cpu;
    bgTemplateFocus(sys,command,'template_opponent_focus_action');
    return;
  }
  if(!bgOpponentMatches(actual,actual.selectedEnemy,cpu)) return;
  bgOpponentConfirmed={enemy:actual.selectedEnemy,cpu};
  bgTemplateRequireLoadout();
  if(bgButtonAvailable(155)) {
    bgEmit('background_template_opponent_verified',{...actual,requested:request});
    bgTemplateOpen(sys,[155],'template_recording');
  }
}
