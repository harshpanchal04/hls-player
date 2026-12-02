package main

import (
	"encoding/json"
	"fmt"
	"net/http"
	"sync"
	"testing"
)

func TestConcurrentWritesAndReads(t *testing.T) {
	h, _ := newTestServer(t)
	const n = 50
	videos := []string{"bbb", "bipbop", "tos"}
	const dur = 1_000_000

	var wg sync.WaitGroup
	stop := make(chan struct{})
	readerErrs := make(chan string, 16)

	var rwg sync.WaitGroup
	for r := 0; r < 4; r++ {
		rwg.Add(1)
		go func() {
			defer rwg.Done()
			for {
				select {
				case <-stop:
					return
				default:
				}
				rec := do(h, "GET", "/progress/shared", "")
				var list []Progress
				if rec.Code != http.StatusOK || json.Unmarshal(rec.Body.Bytes(), &list) != nil || list == nil {
					select {
					case readerErrs <- fmt.Sprintf("bad list response %d %s", rec.Code, rec.Body.String()):
					default:
					}
					return
				}
				seen := map[string]bool{}
				for i, p := range list {
					if seen[p.VideoID] {
						select {
						case readerErrs <- "duplicate video in list":
						default:
						}
						return
					}
					seen[p.VideoID] = true
					if i > 0 && list[i-1].UpdatedAt.Before(p.UpdatedAt) {
						select {
						case readerErrs <- "list not sorted by updated_at desc":
						default:
						}
						return
					}
				}
				do(h, "GET", "/progress/shared/bbb", "")
			}
		}()
	}

	for i := 1; i <= n; i++ {
		wg.Add(2)
		go func(i int) {
			defer wg.Done()
			body := fmt.Sprintf(`{"position_ms":%d,"duration_ms":%d}`, i*1000, dur)
			if rec := do(h, "PUT", "/progress/shared/bbb", body); rec.Code != 204 {
				t.Errorf("same-video put: %d", rec.Code)
			}
		}(i)
		go func(i int) {
			defer wg.Done()
			v := videos[i%len(videos)]
			body := fmt.Sprintf(`{"position_ms":%d,"duration_ms":%d}`, i*1000, dur)
			if rec := do(h, "PUT", "/progress/shared/"+v, body); rec.Code != 204 {
				t.Errorf("multi-video put: %d", rec.Code)
			}
		}(i)
	}
	wg.Wait()
	close(stop)
	rwg.Wait()
	select {
	case e := <-readerErrs:
		t.Fatal(e)
	default:
	}

	valid := map[int64]bool{}
	for i := 1; i <= n; i++ {
		valid[int64(i)*1000] = true
	}
	for _, v := range videos {
		var p Progress
		rec := do(h, "GET", "/progress/shared/"+v, "")
		if rec.Code != 200 {
			t.Fatalf("%s: status %d", v, rec.Code)
		}
		json.Unmarshal(rec.Body.Bytes(), &p)
		if !valid[p.PositionMS] || p.DurationMS != dur || p.VideoID != v {
			t.Fatalf("%s: final state %+v is not a written value", v, p)
		}
	}

	var list []Progress
	json.Unmarshal(do(h, "GET", "/progress/shared", "").Body.Bytes(), &list)
	if len(list) != len(videos) {
		t.Fatalf("list has %d entries, want %d", len(list), len(videos))
	}
	for _, p := range list {
		single, _ := newGet(h, p.VideoID)
		if !single.UpdatedAt.Equal(p.UpdatedAt) || single.PositionMS != p.PositionMS || single.DurationMS != p.DurationMS || single.VideoID != p.VideoID {
			t.Fatalf("list entry %+v differs from single GET %+v", p, single)
		}
	}
}

func newGet(h http.Handler, video string) (Progress, int) {
	rec := do(h, "GET", "/progress/shared/"+video, "")
	var p Progress
	json.Unmarshal(rec.Body.Bytes(), &p)
	return p, rec.Code
}
