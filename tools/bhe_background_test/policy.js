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
  if(target.some(weapon=>!Number.isInteger(weapon)||weapon< -1||weapon>152)) throw new Error('Invalid template equipment ID');
  const anchor=target.findIndex((weapon,index)=>index<12&&weapon>=0);
  if(anchor<0) throw new Error('Template requires an ordinary weapon');
  if(current[anchor]!==target[anchor]) return {kind:'equip',slot:anchor,weapon:target[anchor]};
  if(!cleared) {
    const slot=current.findIndex((weapon,index)=>index!==anchor&&weapon!==-1);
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
  return Number.isInteger(state.expectedSlotIndex)&&state.expectedSlotIndex>=0&&state.expectedSlotIndex<100&&
    state.dialogMatches&&state.dialogState===2&&state.dialogKind===0&&state.selectedCommand===665&&
    state.slotIndex===state.expectedSlotIndex&&state.relative===state.expectedRelative&&state.confirmationEnabled;
}
function backgroundNaturalClosure(end) {
  return !!end&&end.tama===0&&end.script===0&&
    [end.player,end.target].every(actor=>actor&&actor.active===-1&&actor.control===0);
}
// Each planned replay has its own normal lifecycle.
class BackgroundReplayBatch {
  constructor(rounds,now,collectAll=false) {
    this.collectAll=collectAll===true;
    if(!Array.isArray(rounds)||rounds.length<2||rounds.length>100||
       new Set(rounds.map(round=>round.replay_slot)).size!==rounds.length)
      throw new Error('Expected 2 to 100 distinct replay slots');
    this.rounds=rounds;this.index=0;this.results=[];this.lastFrame=-1;this.failure=null;this.pendingLoad=null;
    this.transition('training',now,15000);
  }
  get round() { return this.rounds[this.index]; }
  transition(stage,now,budget) { this.stage=stage;this.deadline=now+budget; }
  loadEntered(slot,replaySha256) {
    if(this.stage!=='loading'||this.pendingLoad!==null||slot!==this.round.replay_slot||replaySha256!==this.round.replay_sha256)
      throw new Error('Planned replay load identity changed');
    this.pendingLoad={roundId:this.round.round_id,replaySlot:slot,replaySha256,armed:false};
  }
  initializationReturned(observed,arm) {
    const pending=this.pendingLoad;
    if(this.stage!=='loading'||pending===null||pending.roundId!==this.round.round_id||pending.armed) return false;
    if(observed.active!==1) return false;
    if(observed.counter!==0) throw new Error('Replay initialization did not return at fresh counter zero');
    arm(pending);pending.armed=true;return true;
  }
  step(s) {
    if(this.failure) throw new Error(this.failure);
    if(this.stage==='complete') return null;
    if(s.speed!==1) throw new Error('Replay batch requires default 1x speed (874EFC=1), observed '+s.speed);
    if(s.loop!==0||s.loopPending!==0) throw new Error('Replay batch requires loop off and no pending automatic restart');
    if(s.observerFailure) throw new Error('Replay round invalid: '+s.observerFailure);
    if(s.now>this.deadline) throw new Error('Replay batch stage timeout: '+this.stage);
    if(s.nativeBusy||s.frame===this.lastFrame) return null;
    this.lastFrame=s.frame;
    if(this.stage==='training'&&s.flagsExited&&s.trainingReady&&s.canRecord) {
      this.transition('recording',s.now,15000);return {kind:'command',command:155};
    }
    if(this.stage==='recording'&&s.recordingReady) {
      this.transition('loading',s.now,15000);return {kind:'load',loadSlot:this.round.replay_slot,round:this.round};
    }
    if(this.stage==='loading'&&s.armed) {
      this.transition('playing',s.now,this.round.play_timeout_ms);return {kind:'started',round:this.round};
    }
    if(this.stage==='playing'&&s.sealed) {
      if(s.sealed.roundId!==this.round.round_id||!s.naturalEnd) throw new Error('Missing or mismatched sealed natural end');
      const naturalEnd=JSON.parse(JSON.stringify(s.naturalEnd));
      const ko=naturalEnd.targetKoObservation;
      const departed=naturalEnd.target===null&&naturalEnd.targetPresent===false&&ko&&
        [121,122].includes(this.round.player_meka)&&this.round.enemy_cpu===0&&ko.meka===this.round.enemy_meka&&
        Number.isInteger(ko.hp)&&ko.hp<=0&&Number.isInteger(ko.frame)&&ko.frame>=0&&ko.frame<this.round.frames;
      const actors=departed?[naturalEnd.player]:[naturalEnd.player,naturalEnd.target];
      if(this.collectAll&&(![naturalEnd.tama,naturalEnd.script].every(n=>Number.isInteger(n)&&n>=0)||
         !actors.every(a=>a&&Number.isInteger(a.active)&&Number.isInteger(a.control))))
        throw new Error('Incomplete pre-exit combat snapshot');
      this.current={roundId:this.round.round_id,replaySlot:this.round.replay_slot,
        observer:s.sealed,initialState:s.initialState?JSON.parse(JSON.stringify(s.initialState)):null,naturalEnd,naturallyClosed:backgroundNaturalClosure(naturalEnd),lifecycleExited:false};
      this.transition('finishing',s.now,5000);return {kind:'terminal',result:this.current};
    }
    if(this.stage==='finishing'&&s.canExit) {
      this.transition('verifying_exit',s.now,15000);return {kind:'command',command:167};
    }
    if(this.stage==='verifying_exit'&&s.flagsExited&&s.trainingReady&&s.exitClean) {
      if(this.collectAll) {
        if(!backgroundNaturalClosure(s.exitState)) throw new Error('Missing clean post-exit snapshot');
        const {tick,counter,player,target,tama,script}=s.exitState;
        const actor=a=>({meka:a.meka,active:a.active,control:a.control});
        this.current.exitState={tick,counter,tama,script,player:actor(player),target:actor(target),
          flagsExited:s.flagsExited,trainingReady:s.trainingReady};
      }
      this.current.lifecycleExited=true;this.results.push(this.current);
      if(!this.current.naturallyClosed&&!this.collectAll) {
        this.failure='Replay '+this.round.replay_slot+' natural end is unclosed; exit cleanup is not acceptance';
        this.stage='failed';return {kind:'round_complete',result:this.current,final:false,failure:this.failure};
      }
      const final=this.index===this.rounds.length-1;
      if(final) this.stage='complete';
      else { this.index++;this.pendingLoad=null;this.transition('training',s.now,15000); }
      return {kind:'round_complete',result:this.current,final};
    }
    return null;
  }
}
if(typeof module!=='undefined') module.exports={backgroundBufferQueryAllowed,backgroundTitleConfirmAllowed,
  backgroundAttachOnce,backgroundTemplateEquipmentAction,backgroundReplayRowAction,backgroundTemplateSaveConfirmAllowed,
  backgroundNaturalClosure,BackgroundReplayBatch};
