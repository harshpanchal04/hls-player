# AI review log

A log of review findings from coding agents and independent reviewers, and what I did with each: accepted, changed or rejected, and why.

| Date | Area | Suggestion | Decision | Why | Evidence (test/commit) |
|------|------|------------|----------|-----|------------------------|
| 2026-12-03 | server | Fsync the directory after rename so the snapshot survives power loss | Accepted | Rename is not durable until the directory entry is synced | Code review of writeAtomic in snapshot.go (a unit test cannot observe a directory fsync; TestSaveSyncsAndLeavesNoTemp only checks no temp file remains) |
| 2026-12-03 | server | Cap position_ms and duration_ms at 7 days to avoid int64 overflow in the finished check | Accepted | pos*100 and dur*95 overflow for huge values and could mis-hide items | TestPutProgress (cases: position/duration above cap), TestFinishedNoOverflow |
| 2026-12-03 | server | Detect trailing JSON data with a second Decode, not dec.More() | Changed | dec.More() misses a stray closing bracket or brace | TestPutProgress (trailing data cases) |
| 2026-12-03 | server | Return 413 for oversized bodies | Accepted | Correct status for payload too large | TestPutProgress (body too large) |
| 2026-12-03 | server | Stop signal handling after first signal, handle final Save error, document late writes after shutdown timeout | Accepted | Second Ctrl+C should kill; a failed final save must not be silent | Manual review of main.go; README design notes |
| 2026-12-03 | server | Test that a Put after the snapshot copy leaves the store dirty | Accepted | Guards against losing writes that race with a save | TestPutAfterSnapshotKeepsDirty |
| 2026-12-03 | server | Remove stale .progress-*.tmp files at startup | Accepted | A crash between create and rename leaves temp files behind | TestCleanStaleTemp |
| 2026-12-03 | server | JSON keys match case-insensitively (encoding/json default) | Rejected for now | Stdlib behaviour, harmless for this API; documented in server README | n/a |
