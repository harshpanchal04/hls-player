package main

import (
	"encoding/json"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

func newTestServer(t *testing.T) (http.Handler, *MemStore) {
	t.Helper()
	s := NewMemStore()
	return NewHandler(s, slog.New(slog.NewTextHandler(io.Discard, nil))), s
}

func do(h http.Handler, method, target, body string) *httptest.ResponseRecorder {
	var rd io.Reader
	if body != "" {
		rd = strings.NewReader(body)
	}
	req := httptest.NewRequest(method, target, rd)
	rec := httptest.NewRecorder()
	h.ServeHTTP(rec, req)
	return rec
}

func TestHealthzAndCatalog(t *testing.T) {
	h, _ := newTestServer(t)
	rec := do(h, "GET", "/healthz", "")
	if rec.Code != 200 || rec.Body.String() != "ok" {
		t.Fatalf("healthz: %d %q", rec.Code, rec.Body.String())
	}
	rec = do(h, "GET", "/catalog", "")
	if rec.Code != 200 {
		t.Fatalf("catalog status %d", rec.Code)
	}
	var vs []Video
	if err := json.Unmarshal(rec.Body.Bytes(), &vs); err != nil {
		t.Fatal(err)
	}
	if len(vs) != 4 || vs[0].ID != "bbb" || vs[1].ID != "bipbop" || vs[2].ID != "bipbop-throttled" || vs[3].ID != "tos" {
		t.Fatalf("unexpected catalog: %+v", vs)
	}
	for _, v := range vs {
		if v.HLSURL == "" || v.Title == "" {
			t.Fatalf("incomplete video %+v", v)
		}
	}
	if !strings.Contains(rec.Body.String(), `"thumbnail_url":""`) || !strings.Contains(rec.Body.String(), `"duration_ms":0`) {
		t.Fatalf("expected empty thumbnail and zero duration fields: %s", rec.Body.String())
	}
}

func TestPutProgress(t *testing.T) {
	long := strings.Repeat("a", 65)
	ok64 := strings.Repeat("a", 64)
	cases := []struct {
		name   string
		target string
		body   string
		status int
		errSub string
	}{
		{"ok", "/progress/u1/bbb", `{"position_ms":1000,"duration_ms":60000}`, 204, ""},
		{"ok unknown duration", "/progress/u1/bbb", `{"position_ms":1000,"duration_ms":0}`, 204, ""},
		{"ok 64 char user", "/progress/" + ok64 + "/bbb", `{"position_ms":1,"duration_ms":2}`, 204, ""},
		{"ok pos equals duration", "/progress/u1/bbb", `{"position_ms":5,"duration_ms":5}`, 204, ""},
		{"user too long", "/progress/" + long + "/bbb", `{"position_ms":1,"duration_ms":2}`, 400, "invalid user"},
		{"user bad chars", "/progress/u%201/bbb", `{"position_ms":1,"duration_ms":2}`, 400, "invalid user"},
		{"user bad dot", "/progress/u.1/bbb", `{"position_ms":1,"duration_ms":2}`, 400, "invalid user"},
		{"video too long", "/progress/u1/" + long, `{"position_ms":1,"duration_ms":2}`, 400, "invalid video"},
		{"video bad chars", "/progress/u1/b$b", `{"position_ms":1,"duration_ms":2}`, 400, "invalid video"},
		{"video unknown", "/progress/u1/nope", `{"position_ms":1,"duration_ms":2}`, 404, "video not found"},
		{"negative position", "/progress/u1/bbb", `{"position_ms":-1,"duration_ms":2}`, 400, "position_ms must be >= 0"},
		{"negative duration", "/progress/u1/bbb", `{"position_ms":1,"duration_ms":-2}`, 400, "duration_ms must be >= 0"},
		{"position beyond duration", "/progress/u1/bbb", `{"position_ms":3,"duration_ms":2}`, 400, "position_ms must be <= duration_ms"},
		{"missing position", "/progress/u1/bbb", `{"duration_ms":2}`, 400, "required"},
		{"missing duration", "/progress/u1/bbb", `{"position_ms":2}`, 400, "required"},
		{"unknown field", "/progress/u1/bbb", `{"position_ms":1,"duration_ms":2,"extra":1}`, 400, "unknown field"},
		{"malformed json", "/progress/u1/bbb", `{"position_ms":`, 400, "invalid JSON"},
		{"empty body", "/progress/u1/bbb", ``, 400, "invalid JSON"},
		{"wrong type", "/progress/u1/bbb", `{"position_ms":"x","duration_ms":2}`, 400, "invalid JSON"},
		{"trailing data", "/progress/u1/bbb", `{"position_ms":1,"duration_ms":2}{}`, 400, "trailing"},
		{"trailing bracket", "/progress/u1/bbb", `{"position_ms":1,"duration_ms":2}]`, 400, "invalid JSON"},
		{"trailing brace", "/progress/u1/bbb", `{"position_ms":1,"duration_ms":2}}`, 400, "invalid JSON"},
		{"position above cap", "/progress/u1/bbb", `{"position_ms":50000000000000000,"duration_ms":100000000000000000}`, 400, "604800000"},
		{"duration above cap", "/progress/u1/bbb", `{"position_ms":1,"duration_ms":604800001}`, 400, "604800000"},
		{"at cap", "/progress/u1/bbb", `{"position_ms":604800000,"duration_ms":604800000}`, 204, ""},
		{"body too large", "/progress/u1/bbb", `{"position_ms":1,"duration_ms":2,"pad":"` + strings.Repeat("x", 5000) + `"}`, 413, "too large"},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			h, _ := newTestServer(t)
			rec := do(h, "PUT", c.target, c.body)
			if rec.Code != c.status {
				t.Fatalf("status %d want %d, body %s", rec.Code, c.status, rec.Body.String())
			}
			if c.status == 204 {
				if rec.Body.Len() != 0 {
					t.Fatalf("204 with body %q", rec.Body.String())
				}
				return
			}
			var e map[string]string
			if err := json.Unmarshal(rec.Body.Bytes(), &e); err != nil {
				t.Fatalf("error body not JSON: %v: %s", err, rec.Body.String())
			}
			if !strings.Contains(e["error"], c.errSub) {
				t.Fatalf("error %q does not contain %q", e["error"], c.errSub)
			}
		})
	}
}

func TestInvalidPutDoesNotStore(t *testing.T) {
	h, s := newTestServer(t)
	do(h, "PUT", "/progress/u1/bbb", `{"position_ms":9,"duration_ms":2}`)
	if _, ok := s.Get("u1", "bbb"); ok {
		t.Fatal("invalid request stored data")
	}
}

func TestGetProgress(t *testing.T) {
	h, _ := newTestServer(t)
	before := time.Now().UTC().Add(-time.Second)
	do(h, "PUT", "/progress/u1/bbb", `{"position_ms":1234,"duration_ms":60000}`)

	rec := do(h, "GET", "/progress/u1/bbb", "")
	if rec.Code != 200 {
		t.Fatalf("status %d", rec.Code)
	}
	var p Progress
	if err := json.Unmarshal(rec.Body.Bytes(), &p); err != nil {
		t.Fatal(err)
	}
	if p.VideoID != "bbb" || p.PositionMS != 1234 || p.DurationMS != 60000 {
		t.Fatalf("unexpected %+v", p)
	}
	if p.UpdatedAt.Before(before) || p.UpdatedAt.Location() != time.UTC {
		t.Fatalf("bad updated_at %v", p.UpdatedAt)
	}

	for _, c := range []struct {
		name, target string
		status       int
	}{
		{"no record", "/progress/u1/tos", 404},
		{"other user", "/progress/u2/bbb", 404},
		{"bad user", "/progress/u$/bbb", 400},
		{"bad video", "/progress/u1/b$b", 400},
	} {
		t.Run(c.name, func(t *testing.T) {
			rec := do(h, "GET", c.target, "")
			if rec.Code != c.status {
				t.Fatalf("status %d want %d", rec.Code, c.status)
			}
			var e map[string]string
			if json.Unmarshal(rec.Body.Bytes(), &e) != nil || e["error"] == "" {
				t.Fatalf("expected JSON error: %s", rec.Body.String())
			}
		})
	}
}

func TestLastWriteWins(t *testing.T) {
	h, _ := newTestServer(t)
	do(h, "PUT", "/progress/u1/bbb", `{"position_ms":5000,"duration_ms":60000}`)
	do(h, "PUT", "/progress/u1/bbb", `{"position_ms":1000,"duration_ms":60000}`)
	var p Progress
	json.Unmarshal(do(h, "GET", "/progress/u1/bbb", "").Body.Bytes(), &p)
	if p.PositionMS != 1000 {
		t.Fatalf("want 1000 got %d", p.PositionMS)
	}
}

func TestListProgress(t *testing.T) {
	s := NewMemStore()
	base := time.Date(2026, 1, 1, 12, 0, 0, 0, time.UTC)
	s.Put("u1", Progress{VideoID: "bbb", PositionMS: 10, DurationMS: 100, UpdatedAt: base})
	s.Put("u1", Progress{VideoID: "bipbop", PositionMS: 50, DurationMS: 100, UpdatedAt: base.Add(2 * time.Minute)})
	s.Put("u1", Progress{VideoID: "tos", PositionMS: 95, DurationMS: 100, UpdatedAt: base.Add(5 * time.Minute)})
	s.Put("u2", Progress{VideoID: "bbb", PositionMS: 10, DurationMS: 100, UpdatedAt: base})
	h := NewHandler(s, slog.New(slog.NewTextHandler(io.Discard, nil)))

	rec := do(h, "GET", "/progress/u1", "")
	if rec.Code != 200 {
		t.Fatalf("status %d", rec.Code)
	}
	var got []Progress
	json.Unmarshal(rec.Body.Bytes(), &got)
	if len(got) != 2 || got[0].VideoID != "bipbop" || got[1].VideoID != "bbb" {
		t.Fatalf("want [bipbop bbb] (tos finished), got %+v", got)
	}

	rec = do(h, "GET", "/progress/nobody", "")
	if rec.Code != 200 || strings.TrimSpace(rec.Body.String()) != "[]" {
		t.Fatalf("empty list: %d %q", rec.Code, rec.Body.String())
	}
	if rec := do(h, "GET", "/progress/bad$user", ""); rec.Code != 400 {
		t.Fatalf("bad user: %d", rec.Code)
	}
}

func TestFinishedThreshold(t *testing.T) {
	cases := []struct {
		name     string
		pos, dur int64
		finished bool
	}{
		{"94.9 percent", 949, 1000, false},
		{"exactly 95 percent", 950, 1000, true},
		{"100 percent", 1000, 1000, true},
		{"unknown duration never finished", 999999, 0, false},
		{"zero position", 0, 1000, false},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			s := NewMemStore()
			s.Put("u", Progress{VideoID: "bbb", PositionMS: c.pos, DurationMS: c.dur, UpdatedAt: time.Now()})
			if got := len(s.List("u")) == 0; got != c.finished {
				t.Fatalf("finished=%v want %v", got, c.finished)
			}
		})
	}
}

func TestMethodAndRouteErrors(t *testing.T) {
	h, _ := newTestServer(t)
	for _, c := range []struct {
		method, target string
		status         int
	}{
		{"POST", "/catalog", 405},
		{"DELETE", "/progress/u1/bbb", 405},
		{"GET", "/nope", 404},
	} {
		if rec := do(h, c.method, c.target, ""); rec.Code != c.status {
			t.Errorf("%s %s: %d want %d", c.method, c.target, rec.Code, c.status)
		}
	}
}
