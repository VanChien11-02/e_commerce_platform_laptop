# Checkout Lab Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** A runnable, isolated checkout lab with observable real API behavior, reproducible fixtures, seventeen baseline scenarios and six explicit integration gaps.
**Architecture:** Loopback Node gateway forwards app/API traffic, records redacted timing and applies bounded faults. A dedicated PostgreSQL DB and fixture batches isolate data; Playwright opens A/B windows and runs scenarios against the real application.
**Tech Stack:** Node >=22.12, pg, Playwright, PowerShell, existing Spring/React/PostgreSQL.
**Spec:** docs/superpowers/specs/2027-01-01-tv2-checkout-lab-design.md

## Global Constraints

- Continue feature/tv2-voucher-admin; no main edits, push or merge.
- Only DB laptop_store_checkout_lab with matching marker may be seeded/mutated. New fixture batch replaces active selection, never truncates history.
- Lab host127.0.0.2, gateway15174, backend18081, Vite15175. Preserve preview127.0.0.1:15173/18080.
- Runtime state/passwords outside Git, logs redact credentials/addresses. Controls require Origin plus capability token.
- Production checkout remains baseline COD. Shipping calculator uses explicit fixtures; no Google calls or real bank transfers.
- Native PowerShell scripts start hidden helpers and stop only verified owned PID commands. Never delete workspace/user files.

## Review Focus

1. Wrong DB name/marker must fail before writes — test database guard and assert marker in every fixture transaction.
2. Control token or Origin missing must reject, including DNS rebinding Host — gateway HTTP tests.
3. Delay after response must preserve backend commit; drop must not retry POST — gateway tests and L08 browser runner.
4. Concurrent run/prepare/open must not mix batches — server busy guard and single runtime operation queue.
5. Failed/unimplemented scenario must never report pass — scenario catalog tests and result persistence.

### Task 1: Gateway, guards and route fixtures

Files: labs/checkout/package.json, src/config.mjs, src/faults.mjs, src/gateway.mjs, src/shipping-fixtures.mjs, test/core.test.mjs.
Interfaces: createGateway({backendUrl,viteUrl,origin,token,control,clock}) returns HTTP server + events/fault engine; FaultEngine.add/take/clear; sampleDeliveryOptions(distanceMeters).
- [x] Write node:test HTTP tests for redaction, TTL/consumption, origin/token/host guard, forward/delay/drop after commit and shipping boundaries. Run npm test; expected missing modules/behavior.
- [x] Implement focused modules, then run npm test; expected all pass. Install isolated package dependencies only in labs/checkout.

### Task 2: Dedicated DB, fixtures and scenario runner

Files: src/database.mjs, src/api.mjs, src/fixtures.mjs, src/scenarios.mjs, src/browser.mjs, src/runner.mjs, src/server.mjs, test/scenarios.test.mjs.
Interfaces: LabDatabase.assertMarker/transaction; prepareBatch(caseId) returns batch IDs plus private actor sessions; runScenario(caseId,{headed}) returns expected/actual/checks and sanitized before/after evidence; BrowserManager.openActor(actor,batch) returns page.
- [x] Test scenario catalog17 runnable/6 gaps, missing runner rejected, DB URL guard. Observe RED.
- [x] Implement seed/register through real API and scoped SQL; mutations validate active batch IDs and write stock movements. Add L01–L17 runners with real assertions and browser L08/L09/L10/L17. HTTP client uses gateway and never retries order POST; browser transport may retry before headers.
- [x] Run node tests, initialize DB and exercise scenarios; expected real order/cart/stock invariants verified and result files contain no credentials.

### Task 3: Console and Windows lifecycle

Files: public/index.html, public/console.mjs, public/console.css, Start-Lab.ps1, Stop-Lab.ps1, src/cli.mjs, .env.example, .gitignore, README.md.
- [x] Serve UI with scenario selection, prepare/run/openA/B/Admin, mutations, timeline, snapshots, result and shipping fixture calculator. Disabled/unimplemented cases show gap labels.
- [x] Start scripts initialize guarded DB, snapshot existing backend JAR, start hidden backend/Vite/gateway and health-check; record owned commands. Stop script checks PID command line and stops gateway first; never stops review processes.
- [x] Browser smoke exercises console and A/B, all17 scenarios, L08/L09 timelines, mobile containment and runtime redaction. Expected pass; fix actual product issues only with regressions and ledgered scope rulings.

### Task 4: Acceptance and final review

- [x] Run full lab node tests and all17 scenario smoke, receipt regressions, PowerShell lifecycle identity/journal tests, frontend tests/build (no production source changes expected), git diff --check; summarize actual counts and known gaps.
- [x] Document launch commands, sample fees, real Google prerequisites and each scenario expected/actual. Capture console/timeline screenshots.
- [x] One fresh read-only whole-change reviewer per executing-plans. Fix important findings with failing tests first and rerun affected/full lab checks.
- [x] Commit locally on own branch, no push. Leave lab running and open console for user review.
