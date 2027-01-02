# Quote Maintenance Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans inline, one whole-change reviewer at end.

**Goal:** Validated versioned delivery tariff config and bounded safe cleanup of stale unused quotes with admin visibility.
**Architecture:** Immutable merchant tariffs/fingerprint feed existing DeliveryPolicy. Separate cleanup transaction uses DB clock, expiry partial index and SKIP LOCKED. Conditional scheduler and ADMIN dry-run/run APIs expose aggregate results only.
**Tech Stack:** Spring/JDBC/PostgreSQL, existing JWT/CSRF and scheduling, Java config hashing.
**Spec:** docs/superpowers/specs/2027-01-02-tv2-quote-maintenance-design.md

## Global Constraints
- Continue feature/tv2-voucher-admin base34e38f7; no push/merge; no Ponytail/Graphify, direct trace.
- Preserve sample tariff defaults; do not claim commercial team approval. Changes fingerprint policy; placed snapshots/replay preserved.
- Only unconsumed quotes expired longer than retention24h default; consumed quote payloads retained for replay. No other business data deletion.
- One batch200 default, own transaction, DB clock, SKIP LOCKED; no buyer/voucher/SKU locks and no unbounded sweep.
- Automation default hourly with first full interval delay, independently conditional; it disabled. Manual POST requires explicit dryRun flag + ADMIN/CSRF.
- Aggregate monitoring only, no secrets/PII in status or logs; no manual cleanup of shared preview for demonstration.

## Review Focus
1. Consumed/referenced quote and replay/recovery data cannot be purged, including concurrent checkout/cleanup.
2. Boundary/cutoff/batch/SKIP LOCKED and scheduler flags work under real DB concurrency; no surprise QR scheduling.
3. Config validation/fingerprint prevents stale policy acceptance for both fixture and Google while preserving same-key replay.
4. Admin dry-run/permissions/CSRF/required boolean and status don't leak key/address/payload.
5. Default tariff/COD/QR/Google/legacy behavior remains compatible; docs distinguish sample decisions from approved commercial policy.

### Task1: Tariff configuration and policy version
- [x] Write default/custom/invalid/fingerprint tests and observe RED.
- [x] Implement immutable tariff config + effective fingerprint; remove duplicated rate constants and expose safe config summary.
- [x] Affected policy/checkout tests GREEN.

### Task2: Cleanup and admin APIs
- [x] Write PostgreSQL HTTP tests for boundaries, consumed/valid retention, batch/dry-run, replay, roles/CSRF, real locks/concurrency; observe RED.
- [x] Implement validated settings, bounded repository delete, transactional service/status, admin endpoints and conditional job; guard QR registration.
- [x] Scheduler unit flag/failure tests and focused HTTP GREEN.

### Task3: Verification and handoff
- [x] Config/YAML/Compose/env examples and report diagram/sample results; preserve previous configuration entries.
- [x] Full backend verify, frontend regression/build and compose checks; actual acceptance evidence from isolated DB.
- [x] Fresh read-only final review, Important/Critical regression fixes, local commit and restore preview. No push/merge.

Final reviewer found no Critical/Important/Minor issues. Live Google/bank checks remain deferred without credentials; the Archify HTML is finalized after this local commit to pin its source excerpts to committed bytes.
