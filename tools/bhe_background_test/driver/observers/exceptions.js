function exceptionAddressEvidence(address, errors, label) {
  const out = {address: address.toString()};
  try {
    const module = Process.findModuleByAddress(address);
    out.module = module === null ? null : {name: module.name, path: module.path,
      base: module.base.toString(), offset: address.sub(module.base).toString()};
  } catch(e) { errors.push(label + ' module: ' + e.message); }
  return out;
}
// DiveX 1.08 can fail in the first pixel of a scaled shadow. Only on that
// exact fault, read the fixed arguments of 74EC40 and its caller. Do not hook
// a renderer, resolve symbols, collect a stack dump or handle the exception.
function observeShadowSource(details) {
  if (details.type !== 'access-violation' || Process.arch !== 'ia32' ||
      Process.mainModule.name.toLowerCase() !== 'baldrsky.exe' ||
      !details.address.equals(Process.mainModule.base.add(0x34ecb1))) return undefined;
  const frame = new DataView(details.context.esp.readVolatile(0xb0));
  const word = i => frame.getUint32(i, true);
  const number = i => frame.getInt32(i, true);
  const va = i => '0x'+word(i).toString(16);
  const info = {caller:va(0x14), source:va(4), width:number(0x1c), height:number(0x20),
    xBytes:number(0x28), alpha:number(0x34)};
  try {
    if (word(0x14) !== 0x75eb93) return info;
    info.scalerCaller = va(0x94);
    info.sourceRect = [0x54,0x58,0x5c,0x60].map(number);
    info.flags = va(0xa4);
    info.surface = {};
    if (word(4) >= 0x10000) {
      const src = new DataView(ptr(word(4)).readVolatile(60));
      info.surface = {vtable:ptr(src.getUint32(0,true)).toString(), zeroBits:src.getUint32(28,true)===0,
        pitch:src.getInt32(52,true)};
    }
    // ESP here is below the 75E510 local frame. Follow just the known
    // surface → optional memory adapter → SPM → battle-object draw call.
    let bp=word(0x3c), site=word(0x94);
    const stack=details.context.esp.toUInt32();
    const valid=p=>p>=stack+0x50 && p<=stack+0x1000 && p%4===0;
    if(site===0x6e76e8 && valid(bp)) {
      const parent=new DataView(ptr(bp).readVolatile(8));
      bp=parent.getUint32(0,true);
      site=parent.getUint32(4,true);
    }
    if(![0x768abb,0x768a71].includes(site) || !valid(bp)) return info;
    const local=(bp-(bp%8))-0x50;
    const data=new DataView(ptr(local).readVolatile(0x80));
    const read=i=>data.getUint32(i,true);
    const top=bp-local;
    info.sprite={returnTo:ptr(read(top+4)).toString(),page:read(top+12),
                 chip:read(0x14),flags:read(top+0x20),alpha:read(top+0x24)};
    if(read(top+4)!==0x60b7e7 || read(4)<0x10000) return info;
    const object=ptr(read(4)),who=new DataView(object.readVolatile(0x48));
    const vtable=who.getUint32(0,true);
    if(who.getUint32(0x44,true)!==read(0x10) || vtable<0x7da000 || vtable>=0x860000) return info;
    const draw=new DataView(object.add(0x158c).readVolatile(0xb4));
    const field=i=>draw.getInt32(i-0x158c,true);
    info.battleObject={vtable:ptr(vtable).toString(),type:field(0x158c),slot:field(0x1590),
                       team:field(0x1594),group:field(0x15b8),skill:field(0x15bc),
                       phase:field(0x15c0),page:field(0x1638)};
    // Page and image vectors belong to the same validated SPM instance.
    function member(base, offset, index, stride) {
      const span=new DataView(base.add(offset).readVolatile(8));
      const a=span.getUint32(0,true),b=span.getUint32(4,true);
      if(a<0x10000 || b<=a || (b-a)%stride || index>=(b-a)/stride) return null;
      return ptr(a+index*stride);
    }
    const bank=ptr(read(0x10));
    const page=member(bank,0x18,info.sprite.page,0x58);
    const piece=page&&member(page,0x10,info.sprite.chip,0x38);
    if(!piece) return info;
    const chip=new DataView(piece.readVolatile(36));
    info.sprite.chipRect=[5,6,7,8].map(i=>chip.getInt32(i*4,true));
    info.sprite.image=chip.getUint32(0,true);
    const file=member(bank,0x48,info.sprite.image,0x28);
    if(file) {
      const key=new DataView(file.readVolatile(28));
      const length=key.getUint32(20,true),cap=key.getUint32(24,true);
      if(length>0 && length<=128 && length<=cap) {
        const first=cap<16 ? file.add(4) : ptr(key.getUint32(4,true));
        info.sprite.cp932=Array.from(new Uint8Array(first.readVolatile(length)));
      }
    }
    return info;
  } catch (error) {
    info.incomplete = error.message;
    return info;
  }
}
function observeException(details) {
  const payload = {classification: 'unclassified_observed_exception', diagnostic_errors: [],
    backtrace: {status: 'unavailable', reason: 'no_symbol_resolution'}};
  try {
    payload.exceptionType = details.type;
    payload.address = details.address.toString();
    payload.memory = details.memory || null;
    payload.context = details.context;
    payload.location = exceptionAddressEvidence(details.address, payload.diagnostic_errors, 'exception');
    const shadow = observeShadowSource(details);
    if (shadow !== undefined) payload.shadow = shadow;
  } catch(e) { payload.diagnostic_errors.push('observer: ' + e.message); }
  try { announce('exception', payload); } catch (_) { /* A failed observer must not handle the original exception. */ }
  return false;
}
