import { Component, computed, signal } from '@angular/core';
import { onAuthStateChanged, signInWithEmailAndPassword, signOut, type User } from 'firebase/auth';
import { extractReference, type ExtractionMode, type ExtractionResult } from './extraction';
import { getServices, type Services } from './firebase';
import {
  buildLayers,
  draftFromObservation,
  EMPTY_DRAFT,
  isoDate,
  parseList,
  publicationIssues,
  type ProfileVersion,
  type ReferenceDraft,
} from './profile';
import { loadPublished, publishVersion } from './profile-store';

interface ModeOption {
  value: ExtractionMode;
  title: string;
  detail: string;
}

type TextField =
  'uniform_type' | 'logo_text' | 'logo_position' | 'vehicle_type' | 'vehicle_marking';
type ListField = 'uniform_colors' | 'equipment';

/** The MVP manages one fictional organization and one role. */
const ORGANIZATION_ID = 'demo-parcel';
const PROFILE_ID = 'delivery';

function messageOf(cause: unknown): string {
  return cause instanceof Error ? cause.message : String(cause);
}

@Component({
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  protected readonly organizationId = ORGANIZATION_ID;
  protected readonly profileId = PROFILE_ID;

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

  protected readonly uniformTypes = [
    'polo',
    'shirt',
    't-shirt',
    'jacket',
    'vest',
    'coverall',
    'other',
  ];
  protected readonly logoPositions = [
    'left_chest',
    'right_chest',
    'center_chest',
    'back',
    'sleeve',
    'cap',
    'other',
  ];
  protected readonly vehicleTypes = ['van', 'car', 'truck', 'motorcycle', 'bicycle', 'other'];

  // Platform
  private services: Services | null = null;
  protected readonly platformError = signal<string | null>(null);
  protected readonly usingEmulators = signal(false);
  protected readonly user = signal<User | null>(null);
  protected readonly published = signal<ProfileVersion | null>(null);

  // Sign-in
  protected readonly email = signal('');
  protected readonly password = signal('');
  protected readonly signingIn = signal(false);
  protected readonly signInError = signal<string | null>(null);

  // Extraction
  protected readonly file = signal<File | null>(null);
  protected readonly previewUrl = signal<string | null>(null);
  protected readonly mode = signal<ExtractionMode>('only_on_device');
  protected readonly busy = signal(false);
  protected readonly download = signal<number | null>(null);
  protected readonly result = signal<ExtractionResult | null>(null);
  protected readonly error = signal<string | null>(null);

  // Review and publication
  protected readonly draft = signal<ReferenceDraft | null>(null);
  protected readonly provenance = signal<ProfileVersion['provenance']>('manual');
  protected readonly disabledLayers = signal<ReadonlySet<string>>(new Set());
  protected readonly effectiveFrom = signal(isoDate(new Date()));
  protected readonly expiresAt = signal(isoDate(new Date(), 30));
  protected readonly publishing = signal(false);
  protected readonly publishError = signal<string | null>(null);
  protected readonly justPublished = signal<number | null>(null);

  protected readonly layers = computed(() => {
    const draft = this.draft();
    return draft ? buildLayers(draft, this.disabledLayers()) : [];
  });

  protected readonly issues = computed(() => {
    const draft = this.draft();
    return draft ? publicationIssues(draft, this.effectiveFrom(), this.expiresAt()) : [];
  });

  constructor() {
    void this.start();
  }

  private async start(): Promise<void> {
    try {
      const services = await getServices();
      this.services = services;
      this.usingEmulators.set(services.usingEmulators);
      onAuthStateChanged(services.auth, (user) => this.user.set(user));
      await this.refreshPublished();
    } catch (cause) {
      this.platformError.set(messageOf(cause));
    }
  }

  private async refreshPublished(): Promise<void> {
    if (!this.services) return;
    this.published.set(await loadPublished(this.services.db, ORGANIZATION_ID, PROFILE_ID));
  }

  protected async signIn(event: Event): Promise<void> {
    event.preventDefault();
    if (!this.services) return;
    this.signingIn.set(true);
    this.signInError.set(null);
    try {
      await signInWithEmailAndPassword(this.services.auth, this.email().trim(), this.password());
      this.password.set('');
    } catch (cause) {
      this.signInError.set(messageOf(cause));
    } finally {
      this.signingIn.set(false);
    }
  }

  protected async signOutUser(): Promise<void> {
    if (this.services) await signOut(this.services.auth);
  }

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
      const extraction = await extractReference(file, this.mode(), (progress) =>
        this.download.set(progress),
      );
      this.result.set(extraction);
      this.draft.set(draftFromObservation(extraction.observation));
      this.provenance.set(extraction.inferenceSource ?? 'manual');
      this.justPublished.set(null);
    } catch (cause) {
      this.error.set(messageOf(cause));
    } finally {
      this.busy.set(false);
      this.download.set(null);
    }
  }

  /** Lets the administrator type the reference by hand when no analysis is available. */
  protected startManually(): void {
    this.draft.set({ ...EMPTY_DRAFT });
    this.provenance.set('manual');
    this.result.set(null);
    this.justPublished.set(null);
  }

  protected setText(field: TextField, event: Event): void {
    const value = (event.target as HTMLInputElement | HTMLSelectElement).value.trim();
    this.updateDraft({ [field]: value });
  }

  protected setList(field: ListField, event: Event): void {
    this.updateDraft({ [field]: parseList((event.target as HTMLInputElement).value) });
  }

  protected setAllowUnmarked(event: Event): void {
    this.updateDraft({ allow_unmarked_vehicle: (event.target as HTMLInputElement).checked });
  }

  private updateDraft(change: Partial<ReferenceDraft>): void {
    const draft = this.draft();
    if (draft) this.draft.set({ ...draft, ...change });
    this.justPublished.set(null);
  }

  protected toggleLayer(id: string, event: Event): void {
    const disabled = new Set(this.disabledLayers());
    if ((event.target as HTMLInputElement).checked) disabled.delete(id);
    else disabled.add(id);
    this.disabledLayers.set(disabled);
    this.justPublished.set(null);
  }

  protected setDate(target: 'effectiveFrom' | 'expiresAt', event: Event): void {
    this[target].set((event.target as HTMLInputElement).value);
  }

  protected async publish(): Promise<void> {
    const user = this.user();
    if (!this.services || !user || !this.draft() || this.issues().length > 0) return;
    this.publishing.set(true);
    this.publishError.set(null);
    try {
      const version = await publishVersion(this.services.db, {
        organizationId: ORGANIZATION_ID,
        profileId: PROFILE_ID,
        layers: this.layers(),
        effectiveFrom: this.effectiveFrom(),
        expiresAt: this.expiresAt(),
        publishedBy: user.uid,
        provenance: this.provenance(),
      });
      this.published.set(version);
      this.justPublished.set(version.version);
    } catch (cause) {
      this.publishError.set(messageOf(cause));
    } finally {
      this.publishing.set(false);
    }
  }

  protected sourceLabel(source: string | undefined): string {
    if (source === 'on_device') return 'On-device (Gemini Nano in Chrome)';
    if (source === 'in_cloud') return 'Cloud model';
    if (source === 'manual') return 'Typed by hand';
    return 'Source not reported by the SDK';
  }

  protected label(value: string): string {
    return value.replaceAll('_', ' ');
  }

  protected enabledCount(version: ProfileVersion): number {
    return version.layers.filter((layer) => layer.enabled).length;
  }

  protected seconds(durationMs: number): string {
    return (durationMs / 1000).toFixed(1);
  }

  protected percent(progress: number): number {
    return Math.round(progress * 100);
  }
}
