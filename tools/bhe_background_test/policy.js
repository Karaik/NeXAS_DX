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
if(typeof module!=='undefined') module.exports={backgroundBufferQueryAllowed,backgroundTitleConfirmAllowed,backgroundAttachOnce};
