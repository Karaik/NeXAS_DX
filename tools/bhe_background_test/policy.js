'use strict';
function backgroundBufferQueryAllowed(registered,iid) {
  return registered && (iid==='49a425682475824d920f50e36ab3ab1e'||iid==='85fa9a278149ce11a5210020af0be560');
}
function backgroundTitleConfirmAllowed(state) {
  return state.uiState===1 && state.selectorMatches && state.visible && state.objectId===80 && !state.alreadyConfirmed;
}
function backgroundAttachOnce(registry,listeners,key,install) {
  if(registry.has(key)) return false;
  const listener=install(); registry.add(key); listeners.push(listener); return true;
}
// The template keeps one ordinary weapon installed throughout the normal UI route.
function backgroundTemplateEquipmentAction(current,target,cleared) {
  if(current.length!==14||target.length!==14) throw new Error('Expected fourteen equipment slots');
  if(current[0]!==target[0]) return {kind:'equip',slot:0,weapon:target[0]};
  if(!cleared) {
    const slot=current.findIndex((weapon,index)=>index>0&&weapon!==-1);
    return slot<0?{kind:'cleared'}:{kind:'clear',slot};
  }
  const slot=current.findIndex((weapon,index)=>weapon!==target[index]);
  if(slot<0) return null;
  return target[slot]===-1?{kind:'clear',slot}:{kind:'equip',slot,weapon:target[slot]};
}
function backgroundReplayRowAction(pageStart,index) {
  if(!Number.isInteger(pageStart)||pageStart<0||pageStart>90||
      !Number.isInteger(index)||index<0||index>=100) throw new Error('Invalid replay page/index');
  if(index<pageStart) return {kind:'previous'};
  if(index>=pageStart+10) return {kind:'next'};
  return {kind:'row',command:76+index-pageStart,index,relative:index-pageStart};
}
function backgroundTemplateSaveConfirmAllowed(state) {
  return state.dialogMatches&&state.dialogState===2&&state.dialogKind===0&&state.selectedCommand===665&&
    state.slotIndex===22&&state.relative===state.expectedRelative&&state.confirmationEnabled;
}
if(typeof module!=='undefined') module.exports={backgroundBufferQueryAllowed,backgroundTitleConfirmAllowed,
  backgroundAttachOnce,backgroundTemplateEquipmentAction,backgroundReplayRowAction,backgroundTemplateSaveConfirmAllowed};
