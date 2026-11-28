import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  runTransaction,
  type Firestore,
} from 'firebase/firestore';
import { MAX_VERSIONS, type Layer, type ProfileVersion } from './profile';

export interface PublishRequest {
  organizationId: string;
  profileId: string;
  layers: Layer[];
  effectiveFrom: string;
  expiresAt: string;
  publishedBy: string;
  provenance: ProfileVersion['provenance'];
  referencePhotos: number;
}

/** Bookkeeping of a profile: the last version number used and the version applied. */
interface ProfileHead {
  latest_version: number;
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
export async function publishVersion(
  db: Firestore,
  request: PublishRequest,
): Promise<ProfileVersion> {
  const { organizationId, profileId } = request;
  const published = publishedRef(db, organizationId, profileId);
  const head = headRef(db, organizationId, profileId);

  const version = await runTransaction(db, async (transaction) => {
    const [currentHead, currentPublished] = [
      (await transaction.get(head)).data() as ProfileHead | undefined,
      (await transaction.get(published)).data() as ProfileVersion | undefined,
    ];
    const next = Math.max(currentHead?.latest_version ?? 0, currentPublished?.version ?? 0) + 1;

    const created: ProfileVersion = {
      fixture: true,
      organization_id: organizationId,
      profile_id: profileId,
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
    transaction.set(head, { latest_version: next, applied_version: next } satisfies ProfileHead);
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
    const currentHead = (await transaction.get(head)).data() as ProfileHead | undefined;
    const version = stored.data() as ProfileVersion;
    transaction.set(publishedRef(db, organizationId, profileId), version);
    transaction.set(head, {
      latest_version: Math.max(currentHead?.latest_version ?? 0, versionNumber),
      applied_version: versionNumber,
    } satisfies ProfileHead);
    return version;
  });
}
