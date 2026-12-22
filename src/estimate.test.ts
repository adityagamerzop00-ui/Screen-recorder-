import { describe, it, expect } from 'vitest';
import { estimateBytes } from './estimate';
describe('storage estimate', () => {
  it('uses bits per second and duration', () => expect(estimateBytes(4_000_000, 0, 60)).toBe(30_000_000));
  it('accounts for audio', () => expect(estimateBytes(4_000_000, 128_000, 60)).toBe(30_960_000));
  it('rejects invalid inputs', () => expect(() => estimateBytes(-1, 0, 1)).toThrow());
});
