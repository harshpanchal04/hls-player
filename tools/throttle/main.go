// Command throttle is a bandwidth-limited reverse proxy for measuring HLS
// playback under controlled network conditions.
//
// All responses share one token bucket, so the configured rate is the total
// link capacity (like a real access link), not a per-connection cap. Each
// request also waits a fixed latency before the upstream fetch.
//
// Change conditions at runtime without restarting:
//
//	curl 'localhost:9090/_net?kbps=1500&latency_ms=150'   (kbps=0 = unlimited)
package main

import (
	"context"
	"flag"
	"fmt"
	"io"
	"log"
	"net/http"
	"strconv"
	"sync"
	"time"
)

// bucket is a token bucket measured in bytes. rate 0 means unlimited.
type bucket struct {
	mu      sync.Mutex
	rate    float64 // bytes per second
	tokens  float64
	last    time.Time
	latency time.Duration
}

func (b *bucket) set(kbps int, latency time.Duration) {
	b.mu.Lock()
	defer b.mu.Unlock()
	b.rate = float64(kbps) * 1000 / 8
	b.tokens = 0
	b.last = time.Now()
	b.latency = latency
}

func (b *bucket) getLatency() time.Duration {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.latency
}

// take blocks until n bytes may be sent, or ctx ends.
func (b *bucket) take(ctx context.Context, n int) error {
	for {
		b.mu.Lock()
		if b.rate == 0 {
			b.mu.Unlock()
			return nil
		}
		now := time.Now()
		b.tokens += now.Sub(b.last).Seconds() * b.rate
		b.last = now
		if burst := b.rate / 10; b.tokens > burst { // at most 100 ms of burst
			b.tokens = burst
		}
		if b.tokens >= float64(n) {
			b.tokens -= float64(n)
			b.mu.Unlock()
			return nil
		}
		wait := time.Duration((float64(n) - b.tokens) / b.rate * float64(time.Second))
		b.mu.Unlock()
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(wait):
		}
	}
}

func main() {
	addr := flag.String("addr", ":9090", "listen address")
	upstream := flag.String("upstream", "https://devstreaming-cdn.apple.com", "origin base URL")
	kbps := flag.Int("kbps", 0, "initial link rate in kbit/s (0 = unlimited)")
	lat := flag.Int("latency_ms", 0, "initial per-request latency")
	flag.Parse()

	b := &bucket{}
	b.set(*kbps, time.Duration(*lat)*time.Millisecond)
	client := &http.Client{Timeout: 60 * time.Second}

	mux := http.NewServeMux()
	mux.HandleFunc("GET /_net", func(w http.ResponseWriter, r *http.Request) {
		k, err1 := strconv.Atoi(r.URL.Query().Get("kbps"))
		l, err2 := strconv.Atoi(r.URL.Query().Get("latency_ms"))
		if err1 != nil || err2 != nil || k < 0 || l < 0 {
			http.Error(w, "need kbps>=0 and latency_ms>=0", http.StatusBadRequest)
			return
		}
		b.set(k, time.Duration(l)*time.Millisecond)
		log.Printf("net: kbps=%d latency_ms=%d", k, l)
		fmt.Fprintf(w, "kbps=%d latency_ms=%d\n", k, l)
	})
	mux.HandleFunc("GET /", func(w http.ResponseWriter, r *http.Request) {
		select {
		case <-r.Context().Done():
			return
		case <-time.After(b.getLatency()):
		}
		req, err := http.NewRequestWithContext(r.Context(), http.MethodGet, *upstream+r.URL.RequestURI(), nil)
		if err != nil {
			http.Error(w, err.Error(), http.StatusBadRequest)
			return
		}
		if rg := r.Header.Get("Range"); rg != "" {
			req.Header.Set("Range", rg)
		}
		resp, err := client.Do(req)
		if err != nil {
			http.Error(w, err.Error(), http.StatusBadGateway)
			return
		}
		defer resp.Body.Close()
		for _, h := range []string{"Content-Type", "Content-Length", "Content-Range", "Accept-Ranges"} {
			if v := resp.Header.Get(h); v != "" {
				w.Header().Set(h, v)
			}
		}
		w.WriteHeader(resp.StatusCode)
		buf := make([]byte, 16*1024)
		for {
			n, rerr := resp.Body.Read(buf)
			if n > 0 {
				if b.take(r.Context(), n) != nil {
					return
				}
				if _, werr := w.Write(buf[:n]); werr != nil {
					return
				}
			}
			if rerr == io.EOF {
				return
			}
			if rerr != nil {
				return
			}
		}
	})
	log.Printf("throttle on %s -> %s", *addr, *upstream)
	log.Fatal(http.ListenAndServe(*addr, mux))
}
