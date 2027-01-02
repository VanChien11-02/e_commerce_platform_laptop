# Google Delivery Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans inline, one whole-change reviewer at end.

**Goal:** Backend Google address/road routing integration with bounded cost and safe checkout pricing.
**Architecture:** Inject provider factory; fixed-endpoint Google client/geocode+routes resolver and local budget; existing transaction/quote pipeline stays authoritative. Google distance stays transient, merchant fee persists.
**Tech Stack:** Spring/PostgreSQL, Apache HttpClient5/Jackson, React/Query/TypeScript, local HTTP doubles.
**Spec:** docs/superpowers/specs/2027-01-02-tv2-google-delivery-design.md

## Global Constraints

- Continue feature/tv2-voucher-admin base86711d8, no push/merge; no Ponytail, Graphify unavailable, trace actual source.
- No live Google key available: no billed request, no assertion of live Google success. Fixed HTTPS production URLs; key only backend env.
- GOOGLE fails startup without key/origin ID; NONE/FIXTURE behavior preserved. Never fallback to free/fixture.
- Positive integral road distance, precise VN address; no automatic retries or redirect. Timeout/body/budget/concurrency bounded.
- Google raw content/distance not persisted in quote/order; merchant fee/user address snapshots and version retain authoritative replay.
- Explicit Google address check, attribution, no per-keystroke requests; old options/quote invalidate immediately on edit.

## Review Focus

1. Address precision/country and route numeric validation fail closed; errors do not expose key/URL/body.
2. Budgets/concurrency/timeouts/body bounds cannot be bypassed by failures/redirects; fixed production URLs avoid key exfiltration.
3. Google raw distance never enters DB snapshots; fee/context/version/replay still trustworthy with null distance.
4. Explicit check truly gates options and quote after edits, including stale/out-of-order responses; pickup independent.
5. Config separation, attribution/privacy notes and honest no-live-key evidence; COD/QR/fixture regressions remain green.

### Task1: Provider contracts and bounded Google client
- [x] Write local HTTP/settings/budget tests, observe RED.
- [x] Implement settings/client/resolver/budget and provider factory injection; map failures without sensitive output.
- [x] GREEN unit contracts; update policy/TV3 validation and add redaction/grid tests.

### Task2: Checkout integration and UI
- [x] HTTP PostgreSQL tests for synthetic Google options->quote->order, null stored distance, failure rollback/no upstream at place; observe RED then implement.
- [x] Frontend explicit check/attribution/invalidation tests RED then wire selection/query gating, preserve fixture/COD/QR.
- [x] Config examples/compose mappings/docs; full backend verify and frontend suite/build.

### Task3: Acceptance and final review
- [x] Browser with synthetic local upstream, inspect real HTTP/UI/persisted fee and error states; state no live key used.
- [x] Final fresh read-only whole-change review; fix Critical/Important RED->GREEN and required suites; record minors/decisions.
- [x] Local commit only, clean tree, restore main preview with original fixture mode and provide report/activation steps.

Final review found manual quote refetch bypass and transport retries; both fixed with observed RED→GREEN regressions and full suites. Existing env inventory restored completely (15 additions/0 deletions). Final architecture uses managed Apache HttpClient5 with explicit retry disabling, bounded workers/body/deadline; no deferred minor. Live Google activation remains pending user Cloud/key, documented explicitly.
