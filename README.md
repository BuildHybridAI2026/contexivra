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
| `console/` | Organization console (TypeScript, Chrome): reference extraction with on-device Gemini Nano | Scaffolded |
| `android/` | Citizen app (Kotlin, Jetpack Compose) | Not started |
| `backend/` | TypeScript backend | Not started |
| `simulator/` | Lightweight 3D lab that exports synthetic scenes | Not started |
| `fixtures/` | Fictional profile, layers, and scenarios (JSON) | Design fixtures |

All organizations, logos, and people in this repository are fictional.

## Run the console locally

```bash
cd console
npm install
npm run dev
```

## License

Apache-2.0, see [`LICENSE`](LICENSE).
