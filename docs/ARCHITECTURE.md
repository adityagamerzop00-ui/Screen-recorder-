# Architecture and status

For experimental live output, the same hardware encoder and optional native AAC audio feed a bounded RTMP publisher; no raw frames cross the bridge. RTMP output is exclusive with local MP4 recording. See [STREAMING.md](STREAMING.md) for security, validation and limitations.

The React UI invokes the registered native Capacitor plugin for permission, starting/stopping and MediaStore listing. The plugin requests a fresh MediaProjection grant for each recording. After permission, `RecordingForegroundService` enters the media-projection foreground service type before obtaining the projection. The service owns the recorder and is independent of WebView scheduling. The notification's Stop action is native.

Audio modes include no audio, game playback, microphone, or both. Android playback capture and microphone use AudioRecord; an audio worker mixes 48 kHz PCM and encodes AAC before writing a separate MP4 track. Android capture policies can produce silence for protected game audio. Audio input is timestamped against the monotonic clock and sample counts; synchronization and mixed-source alignment must be measured on devices.

`HardwareEncoderSelector` filters encoder capabilities for hardware AVC and surface input, checks supported dimensions, rate and bitrate, and tries lower presets if needed. `ZeroCopyRecorder` uses a codec callback handler thread; it creates a single encoder input Surface and attaches it directly to a MediaProjection virtual display. Encoded buffers go directly to MediaMuxer, not JavaScript. Non-increasing presentation timestamps are dropped. Stop releases the virtual display, signals encoder EOS, drains callbacks and finalizes MediaStore. A 10-second drain timeout treats the file as failed. There is no claim of internal zero-copy or guaranteed performance.

## Remaining work

This is an **unverified foundation**, not the requested finished application. Priorities:

1. Compile Android in CI, fix any errors and verify playback/notification/background behavior on real devices and API levels. Validate all vendor-specific codec parameters and retry alternative hardware encoders/configurations on configure failure. Query and show actual chosen parameters before recording.
2. Complete a serialized native lifecycle state machine, race-proof teardown and projection revocation, handle resize and orientation without reusing projection tokens, and robust pending-entry crash cleanup. Add in-session storage monitoring; the current check only checks 500 MB before starting. No automatic recording after process death.
3. Validate audio capture, mixing and A/V synchronization on physical devices, including simultaneous game + microphone, long recordings and drift. Improve capture-buffer alignment and add sample-rate fallback. Implement pause/resume.
4. Implement notifications permission flow and elapsed timer, thermal monitoring and emergency stop, real stats/adaptation with hysteresis, storage estimates and capability-driven UI. Current notifications only offer stop and do not request the Android 13 notification permission.
5. Complete the requested plugin methods and events, settings persistence, thumbnail, rename/share/delete and proper paginated library. The current UI retrieves at most 100 results and doesn't show metadata beyond name and size.
6. Add optional native overlay, documented device benchmarks, unit/instrumentation tests for lifecycle/codec/timestamps/storage and optional signed releases.

MP4 may be lost if the process/device dies before finalization. There is no recovery/segmentation. Android 14 app-window selection, screen lock, rotation, codec failure, target hardware support and power management all require testing. Pause controls are deliberately absent rather than simulated. Foreground service does not survive force-stop.
