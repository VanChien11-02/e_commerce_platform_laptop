# Frontend Payment Integration (Issue #11 / TV4) Implementation Plan

**Goal:** Tích hợp hoàn chỉnh `frontend/src/features/payment/` với 8 REST API backend của PR #5 qua TanStack Query (`useQuery` + `useMutation`), đồng bộ DTO, đồng hồ server, 5 `VerifyQrOutcome`, bảo toàn chế độ demo mock và xác minh đầy đủ test tự động + PostgreSQL 17.

**Spec:** [docs/superpowers/specs/2026-12-30-tv4-payment-frontend-design.md](../specs/2026-12-30-tv4-payment-frontend-design.md)

## Global Constraints
- Nhánh: `feature/tv4-payment-frontend` tách từ `main` (`436727a`).
- Chỉ chỉnh trong `frontend/src/features/payment/` (và tài liệu spec/plan); không chỉnh `RouteGuards.tsx`, `routes.tsx`, `StoreLayout.tsx`, `AdminLayout.tsx`, `frontend/package.json`, hay `backend/`.
- Không phá chế độ mock (`VITE_REAL_MODULES=""`); khi bật `VITE_REAL_MODULES=auth,user,order,payment` mọi đọc/ghi đều đi qua `/api/v1/*` thông qua `httpClient` (`session.request`).
- Giữ `npm.cmd test` và `npm.cmd run build` xanh 100% trong `frontend/`.

## Tasks

### Task 1: DTOs (`types.ts`), Dual API Adapter (`api.ts`), ViewModel (`paymentViewModel.ts`) & Unit Tests
- Files: `frontend/src/features/payment/{types.ts, api.ts, paymentViewModel.ts, api.test.ts, paymentViewModel.test.ts}`
- Implement all 8 API functions matching backend #5 DTOs + mock adapter parity (`fetchOrderPaymentDetail`, `reportQrTransferAction`, `fetchAdminQrOrders`, `fetchAdminBankTransactions`, `recordBankTransactionAction`, `verifyQrOrderAction`, `updateBankRefundAction`, `runExpireOverdueQrAction`).
- Implement `paymentViewModel.ts`: `resolvePaymentViewState` (server flags + clock offset countdown), `getNextMilestoneDelayMs` (`payBy` / `holdUntil` auto-refetch), `describeVerifyOutcome` (toast tone & message for all 5 `VerifyQrOutcome`), `getAdminOrderActionLabel` (supports `PENDING`, `CANCELLED`, and paid orders for duplicate transfers), `resolveDefaultCreditedAtIso`.
- TDD: write `api.test.ts` (all 8 real endpoints, query params trimming, CSRF bootstrap via `BrowserSession`, mock parity for underpaid/expired/overpaid/duplicate/refund) and `paymentViewModel.test.ts`.

### Task 2: Customer QR Payment Page (`OrderPaymentPage.tsx` & `QrPaymentPanel.tsx`)
- Files: `frontend/src/features/payment/pages/OrderPaymentPage.tsx`, `frontend/src/features/payment/components/QrPaymentPanel.tsx`
- Switch `OrderPaymentPage` to `useQuery(['payment', 'order', orderId, user?.id, mockVersion])` calling `fetchOrderPaymentDetail`, invalidating `['payment']` and `['orders']` after `reportQrTransferAction` / `cancelOrderAction`, handling invalid ID / loading / 403 / 404 cleanly.
- Update `QrPaymentPanel` to render `bankInfo`, `money`, `matchedTransactions`, `qrVisible`, `canReport`, `canCancelUnpaid`, live countdown synced to `serverNow` offset, auto-refetch timer at `payBy`/`holdUntil`, and `isSubmitting` disabled buttons.

### Task 3: Admin Reconciliation & Refund UI (`AdminPaymentsPage.tsx`, `BankMatchModal.tsx`, `RefundModal.tsx`)
- Files: `frontend/src/features/payment/pages/AdminPaymentsPage.tsx`, `frontend/src/features/payment/components/{BankMatchModal.tsx, RefundModal.tsx}`
- Switch `AdminPaymentsPage` to `useQuery` for `fetchAdminQrOrders` (with `status` / `paymentStatus` filters) and `fetchAdminBankTransactions` (with `status` / `refundStatus` / `keyword` filters), displaying `money` (`received`, `refundPending`, `refunded`), enabling matching on `PENDING`, `CANCELLED`, and paid QR orders (duplicate transfers), and invalidating `['payment']` + `['orders']` + `['inventory']` after mutations.
- Update `BankMatchModal` to handle all 5 `VerifyQrOutcome` values via `describeVerifyOutcome`, show `receivingAccount` input (defaulting to backend/demo account), use `resolveDefaultCreditedAtIso`, and guard against double-click submission (`isSubmitting`).
- Update `RefundModal` to guard against double-click submission (`isSubmitting`), display existing `refundStatus` / `refundAmount` / `refundReference`, validate `refundReference` when `REFUNDED`, and keep `REFUNDED` locked.

### Task 4: Verification & Whole-Branch Code Review
- Run `npm.cmd test` and `npm.cmd run build` in `frontend/`.
- Run `.\mvnw.cmd test` and live PostgreSQL 17 `PaymentPostgresIT` (confirming `409 USER_HAS_PENDING_REFUND` blocks TV1 deactivation until refunded) + `database/smoke-test.sql` via Docker Compose.
- Dispatch a fresh whole-branch code reviewer over `main..HEAD`, fix any findings, re-verify tests, and report ready for PR.
