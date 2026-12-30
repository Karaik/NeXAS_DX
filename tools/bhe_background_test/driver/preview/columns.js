// Drive the real equipment-column commands. Read the resulting scrollbar,
// item vector and instantiated buttons. Never set the selection or offset.
function bgCheckWeaponColumns(sys, item) {
  const columns = item.identity.index + 1;
  if (item.grid || columns > 3) return true;
  const active = bgU32(0x877458) + 1;
  if (bgStats.stage === 'preview_columns') {
    if (active !== item.waitColumns) return false;
    bgStats.stage = 'preview_locate';
    return false;
  }
  if (bgStats.stage !== 'preview_locate') return true;
  // Even if the saved preference is one column, exercise a real change.
  if (!item.changed || active !== columns) {
    const target = active === columns ? columns % 3 + 1 : columns;
    const command = 434 + target;
    if (!bgButtonAvailable(command)) return false;
    bgTemplateOpen(sys, [command], 'preview_columns');
    item.waitColumns = target;
    item.changed = target === columns;
    bgEmit('background_column_switch', {...item.identity, command, from: active, to: target});
    return false;
  }

  const scroll = bgPointer(0xBE9124), list = bgPointer(0xBE84E4);
  if (scroll.isNull() || list.isNull()) return false;
  const at = bgU32(0x877454), first = scroll.add(0x18C).readS32();
  const total = scroll.add(0xD8).readS32(), visible = scroll.add(0x190).readS32();
  const begin = list.add(0x488).readPointer(), end = list.add(0x48C).readPointer();
  const n = end.sub(begin).toInt32() / 4;
  if (n < 2 || n > 257 || !Number.isInteger(n) || begin.isNull())
    throw new Error('Invalid menu vector size ' + n);
  if (at !== first || total !== Math.ceil(n / columns) || visible !== 20) return false;
  if (first < total - visible) {
    bgTemplateScrollFrom = first;
    bgTemplateOpen(sys, [2, 86], 'preview_page');
    return false;
  }

  const count = (start, stop, stride) => bgPointer(stop).sub(bgPointer(start)).toInt32() / stride;
  const inventory = Array.from({length: n}, (_, i) => begin.add(4 * i).readS32());
  const cells = [];
  for (let row = 0; row < visible; row++) {
    for (let col = 0; col < columns; col++) {
      const command = 374 + 3 * row + col, button = bgTemplateButton(command);
      if (button.isNull()) {
        cells.push(null);
        continue;
      }
      const descriptor = button.add(0x3BC).readPointer();
      cells.push(descriptor.isNull() ? -1 : descriptor.readS32());
    }
  }
  item.grid = {columns, first, total, visible, inventory, cells,
    statusRows: count(0x875FA0, 0x875FA4, 96), usageRows: count(0x87601C, 0x876020, 4)};
  bgEmit('background_preview_grid', {...item.identity, ...item.grid});
  return true;
}
