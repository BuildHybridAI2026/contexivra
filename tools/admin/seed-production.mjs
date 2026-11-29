// Creates the demo organization and its administrator in the REAL Firebase project.
// Trusted code: it uses a service account and bypasses security rules. Run it by hand, once.
//
//   GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json \\
//   ADMIN_EMAIL=... ADMIN_PASSWORD=... node seed-production.mjs
//
// The service account key and the password are never written to a file of this repository.
import { applicationDefault, initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { getFirestore } from 'firebase-admin/firestore';

const ORG_ID = 'demo-parcel';
const { ADMIN_EMAIL: email, ADMIN_PASSWORD: password } = process.env;
if (!process.env.GOOGLE_APPLICATION_CREDENTIALS || !email || !password) {
  console.error('Set GOOGLE_APPLICATION_CREDENTIALS, ADMIN_EMAIL, and ADMIN_PASSWORD.');
  process.exit(1);
}
if (password.length < 12) {
  console.error('ADMIN_PASSWORD must have at least 12 characters.');
  process.exit(1);
}

initializeApp({ credential: applicationDefault() });
const auth = getAuth();
const db = getFirestore();

let user;
try {
  user = await auth.getUserByEmail(email);
  console.log('The administrator already exists; its password is left unchanged.');
} catch (error) {
  if (error.code !== 'auth/user-not-found') throw error;
  user = await auth.createUser({ email, password, emailVerified: true });
  console.log('Administrator created.');
}

await db.doc(`organizations/${ORG_ID}`).set({ name: 'Demo Parcel (fictional)', fixture: true }, { merge: true });
await db.doc(`organizations/${ORG_ID}/admins/${user.uid}`).set({ role: 'admin', email });
console.log(`Organization "${ORG_ID}" is ready, with one administrator.`);
