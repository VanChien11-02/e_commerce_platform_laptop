# TV2 — Quote maintenance and delivery policy configuration

User authorized remaining task3 after QR and Google integration. Continue feature/tv2-voucher-admin from34e38f7; no push/merge. User previously opted out of repeated questions. Keep existing fees/ETA as the reviewable sample baseline already used; do not claim the team approved commercial rates. No new lab or customer UI scope. Use inline Superpowers TDD, one design check and final fresh review. Graphify unavailable, direct source tracing.

## Delivery configuration

Move merchant tariff constants into immutable validated DeliveryTariffs loaded from backend env/YAML. Preserve defaults: pickup0/store-ready ETA; STANDARD20,000 first5,000m +3,000/ceil extra km, max50,000m, ETA1–2 ngày; EXPRESS35,000 first3,000m +5,000/ceil extra km, max20,000m, ETA2–4 giờ. Configure base fee, included meters, extra/km, max distance and ETA for each home method plus pickup ETA. Require positive home fees/steps,0<=included<=max<=1,000,000m, nonblank bounded labels, safe integer maximum fee. Invalid configuration fails startup with non-sensitive messages.

Effective policyVersion includes the configured human version plus SHA-256 fingerprint of canonical tariff values/ETAs, origin display address, provider and origin place ID (never API key). Any pricing/ETA/origin identity change therefore rejects an old unused quote even if operator forgot to bump the human version. Existing placed order snapshots remain immutable; same-key replay stays before policy validation. Keep original raw version validation. Document one-time quote refresh on deployment of fingerprinting. TTL changes affect new quotes only. Google null-distance tariff-grid checks use the same tariff settings, not duplicated constants.

## Cleanup policy and transaction

Delete only checkout_quotes where order_id IS NULL and expires_at is at/before DB-now minus retentionHours (default24, range1–720). Keep all consumed quotes permanently in this task because requestKey replay validates their issued payload even after TTL. No deletion of orders, cart, vouchers, stock or histories. Existing V7 partial expiry index suffices; no migration.

Each run is one bounded batch (default200,1–1000) in its own REQUIRES_NEW/READ_COMMITTED transaction. Compute cutoff once from PostgreSQL clock_timestamp, not application/test/customer clock. Use ordered candidates expires_at,id LIMIT batch FOR UPDATE SKIP LOCKED, then DELETE with order_id IS NULL and cutoff predicates rechecked. Never acquire buyer/voucher/SKU locks. This prevents blocking checkout or another worker; concurrent cleanup workers delete disjoint rows. Locked rows are left for next run. No unbounded loop to drain a backlog. An expired unused quote removed by retention returns existing CHECKOUT_QUOTE_NOT_FOUND; its cart/order remains unchanged.

Defaults: scheduler enabled, hourly fixed delay and first run delayed by one full interval; interval60,000–86,400,000ms. Enabled flag controls automation, manual admin operations remain available. Profile it disables automation to keep HTTP tests deterministic. Independent checkout scheduling must not accidentally activate QR expiry when PAYMENT_SCHEDULER_ENABLED=false: guard QrExpiryScheduler registration by its own flag, and test all scheduler flag combinations. Preserve existing QR behavior when enabled.

Job logs counts/cutoff only, no quote IDs, payloads, addresses or bank data; catches failures and allows subsequent scheduled runs. Last-run summary is in-memory per process, not a distributed audit log. Database row locking handles multiple instances safely; per-process last results are informational.

## Admin visibility

GET /api/v1/admin/checkout/maintenance returns cleanup config, DB asOf/cutoff, aggregate eligible unused-expired count, last-run summary if present, effective policyVersion and current merchant tariffs. No user/quote IDs, Google key or origin place ID.

POST /api/v1/admin/checkout/quotes/cleanup requires JSON {dryRun:true|false}, JWT ADMIN and CSRF; no missing/default destructive flag. dryRun=true counts eligibility and returns deleted0 without row mutation; false removes at most one batch under the same cutoff policy. Responses include dryRun, scannedAt/cutoff, eligibleBefore, deleted and eligibleAfter. Dry-run estimate/count is informational under concurrent traffic, not a guarantee every eligible row is unlocked. Reject unknown fields and non-boolean inputs. No frontend/admin page required; Swagger/API plus report makes result reviewable.

## Evidence

Unit tests for unchanged/default/custom tariff math and ETA, invalid/overflow config, fingerprint changes on fee/ETA/origin ID but not key rotation, Google grid validation, cleanup settings and job failure handling/registration flags.

PostgreSQL HTTP tests for role/CSRF/required dryRun, aggregate response secrecy, exact retention boundary and batch cap, valid/recent-expired/consumed preservation, idempotent rerun, skip-locked eligible row under real lock, concurrent workers, and consumed quote replay/recovery after cleanup (including stale policy/expiry). Verify dry-run and scheduler registration via actual calls, not just SQL text. Preserve COD/QR/Google checkout regression suites.

Full backend verify/frontend build/regressions and compose config after changes; no new bank/Google live calls. Report with one diagram, sample admin request/responses from isolated fixtures and config table; main preview only restored, no manual deletion against shared preview data. Final fresh read-only review, fix Important/Critical with regression, local commit only.
