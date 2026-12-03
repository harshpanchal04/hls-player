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

Results: run scripts/measure.sh; numbers are added here from measurements/results.md.

Startup is measured from playWhenReady=true to the first rendered frame. It excludes app launch, the /catalog fetch and Compose composition.

Network profiles (emulator `network speed` / `network delay`): `full` (full/none), `hsdpa` (hsdpa/umts), `umts` (umts/umts). Runs are interleaved across profiles. The bitrate column is the declared bitrate of the final variant, not measured throughput; measured bandwidth is reported separately as an estimate.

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

The emulator reaches the host machine at `10.0.2.2:8080`. Use that address as the API base URL when running on the emulator.

## Tests

```sh
cd server && go test -race ./...
cd android && ./gradlew assembleDebug testDebugUnitTest
```

## Limitations

- Single demo user. No authentication.
- Progress is saved as a snapshot every 5 seconds, so up to 5 seconds of progress can be lost on a crash.
- Emulator numbers are not device numbers.

## License

MIT. See [LICENSE](LICENSE).
