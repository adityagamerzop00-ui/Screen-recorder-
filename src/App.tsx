import { useCallback, useEffect, useState } from 'react';
import { Capacitor, registerPlugin } from '@capacitor/core';
import { Circle, Square, Zap, Film, Radio, Monitor, Mic2, Settings2, ShieldCheck, Signal, AlertTriangle } from 'lucide-react';
import { presets, providers, validateStreamDestination, type AudioMode, type Provider } from './studio';

type State = { state: string; elapsedMs: number; message?: string; streamState?: string; streamBitrate?: number; droppedVideo?: number; droppedAudio?: number };
type Recording = { id: string; name: string; size: number };
interface Recorder {
  getRecordingState(): Promise<State>;
  startRecording(options: {height:number; fps:number; bitrate:number; audio:AudioMode; mode:'record'|'stream'; server?:string; key?:string}): Promise<void>;
  stopRecording(): Promise<void>;
  getRecordings(): Promise<{recordings: Recording[]}>;
  playRecording(options:{id:string}): Promise<void>;
}
const recorder = registerPlugin<Recorder>('FrameRushRecorder');
function clock(ms:number) { const s=Math.floor(ms/1000); return [Math.floor(s/3600),Math.floor(s/60)%60,s%60].map(n=>String(n).padStart(2,'0')).join(':'); }

function Panel({title, icon, children, aside}: {title:string; icon:React.ReactNode; children:React.ReactNode; aside?:React.ReactNode}) {
  return <section className="panel"><div className="panel-head"><div>{icon}<h2>{title}</h2></div>{aside}</div>{children}</section>;
}

export default function App() {
  const [status,setStatus] = useState<State>({state:'IDLE',elapsedMs:0});
  const [preset,setPreset] = useState(1); const [audio,setAudio] = useState<AudioMode>('game');
  const [mode,setMode] = useState<'record'|'stream'>('record'); const [provider,setProvider] = useState<Provider>('YouTube');
  const [server,setServer] = useState(providers.YouTube); const [key,setKey] = useState('');
  const [error,setError] = useState(''); const [library,setLibrary] = useState<Recording[]>([]); const [tab,setTab] = useState<'studio'|'library'>('studio');
  const refresh = useCallback(async()=>{ if(!Capacitor.isNativePlatform()) return; try { setStatus(await recorder.getRecordingState()); } catch(e) { setError(String(e)); } },[]);
  useEffect(()=>{ void refresh(); const t=window.setInterval(()=>{ if(document.visibilityState==='visible') void refresh(); },1000); return()=>clearInterval(t); },[refresh]);
  const load = async()=>{ setTab('library'); if(Capacitor.isNativePlatform()) try { setLibrary((await recorder.getRecordings()).recordings); } catch(e) { setError(String(e)); } };
  const active=['REQUESTING_PERMISSION','PREPARING','RECORDING','STOPPING','FINALIZING'].includes(status.state);
  const start=async()=>{
    setError('');
    if (!Capacitor.isNativePlatform()) { setError('Recording and streaming require the Android app.'); return; }
    if (mode==='stream') { const issue=validateStreamDestination(server,key); if(issue) { setError(issue); return; } }
    try { await recorder.startRecording({...presets[preset],audio,mode,...(mode==='stream'?{server:server.trim(),key}:{})}); setKey(''); await refresh(); }
    catch(e) { setError(String(e)); }
  };
  const stop=async()=>{ try { await recorder.stopRecording(); await refresh(); } catch(e) { setError(String(e)); } };
  const chooseProvider=(p:Provider)=>{setProvider(p);setServer(providers[p]);setKey('');};
  const live=!!status.streamState;
  return <main className="shell">
    <header className="topbar"><div className="brand"><span className="logo"><Zap size={19} fill="currentColor"/></span><div><b>FrameRush <span className="badge">BETA</span></b><small>RECORD MORE. LAG LESS.</small></div></div><div className="top-status"><i/> {status.state==='RECORDING'?(live?status.streamState:'RECORDING'):'STUDIO READY'}</div></header>
    <nav className="nav"><button className={tab==='studio'?'selected':''} onClick={()=>setTab('studio')}><Settings2 size={16}/> Studio</button><button className={tab==='library'?'selected':''} onClick={()=>void load()}><Film size={16}/> Library</button></nav>
    {tab==='studio'?<><div className="intro"><div><span className="overline">YOUR MOBILE CONTROL ROOM</span><h1>Capture the moment.</h1><p>One lightweight studio for recording and going live.</p></div><span className="chip"><ShieldCheck size={14}/> Hardware first</span></div>
      <div className="workspace"><div className="main-col">
        <Panel title="Session" icon={<Monitor size={16}/>} aside={<span className="panel-tag">NO LIVE PREVIEW</span>}>
          <div className="session"><div className={'status-pill '+(active?'active':'')}><i/> {active?(live?status.streamState:status.state):'READY WHEN YOU ARE'}</div><div className="timer">{clock(status.elapsedMs)}</div><p>{live?'Live session':mode==='stream'?'Ready to go live':'Ready to record'} · {presets[preset].height}p / {presets[preset].fps} FPS</p>
            <button className="primary" disabled={active&&status.state!=='RECORDING'} onClick={()=>void(active?stop():start())}>{active?<><Square size={17} fill="currentColor"/> {live?'End stream':'Stop recording'}</>:mode==='stream'?<><Radio size={18}/> Go live</>:<><Circle size={17} fill="currentColor"/> Start recording</>}</button>
            <span className="session-hint">{mode==='stream'?'Streaming does not save a local recording.':'Saved locally to Movies/FrameRush.'}</span>
          </div>
        </Panel>
        <Panel title="Output" icon={<Signal size={16}/>} aside={<span className="panel-tag">CHOOSE ONE</span>}>
          <div className="segmented"><button disabled={active} className={mode==='record'?'on':''} onClick={()=>setMode('record')}><Circle size={15}/> Record</button><button disabled={active} className={mode==='stream'?'on':''} onClick={()=>setMode('stream')}><Radio size={15}/> Livestream</button></div>
          {mode==='stream'&&<div className="stream-config"><label htmlFor="platform">Platform</label><div className="platforms">{(['YouTube','Twitch','Kick'] as Provider[]).map(p=><button key={p} disabled={active} onClick={()=>chooseProvider(p)} className={provider===p?'on':''}>{p}</button>)}</div><label htmlFor="server">RTMP server URL</label><input id="server" autoComplete="off" spellCheck={false} disabled={active} value={server} onChange={e=>setServer(e.target.value)} placeholder="rtmps://server.example/app"/><label htmlFor="key">Stream key <span>Never share this</span></label><input id="key" type="password" autoComplete="off" disabled={active} value={key} onChange={e=>setKey(e.target.value)} placeholder={active?'Key cleared after starting':'Paste your stream key'}/><p className="field-help">Use the server URL and stream key from your platform dashboard. Keys are not saved by FrameRush. RTMPS encrypts your connection; plain RTMP does not.</p></div>}
        </Panel>
      </div><div className="side-col">
        <Panel title="Quality" icon={<Settings2 size={16}/>} aside={<span className="panel-tag">H.264</span>}><div className="preset-list">{presets.map((p,i)=><button key={p.name} disabled={active} className={'preset '+(preset===i?'chosen':'')} onClick={()=>setPreset(i)}><span><b>{p.name}</b><small>{p.height}p · {p.fps} FPS · {p.bitrate/1000000} Mbps</small></span>{preset===i&&<span className="selected-dot"/>}</button>)}</div></Panel>
        <Panel title="Audio mixer" icon={<Mic2 size={16}/>}><label htmlFor="audio">Audio source</label><select id="audio" value={audio} disabled={active} onChange={e=>setAudio(e.target.value as AudioMode)}><option value="game">Game audio</option><option value="both">Game + microphone</option><option value="mic">Microphone only</option><option value="none">No audio</option></select><p className="field-help">Android requires audio permission for game sound. Some games block playback capture.</p></Panel>
        <Panel title="Performance" icon={<Zap size={16}/>}><div className="stats"><div><span>Stream status</span><b>{status.streamState??'Unavailable'}</b></div><div><span>Upload bitrate</span><b>{status.streamState==='LIVE' && status.streamBitrate!==undefined ? `${(status.streamBitrate/1000000).toFixed(2)} Mbps`:'Unavailable'}</b></div><div><span>Video packets dropped</span><b>{status.streamState==='LIVE' && status.droppedVideo!==undefined?status.droppedVideo:'Unavailable'}</b></div><div><span>Gameplay FPS</span><b>Unavailable</b></div></div><p className="field-help">Actual delay and gameplay impact depend on hardware, thermal conditions, network and platform.</p></Panel>
      </div></div></>:<Panel title="Your recordings" icon={<Film size={16}/>} aside={<button className="text-button" onClick={()=>void load()}>Refresh</button>}>{library.length===0?<p className="empty">No recordings found. Completed recordings appear in Movies/FrameRush.</p>:library.map(r=><button className="library" key={r.id} onClick={()=>void recorder.playRecording({id:r.id}).catch(e=>setError(String(e)))}><Film size={20}/><span><b>{r.name}</b><small>{(r.size/1048576).toFixed(1)} MB · tap to play</small></span></button>)}</Panel>}
    {!Capacitor.isNativePlatform()&&<p className="warning"><AlertTriangle size={16}/> Android app required for capture and streaming.</p>}{(error||status.message)&&<p role="alert" className="warning"><AlertTriangle size={16}/>{error||status.message}</p>}<footer>FRAMERUSH BETA · BUILT FOR THE MOMENTS WORTH KEEPING</footer>
  </main>;
}
