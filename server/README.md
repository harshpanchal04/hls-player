# HLS player server

Small Go backend (stdlib only) for the Android HLS player: a hardcoded video catalog and per-user "continue watching" progress.

## Endpoints

IDs (`user`, `video`) are 1-64 chars of `[A-Za-z0-9_-]`.

```sh
curl localhost:8080/healthz
# ok

curl localhost:8080/catalog
# [{"id":"bbb","title":"...","hls_url":"...","duration_ms":0,"thumbnail_url":""}, ...]

curl -X PUT localhost:8080/progress/alice/bbb \
  -d '{"position_ms":120000,"duration_ms":600000}'
# 204 No Content

curl localhost:8080/progress/alice/bbb
# {"video_id":"bbb","position_ms":120000,"duration_ms":600000,"updated_at":"2026-01-01T12:00:00.123456789Z"}

curl localhost:8080/progress/alice
# "Continue watching": newest first, finished items excluded, [] when empty
```

Rules for `PUT`:

- Unknown video: 404. Invalid ids, negative values, `position_ms > duration_ms` (when `duration_ms > 0`), missing fields, unknown JSON fields, trailing data, `position_ms` or `duration_ms` above 604800000 (7 days): 400 with `{"error": "..."}`. Body over 4 KiB: 413 with the same shape.
- `duration_ms` of 0 means unknown.
- An item is finished, and hidden from the list, when `duration_ms > 0` and `position_ms >= 95%` of it. It stays readable through `GET /progress/{user}/{video}`.

## Run

```sh
go run . -addr :8080 -data ./data/progress.json
```

Docker:

```sh
docker build -t hls-player-server:dev .
docker run --rm -p 8080:8080 -v hls-data:/data hls-player-server:dev
```

The image runs as non-root. The volume mounted at `/data` must be writable by uid 65532, which a fresh named volume is not by default on some setups; if saves fail, chown it or use a bind mount with matching ownership.

Flags: `-addr` (default `:8080`), `-data` (default `./data/progress.json`).

## Test

```sh
go vet ./...
go test -race -count=1 ./...
```

Without a local Go toolchain:

```sh
docker run --rm -v "$PWD":/src -w /src golang:1.24 go test -race -count=1 ./...
```

## Design notes

- Last write wins. Each `PUT` replaces the stored entry for that (user, video) and stamps `updated_at` with server time (UTC). There is no ordering check, so a delayed request from an old position can overwrite a newer one.
- Storage is an in-memory map behind a `sync.RWMutex`, behind a small `Store` interface.
- Persistence is a JSON snapshot. It is written every 5 s, only if something changed, and once on graceful shutdown (SIGINT/SIGTERM, 10 s timeout). Writes go to a temp file in the same directory, are fsynced, then renamed over the target, and the directory is fsynced.
- If the process crashes or is killed (SIGKILL, power loss), up to 5 s of progress updates are lost. That is accepted for this project.
- A corrupt snapshot fails startup with an error naming the file. It is never silently replaced with an empty state. A missing file starts empty.
- JSON keys match case-insensitively (`encoding/json` default), so `Position_MS` is accepted. Harmless for this API, left as is.
- Graceful shutdown waits up to 10 s for in-flight requests. After a timeout, handlers still running may write after the final snapshot, and those writes are lost.
- On startup, stale `.progress-*.tmp` files from interrupted saves are removed from the data directory.
- No authentication: the `user` in the path is trusted. Fine for a demo, not for production.
- Single instance only. The snapshot file is not safe to share between processes.
