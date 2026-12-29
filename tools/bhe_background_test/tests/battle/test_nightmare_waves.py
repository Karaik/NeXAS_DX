"""Synthetic survival of four slots, independent of the native scheduler test."""
from pathlib import Path
import subprocess
import unittest


SOURCE = (Path(__file__).resolve().parents[2] / 'driver/battle/nightmare_waves.js')


class NightmareWavesTest(unittest.TestCase):
    def node(self, source):
        prelude = """
const assert=require('node:assert/strict');
const {isNightmareWaves, NightmareWaves}=require(process.argv[1]);
const plan={row:200,slot:101,script:'HellEX101',opening:[1,2,3,4].map(mekaId=>({mekaId})),
  waves:[100,101,102,103].map(mekaId=>({remaining:3,delay:0,enemies:[{mekaId}]}))};
const actor=(slot,ptr=slot,hp=100)=>({slot,meka:slot,hp,actor:'p'+ptr,team:2});
const opening=[1,2,3,4].map(x=>actor(x));
const row=slot=>({slot,remaining:3,delay:0,prepared:1});
const monitor=()=>new NightmareWaves(plan,100,opening);
"""
        run = subprocess.run(['node', '-e', prelude + source, str(SOURCE)], text=True,
                             capture_output=True, timeout=10)
        self.assertEqual(0, run.returncode, run.stderr)

    def test_selects_only_the_eight_opponent_pattern_and_scopes_all_56_slots(self):
        self.node("""
for(let i=101;i<=156;i++) assert.ok(isNightmareWaves({...plan,slot:i,row:i+99,script:'HellEX'+i}));
for(const changed of [{slot:100,row:199},{slot:157,row:256},{script:'HellEX115'},{opening:[]},
    {waves:[{remaining:3,delay:0,enemies:[1,2,3,4]}]},
    {waves:plan.waves.map(w=>({...w,remaining:99}))}]) assert.ok(!isNightmareWaves({...plan,...changed}));
""")

    def test_ps2_solo_and_single_replacement_are_monitored_without_phantom_reserves(self):
        self.node("""
for(const [slot,mapId,count,waves] of [[113,510,4,1],[117,511,1,0],[129,512,2,0],[130,513,2,0],[135,509,3,0]]) {
  const b={...plan,slot,row:slot+99,script:'HellEX'+slot,mapId,opening:plan.opening.slice(0,count),
    waves:plan.waves.slice(0,waves)};
  assert.ok(isNightmareWaves(b));
  assert.ok(!isNightmareWaves({...b,mapId:0}));
  const watch=new NightmareWaves(b,100,opening.slice(0,count));
  assert.equal(watch.report.pending,waves);
  watch.tick(101,false);watch.endTick(101);
  if(waves) {
    watch.sync(102,opening.slice(1));watch.tick(102,false);
    watch.before(102,row(100));watch.sync(102,[...opening.slice(1),actor(100,5)]);
    watch.after(102,100);watch.endTick(102);
  }
  const done=watch.finish();
  assert.equal(done.pending,0);
  assert.equal(done.peakActive,count);
  assert.deepEqual(done.violations,[]);
}
""")

    def test_single_zero_exit_refill_and_reused_actor_pointer(self):
        self.node("""
const w=monitor(),next=[...opening.slice(1),actor(100,1)];
w.frame(100);
w.life(1,'p1',112,false);
w.sync(112,[actor(1,1,0),...opening.slice(1)]);
w.tick(112,false);w.endTick(112);
w.life(1,'p1',152,true);
w.sync(153,opening.slice(1));
w.tick(153,false);
w.before(153,row(100));
w.sync(153,next);
w.after(153,100);
w.endTick(153); w.frame(153);
const r=w.finish();
assert.equal(r.peakActive,4);
assert.equal(r.pending,3);
assert.equal(r.refills[0].slot,100);
assert.equal(r.refills[0].removedSlot,1);
assert.equal(r.refills[0].before,3);
assert.equal(r.refills[0].after,4);
assert.equal(r.refills[0].counter,153);
assert.equal(r.units[0].zero,112);
assert.equal(r.units[0].exit,152);
assert.equal(r.units[0].left,153);
assert.equal(r.units[4].actor,'p1');
assert.deepEqual(r.violations,[]);
""")

    def test_two_same_tick_losses_fill_two_and_a_paused_tick_does_not_count(self):
        self.node("""
const w=monitor();
w.frame(100); w.sync(101,opening.slice(2));
w.tick(101,true);w.endTick(101);
w.tick(102,false);
let live=opening.slice(2);
for(const slot of [100,101]){
 w.before(102,row(slot)); live.push(actor(slot)); w.sync(102,live); w.after(102,slot);
}
w.endTick(102);
const r=w.finish();
assert.deepEqual(r.violations,[]);
assert.equal(r.peakActive,4);
assert.equal(r.eligibleTicks,1);
assert.deepEqual(r.refills.map(v=>[v.slot,v.before,v.after]),[[100,2,3],[101,3,4]]);
""")

    def test_overfill_and_delayed_vacancy_remain_visible_without_aborting(self):
        self.node("""
const w=monitor();
w.frame(100); w.sync(101,opening.slice(1)); w.tick(101,false);w.endTick(101);
w.tick(102,false);
let live=opening.slice(1);
for(const slot of [100,101,102,103]){
 w.before(102,{...row(slot),remaining:slot===100?3:99}); live.push(actor(slot)); w.sync(102,live); w.after(102,slot);
}
w.endTick(102);
const r=w.finish();
assert.equal(r.peakActive,7);
assert.equal(r.refills.length,4);
for(const kind of ['over_cap','refill_count','queue_entry']) {
 assert.ok(r.violations.some(v=>v.kind===kind),kind);
}
""")

    def test_native_callback_order_and_bounded_chain_reads(self):
        self.node("""
const memory=new Map(), listeners=[], handlers={}, events=[];
const p=(n)=>({address:n, toString:()=>String(n), equals:v=>v.address===n, add:k=>p(n+k),
 readS32:()=>memory.get(n)||0,readU32:()=>memory.get(n)||0,readPointer:()=>p(memory.get(n)||0)});
let live=[...opening], scans=0, now=100;
const vm=require('vm');
const env={
 backgroundPlan:{stages:[plan]},bgStats:{stage:'stage_battle'},bgListeners:listeners,
 Interceptor:{attach:(addr,h)=>handlers[addr]=h},bgAddr:k=>k,bgGlobal:p,bgPointer:p,ptr:p,
 bgU32:addr=>addr===0x870CA0?now:live.length+1,bgHellReadActors:()=>{ ++scans; return live; },
 bgEmit:(name,data)=>events.push({name,data})
};
vm.createContext(env);
vm.runInContext(require('fs').readFileSync(process.argv[1],'utf-8'),env);
env.bgNightmareObserve();
assert.equal(listeners.length,2);
const tick=handlers.stage_queue_tick,spawn=handlers.stage_spawn,result={initial:opening};
for(;now<400;now++){
 env.bgNightmareFrame(plan,result,now);
 const ctx={};tick.onEnter.call(ctx);tick.onLeave.call(ctx);
}
assert.ok(scans<=6,'stable frames should not trigger full traversals');
assert.equal(events.length,0);
const departing=p(0x200000);
departing.toString=()=>opening[0].actor;
memory.set(departing.address+0x1594,2);
memory.set(departing.address+0x1590,1);
env.bgNightmareLife(departing,false);
now=433;
env.bgNightmareLife(departing,true);
live=live.slice(1);
const q={}, invocation={context:{ecx:p(0x400000)}};
memory.set(0x400000+4,1);memory.set(0x400000+12,3);memory.set(0x400000+36,100);
tick.onEnter.call(q);
spawn.onEnter.call(invocation);live.push(actor(100,1));spawn.onLeave.call(invocation);
tick.onLeave.call(q);
env.bgNightmareFinish(result);
assert.equal(result.nightmareWaves.peakActive,4);
assert.equal(result.nightmareWaves.violations.length,0);
assert.equal(result.nightmareWaves.refills[0].zero,400);
assert.equal(result.nightmareWaves.refills[0].left,433);
assert.equal(result.nightmareWaves.refills[0].exit,433);
assert.equal(result.nightmareWaves.refills[0].framesSinceLeft,0);
assert.equal(events.length,1);assert.equal(events[0].name,'nightmare_wave_refill');
const ordinary={};
env.bgNightmareFrame({...plan,row:199,slot:100},ordinary,600);
env.bgNightmareFinish(ordinary);
assert.ok(!ordinary.nightmareWaves);
""")

    def test_an_idle_defeat_does_not_claim_a_refill(self):
        self.node(r"""
const w=monitor();
for(let i=100;i<5000;i++){ w.frame(i);w.tick(i,false);w.endTick(i); }
const r=w.finish();
assert.equal(r.frames,4900);
assert.equal(r.eligibleTicks,0);
assert.equal(r.refills.length,0);
assert.equal(r.pending,4);
assert.ok(JSON.stringify(r).length<2500);
assert.ok(!/\.write[A-Z]/.test(require('fs').readFileSync(process.argv[1],'utf-8')));
""")


if __name__ == '__main__':
    unittest.main()
