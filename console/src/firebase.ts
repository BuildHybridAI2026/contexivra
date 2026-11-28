import { initializeApp, type FirebaseApp } from 'firebase/app'
import { initializeAppCheck, ReCaptchaEnterpriseProvider } from 'firebase/app-check'
import { getAI, GoogleAIBackend, type AI } from 'firebase/ai'

const env = import.meta.env

const requiredKeys = [
  'VITE_FIREBASE_API_KEY',
  'VITE_FIREBASE_PROJECT_ID',
  'VITE_FIREBASE_APP_ID',
] as const

/** Names of the required settings that are missing from the environment. */
export const missingConfig: string[] = requiredKeys.filter((key) => !env[key])

export const cloudModel: string = env.VITE_GEMINI_CLOUD_MODEL || 'gemini-3.5-flash-lite'

let ai: AI | undefined

/** Firebase AI Logic on the Gemini Developer API, protected by App Check when configured. */
export function getAiLogic(): AI {
  if (ai) return ai
  if (missingConfig.length > 0) {
    throw new Error(`Missing Firebase configuration: ${missingConfig.join(', ')}`)
  }

  const app: FirebaseApp = initializeApp({
    apiKey: env.VITE_FIREBASE_API_KEY,
    authDomain: env.VITE_FIREBASE_AUTH_DOMAIN,
    projectId: env.VITE_FIREBASE_PROJECT_ID,
    storageBucket: env.VITE_FIREBASE_STORAGE_BUCKET,
    messagingSenderId: env.VITE_FIREBASE_MESSAGING_SENDER_ID,
    appId: env.VITE_FIREBASE_APP_ID,
  })

  if (env.VITE_APPCHECK_SITE_KEY) {
    if (env.VITE_APPCHECK_DEBUG === 'true') {
      // Makes the App Check SDK print a debug token to register in the Firebase console.
      ;(globalThis as { FIREBASE_APPCHECK_DEBUG_TOKEN?: boolean }).FIREBASE_APPCHECK_DEBUG_TOKEN = true
    }
    initializeAppCheck(app, {
      provider: new ReCaptchaEnterpriseProvider(env.VITE_APPCHECK_SITE_KEY),
      isTokenAutoRefreshEnabled: true,
    })
  }

  ai = getAI(app, { backend: new GoogleAIBackend() })
  return ai
}
