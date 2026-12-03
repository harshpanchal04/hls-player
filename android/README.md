# HLS Player (Android)

Native Android client for the HLS demo backend. Plays adaptive-bitrate streams with Media3
ExoPlayer, shows live playback stats, and resumes where you left off ("Continue watching").

- Kotlin, Jetpack Compose (Material 3), single module `:app`
- Media3 1.4.1 (ExoPlayer + HLS), Retrofit + kotlinx.serialization, manual DI (`AppContainer`)
- minSdk 24, targetSdk/compileSdk 35, JDK 17

## Build and run

1. Start the backend first (see the `server/` directory). The app expects it on port 8080.
2. Open `android/` in Android Studio and run the `app` configuration on an emulator, or from a shell:

   ```sh
   cd android
   ./gradlew assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

3. Unit tests: `./gradlew testDebugUnitTest`

Android Studio creates `local.properties` with the SDK path on first sync. It is git-ignored.

### Networking

- Default API base URL is `http://10.0.2.2:8080/`. On the Android emulator `10.0.2.2` is the host
  machine's loopback, so a backend on `localhost:8080` is reachable.
- Cleartext HTTP is allowed only for `10.0.2.2` and `localhost`
  (`app/src/main/res/xml/network_security_config.xml`). Everything else must be HTTPS. The HLS URLs
  returned by `/catalog` therefore also need to be on one of those hosts when testing over HTTP.
- Physical device over USB: `adb reverse tcp:8080 tcp:8080`, then build with
  `./gradlew assembleDebug -PapiBaseUrl=http://localhost:8080/`.
- If the backend is down or unreachable the catalog shows an error with a Retry button.

### Identity

There is no authentication. All progress is stored for the fixed user id `demo`
(`DEMO_USER` in `data/VideoRepository.kt`).

## Behaviour

- Catalog: a "Continue watching" row (from `GET /progress/demo`, joined with `GET /catalog` by id,
  with a progress bar) above the full list.
- Player: on open, saved progress is fetched; playback resumes from it if the position is at least
  5 s and more than 10 s before the end. Progress is saved (`PUT /progress/demo/{video}`) every 5 s
  while playing, on pause, when the app is backgrounded, and when leaving the screen. Save failures
  are logged and ignored.
- Stats overlay (the "Stats" button): final variant bitrate (declared, kbps), bandwidth estimate (kbps) and resolution, startup time, bitrate
  switches, rebuffer count, total rebuffer time, dropped frames.

### Player lifecycle

The ExoPlayer instance is owned by a `PlayerSession` kept in the player composition. The activity
declares `configChanges` for rotation and similar changes, so it is not recreated and playback
continues across rotation. Leaving the screen disposes the composition, which saves progress and
releases the player; the app going to the background pauses it (`ON_STOP`). If the activity is
destroyed anyway (for example by the system), the player is released on dispose and the next open
resumes from the saved position.

## Metrics log format

`PlaybackMetrics` (pure Kotlin; every method takes its timestamp, taken from `EventTime.realtimeMs`, i.e. elapsed realtime) computes the metrics and `MetricsAnalyticsListener`
maps Media3 callbacks onto it. Every change logs one logcat line with tag `HLSMETRIC`:

```
HLSMETRIC event=<name> video=<id> startup_ms=<n|-1> bitrate_kbps=<n> height=<n> switches=<n> rebuffers=<n> rebuffer_ms=<n> dropped=<n>
```

Events: `play_requested`, `first_frame`, `format_changed`, `buffering_start`, `ready`, `seek`,
`dropped_frames`, `ended`, `idle`, `error` (adds ` code=<errorCodeName>`), and `summary` (once, when
the player is released).

The summary line appends these keys:

```
played_ms=<n> completed=<true|false> est_kbps=<n|-1> ps_join_ms=<n|-1> ps_rebuffers=<n|-1> ps_rebuffer_ms=<n|-1>
```

- `bitrate_kbps` is the declared bitrate of the final video variant (`Format.bitrate`), not measured
  throughput. `est_kbps` is the last bandwidth estimate reported by the player.
- `played_ms` is time spent actually playing. `completed=true` only when a measurement run
  (`autoplay_s`) reached its target playback time; it is `false` when the run gave up or playback
  errored.
- `ps_*` come from Media3's `PlaybackStatsListener` as a cross-check (`-1` when unset). The
  dropped-frame count in the summary is read from the decoder counters at release.

Definitions:

- `startup_ms`: first rendered frame minus first play request; `-1` until known.
- A bitrate switch is a video format change whose bitrate differs from the previous one. The first
  format is not a switch.
- A rebuffer is a buffering period that starts after the first frame was rendered and a READY was
  seen, and is not caused by a seek. Initial buffering and buffering caused by a seek are not
  rebuffers. In Media3 1.4 `seekTo` from READY masks the state to BUFFERING immediately, so the seek
  mark is consumed at once; the 2 s window is only a safety net if no BUFFERING follows.
  `rebuffer_ms` is the sum of rebuffer durations, from buffering start to the next READY. A stall
  still open when playback ends, goes idle or the summary is written is closed at that moment.
- `startup_ms` starts at `playWhenReady = true` and excludes app launch, the `/catalog` fetch and
  composition.

Read the lines with:

```sh
adb logcat -s HLSMETRIC:I
```

## Deep link for measurement runs

```
hlsplayer://play/{videoId}?autoplay_s=<seconds>
```

Opens the player for `videoId`. With `autoplay_s`, the app counts that many seconds of actual
playback, logs the `event=summary` line with `completed=true`, releases the player and returns to
the catalog. If playback never reaches that time, the app gives up after `3 * autoplay_s + 30`
seconds, or immediately on a playback error, and logs the summary with `completed=false`. In this
mode it starts from 0 and does not write progress, so repeated runs are comparable and leave the
demo user's history untouched.

```sh
adb shell am start -W -a android.intent.action.VIEW -d "hlsplayer://play/bbb?autoplay_s=60"
```

The `video` must exist in the backend's `/catalog`. Without `autoplay_s` the link just opens the
player normally.
