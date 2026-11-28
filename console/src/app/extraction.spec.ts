import { parseObservation } from './extraction';

const valid = {
  uniform_type: 'polo',
  uniform_colors: ['yellow', 'red'],
  logo_text: 'DEMO PARCEL',
  logo_position: 'left_chest',
  vehicle_type: 'not_visible',
  vehicle_marking: 'not_visible',
  equipment: ['parcel'],
  notes: '',
};

describe('parseObservation', () => {
  it('accepts an answer that matches the schema', () => {
    expect(parseObservation(JSON.stringify(valid))).toEqual(valid);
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
