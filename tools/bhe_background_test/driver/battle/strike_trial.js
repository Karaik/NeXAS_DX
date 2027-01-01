'use strict';
// A separate private Hell trial. A = shoulder, B = straight,
// C = Boost Upper (Kou) or Jump (Sou). Use the same input masks as play.
function strikeButtons(state, elapsed, actor, gear, airborne) {
  const [shoulder, straight, lift] = gear;
  if (actor.hp <= 0) return 0;
  if (actor.weapon === shoulder && (actor.phase === 2 || actor.phase === 5) && actor.frame >= 30 && actor.frame < 58)
    return actor.frame % 6 < 3 ? 0x200 : 0;
  if (actor.weapon === straight) return 0;
  if (actor.weapon === lift) {
    if (actor.z >= 38 && (elapsed - state.lift) >= 16) return (elapsed - state.lift) % 6 < 3 ? 0x100 : 0;
    return 0;
  }
  if (actor.weapon >= 0 || elapsed < 4) return 0;
  // Hell begins dispatching enemy attacks at counter 241. Delay the first
  // lift so the airborne stance overlaps that window instead of the intro.
  // Do not spend the stance too early. The heavy enemies in 194 take
  // longer to reach Sou, and Kou needs to finish lifting the first pair.
  if (airborne && elapsed < (shoulder === 211 ? 70 : 46)) return 0;
  if (airborne && elapsed >= state.lift + 125) {
    state.lift = elapsed;
    return 0x400;
  }
  if (!airborne && elapsed < 55) return 0;
  return elapsed % 6 < 3 ? 0x100 : 0;
}

function bgStrikeTrial(result, counter) {
  const actor = bgPointer(0x86cf88);
  if (actor.isNull()) return;
  const gear = result.playerMeka === 0 ? [153, 1, 47] : [211, 0, 178];
  stageAssert(gear.every((n,i) => result.equipment[9+i] === n) && actor.toString() === result.player,
    'The saved shoulder loadout did not reach the live battle');
  const current = strikeActor(actor);
  const state = result.strikeTrial ??= {last: 0, lift: -999, active: -1, starts: [], attempts: 0};
  const held = strikeButtons(state, counter - result.firstCounter, current, gear,
    backgroundPlan.strikeTrial === 'air');
  const edge = (held & ~state.last) >>> 0;
  if (current.weapon !== state.active && current.weapon >= 0)
    state.starts.push([counter, current.weapon, current.z]);
  if (edge) state.attempts++;
  if (current.weapon === gear[0] || current.weapon === gear[1] ||
      current.weapon !== state.active || edge || counter % 12 === 0) {
    const victims = bgHellReadActors().filter(v => v.team === 2).map(v => {
      const t = ptr(v.actor);
      return {actor:v.actor, slot:v.slot, hp:v.hp, x:v.xRaw, y:v.yRaw, z:v.zRaw,
        control:t.add(0x18ec).readS32()};
    });
    bgEmit('strike_hell', {counter, edge, held, player: current, victims});
  }
  state.last = held;
  state.active = current.weapon;
  bgGlobal(0x876f78).writeU32(edge);
  bgGlobal(0x876f74).writeU32(held);
}
if (typeof module !== 'undefined') module.exports = {strikeButtons};
