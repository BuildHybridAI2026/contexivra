import { parseObservation } from './extraction';

const valid = {
  uniform_type: 'polo',
  uniform_colors: ['yellow', 'red'],
  logo_text: 'DEMO PARCEL',
  logo_position: 'left_chest',
  vehicle_type: 'not_visible',
  vehicle_marking: 'not_visible',
  equipment: ['parcel'],
  actions: ['carrying_parcel'],
  notes: '',
};

describe('parseObservation', () => {
  it('accepts an answer that matches the schema', () => {
    expect(parseObservation(JSON.stringify(valid))).toEqual(valid);
  });

  it('drops actions outside the closed list and tolerates a missing list', () => {
    const odd = { ...valid, actions: ['carrying_parcel', 'dancing'] };
    expect(parseObservation(JSON.stringify(odd)).actions).toEqual(['carrying_parcel']);
    const { actions: _unused, ...older } = valid;
    expect(parseObservation(JSON.stringify(older)).actions).toEqual([]);
  });

  it('rejects text that is not JSON', () => {
    expect(() => parseObservation('The uniform is yellow.')).toThrow('valid JSON');
  });

  it('rejects a missing field instead of inventing it', () => {
    const { logo_text: _removed, ...incomplete } = valid;
    expect(() => parseObservation(JSON.stringify(incomplete))).toThrow('logo_text');
  });

  it('rejects a list field that is not a list of strings', () => {
    expect(() => parseObservation(JSON.stringify({ ...valid, equipment: 'parcel' }))).toThrow(
      'equipment',
    );
  });
});
