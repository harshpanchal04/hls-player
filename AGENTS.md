# AGENTS.md

Conventions for coding agents and contributors.

## Layout

- `server/`: Go API (module in `server/go.mod`, Go 1.24, stdlib only)
- `android/`: Android app (module `:app`, Kotlin, Jetpack Compose, Media3 ExoPlayer, JDK 17)
- `docs/`: design notes and the AI review log
- `scripts/`: measurement and tooling scripts, including `scripts/measure.sh`

## Commands

Go, from `server/`:

```sh
gofmt -l .                  # must print nothing
go vet ./...
go test -race ./...
```

Android, from `android/`:

```sh
./gradlew assembleDebug testDebugUnitTest
```

## Rules

- Small diffs. One concern per change.
- Every behaviour change comes with a test.
- Metrics logic stays pure Kotlin with no Android imports, in `PlaybackMetrics`, so it is unit-testable.
- The `HLSMETRIC` logcat line format is a contract used by `scripts/measure.sh`. Do not rename or remove keys without updating the script in the same change.
- No secrets or real user data in the repo, in fixtures, or in logs.
- No performance numbers in docs unless `scripts/measure.sh` produced them.

Go:

- Stdlib only. No new dependencies without a written reason in the PR.
- Run `gofmt`. Wrap errors with `%w`.
- Test handlers with `net/http/httptest`.

Android:

- UI state is exposed as `StateFlow`.
- Dependencies are wired manually through `AppContainer`. No DI framework.
- Release the ExoPlayer instance on dispose.

## Review

- Any change written by an agent is reviewed by a human before merge.
- When a reviewer or agent suggestion is rejected or changed, log it in `docs/ai-review-log.md` with the evidence (test or commit).
