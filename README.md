# FrameRush

**Record More. Lag Less.** FrameRush is an early-stage Android screen recorder and RTMP livestreaming app, with a React/Capacitor interface and a native direct-surface H.264 recording implementation. It is not yet production-ready: native recording and streaming have not been validated on physical Android devices. See [remaining work](docs/ARCHITECTURE.md#remaining-work) before relying on it.

## Current scope

- Four mobile tabs for recording, streaming, library, and settings with OBS-inspired controls; Android capture authorization, foreground service, native stop notification, an on-device video list, external playback, sharing, and deletion.
- Experimental RTMP/RTMPS livestream output for YouTube, Twitch, Kick and compatible servers using a user-provided ingest URL and stream key. Streaming is a separate output and does not also save an MP4. Keys are kept in memory for the session, not intentionally saved or logged. RTMP is unencrypted; prefer RTMPS. No platform or physical-device stream tests have been run.
- A hardware-only AVC encoder selection path and asynchronous `MediaCodec` input-Surface → `MediaMuxer` implementation. No raw video frames cross the Capacitor bridge or are processed by JavaScript. The system compositor and encoder may make internal copies.
- MediaStore pending MP4 entries under `Movies/FrameRush/`; entries are published on successful muxer finalization or removed after a detected failure.
- Game playback audio and optional microphone capture are implemented with Android AudioRecord and AAC. Android requests RECORD_AUDIO permission even for playback capture; some games or devices prohibit internal capture, resulting in silence. Game + microphone mixes both sources at reduced gain. Audio and A/V sync require physical-device validation.
- No pause/resume, floating controls, automatic thermal protection, long-session recovery, or adaptive quality yet. See docs/STREAMING.md for stream limitations and permission/privacy details. Never depend on this build for important gameplay footage.
- UI preset labels are requests, not guarantees of supported settings. The encoder selector can lower rate/resolution or clamp bitrate. Actual chosen parameters are not yet displayed. Rotating the device or choosing Android's app-window capture may produce incorrect framing; start in the intended orientation and verify output.

## Build

Requirements: Node 20, JDK 17, Android SDK platform 34 and build tools, and an Android 10+ device. From the repository root:

```sh
npm ci
npm test
npm run build
npx cap sync android
cd android
chmod +x gradlew
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The intended output is `android/app/build/outputs/apk/debug/app-debug.apk`. The workflow `.github/workflows/android-build.yml` runs these steps on pushes to main, pull requests and manual dispatch and is configured to upload `FrameRush-debug.apk` as `FrameRush-Android-APK`. After a **successful** run, open GitHub → Actions → select the run → Artifacts. See the latest GitHub Actions run for its build result; APK installation and recording on physical devices have not been verified. No release signing keys are stored in this repository.

## Privacy

Screen capture requires explicit Android approval each session. Files stay local unless shared outside the app. Livestreaming sends captured video and selected audio to the server you specify. No analytics, advertising, automatic cloud upload, root, game modification or protected-content bypass is implemented. Protected content may appear blank.

## Documentation

[Architecture and remaining work](docs/ARCHITECTURE.md) · [Build](docs/BUILD.md) · [Performance](docs/PERFORMANCE.md) · [Physical-device testing](docs/DEVICE_TESTING.md) · [Troubleshooting](docs/TROUBLESHOOTING.md)
