# FrameRush

**Record More. Lag Less.** FrameRush is an early-stage Android screen recorder, with a React/Capacitor interface and a native direct-surface H.264 recording implementation. It is not yet a production-ready recorder: the native implementation has not been compiled or validated on an Android device in this environment. See [remaining work](docs/ARCHITECTURE.md#remaining-work) before relying on it.

## Current scope

- Preset-based UI, Android capture authorization, foreground service, native stop notification, a basic on-device video list and external playback.
- A hardware-only AVC encoder selection path and asynchronous `MediaCodec` input-Surface → `MediaMuxer` implementation. No raw video frames cross the Capacitor bridge or are processed by JavaScript. The system compositor and encoder may make internal copies.
- MediaStore pending MP4 entries under `Movies/FrameRush/`; entries are published on successful muxer finalization or removed after a detected failure.
- Game playback audio and optional microphone capture are implemented with Android AudioRecord and AAC. Android requests RECORD_AUDIO permission even for playback capture; some games or devices prohibit internal capture, resulting in silence. Game + microphone mixes both sources at reduced gain. Audio and A/V sync require physical-device validation.
- No pause/resume, floating controls, thermal protection, long-session recovery, or adaptive quality yet. Never depend on this build for important gameplay footage.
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

The intended output is `android/app/build/outputs/apk/debug/app-debug.apk`. The workflow `.github/workflows/android-build.yml` runs these steps on pushes to main, pull requests and manual dispatch and is configured to upload `FrameRush-debug.apk` as `FrameRush-Android-APK`. After a **successful** run, open GitHub → Actions → select the run → Artifacts. The workflow has not yet been executed for this project; its success and APK installation are not verified. No release signing keys are stored in this repository.

## Privacy

Screen capture requires explicit Android approval each session. Files stay local unless shared outside the app. No analytics, advertising, cloud upload, root, game modification or protected-content bypass is implemented. Protected content may appear blank.

## Documentation

[Architecture and remaining work](docs/ARCHITECTURE.md) · [Build](docs/BUILD.md) · [Performance](docs/PERFORMANCE.md) · [Physical-device testing](docs/DEVICE_TESTING.md) · [Troubleshooting](docs/TROUBLESHOOTING.md)
