# Troubleshooting

- Browser preview cannot record. Install an Android APK and approve the system screen capture prompt.
- If no hardware AVC surface encoder supports the requested configuration, try a lower preset. A vendor may report support but reject configuration; retries on configure failure are not implemented.
- On Android 13+, enable FrameRush notifications in system settings if the stop action is missing. Permission-request UI remains to be implemented.
- If the video has no game sound, select Game audio or Game audio + microphone, allow audio permission, and verify that the game permits Android playback capture. Some games and devices disallow playback capture; FrameRush cannot override this. Try Microphone only as an explicit alternative. Audio requires a new recording and must be verified on the device.
- Missing or damaged video after a crash/power loss: MP4 finalization may not have completed, and crash recovery is not implemented.
- Stop recording if the phone heats up. Automatic thermal protection has not been implemented.
