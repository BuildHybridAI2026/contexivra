import { Component, signal } from '@angular/core';
import {
  extractReference,
  type ExtractionMode,
  type ExtractionResult,
  type ReferenceObservation,
} from './extraction';

interface ModeOption {
  value: ExtractionMode;
  title: string;
  detail: string;
}

interface FieldRow {
  key: keyof ReferenceObservation;
  label: string;
}

@Component({
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  protected readonly modes: ModeOption[] = [
    {
      value: 'only_on_device',
      title: 'On this computer only',
      detail: 'The image never leaves this browser.',
    },
    {
      value: 'prefer_on_device',
      title: 'On this computer, cloud if unavailable',
      detail: 'Falls back to the cloud model when the local model cannot run.',
    },
    {
      value: 'only_in_cloud',
      title: 'Cloud only',
      detail: 'The image is sent to the cloud model.',
    },
  ];

  protected readonly fields: FieldRow[] = [
    { key: 'uniform_type', label: 'Uniform type' },
    { key: 'uniform_colors', label: 'Uniform colors' },
    { key: 'logo_text', label: 'Logo text' },
    { key: 'logo_position', label: 'Logo position' },
    { key: 'vehicle_type', label: 'Vehicle type' },
    { key: 'vehicle_marking', label: 'Vehicle marking' },
    { key: 'equipment', label: 'Equipment' },
    { key: 'notes', label: 'Reading limits' },
  ];

  protected readonly file = signal<File | null>(null);
  protected readonly previewUrl = signal<string | null>(null);
  protected readonly mode = signal<ExtractionMode>('only_on_device');
  protected readonly busy = signal(false);
  protected readonly download = signal<number | null>(null);
  protected readonly result = signal<ExtractionResult | null>(null);
  protected readonly error = signal<string | null>(null);

  protected selectFile(event: Event): void {
    const next = (event.target as HTMLInputElement).files?.[0] ?? null;
    const previous = this.previewUrl();
    if (previous) URL.revokeObjectURL(previous);
    this.file.set(next);
    this.previewUrl.set(next ? URL.createObjectURL(next) : null);
    this.result.set(null);
    this.error.set(null);
  }

  /** Called from the button click: Chrome needs a user gesture to start the on-device model. */
  protected async extract(): Promise<void> {
    const file = this.file();
    if (!file) return;
    this.busy.set(true);
    this.error.set(null);
    this.result.set(null);
    this.download.set(null);
    try {
      this.result.set(await extractReference(file, this.mode(), (progress) => this.download.set(progress)));
    } catch (cause) {
      this.error.set(cause instanceof Error ? cause.message : String(cause));
    } finally {
      this.busy.set(false);
      this.download.set(null);
    }
  }

  protected sourceLabel(source: ExtractionResult['inferenceSource']): string {
    if (source === 'on_device') return 'On-device (Gemini Nano in Chrome)';
    if (source === 'in_cloud') return 'Cloud model';
    return 'Source not reported by the SDK';
  }

  protected display(value: string | string[]): string {
    if (Array.isArray(value)) return value.length > 0 ? value.join(', ') : 'none';
    return value === '' ? 'none' : value.replaceAll('_', ' ');
  }

  protected seconds(durationMs: number): string {
    return (durationMs / 1000).toFixed(1);
  }

  protected percent(progress: number): number {
    return Math.round(progress * 100);
  }
}
