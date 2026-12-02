package main

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func TestSnapshotRoundTrip(t *testing.T) {
	path := filepath.Join(t.TempDir(), "sub", "progress.json")
	s := NewMemStore()
	base := time.Date(2026, 3, 4, 5, 6, 7, 123456789, time.UTC)
	s.Put("u1", Progress{VideoID: "bbb", PositionMS: 10, DurationMS: 100, UpdatedAt: base})
	s.Put("u1", Progress{VideoID: "tos", PositionMS: 99, DurationMS: 100, UpdatedAt: base.Add(time.Second)})
	s.Put("u2", Progress{VideoID: "bipbop", PositionMS: 5, DurationMS: 0, UpdatedAt: base.Add(time.Minute)})

	if err := s.Save(path); err != nil {
		t.Fatal(err)
	}
	loaded, err := LoadStore(path)
	if err != nil {
		t.Fatal(err)
	}
	if len(loaded.data) != len(s.data) {
		t.Fatalf("users: %d vs %d", len(loaded.data), len(s.data))
	}
	for u, m := range s.data {
		for v, p := range m {
			got, ok := loaded.Get(u, v)
			if !ok || !got.UpdatedAt.Equal(p.UpdatedAt) || got.PositionMS != p.PositionMS || got.DurationMS != p.DurationMS {
				t.Fatalf("%s/%s: got %+v want %+v", u, v, got, p)
			}
		}
	}
	if loaded.dirty {
		t.Fatal("freshly loaded store must not be dirty")
	}
	entries, _ := os.ReadDir(filepath.Dir(path))
	if len(entries) != 1 {
		t.Fatalf("temp files left behind: %v", entries)
	}
}

func TestSaveOnlyWhenDirty(t *testing.T) {
	path := filepath.Join(t.TempDir(), "p.json")
	s := NewMemStore()
	if err := s.Save(path); err != nil {
		t.Fatal(err)
	}
	if _, err := os.Stat(path); !os.IsNotExist(err) {
		t.Fatal("clean store should not write a file")
	}
	s.Put("u", Progress{VideoID: "bbb", UpdatedAt: time.Now().UTC()})
	if err := s.Save(path); err != nil {
		t.Fatal(err)
	}
	if err := os.Remove(path); err != nil {
		t.Fatal(err)
	}
	if err := s.Save(path); err != nil {
		t.Fatal(err)
	}
	if _, err := os.Stat(path); !os.IsNotExist(err) {
		t.Fatal("second save without changes should not rewrite the file")
	}
}

func TestSaveFailureKeepsDirty(t *testing.T) {
	dir := t.TempDir()
	blocker := filepath.Join(dir, "file")
	if err := os.WriteFile(blocker, []byte("x"), 0o644); err != nil {
		t.Fatal(err)
	}
	s := NewMemStore()
	s.Put("u", Progress{VideoID: "bbb", UpdatedAt: time.Now().UTC()})
	if err := s.Save(filepath.Join(blocker, "progress.json")); err == nil {
		t.Fatal("expected error")
	}
	if !s.dirty {
		t.Fatal("failed save must leave store dirty")
	}
}

func TestLoadMissingFileIsEmpty(t *testing.T) {
	s, err := LoadStore(filepath.Join(t.TempDir(), "nope.json"))
	if err != nil {
		t.Fatal(err)
	}
	if len(s.List("u")) != 0 {
		t.Fatal("expected empty store")
	}
}

func TestLoadCorruptFileFails(t *testing.T) {
	cases := map[string]string{
		"garbage":        "not json at all",
		"truncated":      `{"version":1,"entries":[{"user":"u","video_id":"bbb"`,
		"empty file":     "",
		"wrong version":  `{"version":99,"entries":[]}`,
		"empty user":     `{"version":1,"entries":[{"user":"","video_id":"bbb"}]}`,
		"empty video id": `{"version":1,"entries":[{"user":"u","video_id":""}]}`,
	}
	for name, content := range cases {
		t.Run(name, func(t *testing.T) {
			path := filepath.Join(t.TempDir(), "p.json")
			os.WriteFile(path, []byte(content), 0o644)
			s, err := LoadStore(path)
			if err == nil || s != nil {
				t.Fatalf("expected error, got store=%v err=%v", s, err)
			}
			if !strings.Contains(err.Error(), path) {
				t.Fatalf("error should name the file: %v", err)
			}
		})
	}
}

func TestPutAfterSnapshotKeepsDirty(t *testing.T) {
	s := NewMemStore()
	s.Put("u", Progress{VideoID: "bbb", UpdatedAt: time.Now().UTC()})
	if _, ok := s.snapshotIfDirty(); !ok {
		t.Fatal("expected dirty snapshot")
	}
	if s.dirty {
		t.Fatal("snapshot must clear dirty")
	}
	s.Put("u", Progress{VideoID: "tos", UpdatedAt: time.Now().UTC()})
	if !s.dirty {
		t.Fatal("put after snapshot must leave store dirty")
	}
	path := filepath.Join(t.TempDir(), "p.json")
	if err := s.Save(path); err != nil {
		t.Fatal(err)
	}
	l, err := LoadStore(path)
	if err != nil {
		t.Fatal(err)
	}
	if _, ok := l.Get("u", "tos"); !ok {
		t.Fatal("late put missing from next snapshot")
	}
}

func TestSaveSyncsAndLeavesNoTemp(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, "p.json")
	s := NewMemStore()
	s.Put("u", Progress{VideoID: "bbb", UpdatedAt: time.Now().UTC()})
	if err := s.Save(path); err != nil {
		t.Fatal(err)
	}
	e, _ := os.ReadDir(dir)
	if len(e) != 1 {
		t.Fatalf("unexpected files %v", e)
	}
}

func TestCleanStaleTemp(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, "p.json")
	for _, n := range []string{".progress-1.tmp", ".progress-2.tmp", "keep.txt", "p.json"} {
		if err := os.WriteFile(filepath.Join(dir, n), []byte("x"), 0o644); err != nil {
			t.Fatal(err)
		}
	}
	removed, err := CleanStaleTemp(path)
	if err != nil || len(removed) != 2 {
		t.Fatalf("removed=%v err=%v", removed, err)
	}
	e, _ := os.ReadDir(dir)
	if len(e) != 2 {
		t.Fatalf("remaining %v", e)
	}
}

func TestFinishedNoOverflow(t *testing.T) {
	p := Progress{PositionMS: maxMS, DurationMS: maxMS}
	if !p.finished() {
		t.Fatal("full progress at cap must be finished")
	}
	p = Progress{PositionMS: maxMS / 2, DurationMS: maxMS}
	if p.finished() {
		t.Fatal("half progress must not be finished")
	}
}
