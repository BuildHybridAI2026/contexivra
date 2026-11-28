import { doc, getDoc, runTransaction, type Firestore } from 'firebase/firestore';
import type { Layer, ProfileVersion } from './profile';

export interface PublishRequest {
  organizationId: string;
  profileId: string;
  layers: Layer[];
  effectiveFrom: string;
  expiresAt: string;
  publishedBy: string;
  provenance: ProfileVersion['provenance'];
}

function publishedRef(db: Firestore, organizationId: string, profileId: string) {
  return doc(db, 'publishedProfiles', `${organizationId}_${profileId}`);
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

/**
 * Publishes a new version atomically: the immutable version document and the public
 * projection are written together, or not at all.
 */
export async function publishVersion(
  db: Firestore,
  request: PublishRequest,
): Promise<ProfileVersion> {
  const published = publishedRef(db, request.organizationId, request.profileId);

  return runTransaction(db, async (transaction) => {
    const current = await transaction.get(published);
    const next = ((current.data() as ProfileVersion | undefined)?.version ?? 0) + 1;

    const version: ProfileVersion = {
      fixture: true,
      organization_id: request.organizationId,
      profile_id: request.profileId,
      version: next,
      status: 'published',
      effective_from: request.effectiveFrom,
      expires_at: request.expiresAt,
      published_at: new Date().toISOString(),
      published_by: request.publishedBy,
      provenance: request.provenance,
      layers: request.layers,
    };

    const history = doc(
      db,
      'organizations',
      request.organizationId,
      'profiles',
      request.profileId,
      'versions',
      String(next),
    );
    transaction.set(history, version);
    transaction.set(published, version);
    return version;
  });
}
