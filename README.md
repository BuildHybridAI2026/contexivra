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

**3. Run the citizen app** (Android Studio, or the command line):

```bash
cd android
./gradlew :app:installDebug      # needs app/google-services.json from your Firebase project
```

- Debug builds read the published profile from the local Firestore emulator. On the Android
  emulator this works as is (`10.0.2.2`). On a phone connected by USB, add
  `contexivra.emulatorHost=localhost` to `android/local.properties` and run
  `adb reverse tcp:8080 tcp:8080`. An empty value uses the real Firebase project.
- Publish a profile from the console first, otherwise the app has no reference to compare.
- Inference is hybrid (`PREFER_ON_DEVICE`): Gemini Nano on phones that support it, the cloud
  model otherwise. The result screen shows which one answered.

**4. Run the tests:**

```bash
cd console && npm test -- --watch=false
cd android && ./gradlew :app:testDebugUnitTest
```

## License

Apache-2.0, see [`LICENSE`](LICENSE).
