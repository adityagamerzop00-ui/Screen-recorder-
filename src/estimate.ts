export function estimateBytes(videoBitrate: number, audioBitrate: number, seconds: number): number {
  if (![videoBitrate, audioBitrate, seconds].every(n => Number.isFinite(n) && n >= 0)) throw new Error('Invalid estimate input');
  return Math.ceil((videoBitrate + audioBitrate) * seconds / 8);
}
