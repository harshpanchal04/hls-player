package main

import (
	"context"
	"errors"
	"flag"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"
)

func main() {
	addr := flag.String("addr", ":8080", "listen address")
	data := flag.String("data", "./data/progress.json", "snapshot file path")
	flag.Parse()

	logger := slog.New(slog.NewTextHandler(os.Stderr, nil))

	if removed, err := CleanStaleTemp(*data); err != nil {
		logger.Warn("stale temp cleanup failed", "error", err)
	} else if len(removed) > 0 {
		logger.Info("removed stale temp files", "files", removed)
	}

	store, err := LoadStore(*data)
	if err != nil {
		logger.Error("cannot load snapshot; refusing to start", "error", err)
		os.Exit(1)
	}

	srv := &http.Server{
		Addr:              *addr,
		Handler:           NewHandler(store, logger),
		ReadHeaderTimeout: 5 * time.Second,
	}

	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()

	saverDone := make(chan struct{})
	go func() {
		defer close(saverDone)
		t := time.NewTicker(5 * time.Second)
		defer t.Stop()
		for {
			select {
			case <-t.C:
				if err := store.Save(*data); err != nil {
					logger.Error("snapshot save failed", "error", err)
				}
			case <-ctx.Done():
				return
			}
		}
	}()

	errCh := make(chan error, 1)
	go func() { errCh <- srv.ListenAndServe() }()
	logger.Info("listening", "addr", *addr, "data", *data)

	select {
	case err := <-errCh:
		if !errors.Is(err, http.ErrServerClosed) {
			logger.Error("server failed", "error", err)
			stop()
			<-saverDone
			if err := store.Save(*data); err != nil {
				logger.Error("final snapshot failed", "error", err)
			}
			os.Exit(1)
		}
	case <-ctx.Done():
	}
	stop()

	shCtx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	if err := srv.Shutdown(shCtx); err != nil {
		logger.Error("shutdown", "error", err)
	}
	<-saverDone
	if err := store.Save(*data); err != nil {
		logger.Error("final snapshot failed", "error", err)
		os.Exit(1)
	}
	logger.Info("stopped")
}
