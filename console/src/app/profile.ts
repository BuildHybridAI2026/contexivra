import type { ReferenceObservation } from './extraction';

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
}

/** An immutable, dated publication of a profile. */
export interface ProfileVersion {
  fixture: boolean;
  organization_id: string;
  profile_id: string;
  version: number;
  status: 'published';
  effective_from: string;
  expires_at: string;
  published_at: string;
  published_by: string;
  /** How the reference values were obtained before human review. */
  provenance: 'on_device' | 'in_cloud' | 'manual';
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

/** Fixed layers of the delivery profile that do not come from a reference image. */
const PROTOCOL_REFERENCE = {
  expected_actions: ['carrying_parcel', 'handing_over_parcel', 'presenting_scanner'],
  prohibited_actions: ['presenting_payment_terminal', 'holding_cash', 'entering_property'],
};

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
    layer('protocol', 'Actions', 'visual', ['actions'], 'critical', PROTOCOL_REFERENCE),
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
