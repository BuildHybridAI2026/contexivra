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
| `console/` | Organization console (Angular, Chrome): several reference photos read one by one with on-device Gemini Nano or the cloud model and merged by vote, review of layers and actions, versions (last 5, one applied), settings | Publication and versions verified on the local emulators; multi-photo reading not yet re-run on-device |
| `android/` | Citizen app (Kotlin, Jetpack Compose): imported video, frames read by Firebase AI Logic hybrid inference and merged by vote, comparison against the published profile | Runs on an Android emulator with the cloud model; on-device inference not tested (no compatible phone) |
| `backend/` | TypeScript backend | Not started |
| `tools/demo-video/` | Script that draws the fictional demo videos (Pillow, ffmpeg) | Used to produce the videos bundled in the app |
| `emulators/` | Docker image and seed script for the local Firebase emulators | Run locally |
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
cp config/firebase-config.local.example.json config/local/firebase-config.json   # then fill the "firebase" block
npm start
```

Open http://localhost:4200 in Chrome on desktop (version 139 or higher).

- AI inference is not emulated. On-device inference runs in Chrome itself and needs
  `chrome://flags/#prompt-api-for-gemini-nano-multimodal-input` set to Enabled. Chrome must
  report a working GPU or CPU class in `chrome://on-device-internals`.

**3. Run the citizen app** (Android Studio, or the command line):

```bash
cd android
./gradlew :app:installDebug      # needs app/google-services.json from your Firebase project
```

- Debug builds use the local emulators. On the Android emulator this works as is
  (`10.0.2.2`). On a phone connected by USB, add `contexivra.emulatorHost=localhost` to
  `android/local.properties` and run `adb reverse tcp:8080 tcp:8080` and
  `adb reverse tcp:9099 tcp:9099`.
- Publish a profile from the console first, otherwise the app has no reference to compare.
- Inference is hybrid (`PREFER_ON_DEVICE`): Gemini Nano on phones that support it, the cloud
  model otherwise. The result screen shows which one answered.

**4. Run the tests:**

```bash
cd console && npm test -- --watch=false
cd android && ./gradlew :app:testDebugUnitTest
```

## Environments

Nothing has to be edited to switch between the local and the deployed environment: the
build chooses.

| | Local | Deployed |
|---|---|---|
| Data and sign-in | Firebase emulators (`demo-contexivra`) | Real Firebase project |
| Console | `npm start` reads `config/local/firebase-config.json` (has an `emulators` block) | `npm run build` bundles `config/production/firebase-config.json` (no `emulators` block) |
| Citizen app | `./gradlew :app:assembleDebug` | `./gradlew :app:assembleRelease` |
| AI inference | Real, in both: on-device, or the cloud model of the real project |

- Both `firebase-config.json` files are git-ignored. They hold the **web app** configuration
  of the Firebase project, never a service account key. Examples are in `console/config/`.
- The release APK is signed with the debug key so that it installs without a private
  keystore. To let it call the cloud model, register an App Check debug token in the
  Firebase console and put it in `android/local.properties` as
  `contexivra.appCheckDebugToken=...` before building.
- `tools/admin/seed-production.mjs` creates the demo organization and its administrator in
  the real project. It is trusted code that uses a service account: see its header.

## License

Apache-2.0, see [`LICENSE`](LICENSE).
