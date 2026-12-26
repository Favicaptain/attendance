// Database Layer
/* ============================================================
 * STATE
 * ============================================================ */

let db = null;
let dbInitialized = false;

const DB_NAME = 'SchoolAttendanceDB_v2';
// Must match (or exceed) whatever version is actually on disk.
// A previous deploy created v4, so we open at v4 to avoid VersionError.
const DB_VERSION = 4;

let _lastGeneratedId = 0;

// Sandbox is an in-memory overlay over the live attendance store.
let _attendanceMode = 'live'; // 'live' | 'sandbox'
const _sandboxOverlay = new Map(); // key -> { key, date, session, records }

/* ============================================================
 * HELPERS
 * ============================================================ */

function generateStudentId() {
  let candidate = Date.now() * 1000;
  if (candidate <= _lastGeneratedId) {
    _lastGeneratedId += 1;
    return _lastGeneratedId;
  }
  _lastGeneratedId = candidate;
  return _lastGeneratedId;
}

function _storeExists(name) {
  if (!db) return false;
  try {
    return db.objectStoreNames.contains(name);
  } catch (e) {
    return false;
  }
}

/* ============================================================
 * INIT
 * ============================================================ */

function initDB() {
  return new Promise((resolve, reject) => {
    if (!('indexedDB' in window)) {
      reject(new Error('IndexedDB is not supported on this browser.'));
      return;
    }
    let request;
    try {
      request = indexedDB.open(DB_NAME, DB_VERSION);
    } catch (e) {
      reject(e);
      return;
    }

    request.onupgradeneeded = (e) => {
      const database = e.target.result;
      const oldVersion = e.oldVersion;
      console.log(`[db] upgrade from v${oldVersion} → v${e.newVersion || DB_VERSION}`);

      if (!database.objectStoreNames.contains('students')) {
        database.createObjectStore('students', { keyPath: 'id', autoIncrement: true });
      }
      if (!database.objectStoreNames.contains('attendance')) {
        const s = database.createObjectStore('attendance', { keyPath: 'key' });
        s.createIndex('date', 'date', { unique: false });
        s.createIndex('session', 'session', { unique: false });
      } else if (oldVersion < 2) {
        const tx = e.target.transaction;
        const s = tx.objectStore('attendance');
        if (!s.indexNames.contains('date')) s.createIndex('date', 'date', { unique: false });
        if (!s.indexNames.contains('session')) s.createIndex('session', 'session', { unique: false });
      }
      if (!database.objectStoreNames.contains('holidays')) {
        database.createObjectStore('holidays', { keyPath: 'date' });
      }
      if (!database.objectStoreNames.contains('settings')) {
        database.createObjectStore('settings', { keyPath: 'id' });
      }
      // If a previous version of this file created 'attendance_sandbox',
      // we leave it in place (harmless empty store) rather than deleting
      // it during an upgrade — safer for existing user data.
    };

    request.onsuccess = (e) => {
      db = e.target.result;
      dbInitialized = true;

      // Close cleanly if another tab wants to upgrade the DB.
      db.onversionchange = () => {
        console.warn('[db] versionchange — closing this connection');
        try { db.close(); } catch (err) {}
        db = null;
        dbInitialized = false;
        // Reopen at the new version the browser wants.
        setTimeout(() => { initDB().catch(() => {}); }, 50);
      };

      db.onclose = () => {
        console.warn('[db] connection closed by browser');
        db = null;
        dbInitialized = false;
      };

      console.log(`[db] opened "${DB_NAME}" v${db.version} — stores:`,
        Array.from(db.objectStoreNames).join(', '));
      resolve(true);
    };

    request.onerror = (e) => {
      const err = e.target.error;
      console.error('[db] open error:', err);
      reject(err || new Error('Could not open database.'));
    };

    request.onblocked = () => {
      console.warn('[db] open blocked — another tab may hold an older version');
    };
  });
}

/* ============================================================
 * LOW-LEVEL IDB ACCESS
 * ============================================================ */

function getAllFromIndexedDB(storeName) {
  return new Promise((resolve) => {
    if (!db) { resolve([]); return; }
    if (!_storeExists(storeName)) {
      console.warn(`[db] getAllFromIndexedDB('${storeName}') — store missing`);
      resolve([]);
      return;
    }
    try {
      const tx = db.transaction(storeName, 'readonly');
      const req = tx.objectStore(storeName).getAll();
      req.onsuccess = () => resolve(req.result || []);
      req.onerror = (err) => {
        console.error(`[db] getAll error on '${storeName}':`, err);
        resolve([]);
      };
    } catch (e) {
      console.error(`[db] transaction error on '${storeName}':`, e);
      resolve([]);
    }
  });
}

function putToIndexedDB(storeName, item) {
  return new Promise((resolve) => {
    if (!db) { resolve(false); return; }
    if (!_storeExists(storeName)) {
      console.warn(`[db] putToIndexedDB('${storeName}') — store missing`);
      resolve(false);
      return;
    }
    try {
      const tx = db.transaction(storeName, 'readwrite');
      tx.objectStore(storeName).put(item);
      tx.oncomplete = () => resolve(true);
      tx.onerror = (err) => {
        console.error(`[db] put error on '${storeName}':`, err);
        resolve(false);
      };
    } catch (e) {
      console.error(`[db] put transaction error on '${storeName}':`, e);
      resolve(false);
    }
  });
}

/* ============================================================
 * MIGRATION / SWEEP
 * ============================================================ */

async function migrateFromLocalStorageIfNeeded() {
  if (!dbInitialized) return;
  const stores = ['students', 'attendance', 'holidays'];

  for (const storeName of stores) {
    const existing = await getAllFromIndexedDB(storeName);
    if (existing.length > 0) continue;

    const lsRaw = localStorage.getItem(storeName);
    if (!lsRaw) continue;

    try {
      const items = JSON.parse(lsRaw);
      if (!Array.isArray(items) || items.length === 0) continue;
      for (const item of items) await putToIndexedDB(storeName, item);
      console.log(`[db] migrated ${items.length} items into ${storeName}`);
    } catch (e) {
      console.warn(`[db] migration failed for ${storeName}:`, e);
    }
  }
}

async function sweepOrphanAttendance() {
  if (!dbInitialized) return { orphans: 0, migrated: 0 };

  const students = await getAllFromIndexedDB('students');
  const studentIds = new Set(students.map(s => String(s.id)));

  const attendance = await getAllFromIndexedDB('attendance');
  let orphans = 0;
  let migrated = 0;

  for (const record of attendance) {
    let changed = false;
    const newRecords = {};

    for (const [stdId, status] of Object.entries(record.records || {})) {
      if (!studentIds.has(String(stdId))) {
        orphans++;
        changed = true;
        continue;
      }
      let newStatus = status;
      if (status === 'late' || status === 'L' || status === 'excused' || status === 'E') {
        newStatus = 'absent';
        migrated++;
        changed = true;
      }
      newRecords[stdId] = newStatus;
    }

    if (changed) {
      record.records = newRecords;
      await putToIndexedDB('attendance', record);
    }
  }

  return { orphans, migrated };
}

/* ============================================================
 * SANDBOX MODE
 * ============================================================ */

function getAttendanceMode() { return _attendanceMode; }
function isSandboxMode() { return _attendanceMode === 'sandbox'; }
function getSandboxOverlaySize() { return _sandboxOverlay.size; }

function enterSandboxMode() {
  _attendanceMode = 'sandbox';
  try {
    window.dispatchEvent(new CustomEvent('attendance-mode-changed', { detail: { mode: 'sandbox' } }));
  } catch (e) {}
  return 'sandbox';
}

async function mergeSandboxToLive() {
  const entries = Array.from(_sandboxOverlay.values());
  let merged = 0, failed = 0;
  for (const item of entries) {
    const ok = await _writeLive('attendance', {
      key: item.key, date: item.date, session: item.session, records: item.records
    });
    if (ok) merged++; else failed++;
  }
  _sandboxOverlay.clear();
  _attendanceMode = 'live';
  try {
    window.dispatchEvent(new CustomEvent('attendance-mode-changed', { detail: { mode: 'live' } }));
  } catch (e) {}
  return { merged, failed };
}

function discardSandbox() {
  _sandboxOverlay.clear();
  _attendanceMode = 'live';
  try {
    window.dispatchEvent(new CustomEvent('attendance-mode-changed', { detail: { mode: 'live' } }));
  } catch (e) {}
}

/* ============================================================
 * PUBLIC DATA FUNCTIONS (no recursion)
 * ============================================================ */

function _writeLive(storeName, item) {
  return new Promise((resolve) => {
    if (!db) { resolve(false); return; }
    if (!_storeExists(storeName)) { console.warn(`[db] _writeLive('${storeName}') — store missing`); resolve(false); return; }
    if (storeName === 'students' && !item.id) item.id = generateStudentId();
    try {
      const tx = db.transaction(storeName, 'readwrite');
      tx.objectStore(storeName).put(item);
      tx.oncomplete = () => resolve(true);
      tx.onerror = (err) => { console.error(`[db] save error on '${storeName}':`, err); resolve(false); };
    } catch (e) {
      console.error(`[db] save transaction error on '${storeName}':`, e);
      resolve(false);
    }
  });
}

function _removeLive(storeName, keyVal) {
  return new Promise((resolve) => {
    if (!db) { resolve(false); return; }
    if (!_storeExists(storeName)) { resolve(false); return; }
    try {
      const tx = db.transaction(storeName, 'readwrite');
      tx.objectStore(storeName).delete(keyVal);
      tx.oncomplete = () => resolve(true);
      tx.onerror = () => resolve(false);
    } catch (e) { resolve(false); }
  });
}

function _readLive(storeName) {
  // Prefer IndexedDB. Only fall back to localStorage when the DB isn't open yet
  // AND the app hasn't yet been marked as "DB ready". This prevents the
  // localStorage fallback from masking a working IDB.
  if (db && dbInitialized) return getAllFromIndexedDB(storeName);
  try {
    const raw = localStorage.getItem(storeName);
    return Promise.resolve(raw ? JSON.parse(raw) : []);
  } catch (e) {
    return Promise.resolve([]);
  }
}

function _overlayRead(live) {
  if (_attendanceMode !== 'sandbox' || _sandboxOverlay.size === 0) return live;
  const byKey = new Map();
  live.forEach(r => byKey.set(r.key, r));
  for (const [key, item] of _sandboxOverlay) {
    byKey.set(key, { key: item.key, date: item.date, session: item.session, records: item.records });
  }
  return Array.from(byKey.values());
}

function getStoreData(storeName) {
  if (storeName === 'attendance') {
    return _readLive('attendance').then(live => _overlayRead(live));
  }
  return _readLive(storeName);
}

function saveStoreData(storeName, item) {
  if (storeName === 'attendance' && _attendanceMode === 'sandbox') {
    _sandboxOverlay.set(item.key, {
      key: item.key,
      date: item.date,
      session: item.session,
      records: { ...(item.records || {}) }
    });
    return Promise.resolve(true);
  }
  return _writeLive(storeName, item);
}

function removeStoreData(storeName, keyVal) {
  if (storeName === 'attendance' && _attendanceMode === 'sandbox') {
    _sandboxOverlay.delete(keyVal);
    return Promise.resolve(true);
  }
  return _removeLive(storeName, keyVal);
}

/* ============================================================
 * CLEAR ALL
 * ============================================================ */

function clearAllStores() {
  _sandboxOverlay.clear();
  _attendanceMode = 'live';
  return new Promise((resolve) => {
    if (!db) { resolve(false); return; }
    const stores = ['students', 'attendance', 'holidays', 'settings', 'attendance_sandbox'].filter(_storeExists);
    Promise.all(stores.map(store => new Promise((res) => {
      try {
        const tx = db.transaction(store, 'readwrite');
        tx.objectStore(store).clear();
        tx.oncomplete = () => res(true);
        tx.onerror = () => res(false);
      } catch (e) { res(false); }
    }))).then(() => resolve(true));
  });
}

/* ============================================================
 * EXPORTS
 * ============================================================ */

window.initDB = initDB;
window.getStoreData = getStoreData;
window.saveStoreData = saveStoreData;
window.removeStoreData = removeStoreData;
window.clearAllStores = clearAllStores;
window.migrateFromLocalStorageIfNeeded = migrateFromLocalStorageIfNeeded;
window.sweepOrphanAttendance = sweepOrphanAttendance;
window.getAttendanceMode = getAttendanceMode;
window.isSandboxMode = isSandboxMode;
window.getSandboxOverlaySize = getSandboxOverlaySize;
window.enterSandboxMode = enterSandboxMode;
window.mergeSandboxToLive = mergeSandboxToLive;
window.discardSandbox = discardSandbox;

console.log('[db] loaded — DB_NAME', DB_NAME, 'DB_VERSION', DB_VERSION);