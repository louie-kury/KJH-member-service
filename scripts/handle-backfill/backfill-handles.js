// One-off backfill of profile handles for profiles created before #53. Usage: scripts/handle-backfill/README.md
// Input: TSV from export-login-ids.sql (uuid, login_id; login_id is NULL for social accounts).
// Dry run unless APPLY=true. Safe to rerun: it only touches active profiles with no handle, or with a UUID
// handle given while Member ran before Auth sent loginId (those switch to the loginId once).
const fs = require('fs');

const LOGIN_ID = /^[A-Za-z0-9]{4,20}$/;
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const file = process.env.LOGIN_IDS_TSV;
const apply = process.env.APPLY === 'true';
if (!file) {
  throw new Error('Set LOGIN_IDS_TSV to the export-login-ids.sql output file.');
}

const accounts = new Map();
for (const line of fs.readFileSync(file, 'utf8').split(/\r?\n/)) {
  if (!line.trim()) continue;
  const [uuid, loginId] = line.split('\t');
  if (!UUID.test(uuid)) continue; // header or malformed row
  accounts.set(uuid, loginId === undefined || loginId === 'NULL' || loginId === '' ? null : loginId);
}

const counts = { loginId: 0, social: 0, notInExport: 0, invalidLoginId: 0, duplicate: 0 };
const skipped = [];
const profiles = db.getCollection('profiles');
const pending = {
  withdrawnAt: { $exists: false },
  $or: [{ handle: { $exists: false } }, { $expr: { $eq: ['$handle', '$_id'] } }],
};
const cursor = profiles.find(pending, { _id: 1, handle: 1 });
for (const { _id: id, handle: current } of cursor) {
  if (current !== undefined && accounts.get(id) == null) {
    continue; // social account (or missing from export) already holding its UUID handle
  }
  if (!accounts.has(id)) {
    // Never guess: a password account missing from the export must not get a permanent UUID handle.
    counts.notInExport++;
    skipped.push(`${id} not in export`);
    continue;
  }
  const loginId = accounts.get(id);
  if (loginId !== null && !LOGIN_ID.test(loginId)) {
    counts.invalidLoginId++;
    skipped.push(`${id} invalid loginId`);
    continue;
  }
  const handle = loginId ?? id;
  if (apply) {
    try {
      profiles.updateOne({ _id: id, ...pending },
        { $set: { handle, handleKey: handle.toLowerCase() } });
    } catch (error) {
      if (error.code !== 11000) throw error;
      counts.duplicate++;
      skipped.push(`${id} duplicate handle`);
      continue;
    }
  }
  loginId === null ? counts.social++ : counts.loginId++;
}

print(JSON.stringify({ mode: apply ? 'APPLY' : 'DRY_RUN', exportedAccounts: accounts.size, ...counts }));
skipped.forEach((reason) => print(`skip ${reason}`));
