// One outstanding menu selection. The host acknowledges the ordered native events.
let bgPreviewIndex = 0, bgPreviewItem = null;

function bgPreviewMiss(reason) {
  bgEmit('background_preview_missed', {...bgPreviewItem.identity, reason});
  bgStats.stage = 'preview_ack';
}

function bgPreviewTick(sys, now) {
  const menu = bgTemplateEquipmentMenu();
  if (menu.isNull()) {
    if (bgPreviewItem) throw new Error('Equipment menu closed during a preview');
    return;
  }
  if (bgU32(0x86CD54) !== backgroundPlan.player_meka || bgU8(0x86CD23) !== 1 ||
      menu.add(0x180).readS32() >= 0) throw new Error('Unexpected menu actor, preview mode or pending equipment');
  if (!bgPreviewItem) {
    if (bgPreviewIndex === backgroundPlan.weapon_ids.length) {
      bgTemplatePulse(0x200, () => !bgTemplateEquipmentMenu().isNull(), 'template_equipment_exit');
      return;
    }
    const identity = {index: bgPreviewIndex, weapon: backgroundPlan.weapon_ids[bgPreviewIndex],
      meka: backgroundPlan.player_meka};
    bgPreviewItem = {identity, deadline: now + backgroundPlan.item_timeout_ms, focus: null, ack: null};
    recv('preview-result', message => {
      const result = message.payload;
      if (!bgPreviewItem || result.index !== identity.index || result.weapon !== identity.weapon ||
          !['passed', 'failed'].includes(result.status)) {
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
    if (descriptor.readS32() !== weapon || descriptor.add(4).readS32() !== 0) {
      bgPreviewMiss('Weapon row does not expose the planned variant 0');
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
    item.focus = {...item.identity, command, descriptor: descriptor.toString(), preview: preview.toString(), variant: 0};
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
}
