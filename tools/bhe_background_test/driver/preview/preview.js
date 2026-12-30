// One outstanding menu selection. The host acknowledges the ordered native events.
const bgPreviewSeries = Array.isArray(backgroundPlan.menus);
const bgPreviewExits = [];
function bgPreviewPlan() {
  return bgPreviewSeries ? backgroundPlan.menus[bgPreviewExits.length] : backgroundPlan;
}
function bgPreviewScope() {
  return bgPreviewSeries ? {menuIndex: bgPreviewExits.length, meka: bgPreviewPlan().player_meka} : {};
}
let bgPreviewIndex = 0, bgPreviewItem = null;
let bgPreviewExitMenu = null, bgPreviewExitAttempts = 0, bgPreviewExitAfter = 0;

function bgPreviewMiss(reason) {
  bgEmit('background_preview_missed', {...bgPreviewItem.identity, reason});
  bgStats.stage = 'preview_ack';
}

function bgPreviewLeaveEquipment(sys, menu, now) {
  if (menu.isNull()) {
    // The shared template route verifies the return to normal training.
    bgStats.stage = 'template_equipment_exit';
    return;
  }
  if (bgPreviewExitMenu === null) bgPreviewExitMenu = menu.toString();
  const sameEquipment = () => {
    const current = bgTemplateEquipmentMenu();
    return !current.isNull() && current.toString() === bgPreviewExitMenu && current.add(0x180).readS32() < 0 &&
      bgU32(0x86CD54) === bgPreviewPlan().player_meka && bgU8(0x86CD23) === 1 &&
      bgU32(0x879A10) === 64 && bgGlobal(0x876F58).readU64().toString() === '32' &&
      bgPointer(0xBF240C).isNull() && bgPointer(0xBF2478).isNull();
  };
  if (now < bgPreviewExitAfter || !sameEquipment()) return;
  if (bgPreviewExitAttempts >= 3) throw new Error('Equipment menu still open after three B input pulses');
  bgPreviewExitAttempts++;
  bgPreviewExitAfter = now + 750;
  const selected = sys.add(0x24).readPointer();
  bgEmit('background_preview_exit_input', {...bgPreviewScope(), attempt: bgPreviewExitAttempts, menu: bgPreviewExitMenu,
    selectedCommand: selected.isNull() ? null : selected.add(0x9C).readS32()});
  bgTemplatePulse(0x200, sameEquipment, 'preview_leaving');
}

// Called only after the equipment menu has closed and normal training is ready.
// The observer changes actors here, never in response to a stray native request.
function bgPreviewReturned() {
  if (bgPreviewSeries) {
    const meka = bgU32(0x86CD54);
    if (bgPreviewItem !== null || bgPreviewIndex !== bgPreviewPlan().weapon_ids.length ||
        meka !== bgPreviewPlan().player_meka || !bgPreviewExitAttempts || bgTemplateInputCheck !== null ||
        bgInputSlot.readU32() !== 0) throw new Error('Unexpected equipment preview return');
    const exit = {...bgPreviewScope(), menu: bgPreviewExitMenu, attempts: bgPreviewExitAttempts,
      items: bgPreviewIndex, trainingReady: true, previewMode: bgU8(0x86CD23), uiState: bgU32(0x879A10)};
    bgEmit('background_preview_menu_exit', exit);
    bgPreviewExits.push(exit);
    if (bgPreviewExits.length < backgroundPlan.menus.length) {
      bgCurrentTemplate = bgPreviewPlan();
      globalThis.__nexasAdvancePreview(bgPreviewExits.length, bgCurrentTemplate.player_meka);
      bgPreviewIndex = 0;
      bgPreviewExitMenu = null;
      bgPreviewExitAttempts = bgPreviewExitAfter = 0;
      bgTemplateCommandId = bgTemplateScrollFrom = -1;
      bgTemplateScrollWeapon.inventorySent = false;
      bgStats.stage = 'training';
      return;
    }
    bgStats.menuExits = bgPreviewExits;
  }
  bgStats.stage = 'completed';
  bgEmit('background_complete', {...bgStats, previewMenuExited: true});
  bgQuit(0);
}

// Only inspect the live list for a specifically pinned persistent action.
// Sampling happens on the game's own menu tick. An incomplete list gives no evidence.
function bgPreviewObjects(item) {
  const pair = bgPreviewPlan().object_checks?.[String(item.identity.weapon)];
  if (!pair) return;
  const tick = bgU32(0x879A5C);
  if (tick === item.lastSample) return;
  item.lastSample = tick;
  const player = bgPointer(0x86CF88), preview = bgPointer(0x86CE14);
  const enemy = preview.add(0x144).readPointer();
  const tama = bgU32(0x86CE8C), script = bgU32(0x86CEA8);
  if (player.isNull() || enemy.isNull() || tama < 1 || tama > 64 || script !== 0 ||
      player.add(0x18DC).readS32() !== -1 || enemy.add(0x18DC).readS32() !== -1 ||
      preview.add(0x150).readPointer().toString() !== item.focus.descriptor) {
    item.since = undefined;
    return;
  }
  const head = bgPointer(0x86CE88), objects = [];
  if (head.isNull()) return;
  let node = head.readPointer();
  while (!node.isNull() && !node.equals(head) && objects.length < tama) {
    const object = node.add(8).readPointer();
    if (object.isNull()) return;
    objects.push([object.add(0x15B8).readU32(), object.add(0x15BC).readU32()]);
    node = node.readPointer();
  }
  if (!node.equals(head) || objects.length !== tama || !objects.some(([g, a]) => g === pair[0] && a === pair[1])) {
    item.since = undefined;
    if (item.lastMismatch === undefined || tick - item.lastMismatch >= 180) {
      item.lastMismatch = tick;
      bgEmit('menu_object_sample', {...item.identity, tick, objects, tama, script});
    }
    return;
  }
  if (item.since === undefined) item.since = tick;
  if (tick - item.since >= 15 && (item.reported === undefined || tick - item.reported >= 30)) {
    item.reported = tick;
    bgEmit('background_preview_objects', {...item.identity, tick, since: item.since,
      actor: player.toString(), enemy: enemy.toString(), playerActive: -1, enemyActive: -1, script, tama, objects});
  }
}

function bgPreviewTick(sys, now) {
  const menu = bgTemplateEquipmentMenu(), plan = bgPreviewPlan();
  if (bgStats.stage === 'preview_leaving' ||
      (bgPreviewItem === null && bgPreviewIndex === plan.weapon_ids.length)) {
    bgPreviewLeaveEquipment(sys, menu, now);
    return;
  }
  if (menu.isNull()) {
    if (bgPreviewItem) throw new Error('Equipment menu closed during a preview');
    return;
  }
  if (bgU32(0x86CD54) !== plan.player_meka || bgU8(0x86CD23) !== 1 ||
      menu.add(0x180).readS32() >= 0) throw new Error('Unexpected menu actor, preview mode or pending equipment');
  if (!bgPreviewItem) {
    if (bgPreviewIndex === 0)
      bgEmit('background_menu_loadout', {...bgPreviewScope(), meka: bgU32(0x86CD54), equipment: bgTemplateEquipment()});
    const identity = {...bgPreviewScope(), index: bgPreviewIndex, weapon: plan.weapon_ids[bgPreviewIndex],
      meka: plan.player_meka};
    bgPreviewItem = {identity, deadline: now + plan.item_timeout_ms, focus: null, ack: null};
    recv('preview-result', message => {
      const result = message.payload;
      if (!bgPreviewItem || bgPreviewItem.identity !== identity || result.index !== identity.index ||
          result.weapon !== identity.weapon || (bgPreviewSeries && (result.menuIndex !== identity.menuIndex ||
            result.meka !== identity.meka || result.status === 'failed')) ||
          !['passed', 'failed', 'released'].includes(result.status)) {
        bgFail('Host acknowledged an unexpected menu preview');
        return;
      }
      bgPreviewItem.ack = result;
    });
    bgEmit('background_preview_begin', identity);
    bgStats.stage = 'preview_locate';
  }
  const item = bgPreviewItem, weapon = item.identity.weapon;
  if (item.ack !== null) {
    // Keep the first menu read intact. A second sample after each native
    // preview distinguishes a transient empty row from a persistent loadout.
    bgEmit('background_menu_loadout_check', {...item.identity, status: item.ack.status,
      equipment: bgTemplateEquipment()});
    bgPreviewIndex++;
    bgPreviewItem = null;
    bgStats.stage = 'preview_locate';
    return;
  }
  if (bgStats.stage === 'preview_ack') return;
  if (now >= item.deadline) {
    bgPreviewMiss('Item timeout during ' + bgStats.stage);
    return;
  }
  if (bgStats.stage === 'preview_page') {
    if (bgU32(0x877454) !== bgTemplateScrollFrom) bgStats.stage = 'preview_locate';
    return;
  }
  if (plan.check_columns && !bgCheckWeaponColumns(sys, item)) return;
  if (plan.check_sets && !bgCheckWeaponSets(sys, item, plan)) return;
  if (bgStats.stage === 'preview_park') {
    if (bgTemplateSelected(sys, item.park)) bgStats.stage = 'preview_locate';
    return;
  }
  if (bgStats.stage === 'preview_locate') {
    const command = bgTemplateFindButton(374, 433, button =>
      button.add(0x3C0).readS32() === weapon && !button.add(0x3BC).readPointer().isNull());
    if (command === null) {
      if (bgTemplateScrollWeapon(sys, weapon, 'preview_page') === false)
        bgPreviewMiss('Weapon absent from the current menu filter');
      return;
    }
    if (!bgButtonAvailable(command)) {
      bgPreviewMiss('Weapon row is unavailable');
      return;
    }
    const descriptor = bgTemplateButton(command).add(0x3BC).readPointer();
    if (descriptor.readS32() !== weapon || descriptor.add(4).readS32() !== plan.variant) {
      bgPreviewMiss('Unexpected variant ' + descriptor.add(4).readS32() + ' for ' + weapon);
      return;
    }
    // A scroll can replace the row behind the same selected command. Move off
    // it through a normal list heading before asking for this command again.
    if (bgTemplateSelected(sys, command) && item.park === undefined) {
      const park = [353, 351].find(bgButtonAvailable);
      if (park !== undefined) {
        item.park = park;
        bgTemplateFocus(sys, park, 'preview_park');
        return;
      }
    }
    const preview = bgPointer(0x86CE14);
    if (preview.isNull()) throw new Error('Preview object disappeared from the equipment menu');
    item.focus = {...item.identity, command, descriptor: descriptor.toString(), preview: preview.toString(), variant: plan.variant};
    bgEmit('background_preview_focus', item.focus);
    bgTemplateFocus(sys, command, 'preview_focus');
    return;
  }
  const selected = bgTemplateSelected(sys, item.focus.command);
  if (!selected && bgStats.stage === 'preview_focus') return;
  const button = bgTemplateButton(item.focus.command);
  if (!selected || button.add(0x3BC).readPointer().toString() !== item.focus.descriptor ||
      button.add(0x3C0).readS32() !== weapon || bgPointer(0x86CE14).toString() !== item.focus.preview) {
    bgPreviewMiss('Menu focus or descriptor changed while waiting for READY');
    return;
  }
  if (bgStats.stage === 'preview_focus') {
    bgEmit('background_preview_selected', item.focus);
    bgStats.stage = 'preview_wait';
  }
  if (bgStats.stage === 'preview_wait') bgPreviewObjects(item);
}
