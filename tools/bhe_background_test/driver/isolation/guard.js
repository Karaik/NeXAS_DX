const hooks = [];
const pidls = new Set();
const retained = [];
const ps = Process.pointerSize;
const main = Process.mainModule;
const locationReturn = main.base.add(0x364fbf);
const pathReturn = main.base.add(0x364fd3);
function announce(type, data) { send(Object.assign({type: type}, data)); }
function inspectWrite(api, path, details) {
  const scope = writeScope(path);
  if (scope === 'external') {
    try { announce('external_write', Object.assign({api: api, path: path,
      observation: 'blocked external disk-write request; actual disk mutation not asserted'}, details || {})); }
    catch (_) { /* Optional observation must not turn normal OS I/O into a failure. */ }
  }
  return scope;
}
function exp(module, name) { return Process.getModuleByName(module).getExportByName(name); }
const fileType = new NativeFunction(exp('kernel32.dll', 'GetFileType'), 'uint32', ['pointer'], 'stdcall');
function ipcPath(path) {
  const p = normalize(path);
  return p.startsWith('\\device\\namedpipe\\') || p.startsWith('pipe\\') ||
    p.startsWith('\\\\.\\pipe\\');
}
function ipcHandle(handle) { return [2, 3].includes(fileType(handle)); }
const finalPath = new NativeFunction(exp('kernel32.dll', 'GetFinalPathNameByHandleW'),
  'uint32', ['pointer', 'pointer', 'uint32', 'uint32'], 'stdcall');
const queryAttributes = new NativeFunction(exp('ntdll.dll', 'NtQueryAttributesFile'),
  'int32', ['pointer', 'pointer'], 'stdcall');
function existingDirectory(attributes) {
  const basic = Memory.alloc(40);
  return queryAttributes(attributes, basic) === 0 && (basic.add(32).readU32() & 0x10) !== 0;
}
function handlePath(handle) {
  const out = Memory.alloc(65536);
  const n = finalPath(handle, out, 32768, 0);
  if (n === 0 || n >= 32768) throw new Error('Cannot resolve file handle ' + handle);
  return out.readUtf16String(n);
}
function objectPath(attributes) {
  if (attributes.isNull()) throw new Error('Missing OBJECT_ATTRIBUTES');
  const root = attributes.add(ps === 4 ? 4 : 8).readPointer();
  const u = attributes.add(ps === 4 ? 8 : 16).readPointer();
  if (u.isNull()) throw new Error('Missing object name');
  const length = u.readU16();
  const buffer = u.add(ps === 4 ? 4 : 8).readPointer();
  let name = buffer.readUtf16String(length / 2);
  if (!root.isNull()) name = handlePath(root) + '\\' + name;
  return name;
}
function saveObjectRoute(attributes) {
  const from = objectPath(attributes);
  const saveTarget = aliasSavePath(from);
  const driverTarget = saveTarget === null ? aliasDriverState(from) : null;
  const captureTarget = saveTarget === null && driverTarget === null ? aliasCaptureLog(from) : null;
  const cryptnetTarget = saveTarget === null && driverTarget === null && captureTarget === null ? aliasCryptnetCache(from) : null;
  const to = saveTarget !== null ? saveTarget : (driverTarget !== null ? driverTarget :
    (captureTarget !== null ? captureTarget : (cryptnetTarget !== null ? cryptnetTarget : aliasSetupApiCache(from))));
  if (to === null) return {attributes: attributes, path: from, from: from, to: null, keepalive: []};
  const copy = cloneObjectAttributes(attributes, to, ps);
  return {attributes: copy.pointer, path: to, from: from, to: to, keepalive: copy.keepalive,
    kind: saveTarget !== null ? 'save' : (driverTarget !== null ? 'driver' :
      (captureTarget !== null ? 'capture_log' : (cryptnetTarget !== null ? 'cryptnet_cache' : 'setupapi_cache')))};
}
function reportSaveRoute(api, route, result) {
  if (route.to !== null) announce(route.kind === 'driver' ? 'driver_state_redirected' :
    (route.kind === 'capture_log' ? 'capture_log_redirected' :
      (route.kind === 'cryptnet_cache' ? 'cryptnet_cache_redirected' :
        (route.kind === 'setupapi_cache' ? 'setupapi_cache_redirected' : 'save_path_redirected'))),
    {api: api, from: route.from, to: route.to,
    status: '0x' + (result >>> 0).toString(16), succeeded: result >= 0});
  // Keep all nested native allocations reachable until the original call returns.
  route.keepalive.length;
  return result;
}
function deny(api, path, reason, status, details) {
  announce('guard_violation', Object.assign({api: api, path: path, reason: reason}, details || {}));
  if (status && !status.isNull()) {
    try { status.writeU32(0xc0000022); status.add(ps).writePointer(ptr(0)); } catch (_) {}
  }
  return -1073741790; // STATUS_ACCESS_DENIED, never execute the original operation.
}
function writable(access, options, disposition) {
  return (access & 0x520d0116) !== 0 || (options & 0x1000) !== 0 || disposition !== 1;
}
function replace(name, types, callback) {
  const address = exp('ntdll.dll', name);
  const original = new NativeFunction(address, 'int32', types, 'stdcall');
  const replacement = new NativeCallback(function (...args) {
    return callback(original, args, this && this.returnAddress ? this.returnAddress.toString() : null);
  },
    'int32', types, 'stdcall');
  retained.push(original, replacement);
  Interceptor.replace(address, replacement);
  hooks.push(name);
}
replace('NtCreateFile', ['pointer','uint32','pointer','pointer','pointer','uint32','uint32','uint32','uint32','pointer','uint32'],
  function(original, a, caller) {
    let path = null;
    const details = {access: '0x' + a[1].toString(16), options: '0x' + a[8].toString(16),
      disposition: a[7], caller: caller};
    try {
      const route = saveObjectRoute(a[2]);
      a[2] = route.attributes;
      path = route.path;
      if (a[7] === 2 && (a[8] & 1) !== 0 && directoryCreateCollision(a[8], a[7], existingDirectory(a[2]))) {
        const result = completeDirectoryCollision(a[0], a[3], ps);
        announce('directory_create_collision', Object.assign({api: 'NtCreateFile', path: path,
          status: '0xc0000035', nativeCreateCalled: false}, details));
        return reportSaveRoute('NtCreateFile', route, result);
      }
      const hid = hidDeviceOpen(path, a[7], a[8]);
      if (hid) announce('hid_device_open', Object.assign({api: 'NtCreateFile', path: path}, details));
      const mmcss = mmcssDeviceOpen(path, a[1], a[7], a[8]);
      if (mmcss) announce('mmcss_device_open', Object.assign({api: 'NtCreateFile', path: path}, details));
      if (writable(a[1], a[8], a[7]) && !hid && !mmcss && !ipcPath(path)) {
        const scope = inspectWrite('NtCreateFile', path, details);
        if (scope !== 'case') {
          if (scope === 'unresolved' || !metadataOpenOnly(a[1], a[8], a[7], existingDirectory(a[2])))
            return deny('NtCreateFile', path, 'write rejected: ' + scope, a[3], details);
          announce('directory_metadata_open', Object.assign({api: 'NtCreateFile', path: path}, details));
        }
      }
      return reportSaveRoute('NtCreateFile', route, original(...a));
    } catch (e) { return deny('NtCreateFile', path, e.message, a[3], details); }
  });
replace('NtOpenFile', ['pointer','uint32','pointer','pointer','uint32','uint32'], function(original, a, caller) {
  let path = null;
  const details = {access: '0x' + a[1].toString(16), options: '0x' + a[5].toString(16),
    disposition: 1, caller: caller};
  try {
    const route = saveObjectRoute(a[2]);
    a[2] = route.attributes;
    path = route.path;
    const hid = hidDeviceOpen(path, 1, a[5]);
    if (hid) announce('hid_device_open', Object.assign({api: 'NtOpenFile', path: path}, details));
    const mmcss = mmcssDeviceOpen(path, a[1], 1, a[5]);
    if (mmcss) announce('mmcss_device_open', Object.assign({api: 'NtOpenFile', path: path}, details));
    if (writable(a[1], a[5], 1) && !hid && !mmcss && !ipcPath(path)) {
      const scope = inspectWrite('NtOpenFile', path, details);
      if (scope !== 'case') {
        if (scope === 'unresolved' || !metadataOpenOnly(a[1], a[5], 1, existingDirectory(a[2])))
          return deny('NtOpenFile', path, 'write rejected: ' + scope, a[3], details);
        announce('directory_metadata_open', Object.assign({api: 'NtOpenFile', path: path}, details));
      }
    }
    return reportSaveRoute('NtOpenFile', route, original(...a));
  } catch (e) { return deny('NtOpenFile', path, e.message, a[3], details); }
});
replace('NtDeleteFile', ['pointer'], function(original, a) {
  let path = null;
  try {
    const route = saveObjectRoute(a[0]);
    a[0] = route.attributes;
    path = route.path;
    const scope = inspectWrite('NtDeleteFile', path);
    if (!permitted(path)) return deny('NtDeleteFile', path, 'delete rejected: ' + scope);
    return reportSaveRoute('NtDeleteFile', route, original(...a));
  }
  catch (e) { return deny('NtDeleteFile', path, e.message); }
});
for (const name of ['NtQueryAttributesFile', 'NtQueryFullAttributesFile']) {
  replace(name, ['pointer','pointer'], function(original, a) {
    try {
      const route = saveObjectRoute(a[0]);
      a[0] = route.attributes;
      return reportSaveRoute(name, route, original(...a));
    } catch(e) { return deny(name, null, e.message); }
  });
}
replace('NtWriteFile', ['pointer','pointer','pointer','pointer','pointer','pointer','uint32','pointer','pointer'], function(original, a) {
  if (ipcHandle(a[0])) return original(...a);
  let path = null;
  try {
    path = handlePath(a[0]);
    const scope = inspectWrite('NtWriteFile', path, {bytesRequested: a[6]});
    if (!permitted(path)) return deny('NtWriteFile', path, 'write rejected: ' + scope, a[4]);
  }
  catch (e) { return deny('NtWriteFile', path, e.message, a[4]); }
  return original(...a);
});
replace('NtSetInformationFile', ['pointer','pointer','pointer','uint32','uint32'], function(original, a) {
  if (a[4] === 14) return original(...a); // FilePositionInformation only moves a read/write cursor.
  if (ipcHandle(a[0])) return original(...a);
  let path = null;
  try {
    path = handlePath(a[0]);
    const scope = inspectWrite('NtSetInformationFile', path, {informationClass: a[4]});
    if (!permitted(path)) return deny('NtSetInformationFile', path, 'metadata write rejected: ' + scope, a[1]);
    // Rename/link destinations can escape even when the source handle is inside.
    if ([10,11,56,57,65,66,72,73].includes(a[4])) {
      if (a[3] < ps * 2 + 4) throw new Error('Truncated rename/link information');
      const root = a[2].add(ps).readPointer();
      const lengthOffset = ps * 2;
      const n = a[2].add(lengthOffset).readU32();
      if (n > a[3] - lengthOffset - 4) throw new Error('Invalid rename/link name length');
      let destination = a[2].add(lengthOffset + 4).readUtf16String(n / 2);
      if (!root.isNull()) destination = handlePath(root) + '\\' + destination;
      else if (!destination.includes(':') && !destination.startsWith('\\'))
        destination = path.slice(0, path.lastIndexOf('\\') + 1) + destination;
      const saveTarget = aliasSavePath(destination);
      const aliased = saveTarget === null ? aliasDriverState(destination) : saveTarget;
      if (aliased !== null) {
        if (!permitted(aliased)) return deny('NtSetInformationFile', aliased, 'invalid Save alias target', a[1]);
        const copy = cloneRenameInformation(a[2], a[3], aliased, ps);
        a[2] = copy.pointer;
        a[3] = copy.length;
        return reportSaveRoute('NtSetInformationFile', {from: destination, to: aliased, keepalive: copy.keepalive,
          kind: saveTarget === null ? 'driver' : 'save'}, original(...a));
      }
      const destinationScope = inspectWrite('NtSetInformationFile', destination, {operation: 'rename/link target'});
      if (!permitted(destination)) return deny('NtSetInformationFile', destination, 'rename/link rejected: ' + destinationScope, a[1]);
    }
  } catch(e) { return deny('NtSetInformationFile', path, e.message, a[1]); }
  return original(...a);
});
replace('NtCreateUserProcess', ['pointer','pointer','uint32','uint32','pointer','pointer','uint32','uint32','pointer','pointer','pointer'],
  function(original, a) {
    return deny('NtCreateUserProcess', null, 'child processes would not inherit the isolation hooks');
  });
Interceptor.attach(exp('shell32.dll', 'SHGetSpecialFolderLocation'), {
  onEnter(args) {
    this.personal = (args[1].toUInt32() & 0xff) === 5;
    this.gameCall = this.returnAddress.equals(locationReturn);
    this.output = args[2];
    this.caller = this.returnAddress.toString();
    if (this.personal || this.gameCall)
      announce('documents_location_enter', {csidl: args[1].toUInt32(), caller: this.caller, gameCall: this.gameCall});
  },
  onLeave(result) {
    if (!this.personal && !this.gameCall) return;
    const pidl = result.toInt32() === 0 ? this.output.readPointer().toString() : null;
    if (this.personal && this.gameCall && pidl !== null) pidls.add(pidl);
    announce('documents_location_result', {result: result.toInt32(), pidl: pidl,
      caller: this.caller, gameCall: this.gameCall});
  }
});
hooks.push('SHGetSpecialFolderLocation');
for (const name of ['SHGetPathFromIDListA', 'SHGetPathFromIDListW']) {
  Interceptor.attach(exp('shell32.dll', name), {
    onEnter(args) {
      this.pidl = args[0].toString(); this.output = args[1];
      this.gameCall = name === 'SHGetPathFromIDListA' && this.returnAddress.equals(pathReturn);
      this.caller = this.returnAddress.toString();
    },
    onLeave(result) {
      if (!pidls.has(this.pidl) && !this.gameCall) return;
      try {
        const wide = name.endsWith('W');
        const succeeded = result.toInt32() !== 0;
        const actual = succeeded ? (wide ? this.output.readUtf16String() : this.output.readAnsiString()) : null;
        announce('documents_path_result', {api: name, result: result.toInt32(), pidl: this.pidl,
          tracked: pidls.has(this.pidl), gameCall: this.gameCall, caller: this.caller, path: actual});
        const redirected = redirectDocuments(pidls, this.pidl, succeeded, this.gameCall, () => actual, value => {
          if (wide) this.output.writeUtf16String(value);
          else this.output.writeUtf8String(value); // validated ASCII, MAX_PATH bounded
        });
        if (redirected) announce('documents_redirected', {api: name, from: actual, to: config.redirect, caller: this.caller});
      } catch(e) { announce('isolation_error', {api: name, error: e.message}); }
    }
  });
  hooks.push(name);
}
Process.setExceptionHandler(observeException);
Interceptor.flush();
announce('hook_ready', {hooks: hooks, module: main.path, base: main.base.toString(),
  pointerSize: ps, repository: config.repository, protectedInputs: config.protected,
  documentsLocationReturn: locationReturn.toString(),
  documentsPathReturn: pathReturn.toString(), saveAliasSources: config.saveAliasSources, saveAliasTarget: config.saveAliasTarget,
  driverStateSources: config.driverStateSources, driverStateTarget: config.driverStateTarget,
   captureLogSources: config.captureLogSources, captureLogTarget: config.captureLogTarget,
   cryptnetCacheSources: config.cryptnetCacheSources, cryptnetCacheTarget: config.cryptnetCacheTarget,
   cryptnetMetadataFiles: config.cryptnetMetadataFiles,
   setupApiFiles: config.setupApiFiles,
  policy: 'repository-only case writes; external disk writes and original inputs protected; exceptions never handled'});
