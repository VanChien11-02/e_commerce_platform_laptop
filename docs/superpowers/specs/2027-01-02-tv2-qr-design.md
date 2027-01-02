# TV2 — Checkout QR design

User authorized task1 from the four remaining work items: real checkout QR composition, customer payment screen and integration evidence. Continue existing feature/tv2-voucher-admin from4dfb82c; no push/merge. User already opted out of repeated questions. These implementation decisions are the builder's, based on existing project QR business rules.

## Scope and rules

Customer chooses COD or QR. Both use the existing owner/context-bound delivery quote; amount does not depend on payment method, so the quote is payment-agnostic. Server never trusts a preview to authorize QR hours or stock. Replay compares stored payment method and returns the same order, even outside hours or after quote expiry. One live pending QR per customer, according to TV4.

QR opens08:00 inclusive to20:30 exclusive Asia/Ho_Chi_Minh. TV4 creates immutable15-minute payBy and30-minute holdUntil from DB time after stock locking. TV2 composes existing QrPaymentPolicy two-phase interface: user lock/replay first; prepareBeforeStockLock before voucher/SKU locks (REQUIRES_NEW may expire user's old pending QR); calculator locks voucher and SKUs ascending; issueTermsAfterStockLock rechecks hours; create through TV3, consume quote and delete selected cart rows in the same outer transaction. The independently expired old QR is an intentional committed cleanup; a failed new checkout must otherwise leave new order/cart/voucher/quote-consumption unchanged. Never call prepare while holding voucher/SKU locks.

Generate a UUID-based DH orderCode in checkout to pass consistently to TV4 terms and TV3 creation. Unique DB constraints remain final authority. createdAt/payBy/holdUntil/transferCode come only from TV4. Recheck quote expiry after locking and before creation. PostgreSQL inventory view derives holds from pending QR orders/items; no physical stock movement for reservation. Last-unit races and all-or-nothing multi-SKU holds must be tested.

Preview's availablePaymentMethods becomes COD plus QR during supported hours, using current server time and pure TV4 hours check, without running cleanup or holding stock beyond preview's transaction. UI chooses payment explicitly (COD initially selected for existing flow). Selecting QR cannot silently become COD when hours close. At submit use current selected method and a fresh server check. QR may be enabled only when auth/order/payment sources align; real COD remains usable without real payment enabled. Enable payment in local preview and lab configuration. Preserve existing recovery key behavior; known QR success/recovery navigates to /orders/{id}/payment, COD to order detail.

## Customer payment UI

Keep existing demo screen as demo. Real route must never read mockStore order IDs or demo clock. Use actual GET /orders/{id}/payment DTO and POST /orders/{id}/payment/report DTO (not Order). Read bankInfo, amounts, deadlines, qrVisible/canReport/canCancelUnpaid and serverNow from API. Scope query cache by owner/order. Poll safely every5s, refresh after report/cancel, disable duplicate mutations, and fail closed on load/refetch errors. No automatic POST/recreation on F5 or error. Validate route IDs and API ownership; backend is authority.

Countdown uses serverNow plus monotonic request-start elapsed (including transit). Hide the QR at payBy/report, stop inviting payment at holdUntil, and show pending-verification/paid/cancelled/expired/review-required states. Repeated report must retain deadlines and never mark paid. Stale or failed refresh must not leave invitation/report/cancel actions enabled. Local elapsed deadline should invalidate payment query; don't restart timers at render/refetch of stale objects.

This is the project's existing academic manual-reconciliation model: bank configuration and QR graphic are explicitly illustrative, not an integration with a bank or an actual transfer QR. Render bank information from API and clearly label the illustration, with no remote image/network QR provider. Admin reconciliation UI remains TV4's separate scope; verify existing TV4 APIs as integration points.

Pickup now must support confirmed paid QR as well as COD. Reuse atomic ship+deliver path, reject unpaid QR, do not collect twice, keep paidAt and show correct handoff modal/history. Home delivery remains unchanged. Existing legacy and COD behavior remain compatible.

## Evidence

New PostgreSQL HTTP tests use test-only controlled OrderClock and PaymentClock plus isolated fixtures, no production debug clock. Cover hours boundaries before/after SKU wait, same-key replay outside hours, pending QR and expired-old cleanup, stock race, multi-SKU rollback, voucher quota, snapshot amounts/deadlines, payment ownership/report/F5, and paid QR pickup. Existing backend suites must remain green.

Frontend unit/render tests cover DTO contracts, source gating, selected method, server/monotonic deadline model, failed refresh, correct status/CTA, bank data and pickup wording. Browser integration uses a separate test profile/config if needed to observe inside-hours cases without changing production time; outside-hours current preview must remain honest. User said to set labs aside: do not build new lab scenarios or refactor console; only keep old runners/config compatible with newly supported QR. Document reproducible customer/admin API smoke and screenshots; tests create fixtures outside the shared preview accounts. One fresh design check and one final read-only whole-change review; implement inline.

## Explicit exclusions

Google real integration, quote cleanup job and broad final TV2 handoff remain tasks2–4. No new bank connections, real transfers, admin reconciliation rewrite, refund policy changes or production clock override. All payment phase/error semantics reuse TV4; no duplication of money/status SQL writes outside order/payment modules.
