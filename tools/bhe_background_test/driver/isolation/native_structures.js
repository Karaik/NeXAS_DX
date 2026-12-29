function cloneObjectAttributes(attributes, target, ps) {
  const size = ps === 4 ? 24 : 48;
  if (attributes.readU32() !== size) throw new Error('Unsupported OBJECT_ATTRIBUTES length');
  const byteLength = target.length * 2;
  if (byteLength > 65532) throw new Error('Redirected name exceeds UNICODE_STRING capacity');
  const text = Memory.allocUtf16String(target);
  const unicode = Memory.alloc(ps === 4 ? 8 : 16);
  unicode.writeByteArray(new Uint8Array(ps === 4 ? 8 : 16));
  unicode.writeU16(byteLength);
  unicode.add(2).writeU16(byteLength + 2);
  unicode.add(ps === 4 ? 4 : 8).writePointer(text);
  const out = Memory.alloc(size);
  Memory.copy(out, attributes, size);
  out.add(ps === 4 ? 4 : 8).writePointer(ptr(0)); // absolute NT target, no inherited RootDirectory
  out.add(ps === 4 ? 8 : 16).writePointer(unicode);
  return {pointer: out, keepalive: [out, unicode, text]};
}
function cloneRenameInformation(information, length, target, ps) {
  const nameStart = ps * 2 + 4;
  if (length < nameStart || information.add(ps * 2).readU32() > length - nameStart)
    throw new Error('Invalid rename/link information length');
  const text = Memory.allocUtf16String(target);
  const bytes = target.length * 2;
  const out = Memory.alloc(nameStart + bytes);
  Memory.copy(out, information, nameStart); // preserve flags/ReplaceIfExists and padding
  out.add(ps).writePointer(ptr(0));
  out.add(ps * 2).writeU32(bytes);
  Memory.copy(out.add(nameStart), text, bytes);
  return {pointer: out, length: nameStart + bytes, keepalive: [out, text]};
}
function completeDirectoryCollision(handle, ioStatus, ps) {
  if (!handle.isNull()) handle.writePointer(ptr(0));
  if (!ioStatus.isNull()) {
    ioStatus.writePointer(ptr(0xc0000035));
    ioStatus.add(ps).writePointer(ptr(4)); // FILE_EXISTS
  }
  return -1073741771; // STATUS_OBJECT_NAME_COLLISION; original create is not called.
}
