import { describe, it, expect } from 'vitest';
import { validateStreamDestination, readPreferences, serializePreferences, sessionLabel } from './studio';
describe('stream destination validation', () => {
  it('accepts RTMPS destinations', () => expect(validateStreamDestination('rtmps://live.example/app', 'live-key_123')).toBeNull());
  it('rejects missing app and unsupported scheme', () => { expect(validateStreamDestination('https://example.com/live','key')).not.toBeNull(); expect(validateStreamDestination('rtmp://example.com','key')).not.toBeNull(); });
  it('rejects embedded credentials and malformed keys', () => { expect(validateStreamDestination('rtmps://u:p@example.com/live', 'key')).not.toBeNull(); expect(validateStreamDestination('rtmp://example.com/live', 'a/b')).not.toBeNull(); expect(validateStreamDestination('rtmp://example.com/live?token=x', 'key')).not.toBeNull(); });
});
describe('settings and credentials', () => {
  it('ignores secret fields and invalid persisted values', () => expect(readPreferences('{"preset":99,"audio":"bad","provider":"bad","key":"secret"}')).toEqual({preset:1,audio:'game',provider:'YouTube'}));
  it('whitelists only non-secret settings', () => expect(serializePreferences({...{preset:0,audio:'mic' as const,provider:'Kick' as const},key:'secret'} as never)).not.toContain('secret'));
  it('handles corrupted preferences', () => expect(readPreferences('{broken').preset).toBe(1));
});
describe('session states', () => {
  it('distinguishes streaming, reconnect and errors', () => { expect(sessionLabel('PREPARING')).toBe('Preparing'); expect(sessionLabel('RECORDING','LIVE')).toBe('Live'); expect(sessionLabel('RECORDING','RECONNECTING')).toBe('Reconnecting'); expect(sessionLabel('STOPPING')).toBe('Stopping'); expect(sessionLabel('ERROR')).toBe('Error'); expect(sessionLabel('COMPLETED')).toBe('Ended'); });
});
