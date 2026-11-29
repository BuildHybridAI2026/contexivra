# Contexivra

> _Verify the claim. Protect the identity._

Someone rings at your door and says they work for a delivery company. How do you check,
without asking for their papers and without knowing what that company's staff look like
today?

**Contexivra compares what is visible in a short video (uniform, logo, vehicle, equipment,
actions) with references published by the organization itself**, and tells you in a few
words how far those cues can be relied on, with one piece of practical advice. It never
identifies the person: no facial recognition, no biometrics, no civil identity.

Built for the **#BuildHybridAI 2026** hackathon with **Firebase AI Logic Hybrid Inference**,
on two platforms: **Android** and **Web (Chrome)**.

- Organization console: **https://contexivra.web.app**
- Citizen app: APK attached to the latest [release](https://github.com/BuildHybridAI2026/contexivra/releases)
- **[Guide for judges](JUDGES.md)** · [Every command we ran](COMMANDS.md)

All organizations, logos, and people in this repository are fictional.

## How it works

**The organization** (Chrome, desktop) adds a few photos of what its staff wear and drive.
Each photo is read by the model; the administrator validates what each photo brought; the
references are proposed from the validated photos and published as a dated version.

**The citizen** (Android) chooses a video. The app reads a few frames, merges the readings by
vote, recognizes the organization from the logo or vehicle marking, compares, and answers:

| Shown | Means |
|---|---|
| Looks consistent | The compared cues match; identity is not confirmed |
| Check further | At least one cue differs |
| Do not proceed | A prohibited action was seen, such as a payment terminal held out |
| Not enough to tell | Too little was visible |
| Unknown organization | No published organization matches the markings read |

The model reads and rephrases; **rules decide**. The critical layer (prohibited actions) and
the overall outcome are computed by deterministic rules that are unit-tested. The model's
comparison of meanings is used only on non-critical visual layers and can never turn "not
visible" into a match.

## Firebase AI Logic, hybrid inference

Firebase AI Logic is imported and called at runtime in both clients.

| Client | Call | Input | Code |
|---|---|---|---|
| Console | Read a reference photo | Image + prompt → JSON constrained by a schema | [`console/src/app/extraction.ts`](console/src/app/extraction.ts) |
| Android | Read a video frame | Bitmap + prompt → JSON, validated strictly | [`ClaimReader.read`](android/app/src/main/java/com/contexivra/citizen/ai/ClaimReader.kt) |
| Android | Compare meanings, layer by layer | Text only | [`ClaimReader.match`](android/app/src/main/java/com/contexivra/citizen/ai/ClaimReader.kt) |
| Android | Write one piece of advice | Text only | [`ClaimReader.advise`](android/app/src/main/java/com/contexivra/citizen/ai/ClaimReader.kt) |

Both clients expose the three hybrid modes in their settings (on-device only, prefer
on-device, cloud only) and show, for each result, the inference source reported by the SDK.

| Path | State |
|---|---|
| On-device in Chrome (Gemini Nano, Prompt API) | **Verified** on the team's machine |
| Cloud from Android (`gemini-3.5-flash-lite`) | **Verified**, local and deployed |
| On-device on Android | **Not verified**: the team has no phone that supports Gemini Nano. The app requests it first and falls back to the cloud |
| Cloud from the deployed console | **Not re-tested** after App Check was configured |

Why hybrid matters here: with on-device inference, the photos of an organization's staff
and the video taken at someone's door never leave the device.

Other Firebase products used: **Firestore** (references and versions, protected by
[security rules](firestore.rules)), **Authentication** (email for administrators, anonymous
for the app), **App Check** (required by AI Logic), **Hosting** (the console).

## Repository

| Folder | What |
|---|---|
| [`android/`](android) | Citizen app: Kotlin, Jetpack Compose |
| [`console/`](console) | Organization console: Angular 22, Firebase JS SDK |
| [`emulators/`](emulators) | Docker image and seed script for the local Firebase emulators |
| [`tools/admin/`](tools/admin) | Trusted script that seeds the real project (Firebase Admin SDK) |
| [`tools/demo-video/`](tools/demo-video) | Draws the fictional demo videos (Pillow, ffmpeg) |
| [`fixtures/`](fixtures) | Fictional reference images, profile, and scenarios |
| [`firestore.rules`](firestore.rules), [`firebase.json`](firebase.json) | Security rules; emulators and Hosting configuration |

Where the logic is:

| What | File |
|---|---|
| Layer rules and fusion into one outcome | [`engine/LayerEngine.kt`](android/app/src/main/java/com/contexivra/citizen/engine/LayerEngine.kt) |
| Vote across frames | [`engine/Merge.kt`](android/app/src/main/java/com/contexivra/citizen/engine/Merge.kt) |
| Choice of the reference | [`engine/Selection.kt`](android/app/src/main/java/com/contexivra/citizen/engine/Selection.kt) |
| Prompts and checks for the text-only calls | [`engine/SemanticMatch.kt`](android/app/src/main/java/com/contexivra/citizen/engine/SemanticMatch.kt) |
| Layers, vote across photos, publication checks (console) | [`console/src/app/profile.ts`](console/src/app/profile.ts) |
| Versions and publication (console) | [`console/src/app/profile-store.ts`](console/src/app/profile-store.ts) |

## Run locally

You need Docker, Node.js 24, Android Studio (or a JDK 17+ and the Android SDK), Chrome on
desktop, and a Firebase project of your own for AI inference, which is not emulated.

**1. Start the local Firebase platform** (Auth and Firestore emulators, in Docker):

```bash
docker compose up --build        # emulator UI on http://localhost:4000
node emulators/seed.mjs          # in another terminal: demo organization and administrator
```

The demo administrator's credentials are in `emulators/seed.mjs`. They exist only in the
local emulators.

**2. Start the console:**

```bash
cd console
npm install
cp config/firebase-config.local.example.json config/local/firebase-config.json   # then fill the "firebase" block
npm start
```

Open http://localhost:4200 in Chrome on desktop (version 139 or higher), sign in, open a
reference, add photos from `fixtures/images`, read them, validate, and publish.

On-device inference needs `chrome://flags/#prompt-api-for-gemini-nano-multimodal-input` set
to Enabled, and a working GPU or CPU class in `chrome://on-device-internals`. Otherwise
choose "Cloud only" in Settings (needs App Check on your project).

**3. Run the citizen app:**

```bash
cd android                       # needs app/google-services.json from your Firebase project
./gradlew :app:installDebug
```

- On the Android emulator this works as is. On a phone connected by USB, build with
  `-Pcontexivra.emulatorHost=localhost` and run
  `adb reverse tcp:8080 tcp:8080 && adb reverse tcp:9099 tcp:9099`.
- A debug build prints an App Check debug token in Logcat (`DebugAppCheckProvider`):
  register it in the Firebase console to allow cloud inference.
- Tap "Try a demo video".

**4. Run the tests:**

```bash
cd console && npm test -- --watch=false       # 18 tests
cd android && ./gradlew :app:testDebugUnitTest # 25 tests
```

## Environments

Nothing has to be edited to switch between the local and the deployed environment: the
build chooses.

| | Local | Deployed |
|---|---|---|
| Data and sign-in | Firebase emulators (`demo-contexivra`) | Real Firebase project |
| Console | `npm start` reads `config/local/firebase-config.json` | `npm run build` bundles `config/production/firebase-config.json` |
| Citizen app | `./gradlew :app:assembleDebug` | `./gradlew :app:assembleRelease` |
| AI inference | Real in both: on-device, or the cloud model of the real project |

- Both `firebase-config.json` files and `google-services.json` are git-ignored. They hold
  client configuration, never a service account key.
- The release APK is signed with the debug key so that it installs without a private
  keystore, and carries an App Check debug token read from `android/local.properties`
  (`contexivra.appCheckDebugToken=...`). It is a test build, not a store release.

## Built during the contest

The project is new. Everything in this repository was written during the submission period
(first commit on 2026-11-28), with Claude Code as a coding assistant. Third-party parts:
Angular, the Firebase SDKs, Jetpack Compose, kotlinx libraries, and the Android Studio and
Angular project templates.

## Limits

- Results come from a language model and vary between runs. Each scenario was run only a
  few times; no accuracy figure is claimed, and the demo scenes are drawings, not footage.
- A frame sent to the cloud is sent whole: nothing is masked on the device first. "On-device
  only" avoids sending anything.
- The badge and context layers have no input yet and always read "UNKNOWN".
- A matching uniform can be copied. Contexivra lowers the cost of checking; it does not
  replace calling the organization.

## License

Apache-2.0, see [`LICENSE`](LICENSE).
