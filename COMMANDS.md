# Commands used to build, test, and deploy Contexivra

Every command the team ran, grouped by purpose, with what it does and what it produced.
Paths are relative to the repository root unless stated. Secrets are never written here:
where a command needs one, a placeholder in `<angle brackets>` is shown.

- [1. One-time setup](#1-one-time-setup)
- [2. Local environment](#2-local-environment)
- [3. Organization console](#3-organization-console)
- [4. Citizen app (Android)](#4-citizen-app-android)
- [5. Demo videos](#5-demo-videos)
- [6. Real Firebase project](#6-real-firebase-project)
- [7. Checks we ran, and their results](#7-checks-we-ran-and-their-results)
- [8. Git](#8-git)

## 1. One-time setup

| Command | What it does | Notes |
|---|---|---|
| `git init` | Creates the repository | Branch `main` |
| Angular CLI 22, `ng new console` | Scaffolds the console | The package install of the generator failed (`EALLOWSCRIPTS`); `npm install` was run by hand in `console/` |
| `npm install firebase` (in `console/`) | Adds the Firebase JS SDK 13.4.0 | AngularFire was not used: it did not support Angular 22 |
| Android Studio → New Project → Empty Activity | Creates `android/` | Package `com.contexivra.citizen`, minimum SDK 26, Kotlin DSL |
| `npm install` (in `tools/admin/`) | Installs the Firebase Admin SDK | Used only by the seed script of the real project |
| Mesa upgraded to 25.0.7 from the kisak "turtle" PPA (`add-apt-repository`, then `apt upgrade`) | Gives Chrome a working GPU driver on the development machine | Needed once: with the stock driver, Chrome fell back to software rendering and refused to run the on-device model ("Device performance class: Error") |

Chrome settings needed for on-device inference on the development machine:

- `chrome://flags/#prompt-api-for-gemini-nano-multimodal-input` → Enabled, then restart.
- `chrome://on-device-internals` → "Device performance class" must not be "Error".

## 2. Local environment

Auth and Firestore run in the Firebase Emulator Suite, in Docker, under the project id
`demo-contexivra`. A `demo-` project cannot reach real Firebase resources.

| Command | What it does |
|---|---|
| `docker compose up --build` | Builds the emulator image (Node 24, Java 21, Firebase CLI 15.37.0) and starts Auth on 9099, Firestore on 8080, and the emulator UI on http://localhost:4000. Data is kept in the Docker volume `emulator-data` |
| `node emulators/seed.mjs` | Creates the demo organization and its administrator in the emulators. The demo credentials are in that file and exist only in the emulators |
| `docker compose down` | Stops the emulators, keeping their data |
| `docker compose down -v` | Stops them and deletes their data |

## 3. Organization console

Run from `console/`.

| Command | What it does |
|---|---|
| `cp config/firebase-config.local.example.json config/local/firebase-config.json` | Creates the local configuration; fill its `firebase` block with the web app configuration of your Firebase project. It has an `emulators` block |
| `cp config/firebase-config.production.example.json config/production/firebase-config.json` | Creates the deployed configuration; no `emulators` block. Add the reCAPTCHA Enterprise site key in `appCheckSiteKey` |
| `npm start` | Development server on http://localhost:4200, with the **local** configuration |
| `npm run build` | Production build in `dist/console/browser`, with the **production** configuration |
| `npx ng build --configuration development` | Build with the local configuration, to check which file is bundled |
| `npm test -- --watch=false` | Unit tests (18): validation of the model's answer, merging, layers, publication checks |

Both `firebase-config.json` files are git-ignored.

## 4. Citizen app (Android)

Run from `android/`. `app/google-services.json` (from your Firebase project) is required and
git-ignored. On the team's machine Gradle ran with Android Studio's Java runtime:
`JAVA_HOME=/opt/android-studio/jbr`.

| Command | What it does |
|---|---|
| `./gradlew :app:testDebugUnitTest` | Unit tests (26): answer validation, vote, layer engine on the scenarios, choice of the reference, limits on the model's opinion |
| `./gradlew :app:assembleDebug` | Debug APK, **local** environment (emulators). `app/build/outputs/apk/debug/app-debug.apk` |
| `./gradlew :app:assembleRelease` | Release APK, **deployed** environment (real project). `app/build/outputs/apk/release/app-release.apk`. Signed with the debug key so that it installs without a private keystore |
| `./gradlew :app:assembleDebug -Pcontexivra.emulatorHost=localhost` | Debug APK for a phone connected by USB |
| `adb reverse tcp:8080 tcp:8080 && adb reverse tcp:9099 tcp:9099` | Lets a USB-connected phone reach the emulators on the development machine |
| `adb install -r app/build/outputs/apk/debug/app-debug.apk` | Installs the app on the connected device or emulator |
| `adb shell am start -n com.contexivra.citizen/.MainActivity` | Starts the app |
| `adb exec-out screencap -p > screen.png` | Takes a screenshot, used to check each screen |
| `adb logcat -s DebugAppCheckProvider` | Shows the App Check debug token of a debug build, to register in the Firebase console |

`android/local.properties` (git-ignored) accepts two optional lines:

```properties
# Host of the emulators for debug builds. Default: 10.0.2.2 (the Android emulator's alias).
contexivra.emulatorHost=localhost
# App Check debug token baked into release builds, registered in the Firebase console.
contexivra.appCheckDebugToken=<token>
```

## 5. Demo videos

| Command | What it does |
|---|---|
| `python3 tools/demo-video/generate.py <output-directory>` | Draws four 6-second videos of a fictional delivery worker (conforming, wrong uniform, unlisted vehicle, payment request) with Pillow and encodes them with ffmpeg. No real person, no real brand |
| `cp <output-directory>/demo_*.mp4 android/app/src/main/res/raw/` | Bundles them in the app |

## 6. Real Firebase project

Each deployment was approved before it was run. The project is on the no-cost Spark plan.

Done in the Firebase console, by hand:

1. Firestore enabled.
2. Authentication: "Email/Password" and "Anonymous" providers enabled.
3. App Check: a reCAPTCHA Enterprise key for the web app (domains `contexivra.web.app` and
   `localhost`); a debug token for the Android app.
4. A web app and an Android app (`com.contexivra.citizen`) registered.

Commands:

| Command | What it does | Result |
|---|---|---|
| `firebase login` | Signs the Firebase CLI in | Done by the project owner |
| `firebase deploy --only firestore:rules --project contexivra` | Publishes `firestore.rules` | Released on 2026-11-29 |
| `cd console && npm run build && cd .. && firebase deploy --only hosting --project contexivra` | Builds and publishes the console | https://contexivra.web.app, on 2026-11-29; redeployed once with the App Check site key |
| `GOOGLE_APPLICATION_CREDENTIALS=<path to a service account key> ADMIN_EMAIL=<email> ADMIN_PASSWORD=<password> node tools/admin/seed-production.mjs` | Creates the demo organization and its administrator in the real project, with the Admin SDK | Run once by the project owner, outside any shared terminal |

The service account key stays outside the repository and is never read by a client.

## 7. Checks we ran, and their results

| Check | How | Result |
|---|---|---|
| Unauthenticated read of published references is refused | `curl "http://localhost:8080/v1/projects/demo-contexivra/databases/(default)/documents/publishedProfiles"` | HTTP 403 |
| Deployed console responds | `curl -s -o /dev/null -w "%{http_code}" https://contexivra.web.app/` | 200, sign-in page renders with no console error |
| On-device extraction in Chrome | By hand in the console, mode "On-device only" | Works; first run 8.1 s |
| Cloud extraction from the console | Headless Chrome, before the App Check key | Refused: "App Check token is invalid". **Not re-tested after the key was added** |
| Console sign-in, publish, versions | Headless Chrome driven over the DevTools protocol, against the emulators | Version 2 published and applied, version 1 kept |
| Citizen app, local, conforming video | `adb` on an Android emulator, cloud model | "Looks consistent", 12 to 17 s for 3 frames |
| Citizen app, local, payment video | Same | "Do not proceed", actions layer in mismatch |
| Citizen app, local, wrong uniform | Same | "Check further"; reference found through the van marking |
| Citizen app, release APK, real project | Same, after a reference was published on the deployed console | "Looks consistent"; anonymous sign-in and App Check token accepted |
| Citizen app, release APK, payment video | Same | "Do not proceed" |
| On-device inference on Android | — | **Not run: no compatible phone** |
| "Unlisted vehicle" video | — | **Not run** |

## 8. Git

| Command | What it does |
|---|---|
| `git add -A && git commit -m "<message>"` | One commit per meaningful step |
| `git remote add origin git@github.com:BuildHybridAI2026/contexivra.git` | Links the public repository |
| `git push -u origin main` | Publishes the code |

Never committed: `envs/`, `google-services.json`, both `firebase-config.json`,
`local.properties`, keystores, and App Check debug tokens.
