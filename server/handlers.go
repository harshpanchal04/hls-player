package main

import (
	"encoding/json"
	"errors"
	"io"
	"log/slog"
	"net/http"
	"time"
)

const (
	maxBodyBytes = 4 << 10
	maxMS        = 7 * 24 * 60 * 60 * 1000
)

type API struct {
	store Store
	now   func() time.Time
}

func NewHandler(store Store, logger *slog.Logger) http.Handler {
	a := &API{store: store, now: func() time.Time { return time.Now().UTC() }}
	return logging(logger, a.routes())
}

func (a *API) routes() *http.ServeMux {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		w.Write([]byte("ok"))
	})
	mux.HandleFunc("GET /catalog", a.getCatalog)
	mux.HandleFunc("PUT /progress/{user}/{video}", a.putProgress)
	mux.HandleFunc("GET /progress/{user}/{video}", a.getProgress)
	mux.HandleFunc("GET /progress/{user}", a.listProgress)
	return mux
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	json.NewEncoder(w).Encode(v)
}

func writeErr(w http.ResponseWriter, status int, msg string) {
	writeJSON(w, status, map[string]string{"error": msg})
}

func validID(s string) bool {
	if s == "" || len(s) > 64 {
		return false
	}
	for _, c := range s {
		switch {
		case c >= 'a' && c <= 'z', c >= 'A' && c <= 'Z', c >= '0' && c <= '9', c == '_', c == '-':
		default:
			return false
		}
	}
	return true
}

func (a *API) getCatalog(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, catalog)
}

type putBody struct {
	PositionMS *int64 `json:"position_ms"`
	DurationMS *int64 `json:"duration_ms"`
}

// putProgress is last-write-wins: the most recent request replaces the stored entry.
func (a *API) putProgress(w http.ResponseWriter, r *http.Request) {
	user, video := r.PathValue("user"), r.PathValue("video")
	if !validID(user) {
		writeErr(w, http.StatusBadRequest, "invalid user: must be 1-64 chars of [A-Za-z0-9_-]")
		return
	}
	if !validID(video) {
		writeErr(w, http.StatusBadRequest, "invalid video: must be 1-64 chars of [A-Za-z0-9_-]")
		return
	}
	if !videoExists(video) {
		writeErr(w, http.StatusNotFound, "video not found")
		return
	}
	r.Body = http.MaxBytesReader(w, r.Body, maxBodyBytes)
	dec := json.NewDecoder(r.Body)
	dec.DisallowUnknownFields()
	var b putBody
	if err := dec.Decode(&b); err != nil {
		var mbe *http.MaxBytesError
		if errors.As(err, &mbe) {
			writeErr(w, http.StatusRequestEntityTooLarge, "request body too large (max 4096 bytes)")
			return
		}
		writeErr(w, http.StatusBadRequest, "invalid JSON body: "+err.Error())
		return
	}
	if err := dec.Decode(&struct{}{}); err != io.EOF {
		var mbe *http.MaxBytesError
		if errors.As(err, &mbe) {
			writeErr(w, http.StatusRequestEntityTooLarge, "request body too large (max 4096 bytes)")
			return
		}
		writeErr(w, http.StatusBadRequest, "invalid JSON body: trailing data")
		return
	}
	if b.PositionMS == nil || b.DurationMS == nil {
		writeErr(w, http.StatusBadRequest, "position_ms and duration_ms are required")
		return
	}
	pos, dur := *b.PositionMS, *b.DurationMS
	if pos < 0 {
		writeErr(w, http.StatusBadRequest, "position_ms must be >= 0")
		return
	}
	if dur < 0 {
		writeErr(w, http.StatusBadRequest, "duration_ms must be >= 0")
		return
	}
	if dur > 0 && pos > dur {
		writeErr(w, http.StatusBadRequest, "position_ms must be <= duration_ms")
		return
	}
	if pos > maxMS || dur > maxMS {
		writeErr(w, http.StatusBadRequest, "position_ms and duration_ms must be <= 604800000 (7 days)")
		return
	}
	a.store.Put(user, Progress{VideoID: video, PositionMS: pos, DurationMS: dur, UpdatedAt: a.now()})
	w.WriteHeader(http.StatusNoContent)
}

func (a *API) getProgress(w http.ResponseWriter, r *http.Request) {
	user, video := r.PathValue("user"), r.PathValue("video")
	if !validID(user) || !validID(video) {
		writeErr(w, http.StatusBadRequest, "invalid user or video")
		return
	}
	p, ok := a.store.Get(user, video)
	if !ok {
		writeErr(w, http.StatusNotFound, "no progress recorded")
		return
	}
	writeJSON(w, http.StatusOK, p)
}

func (a *API) listProgress(w http.ResponseWriter, r *http.Request) {
	user := r.PathValue("user")
	if !validID(user) {
		writeErr(w, http.StatusBadRequest, "invalid user")
		return
	}
	writeJSON(w, http.StatusOK, a.store.List(user))
}

type statusWriter struct {
	http.ResponseWriter
	status int
}

func (s *statusWriter) WriteHeader(code int) {
	s.status = code
	s.ResponseWriter.WriteHeader(code)
}

func logging(l *slog.Logger, next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		sw := &statusWriter{ResponseWriter: w, status: http.StatusOK}
		next.ServeHTTP(sw, r)
		l.Info("request", "method", r.Method, "path", r.URL.Path, "status", sw.status, "duration", time.Since(start))
	})
}
