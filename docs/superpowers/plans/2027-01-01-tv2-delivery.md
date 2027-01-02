# Delivery Checkout Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans inline, one whole-change reviewer at end.

**Goal:** Server-priced pickup/standard/express checkout with expiring bound quotes, persisted order delivery and correct pickup handoff.
**Architecture:** Provider resolution outside DB locks; separate transactional calculator/quote issuer and order placement with DB quote ledger. Frontend queries keyed by shipping context; lab fixtures explicitly enabled only dev/it.
**Tech Stack:** Spring/JDBC/JPA/PostgreSQL, React/Query/TypeScript, existing Node/Playwright lab.
**Spec:** docs/superpowers/specs/2027-01-01-tv2-delivery-design.md

## Global Constraints

- Continue feature/tv2-voucher-admin, base b241a24. No push/merge. No Ponytail; Graphify unavailable, trace actual source.
- No Google calls/key in frontend; fixture requires dev/it plus explicit provider. NONE never grants free home delivery.
- TTL5 minutes DB-clock; recheck after locks; replay before expiry validation. No provider calls in transactional stock/voucher path.
- Ship quote bound to owner/address/method/cart/voucher/policy; fee authoritative; safe integer totals; failures rollback order/cart/consumption.
- New V7 only; preserve legacy orders and internal CreateOrderCommand callers with delivery=null. Modern checkout callers updated atomically, no silent legacy free shipping.
- Preserve enum order lifecycle; pickup admin-only confirmed COD handoff atomic export/deliver/paid/history.

## Review Focus

1. Expiry after waiting for SKU lock, not just initial check — PostgreSQL waiting-lock regression.
2. Wrong-owner, changed address/method/fee or reused quote — HTTP integration before/after assertions.
3. Late response/TTL and recovery must not submit stale quote — frontend model and real browser delay tests.
4. Pickup replay/courier misuse cannot double export/collect — pickup HTTP and lab D04.
5. Existing old orders/demo and seventeen transaction cases stay functional — regression suites/lab explicit pickup.

### Task 1: Delivery policy and authoritative quote ledger

Files: checkout/delivery/{DeliveryPolicy,RoadDistanceProvider,FixtureRoadDistanceProvider,DeliveryDtos}, checkout/{repository/CheckoutQuoteRepository,service/CheckoutCalculator,service/CheckoutQuoteService}, V7 migration, checkout DTO/controller/service updates; order/port/DeliverySnapshot.
Interfaces: resolve(method,address) outside transaction returns snapshot; quote issuer locks buyer/calculates/saves CheckoutQuote{quoteId,expiresAt,delivery}; place requires quoteId/method/expectedFee and consumes once.
- [x] Write unit tariff/provider tests and new DeliveryCheckoutPostgresIT HTTP tests first; run RED missing behavior.
- [x] Implement policy, fixture/nonconfigured providers, settings/options APIs, bound quote issuance/validation and safe totals. Reuse order creation, no client fee authority.
- [x] Migrate existing CheckoutPostgresIT helpers to explicit pickup with quoteId/fee; preserve original assertions and add body contract checks. Run unit/new IT until green.

### Task 2: Order snapshots and pickup

Files: order/{entity/Order,port/CreateOrderCommand,dto/OrderResponse,service/OrderCreationService,service/OrderResponseAssembler,service/OrderService,controller/AdminOrderController,exception/OrderErrorCode}; tests.
- [x] Failing IT for JSON snapshot/F5, mismatched command fee, pickup complete/replay/wrongmethod/role and warranty.
- [x] Persist immutable delivery snapshot via TV3; atomic admin pickup path and courier ship rejection for pickup, contextual history labels.
- [x] Run affected/full backend suites sequentially; SQL smoke V7. Stop own preview JAR before Maven repackage on Windows.

### Task 3: Real checkout and order UI

Files: checkout API/types/model/delivery components/RealCheckoutPage; order API/types/components/detail/admin; shared/mock/types optional delivery.
- [x] Failing frontend tests for whitelisted quote context/fees, stale-key invalidation/expiry, cards/provider errors and pickup snapshot labels.
- [x] Implement explicit method/address selection, debounce/context keys, quote expiry/refresh consent, authoritative displays and recovery. Demo unchanged.
- [x] Add order snapshot summaries and admin pickup action confirmation, contextual timeline.
- [x] Full frontend test/build then browser paths with fixtures, errors, old responses and F5.

### Task 4: Lab and acceptance

Files: labs/checkout API/browser runners/catalog/fixtures/start config/console/tests/docs, docs/tv2-delivery.
- [x] Update17 baseline scenarios to explicit pickup/current contract; promote G01/G03/G04/G05 and add D01-D04 (25 runners,2 QR gaps). TTL/provider/address/fee/range/pickup assertions are real DB/API outcomes.
- [x] Full lab tests,25 live runners, receipt/lifecycle checks, browser console and screenshots. Keep no false pass.
- [x] Whole-change fresh read-only review; fix important findings with RED→GREEN; rerun required suites. Document API/V7/limits, local commit only, restore previews/lab.

Acceptance evidence and independent review/fix are recorded in docs/tv2-delivery/README.md. Mismatched shipping fee is exercised through the HTTP/DB path; internal snapshot consistency is validated by OrderCreationService and V7 constraints. Final integration decision: retain local branch, no push/merge.
