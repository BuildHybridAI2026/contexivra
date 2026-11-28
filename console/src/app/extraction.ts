import { getGenerativeModel, InferenceMode, type InferenceSource } from 'firebase/ai'
import { getAiLogic } from './firebase';

/**
 * Professional properties read from one reference image.
 * Only clothing, vehicle, and equipment: nothing about the person.
 */
export interface ReferenceObservation {
  uniform_type: string
  uniform_colors: string[]
  logo_text: string
  logo_position: string
  vehicle_type: string
  vehicle_marking: string
  equipment: string[]
  notes: string
}

const NOT_VISIBLE = 'not_visible'

/** JSON Schema shared by on-device and cloud inference, so both return the same shape. */
export const referenceSchema = {
  type: 'object',
  properties: {
    uniform_type: {
      type: 'string',
      enum: ['polo', 'shirt', 't-shirt', 'jacket', 'vest', 'coverall', 'other', NOT_VISIBLE],
    },
    uniform_colors: { type: 'array', items: { type: 'string' } },
    logo_text: { type: 'string' },
    logo_position: {
      type: 'string',
      enum: ['left_chest', 'right_chest', 'center_chest', 'back', 'sleeve', 'cap', 'other', NOT_VISIBLE],
    },
    vehicle_type: {
      type: 'string',
      enum: ['van', 'car', 'truck', 'motorcycle', 'bicycle', 'other', NOT_VISIBLE],
    },
    vehicle_marking: { type: 'string' },
    equipment: { type: 'array', items: { type: 'string' } },
    notes: { type: 'string' },
  },
  required: [
    'uniform_type',
    'uniform_colors',
    'logo_text',
    'logo_position',
    'vehicle_type',
    'vehicle_marking',
    'equipment',
    'notes',
  ],
  additionalProperties: false,
} as const

const PROMPT = `You describe a reference image supplied by an organization to document the professional appearance of one job role.
Report only what is clearly visible about clothing, logos, vehicle, and equipment.
Never describe or infer anything about the person: no face, body, age, gender, skin, or identity.
Rules:
- uniform_colors: main colors of the work garment, as simple lowercase English color names.
- logo_text: the text of the logo exactly as written, or "${NOT_VISIBLE}".
- vehicle_marking: the text or brand marking on the vehicle, "unmarked" if a vehicle is visible without marking, or "${NOT_VISIBLE}" if no vehicle is visible.
- equipment: work items visible, such as parcel, scanner, bag, tool. Empty list if none.
- Use "${NOT_VISIBLE}" when something is absent, hidden, or too blurred. Do not guess.
- notes: one short sentence on anything that limits the reading (blur, occlusion, angle), or an empty string.
Answer in JSON only.`

export type ExtractionMode = 'only_on_device' | 'prefer_on_device' | 'only_in_cloud'

const MODES: Record<ExtractionMode, InferenceMode> = {
  only_on_device: InferenceMode.ONLY_ON_DEVICE,
  prefer_on_device: InferenceMode.PREFER_ON_DEVICE,
  only_in_cloud: InferenceMode.ONLY_IN_CLOUD,
}

export interface ExtractionResult {
  observation: ReferenceObservation
  /** As reported by the SDK. Undefined if the SDK did not report it. */
  inferenceSource: InferenceSource | undefined
  durationMs: number
}

async function toBase64(file: File): Promise<string> {
  const bytes = new Uint8Array(await file.arrayBuffer())
  let binary = ''
  for (let i = 0; i < bytes.length; i += 0x8000) {
    binary += String.fromCharCode(...bytes.subarray(i, i + 0x8000))
  }
  return btoa(binary)
}

function isStringArray(value: unknown): value is string[] {
  return Array.isArray(value) && value.every((item) => typeof item === 'string')
}

/** Rejects any answer that does not match the expected shape, instead of repairing it. */
export function parseObservation(text: string): ReferenceObservation {
  let data: unknown
  try {
    data = JSON.parse(text)
  } catch {
    throw new Error('The model did not return valid JSON.')
  }
  if (typeof data !== 'object' || data === null) {
    throw new Error('The model did not return a JSON object.')
  }
  const o = data as Record<string, unknown>
  const strings = ['uniform_type', 'logo_text', 'logo_position', 'vehicle_type', 'vehicle_marking', 'notes']
  for (const key of strings) {
    if (typeof o[key] !== 'string') throw new Error(`Field "${key}" is missing or not a string.`)
  }
  for (const key of ['uniform_colors', 'equipment']) {
    if (!isStringArray(o[key])) throw new Error(`Field "${key}" is missing or not a list of strings.`)
  }
  return o as unknown as ReferenceObservation
}

/**
 * Extracts professional properties from a reference image with Firebase AI Logic hybrid inference.
 * Must be called from a user gesture: Chrome requires one to start the on-device model.
 */
export async function extractReference(
  file: File,
  mode: ExtractionMode,
  onDownloadProgress?: (progress: number) => void,
): Promise<ExtractionResult> {
  if (file.type !== 'image/png' && file.type !== 'image/jpeg') {
    throw new Error('On-device inference accepts PNG and JPEG images only.')
  }

  const { ai, cloudModel } = await getAiLogic();
  const model = getGenerativeModel(ai, {
    mode: MODES[mode],
    onDeviceParams: {
      createOptions: {
        expectedInputs: [{ type: 'image' }, { type: 'text', languages: ['en'] }],
        expectedOutputs: [{ type: 'text', languages: ['en'] }],
      },
      promptOptions: { responseConstraint: referenceSchema },
    },
    inCloudParams: {
      model: cloudModel,
      generationConfig: {
        responseMimeType: 'application/json',
        responseJsonSchema: referenceSchema,
      },
    },
  })

  if (mode !== 'only_in_cloud') {
    await model.initializeDeviceModel(onDownloadProgress)
  }

  const started = performance.now()
  const result = await model.generateContent([
    PROMPT,
    { type: 'inlineData', inlineData: { data: await toBase64(file), mimeType: file.type } },
  ])
  const durationMs = Math.round(performance.now() - started)

  return {
    observation: parseObservation(result.response.text()),
    inferenceSource: result.response.inferenceSource,
    durationMs,
  }
}
