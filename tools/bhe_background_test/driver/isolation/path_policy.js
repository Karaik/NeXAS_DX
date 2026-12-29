function canonicalPath(value) {
  let s = value.replace(/\//g, '\\');
  if (s.startsWith('\\\\?\\')) s = s.slice(4);
  if (s.startsWith('\\??\\')) s = s.slice(4);
  const parts = [];
  for (const part of s.split('\\')) {
    if (part === '.') continue;
    if (part === '..') { parts.pop(); continue; }
    parts.push(part);
  }
  return parts.join('\\').replace(/\\+$/, '');
}
function normalize(value) { return canonicalPath(value).toLowerCase(); }
const allowed = config.allowed.map(normalize);
const protectedRoots = (config.protected || []).map(normalize);
const repositoryRoots = (config.repository || []).map(normalize);
const driverRoots = [
  ...(config.driverStateSources || []).map(source => [normalize(source), config.driverStateTarget]),
  ...(config.dx9CacheSources || []).map(source => [normalize(source), config.dx9CacheTarget])
];
function writeScope(path) {
  if (typeof path !== 'string' || path.length === 0 || path.includes('\0')) return 'unresolved';
  let raw = path.replace(/\//g, '\\');
  if (raw.startsWith('\\\\?\\') || raw.startsWith('\\??\\')) raw = raw.slice(4);
  const p = normalize(path);
  const dos = /^[a-z]:\\/i.test(raw) && /^[a-z]:(?:\\|$)/i.test(p);
  const volume = /^\\device\\harddiskvolume\d+(?:\\|$)/i.test(raw) &&
    /^\\device\\harddiskvolume\d+(?:\\|$)/i.test(p);
  if (!dos && !volume) return 'unresolved';
  if (protectedRoots.some(root => p === root || p.startsWith(root + '\\') || p.startsWith(root + ':')))
    return 'protected_input';
  if (allowed.some(root => p === root || p.startsWith(root + '\\'))) return 'case';
  if (repositoryRoots.some(root => p === root || p.startsWith(root + '\\') || p.startsWith(root + ':')))
    return 'repository';
  return 'external';
}
function permitted(path) { return writeScope(path) === 'case'; }
function metadataOpenOnly(access, options, disposition, existingDirectory) {
  // Opening an existing directory for attributes/MAXIMUM_ALLOWED is not a
  // data write. Actual metadata mutation still goes through the write guard.
  return existingDirectory && disposition === 1 && (options & 0x1000) === 0 &&
    (access & 0x500d0056) === 0;
}
function directoryCreateCollision(options, disposition, existingDirectory) {
  return disposition === 2 && (options & 1) !== 0 && (options & 0x40) === 0 && existingDirectory;
}
function hidDeviceOpen(path, disposition, options) {
  // DirectInput's observed HID interface namespace is a device, not a disk file.
  // No create/overwrite, directory, delete-on-close, or general Device exemption.
  return disposition === 1 && (options & 0x1001) === 0 &&
    /^\\\?\?\\hid#[^\\/#]+#[^\\/#]+#\{4d1e55b2-f16f-11cf-88cb-001111000030\}(?:\\kbd)?$/i.test(path);
}
function mmcssDeviceOpen(path, access, disposition, options) {
  // The audio scheduler opens this kernel object with disposition 0, not a disk file.
  // Accept only observed read rights, no directory/delete-on-close or other devices.
  return typeof path === 'string' && path.toLowerCase() === '\\device\\mmcss\\mmthread' &&
    (disposition === 0 || disposition === 1) && (options & 0x1001) === 0 &&
    (access & ~0x00120089) === 0;
}
function aliasSavePath(path) {
  const canonical = canonicalPath(path);
  const lower = canonical.toLowerCase();
  for (const source of config.saveAliasSources || []) {
    const root = normalize(source);
    if (lower === root || lower.startsWith(root + '\\'))
      return config.saveAliasTarget + canonical.slice(root.length);
  }
  return null;
}
function aliasDriverState(path) {
  const canonical = canonicalPath(path);
  const name = canonical.toLowerCase();
  for (const [root, target] of driverRoots) {
    if (name === root || name.startsWith(root + '\\'))
      return target + canonical.slice(root.length);
  }
  return null;
}
function aliasCaptureLog(path) {
  const name = normalize(path);
  for (const source of config.captureLogSources || [])
    if (name === normalize(source)) return config.captureLogTarget;
  return null;
}
function aliasCryptnetCache(path) {
  if (typeof path !== 'string' || path.includes('\0')) return null;
  let raw = path.replace(/\//g, '\\');
  if (raw.startsWith('\\\\?\\') || raw.startsWith('\\??\\')) raw = raw.slice(4);
  if (raw.split('\\').some(part => part === '.' || part === '..')) return null;
  for (const file of config.cryptnetMetadataFiles || []) {
    const suffix = '\\MetaData\\' + file;
    for (const source of config.cryptnetCacheSources || [])
      if (raw.toLowerCase() === normalize(source) + suffix.toLowerCase())
        return config.cryptnetCacheTarget + suffix;
  }
  return null;
}
function aliasSetupApiCache(path) {
  if (typeof path !== 'string' || path.includes('\0')) return null;
  let raw = path.replace(/\//g, '\\');
  if (raw.startsWith('\\\\?\\') || raw.startsWith('\\??\\')) raw = raw.slice(4);
  if (raw.split('\\').some(part => part === '.' || part === '..')) return null;
  for (const file of config.setupApiFiles || [])
    if (file.sources.some(source => raw.toLowerCase() === normalize(source))) return file.target;
  return null;
}
function redirectDocuments(pidls, pidl, succeeded, gameCall, readPath, writePath) {
  if (!succeeded || !gameCall || !pidls.has(pidl)) return false;
  const actual = readPath();
  if (normalize(actual) !== normalize(config.documents))
    throw new Error('CSIDL_PERSONAL returned unexpected Documents: ' + actual);
  writePath(config.redirect);
  pidls.delete(pidl); // Only consume after the outer game call was successfully redirected.
  return true;
}
