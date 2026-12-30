// Reopen a game-written high-ID loadout, select all 20 SET buttons, and
// return to the original SET. Read only the numeric IDs, never the names.
function bgCheckWeaponSets(sys, item, plan) {
  if (item.identity.index !== plan.weapon_ids.length - 1 || item.checkedSets) return true;
  const actor = plan.player_meka;
  const begin = bgPointer(0x875f54), end = bgPointer(0x875f58);
  if (begin.isNull() || end.sub(begin).toInt32() < (actor+1)*4336)
    throw new Error('Missing saved equipment bank');
  const bank = begin.add(4336*actor);
  const selected = bank.add(4220).readS32();
  if (selected < 0 || selected >= 20) throw new Error('Invalid active SET');
  const row = k => Array.from({length:14}, (_,i) => bank.add(124 + 208*k + 4*i).readS32());
  const equal = (a,b) => a.length === b.length && a.every((v,i) => v === b[i]);
  if (!item.sets) {
    const original = bgTemplateEquipment();
    if (!equal(original, row(selected)) || !original.some(v => v >= 153))
      throw new Error('The saved high weapon did not survive the restart');
    item.sets = {start:selected, original, index:0, rows:Array.from({length:20},(_,i) => row(i))};
    bgEmit('weapon_set_restart', {actor, selected, original});
  }
  const trial = item.sets, next = (trial.start + trial.index + 1) % 20;
  const command = 438 + next;
  if (bgStats.stage === 'preview_set_wait') {
    if (selected !== next) return false;
    const equipped = bgTemplateEquipment();
    if (!equal(equipped, trial.rows[next]) || !equal(equipped, row(next)))
      throw new Error('SET equipment changed during readback ' + next);
    bgEmit('weapon_set_readback', {actor, selected, equipped});
    bgStats.stage = 'preview_locate';
    if (++trial.index === 20) {
      if (!equal(trial.original, equipped)) throw new Error('Did not return to the initial SET');
      item.checkedSets = true;
    }
  } else if (bgStats.stage === 'preview_set_focus') {
    const ready = () => !bgTemplateEquipmentMenu().isNull() && bgTemplateSelected(sys, command);
    if (ready()) bgTemplatePulse(0x100, ready, 'preview_set_wait');
  } else {
    const button = bgTemplateButton(command);
    if (button.isNull() || button.add(0x164).readS32() !== next || !bgButtonAvailable(command))
      throw new Error('Unavailable SET button ' + command);
    bgTemplateFocus(sys, command, 'preview_set_focus');
  }
  return false;
}
