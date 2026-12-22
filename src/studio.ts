export type AudioMode = 'none' | 'game' | 'mic' | 'both';
export type Provider = 'YouTube' | 'Twitch' | 'Kick' | 'Custom';
export type Preferences = { preset: number; audio: AudioMode; provider: Provider };
export const presets = [
  {name:'Ultra low lag',height:480,fps:30,bitrate:2500000},
  {name:'Competitive BGMI',height:720,fps:30,bitrate:4000000},
  {name:'Smooth gameplay',height:720,fps:60,bitrate:6000000},
  {name:'YouTube HD',height:1080,fps:30,bitrate:8000000},
  {name:'YouTube high FPS',height:1080,fps:60,bitrate:12000000},
];
export const providerNames: Provider[] = ['YouTube','Twitch','Kick','Custom'];
export const defaultPreferences: Preferences = {preset: 1, audio:'game', provider:'YouTube'};
// Explicit whitelist: stream keys and server URLs are never saved in preferences.
export function readPreferences(raw: string | null): Preferences {
  try {
    const value: unknown = JSON.parse(raw ?? '{}');
    if (!value || typeof value !== 'object') return {...defaultPreferences};
    const p=value as Record<string,unknown>;
    return {
      preset: typeof p.preset === 'number' && Number.isInteger(p.preset) && p.preset>=0 && p.preset<presets.length ? p.preset : defaultPreferences.preset,
      audio: (['none','game','mic','both'] as unknown[]).includes(p.audio) ? p.audio as AudioMode : defaultPreferences.audio,
      provider: (providerNames as unknown[]).includes(p.provider) ? p.provider as Provider : defaultPreferences.provider,
    };
  } catch { return {...defaultPreferences}; }
}
export function serializePreferences(p: Preferences): string { return JSON.stringify({preset:p.preset,audio:p.audio,provider:p.provider}); }
export function sessionLabel(state:string, streamState?:string): string {
  if (state==='ERROR') return 'Error';
  if (state==='STOPPING' || state==='FINALIZING') return 'Stopping';
  if (state==='COMPLETED') return 'Ended';
  if (state==='REQUESTING_PERMISSION' || state==='PREPARING') return 'Preparing';
  if (state==='RECORDING') return streamState==='LIVE'?'Live':streamState==='RECONNECTING'?'Reconnecting':streamState==='ERROR'?'Error':streamState?'Preparing':'Recording';
  return 'Ready';
}
export function validateStreamDestination(server:string, key:string):string | null {
  let url:URL;
  try { url=new URL(server.trim()); } catch { return 'Enter a valid RTMP or RTMPS server URL.'; }
  if (!['rtmp:','rtmps:'].includes(url.protocol) || !url.hostname || url.username || url.password || url.search || url.hash || !url.pathname.replace(/\//g,'')) return 'Enter an RTMP or RTMPS server URL with an application path and no credentials or query.';
  if(server.length>2048 || !/^[A-Za-z0-9._~-]{1,512}$/.test(key)) return 'Enter a valid stream key without spaces or slashes.';
  return null;
}
