# Physical device test plan (not yet executed)

Record model, OS/API, chipset, display refresh, encoder name, battery %, ambient temperature, game configuration and exact recorder build. Use identical play conditions for 10, 30 and 60 minutes. Start and stop recording from the app and notification; inspect MP4 playback, background transitions, screen lock, orientation, projection revocation, low storage, interruptions and thermal behavior. Test each audio mode separately and together. Verify that Android capture permission is prompted, protected apps remain silent, microphone-only and combined modes work, and A/V offset and drift remain acceptable over long recordings.

Use Perfetto/system tracing, Android Studio Profiler and available legitimate frame-timing and GPU tools. Record gameplay FPS only where legitimately measurable; distinguish it from encoded output FPS. Inspect playback timestamps with a media analyzer, and use synchronized visual/audio test sources once audio is implemented. GitHub emulators cannot establish hardware performance.

| Scenario | Duration | Gameplay FPS/frame times | Output FPS/gaps | Recorder CPU/memory | GPU | Battery temp/thermal | Size | A/V offset | Stability |
|---|---|---|---|---|---|---|---|---|---|
| A: no recording | 10/30/60 min | | N/A | | | | N/A | N/A | |
| B: 480p30 | 10/30/60 min | | | | | | | | |
| C: 720p30 | 10/30/60 min | | | | | | | | |
| D: 720p60 | 10/30/60 min | | | | | | | | |
| E: 1080p30 | 10/30/60 min | | | | | | | | |
| F: 1080p60 | 10/30/60 min | | | | | | | | |

## Streaming (not yet executed)

On physical devices test YouTube, Twitch and Kick separately with platform-supplied URLs and private test streams. Test game-only, microphone-only, mixed, and no audio; backgrounding, notification stop, permission denial, capture revocation, bad/expired keys, network loss and slow links. Record sender drop counts, actual end-to-end latency, gameplay frame timing where legitimately measurable, thermal status, A/V sync and sustained CPU/memory for 10/30/60 minutes. Verify RTMPS certificate validation and that no stream key appears in logs. Do not publish benchmark claims without measurements.
