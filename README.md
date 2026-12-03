# hls-player

A native Android HLS video player with an adaptive-bitrate stats overlay and "continue watching". It exists to measure real playback quality, not just to play video. The overlay shows bitrate, resolution, startup time, bitrate switches, rebuffers and dropped frames, so playback behaviour under different network conditions can be compared with numbers.

## Architecture

```
+----------------------+   HLS segments    +-------------+
|                      | ----------------> |  HLS CDN    |
|     Android app     |                   +-------------+
|  (Kotlin, Compose,   |
|   Media3 ExoPlayer)  |   catalog and     +-------------+
|                      | <---------------> |  Go API     |
+----------------------+   progress       |  (net/http) |
                                           +-------------+
```

- Android app to HLS CDN: video segments and manifests.
- Android app to Go API: catalog (`GET /catalog`) and watch progress (`GET`/`PUT /progress/{user}/{video}`, `GET /progress/{user}`).

## Features

- HLS playback with Media3 ExoPlayer
- Adaptive-bitrate stats overlay: declared variant bitrate, bandwidth estimate, resolution, startup time, bitrate switches, rebuffers, dropped frames
- Continue watching, with progress stored by the Go API
- Catalog served by the Go API

## Results

Apple BipBop (fMP4, 9 renditions from 0.9 to 8 Mbps) on an Android 14 arm64 emulator, 5 runs x 30 s per profile, cold start each run, profiles interleaved. Medians from `measurements/results.md` (raw lines in `measurements/raw/`), 2026-12-03.

| Link cap (host proxy) | Runs completed | Startup, first frame (ms) | PlaybackStats join (ms) | Rendition settled on (declared kbps) | Bandwidth estimate (kbps) | Rebuffers |
|---|---|---|---|---|---|---|
| unlimited | 5/5 | 1415 | 1320 | 8001 (1080p) | 20871 | 0 |
| 6 Mbps, 50 ms latency | 5/5 | 1544 | 1611 | 3216 | 6017 | 0 |
| 3 Mbps, 100 ms latency | 5/5 | 1773 | 2769 | 1268 (432p) | 3001 | 0 |

What this shows: the player's bandwidth estimate tracks each cap within 1%, ABR settles on the highest rendition that fits under it, and no run stalled. Five runs per profile is a small sample; treat the startup medians as indicative.

**Definitions.** Startup is from `playWhenReady=true` to the first rendered frame, timed with `EventTime.realtimeMs`; it excludes app launch, the /catalog fetch and composition. PlaybackStats "join" ends later, when playback is running (about 2.5 s of media buffered), which is why it is ~1 s higher on the 3 Mbps link. The bitrate column is the rendition's declared `BANDWIDTH`, not throughput.

**Network shaping.** Profiles are applied by `tools/throttle`, a reverse proxy on the host with one shared token bucket (total link rate) and fixed per-request latency, controlled at runtime via `/_net?kbps=&latency_ms=`. The emulator's own `network speed` setting was tried first and rejected: it is not applied on the emulator's WiFi path, and on the cellular path a 4-8 Mbps cap delivered under 40 kbps with connection timeouts. A timed 750 KB range request through the proxy at 3 Mbps took 2.3 s (2.0 s expected plus latency and origin fetch).

### Why not PlaybackStatsListener?

Media3's `PlaybackStatsListener` is attached as a cross-check and its values are logged as `ps_join_ms`, `ps_rebuffers` and `ps_rebuffer_ms`. The reported numbers come from `PlaybackMetrics` instead because it has explicit, documented definitions (what counts as a rebuffer, how seeks and the initial buffering are treated, how a stall still open at the end is closed) and is a pure Kotlin class with JVM unit tests for each rule. A library statistic whose edge cases are not under test is harder to defend when a number looks odd.

## Run locally

1. Start the API:

   ```sh
   cd server && go run .
   ```

2. Run the app. Either open `android/` in Android Studio, or run:

   ```sh
   cd android && ./gradlew installDebug
   ```

The emulator reaches the host machine at `10.0.2.2`; the app already uses `10.0.2.2:8080` for the API.

3. To reproduce the measurements, start the throttle proxy and run the script with an emulator booted:

   ```sh
   cd tools/throttle && go run .          # listens on :9090
   scripts/measure.sh bipbop-throttled 5 30
   ```

## Tests

```sh
cd server && go test -race ./...
cd android && ./gradlew assembleDebug testDebugUnitTest
```

## Limitations

- Single demo user. No authentication.
- Progress is saved as a snapshot every 5 seconds, so up to 5 seconds of progress can be lost on a crash.
- Emulator numbers are not device numbers, and the proxy shapes bandwidth and latency but not packet loss or jitter.
- 5 runs per profile on one stream; the medians are indicative, not a benchmark.

## License

MIT. See [LICENSE](LICENSE).
