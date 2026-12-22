import { describe, it, expect } from 'vitest';
import { validateStreamDestination } from './studio';
describe('stream destination validation', () => {
  it('accepts RTMPS destinations', () => expect(validateStreamDestination('rtmps://live.example/app', 'live-key_123')).toBeNull());
  it('requires an app path and supported scheme', () => {
    expect(validateStreamDestination('https://example.com/live','key')).not.toBeNull();
    expect(validateStreamDestination('rtmp://example.com','key')).not.toBeNull();
  });
  it('rejects embedded credentials and malformed keys', () => {
    expect(validateStreamDestination('rtmps://u:p@example.com/live', 'key')).not.toBeNull();
    expect(validateStreamDestination('rtmp://example.com/live', 'a/b')).not.toBeNull();
    expect(validateStreamDestination('rtmp://example.com/live?token=x', 'key')).not.toBeNull();
  });
});
