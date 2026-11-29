# Contexivra: guide for judges

Contexivra has two parts, on two platforms:

| Part | Platform | Where |
|---|---|---|
| **Organization console** | Web, Chrome on desktop | https://contexivra.web.app |
| **Citizen app** | Android | APK attached to the latest [release](https://github.com/BuildHybridAI2026/contexivra/releases) of this repository |

Everything is free to use and needs no payment method. The demo organization, its logo, and
the delivery worker in the videos are fictional.

## The shortest path (about 5 minutes)

1. **Install the APK** on an Android phone (Android 8 or higher) and open Contexivra.
2. Tap **Try a demo video**, then **Conforming delivery**. The video plays; dots on the
   timeline blink as each frame is read. Result: **Looks consistent**, with advice.
3. Tap **New video**, then **Try a demo video** → **Payment requested**. Result:
   **Do not proceed**: the organization states its staff never present a payment terminal.
4. Tap **Details** to see each layer, what was read, and whether inference ran on the phone
   or in the cloud.
5. Open **https://contexivra.web.app** in Chrome on a desktop computer and sign in with the
   credentials given in the testing instructions of the Devpost submission. Open the
   **Delivery** reference: this is what the app compared the videos with.

## What to look at for hybrid inference

Firebase AI Logic is called at runtime in both clients, with the hybrid modes.

| Where | Call | Code |
|---|---|---|
| Console | Read a reference photo: image → structured JSON | [`console/src/app/extraction.ts`](console/src/app/extraction.ts), `getGenerativeModel(ai, { mode, onDeviceParams, inCloudParams })` |
| Citizen app | Read a video frame, compare meanings, write advice | [`android/.../ai/ClaimReader.kt`](android/app/src/main/java/com/contexivra/citizen/ai/ClaimReader.kt), `generativeModel(modelName, onDeviceConfig = OnDeviceConfig(mode))` |

Both clients offer the three modes in their settings: **on-device only**, **prefer
on-device**, **cloud only**. Each result shows the source reported by the SDK.

### On-device in the console (Chrome)

This is where we verified on-device inference.

1. Use Chrome on a desktop computer, version 139 or higher.
2. Set `chrome://flags/#prompt-api-for-gemini-nano-multimodal-input` to **Enabled** and
   restart Chrome. We needed this flag on our machine; we could not check whether your
   Chrome needs it.
3. In the console, open **Settings** → **Check the on-device model**. It reports whether a
   text session and an image session can start.
4. Keep **On-device only** selected, open a reference, add two or three photos, and click
   **Read photos**. The first run may download the model. Each photo shows
   "on-device" and its duration once read.

If Chrome cannot run its built-in model on your computer, choose **Cloud only** in Settings.

### On-device on Android

The app asks for on-device inference first (**Prefer on-device**) and shows in Settings
whether the phone has the on-device model, with a download button when it is supported but
not downloaded. **We could not verify this path: the team has no phone that supports Gemini
Nano.** On other phones the app falls back to the cloud model, and says so: the chip at the
top right reads "Cloud model".

## The console, step by step

1. **References**: one reference per job role. Create one (for example "Technician") or
   open "Delivery".
2. **Reference photos**: add several PNG or JPEG photos. Use fictional material only; three
   suitable images are in [`fixtures/images`](fixtures/images) and frames of the demo videos
   work too.
3. **Read photos**: photos are read one after the other; the one being read blinks and the
   rest of the page is locked.
4. **Review window**: for each photo, what it brought, in plain sentences. **Validate**,
   **Set aside**, or **Validate all**.
5. **Layers proposed**: built from the validated photos, with their support ("Seen in 2 of
   3 photos"). **Correct** opens the fields of a layer; the switch disables it.
6. **Actions**: expected actions come from the photos; prohibited actions are the
   organization's rule. A prohibited action seen in a video is a critical discrepancy.
7. **Publish**: creates the next version and applies it. The last 5 versions are kept;
   **Apply as base** makes an older one the applied version again.
8. In the app, **Settings** → **Reload the references**, then run a demo video again.

## The four demo videos

| Video | What it shows | Expected result |
|---|---|---|
| Conforming delivery | Yellow polo with red collar, logo, marked van, parcel | Looks consistent |
| Wrong uniform | Green garment without logo, marked van | Check further |
| Unlisted vehicle | Right outfit, unmarked motorcycle | Check further |
| Payment requested | Right outfit, payment terminal held out | Do not proceed |

You can also choose your own video with **Choose a video**. If no logo or vehicle marking
in it belongs to a published organization, the app answers **Unknown organization**.

Results come from a language model and can vary from one run to the next. We ran each
scenario only a few times and do not claim an accuracy figure; "Unlisted vehicle" was not
run before submission.

## What the result means

The app compares visible cues with what the organization published. It never identifies the
person and never says a person is genuine: "Looks consistent" means the uniform, vehicle,
and actions match, nothing more.

| Shown | Means |
|---|---|
| Looks consistent | The compared cues match; identity is not confirmed |
| Check further | At least one cue differs |
| Do not proceed | A prohibited action was seen |
| Not enough to tell | Too little was visible to compare |
| Reference out of date | The published reference has expired |
| Unknown organization | No published organization matches the markings read |

## Privacy and access

- The app has no account screen. It signs in anonymously, which identifies an installation,
  not a person.
- Videos are not stored or uploaded. With cloud inference, only the sampled frames are sent.
- No citizen data is written to the database.
- App Check protects the cloud model: reCAPTCHA Enterprise on the web; the APK carries a
  registered debug token, as the rules allow.

## Running it yourself

See [`README.md`](README.md) for the local environment (Firebase emulators in Docker) and
[`COMMANDS.md`](COMMANDS.md) for every command we used, with results.

## Known limits

- On-device inference on Android is not verified.
- Cloud inference from the deployed console was not re-tested after App Check was configured.
- The badge and context layers have no input in this release and always read "UNKNOWN".
- A frame sent to the cloud is sent whole: nothing is masked on the device first.
- The demo scenes are drawings; they say nothing about accuracy on real footage.
