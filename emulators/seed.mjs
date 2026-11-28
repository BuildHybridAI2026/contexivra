// Seeds the local emulators with the fictional demo organization and its administrator.
// Emulator only: it refuses to run against anything but localhost.
// Usage: node emulators/seed.mjs

const PROJECT = 'demo-contexivra';
const AUTH = 'http://127.0.0.1:9099';
const FIRESTORE = 'http://127.0.0.1:8080';

// Demo credentials, valid in the local emulator only.
export const DEMO_ADMIN = { email: 'admin@demo-parcel.test', password: 'demo-parcel-local' };
const ORG_ID = 'demo-parcel';

async function call(url, options) {
  const response = await fetch(url, options);
  const body = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(`${response.status} ${JSON.stringify(body.error ?? body)}`);
  return body;
}

async function ensureAdmin() {
  const base = `${AUTH}/identitytoolkit.googleapis.com/v1/accounts`;
  const payload = { ...DEMO_ADMIN, returnSecureToken: true };
  const json = { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload) };
  try {
    return (await call(`${base}:signUp?key=demo-api-key`, json)).localId;
  } catch (error) {
    if (!String(error.message).includes('EMAIL_EXISTS')) throw error;
    return (await call(`${base}:signInWithPassword?key=demo-api-key`, json)).localId;
  }
}

// "Bearer owner" bypasses security rules in the Firestore emulator, like trusted server code.
async function writeDocument(path, fields) {
  await call(`${FIRESTORE}/v1/projects/${PROJECT}/databases/(default)/documents/${path}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json', Authorization: 'Bearer owner' },
    body: JSON.stringify({ fields }),
  });
}

const uid = await ensureAdmin();
await writeDocument(`organizations/${ORG_ID}`, {
  name: { stringValue: 'Demo Parcel (fictional)' },
  fixture: { booleanValue: true },
});
await writeDocument(`organizations/${ORG_ID}/admins/${uid}`, {
  role: { stringValue: 'admin' },
  email: { stringValue: DEMO_ADMIN.email },
});
console.log(`Seeded organization "${ORG_ID}" with administrator ${DEMO_ADMIN.email}.`);
console.log('The demo password is in emulators/seed.mjs.');
