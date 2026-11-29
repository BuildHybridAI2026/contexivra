import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  runTransaction,
  setDoc,
  updateDoc,
  type Firestore,
} from 'firebase/firestore';
import { MAX_VERSIONS, slugify, type Layer, type ProfileVersion } from './profile';

export interface PublishRequest {
  organizationId: string;
  organizationName: string;
  profileId: string;
  profileName: string;
  layers: Layer[];
  effectiveFrom: string;
  expiresAt: string;
  publishedBy: string;
  provenance: ProfileVersion['provenance'];
  referencePhotos: number;
}

/** One reference profile of an organization (a job role), with its bookkeeping. */
export interface ProfileHead {
  id: string;
  name: string;
  /** Last version number used. 0 when nothing was published. */
  latest_version: number;
  /** Version citizens' apps compare against. 0 when nothing is applied. */
  applied_version: number;
}

function publishedRef(db: Firestore, organizationId: string, profileId: string) {
  return doc(db, 'publishedProfiles', `${organizationId}_${profileId}`);
}

function headRef(db: Firestore, organizationId: string, profileId: string) {
  return doc(db, 'organizations', organizationId, 'profiles', profileId);
}

function versionsRef(db: Firestore, organizationId: string, profileId: string) {
  return collection(db, 'organizations', organizationId, 'profiles', profileId, 'versions');
}

function titleOf(id: string): string {
  const words = id.replaceAll('-', ' ');
  return words.charAt(0).toUpperCase() + words.slice(1);
}

/** The display name of the organization, or null if it has none yet. */
export async function loadOrganizationName(db: Firestore, organizationId: string): Promise<string | null> {
  const snapshot = await getDoc(doc(db, 'organizations', organizationId));
  const name = snapshot.data()?.['name'];
  return typeof name === 'string' && name.trim() ? name : null;
}

export async function renameOrganization(db: Firestore, organizationId: string, name: string): Promise<void> {
  await updateDoc(doc(db, 'organizations', organizationId), { name });
}

/** The reference profiles of the organization, by name. */
export async function listProfiles(db: Firestore, organizationId: string): Promise<ProfileHead[]> {
  const snapshot = await getDocs(collection(db, 'organizations', organizationId, 'profiles'));
  return snapshot.docs
    .map((entry) => {
      const data = entry.data();
      return {
        id: entry.id,
        name: typeof data['name'] === 'string' && data['name'] ? data['name'] : titleOf(entry.id),
        latest_version: Number(data['latest_version'] ?? 0),
        applied_version: Number(data['applied_version'] ?? 0),
      };
    })
    .sort((a, b) => a.name.localeCompare(b.name));
}

/** Creates an empty reference profile. Its identifier is derived from the name. */
export async function createProfile(db: Firestore, organizationId: string, name: string): Promise<ProfileHead> {
  const id = slugify(name);
  if (!id) throw new Error('The name must contain letters or digits.');
  const ref = headRef(db, organizationId, id);
  if ((await getDoc(ref)).exists()) throw new Error('A reference with this name already exists.');
  const head = { name: name.trim(), latest_version: 0, applied_version: 0 };
  await setDoc(ref, head);
  return { id, ...head };
}

/** The version currently read by the citizen app, or null if nothing is published. */
export async function loadPublished(
  db: Firestore,
  organizationId: string,
  profileId: string,
): Promise<ProfileVersion | null> {
  const snapshot = await getDoc(publishedRef(db, organizationId, profileId));
  return snapshot.exists() ? (snapshot.data() as ProfileVersion) : null;
}

/** The stored versions, newest first. Needs an administrator. */
export async function listVersions(
  db: Firestore,
  organizationId: string,
  profileId: string,
): Promise<ProfileVersion[]> {
  const snapshot = await getDocs(versionsRef(db, organizationId, profileId));
  return snapshot.docs
    .map((entry) => entry.data() as ProfileVersion)
    .sort((a, b) => b.version - a.version);
}

/**
 * Publishes a new version atomically and applies it: the version document, the public
 * projection, and the bookkeeping are written together, or not at all.
 * Then removes the versions beyond the last MAX_VERSIONS.
 */
export async function publishVersion(db: Firestore, request: PublishRequest): Promise<ProfileVersion> {
  const { organizationId, profileId } = request;
  const published = publishedRef(db, organizationId, profileId);
  const head = headRef(db, organizationId, profileId);

  const version = await runTransaction(db, async (transaction) => {
    const currentHead = (await transaction.get(head)).data();
    const currentPublished = (await transaction.get(published)).data() as ProfileVersion | undefined;
    const next =
      Math.max(Number(currentHead?.['latest_version'] ?? 0), currentPublished?.version ?? 0) + 1;

    const created: ProfileVersion = {
      fixture: true,
      organization_id: organizationId,
      profile_id: profileId,
      organization_name: request.organizationName,
      profile_name: request.profileName,
      version: next,
      status: 'published',
      effective_from: request.effectiveFrom,
      expires_at: request.expiresAt,
      published_at: new Date().toISOString(),
      published_by: request.publishedBy,
      provenance: request.provenance,
      reference_photos: request.referencePhotos,
      layers: request.layers,
    };

    transaction.set(doc(versionsRef(db, organizationId, profileId), String(next)), created);
    transaction.set(published, created);
    transaction.set(head, { name: request.profileName, latest_version: next, applied_version: next });
    return created;
  });

  const stored = await listVersions(db, organizationId, profileId);
  await Promise.all(
    stored
      .slice(MAX_VERSIONS)
      .map((old) => deleteDoc(doc(versionsRef(db, organizationId, profileId), String(old.version)))),
  );
  return version;
}

/** Makes a stored version the one citizens' apps compare against. */
export async function applyVersion(
  db: Firestore,
  organizationId: string,
  profileId: string,
  versionNumber: number,
): Promise<ProfileVersion> {
  const head = headRef(db, organizationId, profileId);
  return runTransaction(db, async (transaction) => {
    const stored = await transaction.get(
      doc(versionsRef(db, organizationId, profileId), String(versionNumber)),
    );
    if (!stored.exists()) throw new Error(`Version ${versionNumber} no longer exists.`);
    const currentHead = (await transaction.get(head)).data();
    const version = stored.data() as ProfileVersion;
    transaction.set(publishedRef(db, organizationId, profileId), version);
    transaction.set(
      head,
      {
        latest_version: Math.max(Number(currentHead?.['latest_version'] ?? 0), versionNumber),
        applied_version: versionNumber,
      },
      { merge: true },
    );
    return version;
  });
}
