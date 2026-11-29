import { Component, computed, signal } from '@angular/core';
import { onAuthStateChanged, signInWithEmailAndPassword, signOut, type User } from 'firebase/auth';
import {
  diagnoseOnDevice,
  extractReference,
  type ExtractionMode,
  type ReferenceObservation,
} from './extraction';
import { getServices, type Services } from './firebase';
import {
  buildLayers,
  describeObservation,
  draftFromLayers,
  draftFromObservation,
  EMPTY_DRAFT,
  isoDate,
  KNOWN_ACTIONS,
  MAX_VERSIONS,
  mergeObservations,
  parseList,
  publicationIssues,
  summarizeLayers,
  type LayerSummary,
  type ProfileVersion,
  type ReferenceDraft,
} from './profile';
import {
  applyVersion,
  createProfile,
  listProfiles,
  listVersions,
  loadOrganizationName,
  loadPublished,
  publishVersion,
  renameOrganization,
  type ProfileHead,
} from './profile-store';

interface ModeOption {
  value: ExtractionMode;
  title: string;
  detail: string;
}

type PhotoStatus = 'pending' | 'reading' | 'done' | 'failed';
type Review = 'pending' | 'accepted' | 'rejected';
type View = 'references' | 'editor' | 'settings';

/** One reference photo, the state of its reading, and the administrator's decision on it. */
interface Photo {
  id: number;
  file: File;
  url: string;
  status: PhotoStatus;
  review: Review;
  observation?: ReferenceObservation;
  source?: string;
  durationMs?: number;
  error?: string;
}

type TextField =
  'uniform_type' | 'logo_text' | 'logo_position' | 'vehicle_type' | 'vehicle_marking';
type ListField = 'uniform_colors' | 'equipment';
type ActionRole = 'expected' | 'prohibited' | 'none';

/** The MVP manages one fictional organization. */
const ORGANIZATION_ID = 'demo-parcel';
const DEFAULT_ORGANIZATION_NAME = 'DEMO PARCEL';
const MODE_KEY = 'contexivra.mode';
const MODE_VALUES: ExtractionMode[] = ['only_on_device', 'prefer_on_device', 'only_in_cloud'];

function messageOf(cause: unknown): string {
  return cause instanceof Error ? cause.message : String(cause);
}

function storedMode(): ExtractionMode {
  const stored = globalThis.localStorage?.getItem(MODE_KEY) as ExtractionMode | null;
  return stored && MODE_VALUES.includes(stored) ? stored : 'only_on_device';
}

@Component({
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  protected readonly maxVersions = MAX_VERSIONS;
  protected readonly knownActions = KNOWN_ACTIONS;

  protected readonly modes: ModeOption[] = [
    {
      value: 'only_on_device',
      title: 'On-device only',
      detail: 'Photos never leave this browser. Fails if Chrome cannot run its built-in model.',
    },
    {
      value: 'prefer_on_device',
      title: 'Prefer on-device',
      detail: 'Uses the model built into Chrome, and the cloud model when it cannot run.',
    },
    {
      value: 'only_in_cloud',
      title: 'Cloud only',
      detail: 'Photos are always sent to the cloud model.',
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
  protected readonly view = signal<View>('references');
  protected readonly menuOpen = signal(false);

  // Sign-in
  protected readonly email = signal('');
  protected readonly password = signal('');
  protected readonly signingIn = signal(false);
  protected readonly signInError = signal<string | null>(null);

  // Organization and its references
  protected readonly organizationName = signal(DEFAULT_ORGANIZATION_NAME);
  protected readonly organizationDraft = signal(DEFAULT_ORGANIZATION_NAME);
  protected readonly organizationNote = signal<string | null>(null);
  protected readonly profiles = signal<ProfileHead[]>([]);
  protected readonly current = signal<ProfileHead | null>(null);
  protected readonly newName = signal('');
  protected readonly listError = signal<string | null>(null);

  // Settings
  protected readonly mode = signal<ExtractionMode>(storedMode());
  protected readonly diagnosis = signal<string | null>(null);
  protected readonly diagnosing = signal(false);

  // Reference photos
  private nextPhotoId = 1;
  protected readonly photos = signal<Photo[]>([]);
  protected readonly extracting = signal(false);
  protected readonly download = signal<number | null>(null);
  protected readonly extractionNote = signal<string | null>(null);
  /** Photo shown in the review window, if any. */
  protected readonly reviewId = signal<number | null>(null);

  // Draft
  protected readonly draft = signal<ReferenceDraft>({ ...EMPTY_DRAFT });
  protected readonly disabledLayers = signal<ReadonlySet<string>>(new Set());
  /** Layer whose correction form is open, if any. */
  protected readonly editing = signal<string | null>(null);
  /** Layers corrected by hand since the last proposal. */
  protected readonly corrected = signal<ReadonlySet<string>>(new Set());
  protected readonly baseVersion = signal<number | null>(null);
  protected readonly dirty = signal(false);
  protected readonly effectiveFrom = signal(isoDate(new Date()));
  protected readonly expiresAt = signal(isoDate(new Date(), 30));

  // Versions
  protected readonly published = signal<ProfileVersion | null>(null);
  protected readonly versions = signal<ProfileVersion[]>([]);
  protected readonly saving = signal(false);
  protected readonly saveError = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);

  /** While true, nothing else may be started: inference or a write is in progress. */
  protected readonly busy = computed(() => this.extracting() || this.saving());

  protected readonly accepted = computed(() =>
    this.photos().filter((photo) => photo.status === 'done' && photo.review === 'accepted'),
  );
  protected readonly readings = computed(() =>
    this.accepted().map((photo) => photo.observation as ReferenceObservation),
  );
  protected readonly summaries = computed(() => summarizeLayers(this.draft(), this.readings()));
  protected readonly layers = computed(() => buildLayers(this.draft(), this.disabledLayers()));
  protected readonly issues = computed(() =>
    publicationIssues(this.draft(), this.effectiveFrom(), this.expiresAt()),
  );
  protected readonly unread = computed(
    () => this.photos().filter((photo) => photo.status !== 'done').length,
  );
  protected readonly toReview = computed(
    () => this.photos().filter((photo) => photo.status === 'done' && photo.review === 'pending').length,
  );
  protected readonly reviewed = computed(
    () => this.photos().find((photo) => photo.id === this.reviewId()) ?? null,
  );
  protected readonly nextVersion = computed(
    () => Math.max(this.published()?.version ?? 0, ...this.versions().map((v) => v.version)) + 1,
  );

  constructor() {
    void this.start();
  }

  private async start(): Promise<void> {
    try {
      const services = await getServices();
      this.services = services;
      this.usingEmulators.set(services.usingEmulators);
      onAuthStateChanged(services.auth, (user) => {
        this.user.set(user);
        if (user) void this.loadOrganization();
      });
    } catch (cause) {
      this.platformError.set(messageOf(cause));
    }
  }

  protected go(view: View): void {
    if (this.busy()) return;
    this.view.set(view);
    this.menuOpen.set(false);
    if (view === 'references') void this.loadOrganization();
  }

  protected scrollTo(id: string): void {
    document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }

  // ----- Sign-in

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
    if (this.services && !this.busy()) await signOut(this.services.auth);
  }

  // ----- Organization and references

  private async loadOrganization(): Promise<void> {
    if (!this.services) return;
    this.listError.set(null);
    try {
      const { db } = this.services;
      const [name, profiles] = await Promise.all([
        loadOrganizationName(db, ORGANIZATION_ID),
        listProfiles(db, ORGANIZATION_ID),
      ]);
      this.organizationName.set(name ?? DEFAULT_ORGANIZATION_NAME);
      this.organizationDraft.set(name ?? DEFAULT_ORGANIZATION_NAME);
      this.profiles.set(profiles);
    } catch (cause) {
      this.listError.set(messageOf(cause));
    }
  }

  protected async saveOrganization(event: Event): Promise<void> {
    event.preventDefault();
    const name = this.organizationDraft().trim();
    if (!this.services || !name || this.busy()) return;
    this.saving.set(true);
    this.organizationNote.set(null);
    try {
      await renameOrganization(this.services.db, ORGANIZATION_ID, name);
      this.organizationName.set(name);
      this.organizationNote.set('Saved. The new name appears in the next published versions.');
    } catch (cause) {
      this.organizationNote.set(messageOf(cause));
    } finally {
      this.saving.set(false);
    }
  }

  protected async addReference(event: Event): Promise<void> {
    event.preventDefault();
    const name = this.newName().trim();
    if (!this.services || !name || this.busy()) return;
    this.saving.set(true);
    this.listError.set(null);
    try {
      const head = await createProfile(this.services.db, ORGANIZATION_ID, name);
      this.newName.set('');
      this.profiles.update((profiles) => [...profiles, head]);
      await this.openReference(head);
    } catch (cause) {
      this.listError.set(messageOf(cause));
    } finally {
      this.saving.set(false);
    }
  }

  /** Opens one reference in the editor, starting from its applied version if it has one. */
  protected async openReference(head: ProfileHead): Promise<void> {
    if (!this.services) return;
    for (const photo of this.photos()) URL.revokeObjectURL(photo.url);
    this.photos.set([]);
    this.current.set(head);
    this.draft.set({ ...EMPTY_DRAFT });
    this.disabledLayers.set(new Set());
    this.corrected.set(new Set());
    this.editing.set(null);
    this.baseVersion.set(null);
    this.published.set(null);
    this.versions.set([]);
    this.dirty.set(false);
    this.notice.set(null);
    this.saveError.set(null);
    this.extractionNote.set(null);
    this.view.set('editor');
    this.menuOpen.set(false);
    await this.refresh(true);
  }

  /** Reloads the applied version and the history. Optionally starts the draft from it. */
  private async refresh(loadDraft: boolean): Promise<void> {
    const head = this.current();
    if (!this.services || !head) return;
    try {
      const { db } = this.services;
      const [published, versions] = await Promise.all([
        loadPublished(db, ORGANIZATION_ID, head.id),
        listVersions(db, ORGANIZATION_ID, head.id),
      ]);
      this.published.set(published);
      this.versions.set(versions);
      this.profiles.set(await listProfiles(db, ORGANIZATION_ID));
      if (loadDraft && published && !this.dirty()) this.useAsBase(published);
    } catch (cause) {
      this.saveError.set(messageOf(cause));
    }
  }

  private useAsBase(version: ProfileVersion): void {
    const { draft, disabled } = draftFromLayers(version.layers);
    this.draft.set(draft);
    this.disabledLayers.set(disabled);
    this.corrected.set(new Set());
    this.baseVersion.set(version.version);
    this.dirty.set(false);
  }

  // ----- Settings

  protected setMode(mode: ExtractionMode): void {
    if (this.busy()) return;
    this.mode.set(mode);
    globalThis.localStorage?.setItem(MODE_KEY, mode);
  }

  protected async diagnose(): Promise<void> {
    this.diagnosing.set(true);
    try {
      this.diagnosis.set(await diagnoseOnDevice());
    } finally {
      this.diagnosing.set(false);
    }
  }

  // ----- Reference photos

  protected addPhotos(event: Event): void {
    const input = event.target as HTMLInputElement;
    const added = [...(input.files ?? [])]
      .filter((file) => file.type === 'image/png' || file.type === 'image/jpeg')
      .map<Photo>((file) => ({
        id: this.nextPhotoId++,
        file,
        url: URL.createObjectURL(file),
        status: 'pending',
        review: 'pending',
      }));
    this.photos.update((photos) => [...photos, ...added]);
    input.value = '';
  }

  protected removePhoto(photo: Photo): void {
    if (this.busy()) return;
    URL.revokeObjectURL(photo.url);
    this.photos.update((photos) => photos.filter((item) => item.id !== photo.id));
    if (photo.review === 'accepted') this.proposeFromPhotos();
  }

  private patchPhoto(id: number, change: Partial<Photo>): void {
    this.photos.update((photos) =>
      photos.map((photo) => (photo.id === id ? { ...photo, ...change } : photo)),
    );
  }

  /**
   * Reads the photos one after the other, then opens the review window.
   * Called from a click: Chrome needs a user gesture to start the on-device model.
   */
  protected async extractAll(): Promise<void> {
    if (this.busy()) return;
    this.extracting.set(true);
    this.extractionNote.set(null);
    this.notice.set(null);
    try {
      for (const photo of this.photos().filter((item) => item.status !== 'done')) {
        this.patchPhoto(photo.id, { status: 'reading', error: undefined });
        try {
          const reading = await extractReference(photo.file, this.mode(), (progress) =>
            this.download.set(progress),
          );
          this.patchPhoto(photo.id, {
            status: 'done',
            review: 'pending',
            observation: reading.observation,
            source: reading.inferenceSource,
            durationMs: reading.durationMs,
          });
        } catch (cause) {
          this.patchPhoto(photo.id, { status: 'failed', error: messageOf(cause) });
        } finally {
          this.download.set(null);
        }
      }
    } finally {
      this.extracting.set(false);
    }
    this.openNextReview();
  }

  // ----- Review of what each photo brought

  protected openReview(photo: Photo): void {
    if (photo.status === 'done' && !this.busy()) this.reviewId.set(photo.id);
  }

  private openNextReview(): void {
    const next = this.photos().find((photo) => photo.status === 'done' && photo.review === 'pending');
    this.reviewId.set(next?.id ?? null);
  }

  protected closeReview(): void {
    this.reviewId.set(null);
  }

  protected decide(photo: Photo, review: Review): void {
    this.patchPhoto(photo.id, { review });
    this.proposeFromPhotos();
    this.openNextReview();
  }

  protected validateAll(): void {
    this.photos.update((photos) =>
      photos.map((photo) =>
        photo.status === 'done' && photo.review === 'pending' ? { ...photo, review: 'accepted' } : photo,
      ),
    );
    this.proposeFromPhotos();
    this.reviewId.set(null);
  }

  protected linesOf(photo: Photo): string[] {
    return photo.observation ? describeObservation(photo.observation) : [];
  }

  /** Rebuilds the proposed layers from the validated photos. Never from a rejected one. */
  private proposeFromPhotos(): void {
    const readings = this.readings();
    if (readings.length === 0) {
      this.extractionNote.set('No validated photo yet: the layers below were not changed.');
      return;
    }
    const proposed = draftFromObservation(mergeObservations(readings));
    const current = this.draft();
    const kept = this.corrected();
    // A layer corrected by hand keeps the administrator's values.
    this.draft.set({
      ...proposed,
      allow_unmarked_vehicle: current.allow_unmarked_vehicle,
      ...(kept.has('uniform') && {
        uniform_type: current.uniform_type,
        uniform_colors: current.uniform_colors,
        logo_text: current.logo_text,
      }),
      ...(kept.has('placement') && { logo_position: current.logo_position }),
      ...(kept.has('vehicle') && {
        vehicle_type: current.vehicle_type,
        vehicle_marking: current.vehicle_marking,
      }),
      ...(kept.has('equipment') && { equipment: current.equipment }),
      ...(kept.has('protocol') && {
        expected_actions: current.expected_actions,
        prohibited_actions: current.prohibited_actions,
      }),
    });
    this.dirty.set(true);
    this.extractionNote.set(
      `Layers proposed from ${readings.length} validated photo${readings.length > 1 ? 's' : ''}.`,
    );
  }

  // ----- Corrections and constraints

  protected toggleEditing(id: string): void {
    if (this.busy()) return;
    this.editing.set(this.editing() === id ? null : id);
  }

  private edit(layer: string, change: Partial<ReferenceDraft>): void {
    this.draft.update((draft) => ({ ...draft, ...change }));
    this.corrected.update((layers) => new Set(layers).add(layer));
    this.dirty.set(true);
    this.notice.set(null);
  }

  protected setText(layer: string, field: TextField, event: Event): void {
    const value = (event.target as HTMLInputElement | HTMLSelectElement).value.trim();
    this.edit(layer, { [field]: value });
  }

  protected setList(layer: string, field: ListField, event: Event): void {
    this.edit(layer, { [field]: parseList((event.target as HTMLInputElement).value) });
  }

  protected setAllowUnmarked(event: Event): void {
    this.edit('vehicle', { allow_unmarked_vehicle: (event.target as HTMLInputElement).checked });
  }

  protected actionRole(action: string): ActionRole {
    const draft = this.draft();
    if (draft.prohibited_actions.includes(action)) return 'prohibited';
    return draft.expected_actions.includes(action) ? 'expected' : 'none';
  }

  protected setActionRole(action: string, event: Event): void {
    const role = (event.target as HTMLSelectElement).value as ActionRole;
    const draft = this.draft();
    const without = (list: string[]) => list.filter((item) => item !== action);
    this.edit('protocol', {
      expected_actions:
        role === 'expected' ? [...without(draft.expected_actions), action] : without(draft.expected_actions),
      prohibited_actions:
        role === 'prohibited'
          ? [...without(draft.prohibited_actions), action]
          : without(draft.prohibited_actions),
    });
  }

  protected toggleLayer(id: string, event: Event): void {
    const disabled = new Set(this.disabledLayers());
    if ((event.target as HTMLInputElement).checked) disabled.delete(id);
    else disabled.add(id);
    this.disabledLayers.set(disabled);
    this.dirty.set(true);
    this.notice.set(null);
  }

  protected setDate(target: 'effectiveFrom' | 'expiresAt', event: Event): void {
    this[target].set((event.target as HTMLInputElement).value);
  }

  protected discard(): void {
    if (this.busy()) return;
    const published = this.published();
    this.editing.set(null);
    if (published) this.useAsBase(published);
    else {
      this.draft.set({ ...EMPTY_DRAFT });
      this.disabledLayers.set(new Set());
      this.corrected.set(new Set());
      this.dirty.set(false);
    }
  }

  // ----- Versions

  private provenance(): ProfileVersion['provenance'] {
    const sources = this.accepted().map((photo) => photo.source);
    if (sources.length === 0) return 'manual';
    return sources.every((source) => source === 'on_device') ? 'on_device' : 'in_cloud';
  }

  protected async publish(): Promise<void> {
    const user = this.user();
    const head = this.current();
    if (!this.services || !user || !head || this.busy() || this.issues().length > 0) return;
    this.saving.set(true);
    this.saveError.set(null);
    try {
      const version = await publishVersion(this.services.db, {
        organizationId: ORGANIZATION_ID,
        organizationName: this.organizationName(),
        profileId: head.id,
        profileName: head.name,
        layers: this.layers(),
        effectiveFrom: this.effectiveFrom(),
        expiresAt: this.expiresAt(),
        publishedBy: user.uid,
        provenance: this.provenance(),
        referencePhotos: this.accepted().length,
      });
      this.baseVersion.set(version.version);
      this.dirty.set(false);
      this.editing.set(null);
      this.notice.set(`Version ${version.version} is published and applied.`);
      await this.refresh(false);
    } catch (cause) {
      this.saveError.set(messageOf(cause));
    } finally {
      this.saving.set(false);
    }
  }

  /** Makes a stored version the applied one, and the base of the draft. */
  protected async apply(version: ProfileVersion): Promise<void> {
    const head = this.current();
    if (!this.services || !head || this.busy()) return;
    this.saving.set(true);
    this.saveError.set(null);
    try {
      const applied = await applyVersion(this.services.db, ORGANIZATION_ID, head.id, version.version);
      this.useAsBase(applied);
      this.notice.set(`Version ${applied.version} is applied. New edits start from it.`);
      await this.refresh(false);
    } catch (cause) {
      this.saveError.set(messageOf(cause));
    } finally {
      this.saving.set(false);
    }
  }

  // ----- Display helpers

  /** Where the proposed value of a layer comes from. */
  protected evidence(summary: LayerSummary): string {
    if (this.corrected().has(summary.id)) return 'Set by you';
    const total = this.readings().length;
    if (total > 0 && summary.text) return `Seen in ${summary.support} of ${total} photo${total > 1 ? 's' : ''}`;
    const base = this.baseVersion();
    if (summary.text && base) return `From version ${base}`;
    return summary.text ? 'Default' : 'Not proposed by the photos';
  }

  protected modeLabel(): string {
    return this.modes.find((option) => option.value === this.mode())?.title ?? '';
  }

  protected headStatus(head: ProfileHead): string {
    return head.applied_version > 0 ? `Version ${head.applied_version} applied` : 'Nothing published yet';
  }

  protected sourceLabel(source: string | undefined): string {
    if (source === 'on_device') return 'on-device';
    if (source === 'in_cloud') return 'cloud';
    if (source === 'manual') return 'manual';
    return 'source not reported';
  }

  protected statusLabel(photo: Photo): string {
    switch (photo.status) {
      case 'pending':
        return 'Waiting';
      case 'reading':
        return 'Reading…';
      case 'failed':
        return 'Failed';
      case 'done':
        return photo.review === 'accepted' ? 'Validated' : photo.review === 'rejected' ? 'Set aside' : 'To review';
    }
  }

  protected seconds(durationMs: number | undefined): string {
    return ((durationMs ?? 0) / 1000).toFixed(1);
  }

  protected layerEnabled(id: string): boolean {
    return !this.disabledLayers().has(id);
  }

  protected label(value: string): string {
    return value.replaceAll('_', ' ');
  }

  protected day(iso: string): string {
    return iso.slice(0, 10);
  }

  protected percent(progress: number): number {
    return Math.round(progress * 100);
  }
}
