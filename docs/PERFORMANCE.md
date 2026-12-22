# Performance

The direct Surface pipeline avoids application-side raw frame readback and per-frame JavaScript, but it still uses system compositor, encoder, memory bandwidth and storage resources. `KEY_MAX_FPS_TO_ENCODER` is a hint, not a guarantee. No actual gameplay FPS or recorder performance measurements are currently collected. Hardware and thermal results must be measured on physical devices. There is no thermal adaptation or protection yet; stop manually if the device gets hot.

Recommended starting point for BGMI is 720p/30 at 4 Mbps, or 480p/30 at 2.5 Mbps if thermal load or frame pacing suffers. Actual output dimensions retain the source aspect ratio approximately subject to encoder alignment; inspect the resulting video. No claim of zero lag or guaranteed FPS is made.

RTMP streaming adds packetization and network traffic. A bounded queue drops packets when the network falls behind. Use 480p30 as a low-load starting point and measure on the actual device; no zero-latency or zero-gameplay-lag guarantee is possible. See [STREAMING.md](STREAMING.md).
