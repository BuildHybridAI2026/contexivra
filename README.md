# Contexivra

> _Verify the claim. Protect the identity._

Contexivra helps people check a professional claim (a delivery worker, a driver, a
technician) against references maintained by the organization itself. It shows matches,
discrepancies, and missing evidence. It never gives a verdict about the person: no facial
recognition, no civil identity.

Built for the **#BuildHybridAI 2026** hackathon with **Firebase AI Logic Hybrid Inference**.

> Status: work in progress. This README describes only what exists in the repository.

## Parts

| Folder | What | Status |
|---|---|---|
| `console/` | Organization console (Angular, Chrome): reference extraction with on-device Gemini Nano, review, and publication of a profile version | Extraction verified on-device; publication not yet run against the emulators |
| `android/` | Citizen app (Kotlin, Jetpack Compose) | Not started |
| `backend/` | TypeScript backend | Not started |
| `simulator/` | Lightweight 3D lab that exports synthetic scenes | Not started |
| `emulators/` | Docker image and seed script for the local Firebase emulators | Written, not yet run |
| `fixtures/` | Fictional profile, layers, and scenarios (JSON) | Design fixtures |

All organizations, logos, and people in this repository are fictional.

## Run locally

Everything except AI inference runs on your machine, in the Firebase Emulator Suite.

**1. Start the local Firebase platform** (Auth and Firestore emulators, in Docker):

```bash
docker compose up --build        # emulator UI on http://localhost:4000
node emulators/seed.mjs          # in another terminal: demo organization and administrator
```

The demo administrator's credentials are in `emulators/seed.mjs`. They exist only in the
local emulator.

**2. Start the console:**

```bash
cd console
npm install
cp public/firebase-config.example.json public/firebase-config.json   # then fill the "firebase" block
npm start
```

Open http://localhost:4200 in Chrome on desktop (version 139 or higher).

- `firebase-config.json` is git-ignored. It holds the **web app** configuration of your
  Firebase project, never a service account key.
- Keep the `emulators` block to store data locally. Remove it to use the real project.
- AI inference is not emulated. On-device inference runs in Chrome itself and needs
  `chrome://flags/#prompt-api-for-gemini-nano-multimodal-input` set to Enabled. Chrome must
  report a working GPU or CPU class in `chrome://on-device-internals`.

**3. Run the tests:**

```bash
cd console && npm test -- --watch=false
```

## License

Apache-2.0, see [`LICENSE`](LICENSE).
