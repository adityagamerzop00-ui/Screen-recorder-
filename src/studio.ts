export type AudioMode = 'none' | 'game' | 'mic' | 'both';
export type Provider = 'YouTube' | 'Twitch' | 'Kick';
export const presets = [
  {name:'Ultra low lag',height:480,fps:30,bitrate:2500000},
  {name:'Competitive BGMI',height:720,fps:30,bitrate:4000000},
  {name:'Smooth gameplay',height:720,fps:60,bitrate:6000000},
  {name:'YouTube HD',height:1080,fps:30,bitrate:8000000},
  {name:'YouTube high FPS',height:1080,fps:60,bitrate:12000000},
];
export const providers: Record<Provider,string> = {YouTube:'rtmps://a.rtmps.youtube.com/live2', Twitch:'rtmps://live.twitch.tv:443/app', Kick:''};
export function validateStreamDestination(server:string, key:string):string | null {
  let url:URL;
  try { url=new URL(server.trim()); } catch { return 'Enter a valid RTMP or RTMPS server URL.'; }
  if (!['rtmp:','rtmps:'].includes(url.protocol) || !url.hostname || url.username || url.password || url.search || url.hash || !url.pathname.replace(/\//g,'')) return 'Enter an RTMP or RTMPS server URL with an application path and no credentials or query.';
  if(server.length>2048 || !/^[A-Za-z0-9._~-]{1,512}$/.test(key)) return 'Enter a valid stream key without spaces or slashes.';
  return null;
}
