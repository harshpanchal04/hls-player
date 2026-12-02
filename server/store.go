package main

import (
	"sort"
	"sync"
	"time"
)

type Progress struct {
	VideoID    string    `json:"video_id"`
	PositionMS int64     `json:"position_ms"`
	DurationMS int64     `json:"duration_ms"`
	UpdatedAt  time.Time `json:"updated_at"`
}

func (p Progress) finished() bool {
	return p.DurationMS > 0 && p.PositionMS*100 >= p.DurationMS*95
}

type Store interface {
	Put(user string, p Progress)
	Get(user, video string) (Progress, bool)
	// List returns unfinished entries for user, newest first. Never nil.
	List(user string) []Progress
}

type MemStore struct {
	mu    sync.RWMutex
	data  map[string]map[string]Progress
	dirty bool
}

func NewMemStore() *MemStore {
	return &MemStore{data: map[string]map[string]Progress{}}
}

func (s *MemStore) Put(user string, p Progress) {
	s.mu.Lock()
	defer s.mu.Unlock()
	m := s.data[user]
	if m == nil {
		m = map[string]Progress{}
		s.data[user] = m
	}
	m[p.VideoID] = p
	s.dirty = true
}

func (s *MemStore) Get(user, video string) (Progress, bool) {
	s.mu.RLock()
	defer s.mu.RUnlock()
	p, ok := s.data[user][video]
	return p, ok
}

func (s *MemStore) List(user string) []Progress {
	s.mu.RLock()
	defer s.mu.RUnlock()
	out := []Progress{}
	for _, p := range s.data[user] {
		if !p.finished() {
			out = append(out, p)
		}
	}
	sort.Slice(out, func(i, j int) bool {
		if !out[i].UpdatedAt.Equal(out[j].UpdatedAt) {
			return out[i].UpdatedAt.After(out[j].UpdatedAt)
		}
		return out[i].VideoID < out[j].VideoID
	})
	return out
}
