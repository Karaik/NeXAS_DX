'use strict';
// A single opt-in Hell round. Ask the game to save it, toggle ID 306
// through the same menu, then open that file in the native playback menu.
const bgCross = {recorded: backgroundPlan.quickExit === 'on', loaded: false, exit: null, switching: false};

function bgCrossObserve() {
  bgListeners.push(Interceptor.attach(bgAddr('stage_replay_load'), {
    onEnter(args) { this.slot = args[0].toInt32() + 1; },
    onLeave() {
      try {
        stageAssert(this.slot === backgroundPlan.replay_slot && bgCross.switching, 'Unexpected Hell replay slot');
        const tag = bgU32(0x8701D4);
        stageAssert(tag === (bgCross.recorded ? 0x4E580104 : 0x4E580100), 'Replay marker missing on load');
        stageAssert(bgU32(0x86CD24) !== 0 && bgU32(0xCA7538) === bgStagePlan().row,
          'Wrong playback mode or stage');
        bgCross.loaded = true;
        bgCross.tag = tag;
        bgEmit('background_stage_replay_loaded', {slot: this.slot, tag});
        bgHellStage('exit_replay_playing', Date.now(), 540000);
      } catch (e) { bgFail(e.message); }
    }
  }));
  bgListeners.push(Interceptor.attach(bgAddr('stage_exit'), {
    onEnter() {
      try {
        const unit = this.context.ecx;
        if (!bgCross.loaded || bgCross.exit !== null || !unit.equals(bgPointer(0x86CF88)) ||
            unit.add(0x161C).readS32() !== 0) return;
        bgCross.exit = bgU32(0x870CA0);
        bgCross.active = (bgU32(0x8755AC) & 4) !== 0;
        bgCross.saved = (bgU32(0x872F54) & 4) !== 0;
        bgCross.playbackMode = bgU32(0x86CD24);
        bgCross.meka = unit.add(0x158).readPointer().add(0x2C).readU32();
        bgCross.gear = bgTemplateEquipment();
        bgEmit('background_stage_replay_exit', {...bgCross, expected: bgStageResult.playerExitCounter});
        stageAssert(bgCross.playbackMode !== 0 && bgCross.active === !bgCross.recorded &&
          bgCross.saved === bgCross.active && bgCross.meka === bgStageResult.playerMeka &&
          bgCross.gear.every((w, i) => w === bgStageResult.equipment[i]),
          'Replay altered the live preference or restored different equipment');
      } catch (e) { bgFail(e.message); }
    }
  }));
}

function bgCrossUi(sys, now) {
  const phase = bgStats.stage;
  if (phase === 'stage_result') {
    if (bgPointer(0xBF2478).isNull()) return true;
    if (bgHellConfirm(sys, 13, 'hell_save_wait', now)) bgHellState.promptAccepted = true;
    return true;
  }
  if (phase.startsWith('hell_save_')) {
    bgHellUiDecision(sys, now);
    return true;
  }
  if (phase === 'hell_setup_wait' && bgCross.switching) {
    if (bgStageOption(sys, now, !bgCross.recorded)) return true;
    const cmd = [15, 44].find(bgButtonAvailable);
    if (cmd === undefined) return true;
    bgCross.opposite = bgStats.quickExit;
    bgStats.quickExit = bgCross.before;
    bgCommand(sys, cmd);
    bgHellStage('exit_replay_list', now, 30000);
    return true;
  }
  if (phase === 'exit_replay_list') {
    if (!bgHellMenuIs(0x10000)) return true;
    const action = backgroundReplayRowAction(bgU32(0x8776E8), backgroundPlan.replay_slot - 1);
    if (action.kind === 'row') {
      bgHellState.row = action;
      if (bgButtonAvailable(action.command)) bgHellFocus(sys, action.command, 'exit_replay_focus', now);
    } else {
      const cmd = (action.kind === 'previous' ? [1, 75] : [2, 86]).find(bgButtonAvailable);
      if (cmd !== undefined) bgCommand(sys, cmd);
    }
    return true;
  }
  if (phase === 'exit_replay_focus') {
    const ready = () => bgHellMenuIs(0x10000) && bgTemplateSelected(sys, bgHellState.command);
    if (ready()) bgHellPulse(0x100, ready, 'exit_replay_confirm', now);
    return true;
  }
  if (phase === 'exit_replay_confirm') {
    if (!bgPointer(0xBF2478).isNull()) {
      stageAssert(sys.add(0x150).readS32() === backgroundPlan.replay_slot - 1 &&
        sys.add(0x154).readS32() === bgHellState.row.relative, 'Replay selection changed');
      bgHellConfirm(sys, 1, 'exit_replay_loading', now);
    }
    return true;
  }
  return false;
}

function bgCrossPoll(now) {
  const phase = bgStats.stage;
  if (phase === 'hell_save_confirm') {
    bgHellPoll(bgPointer(0x879A0C), now);
    return true;
  }
  if (phase === 'hell_wait_save_exit' && !bgHellMenuIs(0x8000) && bgPointer(0xBF2478).isNull()) {
    if (!bgHellMenuIs(0x100000000) && !bgHellMenuIs(0x200000000)) return true;
    bgCross.switching = true;
    bgCross.before = bgStats.quickExit;
    bgCross.sha256 = bgHellState.file.sha256;
    bgOption = null;
    bgHellStage(bgHellMenuIs(0x100000000) ? 'hell_setup_wait' : 'stage_back', now, 90000);
    return true;
  }
  if (phase === 'exit_replay_playing' && bgCross.exit !== null && bgU8(0x870C9D) === 0) {
    stageAssert(bgCross.exit === bgStageResult.playerExitCounter, 'Playback and recording removed the player on different frames');
    bgStats.exitReplay = bgCross;
    bgEmit('background_stage_result', {result: stageSummary({...bgStageResult, reason: 'native_replay'})});
    ++bgStageIndex;
    bgStageQuit();
    return true;
  }
  return phase === 'stage_result';
}
