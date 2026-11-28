import { initializeApp, type FirebaseOptions } from 'firebase/app';
import { initializeAppCheck, ReCaptchaEnterpriseProvider } from 'firebase/app-check';
import { getAI, GoogleAIBackend, type AI } from 'firebase/ai';

/**
 * Runtime configuration, read from `public/firebase-config.json` (git-ignored).
 * It holds the web app configuration of the Firebase project, never a service account key.
 */
export interface ConsoleConfig {
  firebase: FirebaseOptions;
  /** reCAPTCHA Enterprise site key for App Check. Required by AI Logic for cloud calls. */
  appCheckSiteKey?: string;
  /** Local development only: prints an App Check debug token in the browser console. */
  appCheckDebug?: boolean;
  /** Cloud model used when inference does not run on-device. */
  cloudModel?: string;
}

export const DEFAULT_CLOUD_MODEL = 'gemini-3.5-flash-lite';

const CONFIG_URL = 'firebase-config.json';
const REQUIRED: (keyof FirebaseOptions)[] = ['apiKey', 'projectId', 'appId'];

export interface AiLogic {
  ai: AI;
  cloudModel: string;
}

let pending: Promise<AiLogic> | undefined;

async function loadConfig(): Promise<ConsoleConfig> {
  const response = await fetch(CONFIG_URL, { cache: 'no-store' });
  const isJson = response.headers.get('content-type')?.includes('json') ?? false;
  if (!response.ok || !isJson) {
    throw new Error(
      'Firebase is not configured. Copy public/firebase-config.example.json to public/firebase-config.json and fill it.',
    );
  }
  const config = (await response.json()) as ConsoleConfig;
  const missing = REQUIRED.filter((key) => !config.firebase?.[key]);
  if (missing.length > 0) {
    throw new Error(`Firebase configuration is incomplete: ${missing.join(', ')}.`);
  }
  return config;
}

async function initialize(): Promise<AiLogic> {
  const config = await loadConfig();
  const app = initializeApp(config.firebase);

  if (config.appCheckSiteKey) {
    if (config.appCheckDebug) {
      // Makes the App Check SDK print a debug token to register in the Firebase console.
      (globalThis as { FIREBASE_APPCHECK_DEBUG_TOKEN?: boolean }).FIREBASE_APPCHECK_DEBUG_TOKEN = true;
    }
    initializeAppCheck(app, {
      provider: new ReCaptchaEnterpriseProvider(config.appCheckSiteKey),
      isTokenAutoRefreshEnabled: true,
    });
  }

  return {
    ai: getAI(app, { backend: new GoogleAIBackend() }),
    cloudModel: config.cloudModel || DEFAULT_CLOUD_MODEL,
  };
}

/** Firebase AI Logic on the Gemini Developer API, protected by App Check when configured. */
export function getAiLogic(): Promise<AiLogic> {
  pending ??= initialize().catch((error: unknown) => {
    pending = undefined;
    throw error;
  });
  return pending;
}
