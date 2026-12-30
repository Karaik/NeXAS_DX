'use strict';
// A separate observer for armor and the native on-hit path. It reads both
// real actors before and after each contact. The test only supplies input.
function strikeActor(p) {
  const field = n => p.add(n).readS32();
  return {actor: p.toString(), meka: p.add(0x158).readPointer().add(0x2c).readS32(),
    weapon: field(0x18dc), action: field(0x15bc), phase: field(0x15c4), frame: field(0x1480),
    x: field(0xa0), y: field(0xa4), z: field(0xa8), direction: field(0x16b4), hp: field(0x161c),
    control: field(0x18ec), armor: [field(0x193c), field(0x1940), field(0x1944)], contribution: field(0x17c0),
    scale: field(0x17d8), imageScale: [field(0x16a0), field(0x16a4)]};
}

let strikeLast = null;
function bgStrikeSample(round, counter) {
  const player = bgPointer(0x86cf88);
  if (player.isNull()) return;
  const p = strikeActor(player);
  const key = [round.round_id, p.weapon, p.action, p.phase, p.contribution, p.scale, ...p.armor].join('/');
  const trackAir = round.enemy_cpu === 3 && [47, 107, 178].includes(round.equipment_ids[11]) && p.weapon >= 0;
  if (!trackAir && key === strikeLast && counter % 10 !== 0) return;
  strikeLast = key;
  const target = bgPointer(0x86ce14).add(0x144).readPointer();
  bgEmit('strike_sample', {roundId: round.round_id, counter, player: p,
    enemy: target.isNull() ? null : strikeActor(target)});
}

bgListeners.push(Interceptor.attach(bgAddr('strike_contact'), {
  onEnter(args) {
    this.hit = null;
    const practice = bgBatch && bgBatch.stage === 'playing' && bgU8(0x870c9d) !== 0;
    const hell = bgStageMode && bgStats.stage === 'stage_battle' && bgU8(0x870c9c) !== 0;
    if (!practice && !hell) return;
    try {
      const player = bgPointer(0x86cf88), victim = this.context.ecx;
      const source = args[0].readPointer(), hit = args[1].add(4).readPointer();
      if (player.isNull() || source.isNull() || hit.isNull()) return;
      const role = victim.equals(player) ? 'receive' : source.equals(player) ? 'attack' : null;
      if (!role) return;
      const part = round => ({roundId: round.round_id, counter: bgU32(0x870ca0), role,
        mark: hit.add(40).readS32(), start: hit.add(44).readS32(), mid: hit.add(52).readS32(),
        player: strikeActor(player), before: strikeActor(victim)});
      this.destination = victim;
      this.hit = part(practice ? bgBatch.round : {round_id: bgStageResult.slot});
    } catch (e) { bgFail('Strike contact: ' + e.message); }
  },
  onLeave() {
    if (!this.hit) return;
    try {
      bgEmit('strike_contact', {...this.hit, after: strikeActor(this.destination)});
    } catch (e) { bgFail('Strike reaction: ' + e.message); }
  }
}));
