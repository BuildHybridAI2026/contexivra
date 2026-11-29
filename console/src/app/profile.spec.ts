import {
  buildLayers,
  draftFromObservation,
  EMPTY_DRAFT,
  parseList,
  publicationIssues,
  type ReferenceDraft,
} from './profile';

const draft: ReferenceDraft = {
  uniform_type: 'polo',
  uniform_colors: ['yellow', 'red'],
  logo_text: 'DEMO PARCEL',
  logo_position: 'left_chest',
  vehicle_type: 'van',
  vehicle_marking: 'DEMO PARCEL',
  allow_unmarked_vehicle: true,
  equipment: ['parcel', 'scanner'],
  expected_actions: ['carrying_parcel'],
  prohibited_actions: ['presenting_payment_terminal'],
};

function layerOf(id: string, disabled: string[] = []) {
  const layer = buildLayers(draft, new Set(disabled)).find((item) => item.id === id);
  if (!layer) throw new Error(`Layer ${id} is missing`);
  return layer;
}

describe('draftFromObservation', () => {
  it('turns "not_visible" into empty values instead of publishing it', () => {
    const result = draftFromObservation({
      uniform_type: 'polo',
      uniform_colors: ['Yellow', 'not_visible', 'yellow'],
      logo_text: 'not_visible',
      logo_position: 'not_visible',
      vehicle_type: 'not_visible',
      vehicle_marking: 'not_visible',
      equipment: [],
      actions: [],
      notes: '',
    });
    expect(result.uniform_colors).toEqual(['yellow']);
    expect(result.logo_text).toBe('');
    expect(result.vehicle_type).toBe('');
  });
});

describe('parseList', () => {
  it('splits, trims, lowercases, and removes duplicates', () => {
    expect(parseList(' Yellow, red ,, RED')).toEqual(['yellow', 'red']);
  });
});

describe('buildLayers', () => {
  it('builds the eight layers of the delivery profile', () => {
    expect(buildLayers(draft, new Set()).map((layer) => layer.id)).toEqual([
      'uniform',
      'placement',
      'garment',
      'vehicle',
      'equipment',
      'badge',
      'protocol',
      'context',
    ]);
  });

  it('keeps protocol as the only critical layer', () => {
    const critical = buildLayers(draft, new Set()).filter((layer) => layer.severity === 'critical');
    expect(critical.map((layer) => layer.id)).toEqual(['protocol']);
  });

  it('writes the reviewed uniform into the reference', () => {
    expect(layerOf('uniform').reference).toEqual({
      allowed_uniforms: [{ type: 'polo', colors: ['yellow', 'red'], logo: 'DEMO PARCEL' }],
    });
  });

  it('adds the unmarked subcontractor vehicle only when allowed', () => {
    expect(layerOf('vehicle').reference).toEqual({
      allowed_vehicles: [
        { type: 'van', marking: 'DEMO PARCEL' },
        { type: 'van', marking: 'unmarked', condition: 'confirmed_subcontractor' },
      ],
    });
    const strict = buildLayers({ ...draft, allow_unmarked_vehicle: false }, new Set());
    expect(strict.find((layer) => layer.id === 'vehicle')?.reference).toEqual({
      allowed_vehicles: [{ type: 'van', marking: 'DEMO PARCEL' }],
    });
  });

  it('marks a switched-off layer as disabled without touching the others', () => {
    expect(layerOf('placement', ['placement']).enabled).toBe(false);
    expect(layerOf('uniform', ['placement']).enabled).toBe(true);
  });
});

describe('publicationIssues', () => {
  it('accepts a complete draft with valid dates', () => {
    expect(publicationIssues(draft, '2026-11-28', '2026-12-28')).toEqual([]);
  });

  it('refuses an empty draft', () => {
    expect(publicationIssues(EMPTY_DRAFT, '2026-11-28', '2026-12-28')).toHaveLength(2);
  });

  it('refuses an expiry date that is not after the effective date', () => {
    expect(publicationIssues(draft, '2026-12-28', '2026-12-28')).toHaveLength(1);
  });
});

describe('mergeObservations and draftFromLayers', () => {
  const good = {
    uniform_type: 'polo',
    uniform_colors: ['yellow', 'red'],
    logo_text: 'DEMO PARCEL',
    logo_position: 'left_chest',
    vehicle_type: 'van',
    vehicle_marking: 'DEMO PARCEL',
    equipment: ['parcel', 'scanner'],
    actions: ['carrying_parcel'],
    notes: '',
  };

  it('does not let one wrong reading decide', async () => {
    const { mergeObservations } = await import('./profile');
    const wrong = { ...good, uniform_type: 'vest', uniform_colors: ['yellow', 'blue'] };
    const merged = mergeObservations([good, wrong, good]);
    expect(merged.uniform_type).toBe('polo');
    expect(merged.uniform_colors).toEqual(['yellow', 'red']);
  });

  it('never prefers "not visible" over a visible value', async () => {
    const { mergeObservations } = await import('./profile');
    const hidden = { ...good, vehicle_type: 'not_visible', vehicle_marking: 'not_visible' };
    expect(mergeObservations([hidden, hidden, good]).vehicle_type).toBe('van');
  });

  it('rebuilds the same draft from the layers it produced', async () => {
    const { buildLayers, draftFromLayers, draftFromObservation } = await import('./profile');
    const draft = { ...draftFromObservation(good), allow_unmarked_vehicle: true };
    expect(draft.expected_actions).toEqual(['carrying_parcel']);
    expect(draft.prohibited_actions).not.toContain('carrying_parcel');
    const { draft: rebuilt, disabled } = draftFromLayers(buildLayers(draft, new Set(['badge'])));
    expect(rebuilt).toEqual(draft);
    expect([...disabled]).toEqual(['badge']);
  });
});
