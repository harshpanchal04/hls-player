package main

import (
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
	"os"
	"path/filepath"
	"sort"
)

const snapshotVersion = 1

type snapshotEntry struct {
	User string `json:"user"`
	Progress
}

type snapshotFile struct {
	Version int             `json:"version"`
	Entries []snapshotEntry `json:"entries"`
}

// snapshotIfDirty returns the current contents and clears the dirty flag.
// ok is false when nothing changed since the last snapshot.
func (s *MemStore) snapshotIfDirty() (snapshotFile, bool) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if !s.dirty {
		return snapshotFile{}, false
	}
	s.dirty = false
	return s.snapshotLocked(), true
}

func (s *MemStore) snapshotLocked() snapshotFile {
	f := snapshotFile{Version: snapshotVersion, Entries: []snapshotEntry{}}
	for u, m := range s.data {
		for _, p := range m {
			f.Entries = append(f.Entries, snapshotEntry{User: u, Progress: p})
		}
	}
	sort.Slice(f.Entries, func(i, j int) bool {
		a, b := f.Entries[i], f.Entries[j]
		if a.User != b.User {
			return a.User < b.User
		}
		return a.VideoID < b.VideoID
	})
	return f
}

func (s *MemStore) markDirty() {
	s.mu.Lock()
	s.dirty = true
	s.mu.Unlock()
}

// Save writes the snapshot atomically if there are unsaved changes.
func (s *MemStore) Save(path string) error {
	f, ok := s.snapshotIfDirty()
	if !ok {
		return nil
	}
	if err := writeAtomic(path, f); err != nil {
		s.markDirty()
		return err
	}
	return nil
}

func writeAtomic(path string, f snapshotFile) error {
	dir := filepath.Dir(path)
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return err
	}
	tmp, err := os.CreateTemp(dir, ".progress-*.tmp")
	if err != nil {
		return err
	}
	tmpName := tmp.Name()
	cleanup := func(e error) error {
		tmp.Close()
		os.Remove(tmpName)
		return e
	}
	if err := json.NewEncoder(tmp).Encode(f); err != nil {
		return cleanup(err)
	}
	if err := tmp.Sync(); err != nil {
		return cleanup(err)
	}
	if err := tmp.Close(); err != nil {
		os.Remove(tmpName)
		return err
	}
	if err := os.Rename(tmpName, path); err != nil {
		os.Remove(tmpName)
		return err
	}
	d, err := os.Open(dir)
	if err != nil {
		return err
	}
	if err := d.Sync(); err != nil {
		d.Close()
		return err
	}
	return d.Close()
}

// CleanStaleTemp removes leftover temp files from interrupted saves.
func CleanStaleTemp(path string) ([]string, error) {
	matches, err := filepath.Glob(filepath.Join(filepath.Dir(path), ".progress-*.tmp"))
	if err != nil {
		return nil, err
	}
	var removed []string
	var firstErr error
	for _, m := range matches {
		if err := os.Remove(m); err != nil {
			if firstErr == nil {
				firstErr = err
			}
			continue
		}
		removed = append(removed, m)
	}
	return removed, firstErr
}

// LoadStore reads a snapshot. A missing file yields an empty store; a
// corrupt file is an error.
func LoadStore(path string) (*MemStore, error) {
	s := NewMemStore()
	b, err := os.ReadFile(path)
	if errors.Is(err, fs.ErrNotExist) {
		return s, nil
	}
	if err != nil {
		return nil, err
	}
	var f snapshotFile
	if err := json.Unmarshal(b, &f); err != nil {
		return nil, fmt.Errorf("snapshot %s is corrupt: %w", path, err)
	}
	if f.Version != snapshotVersion {
		return nil, fmt.Errorf("snapshot %s has unsupported version %d", path, f.Version)
	}
	for _, e := range f.Entries {
		if e.User == "" || e.VideoID == "" {
			return nil, fmt.Errorf("snapshot %s is corrupt: entry with empty user or video_id", path)
		}
		m := s.data[e.User]
		if m == nil {
			m = map[string]Progress{}
			s.data[e.User] = m
		}
		m[e.VideoID] = e.Progress
	}
	return s, nil
}
