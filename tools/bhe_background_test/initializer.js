// Passive CWorkRadialLine execution and native manager reset. Never change effect state.
(function () {
  const calls = new Map();
  let active = null;
  let sequence = 0;
  function clock() {
    return {tick:bgU32(0x879a5c), roundId:bgBatchMode && bgBatch && bgBatch.round ? bgBatch.round.round_id : null};
  }
  function report(error) {
    bgEmit('initializer_observer_error', {...clock(), error:String(error)});
  }
  // 61C5E0 selects the pose, then 7655A0 resolves the direction-specific image.
  // Only read the result after the native update, never derive it from skill time.
  bgListeners.push(Interceptor.attach(bgAddr('resolve_sprite'), {
    onEnter() {
      try {
        const player=this.context.ecx;
        if(!player.isNull() && player.equals(bgPointer(0x86cf88))) this.player=player;
      } catch(error) {report(error);}
    },
    onLeave() {
      const player=this.player;
      if(!player) return;
      try {
        const unit=player.add(0x158).readPointer();
        if(unit.isNull()) return;
        const meka=unit.add(0x2c).readS32(), arm=player.add(0x18dc).readS32();
        if(backgroundPlan.initializer_arms[meka]!==arm) return;
        bgEmit('initializer_sprite', {...clock(), actor:player.toString(), meka, arm,
          group:player.add(0x15b8).readS32(), skill:player.add(0x15bc).readS32(),
          frame:player.add(0x1480).readS32(), motion:player.add(0x1698).readS32(),
          pose:player.add(0x169c).readS32(), sprite:player.add(0x1638).readS32(),
          flags:player.add(0x163c).readU32()});
      } catch(error) {report(error);}
    }
  }));
  bgListeners.push(Interceptor.attach(bgAddr('radial_work'), {
    onEnter() {
      try {
        const work=this.context.ecx;
        if(!work.readPointer().equals(bgGlobal(0x7f4d74))) return;
        const player=bgPointer(0x86cf88);
        if(player.isNull()) return;
        const unit=player.add(0x158).readPointer();
        if(unit.isNull()) return;
        const meka=unit.add(0x2c).readS32(), arm=player.add(0x18dc).readS32();
        if(backgroundPlan.initializer_arms[meka]!==arm) return;
        const data=work.add(4).readPointer(), owner=work.add(8).readPointer().add(64).readPointer();
        const fields=[8,12,16,20,28,32,36,40,44,48,52,56].map(offset=>data.add(offset).readS32());
        const item={...clock(), seq:++sequence, meka, arm, actor:player.toString(),
          owner:owner.toString(), work:work.toString(), fields,
          group:player.add(0x15b8).readS32(), skill:player.add(0x15bc).readS32(),
          block:player.add(0x15c4).readS32(), frame:player.add(0x1480).readS32()};
        this.item=item;
        calls.set(this.threadId,item);
      } catch(error) {report(error);}
    },
    onLeave() {
      if(!this.item) return;
      calls.delete(this.threadId);
      try {
        const item=this.item;
        item.counter=bgU32(0x86cd38);
        active=item;
        bgEmit('initializer_radial_work',item);
      } catch(error) {report(error);}
    }
  }));
  bgListeners.push(Interceptor.attach(bgAddr('radial_manager'), {
    onEnter() {
      try {
        if(!this.context.ecx.equals(bgPointer(0x86cfdc))) return;
        const item=calls.get(this.threadId);
        if(!item&&!active) return;
        const args=Array.from({length:11},(_,i)=>this.context.esp.add(4+4*i).readS32());
        if(item) {
          item.manager=this.context.ecx.toString();
          item.parameters=args;
        } else if(args[2]===0 && bgU32(0x86cd38)===0) {
          this.reset={...clock(), seq:active.seq, manager:this.context.ecx.toString(), parameters:args,
            counter:0, actor:active.actor, meka:active.meka};
          active=null;
        }
      } catch(error) {report(error);}
    },
    onLeave() {
      if(this.reset) bgEmit('initializer_radial_reset',this.reset);
    }
  }));
})();
