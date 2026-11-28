import { useState } from 'react'
import { extractReference, type ExtractionMode, type ExtractionResult } from './extraction'
import { missingConfig } from './firebase'
import './App.css'

const MODE_LABELS: Record<ExtractionMode, { title: string; detail: string }> = {
  only_on_device: {
    title: 'On this computer only',
    detail: 'The image never leaves this browser.',
  },
  prefer_on_device: {
    title: 'On this computer, cloud if unavailable',
    detail: 'Falls back to the cloud model when the local model cannot run.',
  },
  only_in_cloud: {
    title: 'Cloud only',
    detail: 'The image is sent to the cloud model.',
  },
}

const SOURCE_LABELS: Record<string, string> = {
  on_device: 'On-device (Gemini Nano in Chrome)',
  in_cloud: 'Cloud model',
}

const FIELD_LABELS: [keyof ExtractionResult['observation'], string][] = [
  ['uniform_type', 'Uniform type'],
  ['uniform_colors', 'Uniform colors'],
  ['logo_text', 'Logo text'],
  ['logo_position', 'Logo position'],
  ['vehicle_type', 'Vehicle type'],
  ['vehicle_marking', 'Vehicle marking'],
  ['equipment', 'Equipment'],
  ['notes', 'Reading limits'],
]

function display(value: string | string[]): string {
  if (Array.isArray(value)) return value.length > 0 ? value.join(', ') : 'none'
  return value === '' ? 'none' : value.replaceAll('_', ' ')
}

function App() {
  const [file, setFile] = useState<File | null>(null)
  const [previewUrl, setPreviewUrl] = useState<string | null>(null)
  const [mode, setMode] = useState<ExtractionMode>('only_on_device')
  const [busy, setBusy] = useState(false)
  const [download, setDownload] = useState<number | null>(null)
  const [result, setResult] = useState<ExtractionResult | null>(null)
  const [error, setError] = useState<string | null>(null)

  function handleFile(next: File | null) {
    if (previewUrl) URL.revokeObjectURL(previewUrl)
    setFile(next)
    setPreviewUrl(next ? URL.createObjectURL(next) : null)
    setResult(null)
    setError(null)
  }

  async function handleExtract() {
    if (!file) return
    setBusy(true)
    setError(null)
    setResult(null)
    setDownload(null)
    try {
      setResult(await extractReference(file, mode, setDownload))
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : String(cause))
    } finally {
      setBusy(false)
      setDownload(null)
    }
  }

  return (
    <main className="page">
      <header className="header">
        <p className="brand">Contexivra</p>
        <h1>Organization console</h1>
        <p className="lead">
          Read the professional properties of a reference image: uniform, logo, vehicle, equipment.
          Review them before publishing a profile version.
        </p>
      </header>

      {missingConfig.length > 0 && (
        <p className="notice" role="alert">
          Firebase is not configured. Copy <code>.env.example</code> to <code>.env.local</code> and set{' '}
          {missingConfig.join(', ')}.
        </p>
      )}

      <section className="panel">
        <h2>1. Reference image</h2>
        <label className="file">
          <span>Choose a PNG or JPEG image</span>
          <input
            type="file"
            accept="image/png,image/jpeg"
            onChange={(event) => handleFile(event.target.files?.[0] ?? null)}
          />
        </label>
        {previewUrl && <img className="preview" src={previewUrl} alt="Selected reference" />}
        <p className="hint">Use fictional references only. Do not upload photos of real people.</p>
      </section>

      <section className="panel">
        <h2>2. Where the analysis runs</h2>
        <div className="modes">
          {(Object.keys(MODE_LABELS) as ExtractionMode[]).map((key) => (
            <label key={key} className={mode === key ? 'mode selected' : 'mode'}>
              <input
                type="radio"
                name="mode"
                value={key}
                checked={mode === key}
                onChange={() => setMode(key)}
              />
              <span>
                <strong>{MODE_LABELS[key].title}</strong>
                <small>{MODE_LABELS[key].detail}</small>
              </span>
            </label>
          ))}
        </div>
        <button type="button" className="primary" disabled={!file || busy || missingConfig.length > 0} onClick={handleExtract}>
          {busy ? 'Analyzing…' : 'Extract properties'}
        </button>
        {download !== null && download < 1 && (
          <p className="hint">Downloading the local model: {Math.round(download * 100)} %</p>
        )}
      </section>

      {error && (
        <p className="notice" role="alert">
          Analysis unavailable: {error}
        </p>
      )}

      {result && (
        <section className="panel">
          <h2>3. Extracted properties</h2>
          <p className="source">
            <span className={`badge ${result.inferenceSource ?? 'unknown'}`}>
              {result.inferenceSource ? SOURCE_LABELS[result.inferenceSource] : 'Source not reported by the SDK'}
            </span>
            <span>{(result.durationMs / 1000).toFixed(1)} s</span>
          </p>
          <dl className="fields">
            {FIELD_LABELS.map(([key, label]) => (
              <div key={key}>
                <dt>{label}</dt>
                <dd>{display(result.observation[key])}</dd>
              </div>
            ))}
          </dl>
          <p className="hint">Extracted by a model. Check every value before publishing.</p>
        </section>
      )}
    </main>
  )
}

export default App
