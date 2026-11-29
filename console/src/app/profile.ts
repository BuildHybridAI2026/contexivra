import { KNOWN_ACTIONS, type ReferenceObservation } from './extraction';

export { KNOWN_ACTIONS };

export type Severity = 'indicative' | 'critical';
export type SignalType = 'visual' | 'registry' | 'text';

/** One configurable check of a profile. Data only: no script. */
export interface Layer {
  id: string;
  label: string;
  signal_type: SignalType;
  observation_fields: string[];
  severity: Severity;
  enabled: boolean;
  missing_policy: 'UNKNOWN';
  reference: Record<string, unknown>;
}

/** The values an administrator reviews before publishing. */
export interface ReferenceDraft {
  uniform_type: string;
  uniform_colors: string[];
  logo_text: string;
  logo_position: string;
  vehicle_type: string;
  vehicle_marking: string;
  /** Allows an unmarked vehicle when the subcontractor is confirmed. */
  allow_unmarked_vehicle: boolean;
  equipment: string[];
  /** Visible actions that are part of the job. */
  expected_actions: string[];
  /** Visible actions the organization states its staff never do. Critical. */
  prohibited_actions: string[];
}

/** How many versions of a profile are kept. Older ones are removed. */
export const MAX_VERSIONS = 5;

/** An immutable, dated publication of a profile. */
export interface ProfileVersion {
  fixture: boolean;
  organization_id: string;
  profile_id: string;
  /** Display names, shown to the citizen. */
  organization_name?: string;
  profile_name?: string;
  version: number;
  status: 'published';
  effective_from: string;
  expires_at: string;
  published_at: string;
  published_by: string;
  /** How the reference values were obtained before human review. */
  provenance: 'on_device' | 'in_cloud' | 'manual';
  /** Number of reference photos the values were merged from. */
  reference_photos?: number;
  layers: Layer[];
}

const NOT_VISIBLE = 'not_visible';

export const EMPTY_DRAFT: ReferenceDraft = {
  uniform_type: '',
  uniform_colors: [],
  logo_text: '',
  logo_position: '',
  vehicle_type: '',
  vehicle_marking: '',
  allow_unmarked_vehicle: false,
  equipment: [],
  expected_actions: ['carrying_parcel', 'handing_over_parcel', 'presenting_scanner'],
  prohibited_actions: ['presenting_payment_terminal', 'holding_cash', 'entering_property'],
};

function visible(value: string): string {
  return value === NOT_VISIBLE ? '' : value.trim();
}

/** Turns a model observation into an editable draft. "Not visible" becomes an empty value. */
export function draftFromObservation(observation: ReferenceObservation): ReferenceDraft {
  return {
    uniform_type: visible(observation.uniform_type),
    uniform_colors: cleanList(observation.uniform_colors),
    logo_text: visible(observation.logo_text),
    logo_position: visible(observation.logo_position),
    vehicle_type: visible(observation.vehicle_type),
    vehicle_marking: visible(observation.vehicle_marking),
    allow_unmarked_vehicle: false,
    equipment: cleanList(observation.equipment),
    ...proposeActions(observation.actions ?? []),
  };
}

/**
 * Actions seen in reference photos are proposed as expected. Prohibited actions cannot be
 * shown by reference photos: they default to the usual ones, minus those seen.
 */
function proposeActions(seen: string[]): Pick<ReferenceDraft, 'expected_actions' | 'prohibited_actions'> {
  const expected = seen.length > 0 ? cleanList(seen) : [...EMPTY_DRAFT.expected_actions];
  return {
    expected_actions: expected,
    prohibited_actions: EMPTY_DRAFT.prohibited_actions.filter((action) => !expected.includes(action)),
  };
}

/** Trims, lowercases, and removes empty, "not visible", and duplicate entries. */
export function cleanList(values: string[]): string[] {
  const cleaned = values
    .map((value) => value.trim().toLowerCase())
    .filter((value) => value !== '' && value !== NOT_VISIBLE);
  return [...new Set(cleaned)];
}

/** Parses a comma-separated field typed by the administrator. */
export function parseList(text: string): string[] {
  return cleanList(text.split(','));
}

export const LAYER_IDS = [
  'uniform',
  'placement',
  'garment',
  'vehicle',
  'equipment',
  'badge',
  'protocol',
  'context',
] as const;
export type LayerId = (typeof LAYER_IDS)[number];

/** Builds the eight layers of the delivery profile from the reviewed draft. */
export function buildLayers(draft: ReferenceDraft, disabled: ReadonlySet<string>): Layer[] {
  const vehicles: Record<string, string>[] = [];
  if (draft.vehicle_type) {
    vehicles.push({ type: draft.vehicle_type, marking: draft.vehicle_marking || 'unmarked' });
    if (
      draft.allow_unmarked_vehicle &&
      draft.vehicle_marking &&
      draft.vehicle_marking !== 'unmarked'
    ) {
      vehicles.push({
        type: draft.vehicle_type,
        marking: 'unmarked',
        condition: 'confirmed_subcontractor',
      });
    }
  }

  const layer = (
    id: LayerId,
    label: string,
    signal_type: SignalType,
    observation_fields: string[],
    severity: Severity,
    reference: Record<string, unknown>,
  ): Layer => ({
    id,
    label,
    signal_type,
    observation_fields,
    severity,
    enabled: !disabled.has(id),
    missing_policy: 'UNKNOWN',
    reference,
  });

  return [
    layer(
      'uniform',
      'Uniform',
      'visual',
      ['uniform_type', 'uniform_colors', 'logo'],
      'indicative',
      {
        allowed_uniforms: draft.uniform_type
          ? [{ type: draft.uniform_type, colors: draft.uniform_colors, logo: draft.logo_text }]
          : [],
      },
    ),
    layer('placement', 'Logo placement', 'visual', ['logo_position'], 'indicative', {
      logo_position: draft.logo_position ? [draft.logo_position] : [],
    }),
    layer('garment', 'Garment cut', 'visual', ['garment_cut'], 'indicative', {
      garment_cut: draft.uniform_type ? [draft.uniform_type] : [],
    }),
    layer('vehicle', 'Vehicle', 'visual', ['vehicle_type', 'vehicle_marking'], 'indicative', {
      allowed_vehicles: vehicles,
    }),
    layer('equipment', 'Equipment', 'visual', ['equipment'], 'indicative', {
      allowed_equipment: draft.equipment,
    }),
    layer('badge', 'Badge', 'registry', ['badge_status'], 'indicative', {
      valid_status: ['valid'],
      optional: true,
    }),
    layer('protocol', 'Actions', 'visual', ['actions'], 'critical', {
      expected_actions: draft.expected_actions,
      prohibited_actions: draft.prohibited_actions,
    }),
    layer('context', 'Context', 'text', ['service_type'], 'indicative', {
      service_type: ['parcel_delivery'],
    }),
  ];
}

/** Reasons that prevent publishing. Empty when the draft can be published. */
export function publicationIssues(
  draft: ReferenceDraft,
  effectiveFrom: string,
  expiresAt: string,
): string[] {
  const issues: string[] = [];
  if (!draft.uniform_type) issues.push('The uniform type is empty.');
  if (draft.uniform_colors.length === 0) issues.push('At least one uniform color is required.');
  if (!effectiveFrom || !expiresAt) issues.push('Both validity dates are required.');
  else if (expiresAt <= effectiveFrom)
    issues.push('The expiry date must be after the effective date.');
  return issues;
}

/** ISO date (YYYY-MM-DD) of a day, shifted by a number of days. */
export function isoDate(from: Date, plusDays = 0): string {
  const date = new Date(from.getTime() + plusDays * 86_400_000);
  return date.toISOString().slice(0, 10);
}

/**
 * Merges the readings of several reference photos by vote, so that a version never rests
 * on one photo. Single values: the most frequent visible value. Lists: items reported by
 * at least 40 % of the photos (never less than one).
 */
export function mergeObservations(readings: ReferenceObservation[]): ReferenceObservation {
  if (readings.length === 0) throw new Error('At least one reading is needed.');
  const threshold = Math.max(1, Math.ceil(readings.length * 0.4));

  const vote = (pick: (reading: ReferenceObservation) => string): string => {
    const counts = new Map<string, { value: string; count: number }>();
    for (const reading of readings) {
      const value = pick(reading).trim();
      if (!value || value === NOT_VISIBLE) continue;
      const key = value.toLowerCase();
      const entry = counts.get(key) ?? { value, count: 0 };
      entry.count += 1;
      counts.set(key, entry);
    }
    let best: { value: string; count: number } | undefined;
    for (const entry of counts.values()) if (!best || entry.count > best.count) best = entry;
    return best?.value ?? NOT_VISIBLE;
  };

  const frequent = (pick: (reading: ReferenceObservation) => string[]): string[] => {
    const counts = new Map<string, number>();
    for (const reading of readings) {
      for (const item of cleanList(pick(reading))) counts.set(item, (counts.get(item) ?? 0) + 1);
    }
    return [...counts].filter(([, count]) => count >= threshold).map(([item]) => item);
  };

  return {
    uniform_type: vote((r) => r.uniform_type),
    uniform_colors: frequent((r) => r.uniform_colors),
    logo_text: vote((r) => r.logo_text),
    logo_position: vote((r) => r.logo_position),
    vehicle_type: vote((r) => r.vehicle_type),
    vehicle_marking: vote((r) => r.vehicle_marking),
    equipment: frequent((r) => r.equipment),
    actions: frequent((r) => r.actions ?? []),
    notes: readings.map((r) => r.notes).find((note) => note.trim() !== '') ?? '',
  };
}

function strings(value: unknown): string[] {
  return Array.isArray(value) ? value.filter((item): item is string => typeof item === 'string') : [];
}

/** Rebuilds an editable draft from a stored version, to use that version as the base. */
export function draftFromLayers(layers: Layer[]): { draft: ReferenceDraft; disabled: Set<string> } {
  const reference = (id: string): Record<string, unknown> =>
    layers.find((layer) => layer.id === id)?.reference ?? {};

  const uniform = (reference('uniform')['allowed_uniforms'] as Record<string, unknown>[] | undefined)?.[0];
  const vehicles = (reference('vehicle')['allowed_vehicles'] as Record<string, string>[] | undefined) ?? [];
  const main = vehicles.find((vehicle) => !vehicle['condition']);
  const protocol = reference('protocol');

  return {
    draft: {
      uniform_type: typeof uniform?.['type'] === 'string' ? uniform['type'] : '',
      uniform_colors: strings(uniform?.['colors']),
      logo_text: typeof uniform?.['logo'] === 'string' ? uniform['logo'] : '',
      logo_position: strings(reference('placement')['logo_position'])[0] ?? '',
      vehicle_type: main?.['type'] ?? '',
      vehicle_marking: main?.['marking'] === 'unmarked' ? '' : (main?.['marking'] ?? ''),
      allow_unmarked_vehicle: vehicles.some((vehicle) => !!vehicle['condition']),
      equipment: strings(reference('equipment')['allowed_equipment']),
      expected_actions: strings(protocol['expected_actions']),
      prohibited_actions: strings(protocol['prohibited_actions']),
    },
    disabled: new Set(layers.filter((layer) => !layer.enabled).map((layer) => layer.id)),
  };
}

const spaced = (value: string): string => value.replaceAll('_', ' ');

/** What one photo shows, as short sentences for the administrator. */
export function describeObservation(o: ReferenceObservation): string[] {
  const lines: string[] = [];
  const seen = (value: string): boolean => value.trim() !== '' && value !== NOT_VISIBLE;
  if (seen(o.uniform_type)) {
    lines.push(`Garment: ${[cleanList(o.uniform_colors).join(' and '), o.uniform_type].filter(Boolean).join(' ')}`);
  }
  if (seen(o.logo_text)) {
    lines.push(`Logo: "${o.logo_text}"${seen(o.logo_position) ? ', ' + spaced(o.logo_position) : ''}`);
  }
  if (seen(o.vehicle_type)) {
    const marking = !seen(o.vehicle_marking) ? '' : o.vehicle_marking === 'unmarked' ? ', unmarked' : `, marked "${o.vehicle_marking}"`;
    lines.push(`Vehicle: ${o.vehicle_type}${marking}`);
  }
  if (cleanList(o.equipment).length > 0) lines.push(`Equipment: ${cleanList(o.equipment).join(', ')}`);
  if ((o.actions ?? []).length > 0) lines.push(`Actions: ${o.actions.map(spaced).join(', ')}`);
  if (o.notes.trim()) lines.push(`Note: ${o.notes.trim()}`);
  return lines.length > 0 ? lines : ['Nothing usable was read from this photo.'];
}

/** One line of the layers list: what will be published for that layer, in plain words. */
export interface LayerSummary {
  id: LayerId;
  name: string;
  /** Null when nothing is proposed for this layer yet. */
  text: string | null;
  critical: boolean;
  /** How many of the given readings agree with the proposed value. */
  support: number;
}

export function summarizeLayers(draft: ReferenceDraft, readings: ReferenceObservation[]): LayerSummary[] {
  const same = (a: string, b: string): boolean => a.trim().toLowerCase() === b.trim().toLowerCase();
  const count = (test: (reading: ReferenceObservation) => boolean): number => readings.filter(test).length;
  const vehicle = draft.vehicle_type
    ? (draft.vehicle_marking && draft.vehicle_marking !== 'unmarked'
        ? `${draft.vehicle_type} marked "${draft.vehicle_marking}"`
        : `unmarked ${draft.vehicle_type}`) +
      (draft.allow_unmarked_vehicle ? '; unmarked also allowed for a confirmed subcontractor' : '')
    : null;
  const actions = [
    draft.expected_actions.length ? `Expected: ${draft.expected_actions.map(spaced).join(', ')}` : '',
    draft.prohibited_actions.length ? `Prohibited: ${draft.prohibited_actions.map(spaced).join(', ')}` : '',
  ].filter(Boolean);

  return [
    {
      id: 'uniform',
      name: 'Uniform',
      text: draft.uniform_type
        ? [draft.uniform_colors.join(' and '), draft.uniform_type].filter(Boolean).join(' ') +
          (draft.logo_text ? `, logo "${draft.logo_text}"` : '')
        : null,
      critical: false,
      support: count((r) => same(r.uniform_type, draft.uniform_type)),
    },
    {
      id: 'placement',
      name: 'Logo placement',
      text: draft.logo_position ? `Logo on the ${spaced(draft.logo_position)} (wearer's side)` : null,
      critical: false,
      support: count((r) => same(r.logo_position, draft.logo_position)),
    },
    {
      id: 'vehicle',
      name: 'Vehicle',
      text: vehicle,
      critical: false,
      support: count((r) => same(r.vehicle_type, draft.vehicle_type)),
    },
    {
      id: 'equipment',
      name: 'Equipment',
      text: draft.equipment.length ? draft.equipment.join(', ') : null,
      critical: false,
      support: count((r) => cleanList(r.equipment).some((item) => draft.equipment.includes(item))),
    },
    {
      id: 'protocol',
      name: 'Actions',
      text: actions.length ? actions.join(' · ') : null,
      critical: true,
      support: count((r) => (r.actions ?? []).some((action) => draft.expected_actions.includes(action))),
    },
  ];
}

/** A URL-safe identifier made from a display name. */
export function slugify(name: string): string {
  return name
    .toLowerCase()
    .normalize('NFKD')
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 40);
}
