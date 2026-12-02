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
- Adaptive-bitrate stats overlay: bitrate, resolution, startup time, bitrate switches, rebuffers, dropped frames
- Continue watching, with progress stored by the Go API
- Catalog served by the Go API

## Results

| Network profile | Runs | Startup (ms) | Bitrate switches | Rebuffers | Rebuffer time (ms) | Final bitrate (kbps) |
|---|---|---|---|---|---|---|
| full | pending | pending | pending | pending | pending | pending |
| 4g-like | pending | pending | pending | pending | pending | pending |
| 3g-like | pending | pending | pending | pending | pending | pending |

Values are medians across runs. Measured on an Android emulator with scripts/measure.sh; numbers are filled only from that script's output.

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
