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
| `console/` | Organization console (Angular, Chrome): reference extraction with on-device Gemini Nano | First screen, not yet run against a Firebase project |
| `android/` | Citizen app (Kotlin, Jetpack Compose) | Not started |
| `backend/` | TypeScript backend | Not started |
| `simulator/` | Lightweight 3D lab that exports synthetic scenes | Not started |
| `fixtures/` | Fictional profile, layers, and scenarios (JSON) | Design fixtures |

All organizations, logos, and people in this repository are fictional.

## Run the console locally

```bash
cd console
npm install
cp public/firebase-config.example.json public/firebase-config.json   # then fill it with your Firebase web app configuration
npm start
```

Open http://localhost:4200 in Chrome on desktop (version 139 or higher). On-device image
input may need `chrome://flags/#prompt-api-for-gemini-nano-multimodal-input` set to Enabled.

`firebase-config.json` is git-ignored. It holds the **web app** configuration, never a
service account key.

## License

Apache-2.0, see [`LICENSE`](LICENSE).
