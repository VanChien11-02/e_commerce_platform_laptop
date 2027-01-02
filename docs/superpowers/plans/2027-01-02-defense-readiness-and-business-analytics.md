# Defense Readiness & Business Analytics Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fix all 5 pre-defense gaps (footer links, AI integration status, 5-minute defense demo seed data, bundle chunk optimization, PR readiness) and upgrade `AdminDashboardPage` with daily revenue/order SVG chart, `LAP300` voucher analytics, gross profit margin estimation, and CSV export.

**Architecture:** Frontend business analytics aggregates existing admin APIs (`orders`, `inventory/movements?kind=IMPORT`, `vouchers`, `payments/transactions`) in a pure TypeScript module (`dashboardAnalytics.ts`) rendered via a dependency-free SVG combo chart (`RevenueOrdersChart.tsx`). Backend updates add an `AiStatus` section to `SystemIntegrationsController` and idempotent defense-scenario order seeding to `DemoStoreDataService`.

**Tech Stack:** React 19, TypeScript 5.9, TanStack Query 5, Vite 7, Vitest 4, Spring Boot 3, PostgreSQL 17, Flyway.

**Spec:** [2027-01-02-defense-readiness-and-business-analytics-design.md](../specs/2027-01-02-defense-readiness-and-business-analytics-design.md)

## Global Constraints

- Never modify existing Flyway migrations (`V1`–`V8`).
- Never add chart libraries to `frontend/package.json`; keep all built JS chunks under 500 kB without breaking synchronous SSR tests in `frontend/src/app/routes.test.tsx`.
- Never expose `GEMINI_API_KEY`, SMTP password, or OTP secret in `/api/v1/admin/system/integrations`.
- Preserve `DemoStoreDataService` idempotency and exact available stock (`A15-8=0`, `A15-16=2`, `A15-32=1`, `A15-16T=2`, `B14-32=3`, `C16-16G=2`) and `DEMO-INIT-01` count (`13`).
- Work exclusively on branch `feat/full-project-integration`; integrate into `main` only via Pull Request after CI passes.

## Review Focus

- **Empty/zero-order state:** Dashboard analytics and SVG chart must render clean empty states with `null`/`0` margin without `NaN` or division-by-zero errors.
- **Missing import cost for a delivered SKU:** Margin calculator must not crash or silently treat missing cost as exact; it must report `missingCostSkus` clearly in UI and CSV.
- **CSV formula injection & Vietnamese Excel encoding:** CSV must start with UTF-8 BOM (`\uFEFF`), escape quotes/commas/newlines, and neutralize cells starting with `=`, `+`, `-`, `@`.
- **Idempotent demo seeding on repeated restarts:** Calling `DemoStoreDataInitializer.run()` multiple times must not duplicate orders, stock movements, or violate `UNIQUE` constraints on `orders` or `stock_movements`.
- **Mock vs Real footer links:** Footer links must resolve to real V6 slugs (`dell-a15-gen13?sku=A15-32`) in real mode and preserve mock slugs (`laptop-a15?sku=A32`) in mock mode.

---

### Task 1: Fix Footer Product Links & Optimize Vite Chunks

**Files:**
- Modify: `frontend/src/layouts/StoreLayout.tsx:230-240`
- Modify: `frontend/src/layouts/moduleNavigation.test.tsx`
- Modify: `frontend/vite.config.ts:1-31`

- [ ] **Step 1: Add failing footer link test in `frontend/src/layouts/moduleNavigation.test.tsx`**
  Assert that when `VITE_REAL_MODULES` includes `catalog`, footer contains `/products/dell-a15-gen13?sku=A15-32`, `/products/lenovo-b14-pro?sku=B14-32`, and `/products/asus-studio-c16?sku=C16-16G`; when `catalog` is mock (`''`), footer keeps `/products/laptop-a15?sku=A32`.
- [ ] **Step 2: Run `moduleNavigation.test.tsx` to verify failure**
- [ ] **Step 3: Update `StoreLayout.tsx` and `vite.config.ts`**
  Switch footer product links based on `isModuleMockEnabled('catalog')`. Update `vite.config.ts` `manualChunks` to separate `vendor-icons`, `vendor-http`, `vendor-router`, `vendor-query`, `vendor-forms`, `vendor-react`, and `feature-ai-chat`.
- [ ] **Step 4: Run `moduleNavigation.test.tsx` and `npm run build` to verify pass and chunk sizes < 500 kB**

---

### Task 2: Add AI Chatbox (Gemini + Zalo) Status to System Integrations

**Files:**
- Modify: `backend/src/main/java/com/laptopstore/config/SystemIntegrationsController.java`
- Modify: `backend/src/test/java/com/laptopstore/newsletter/NewsletterAndSystemIntegrationsIT.java`
- Modify: `frontend/src/features/checkout/maintenanceApi.ts`
- Modify: `frontend/src/features/checkout/pages/AdminMaintenancePage.tsx`
- Modify: `frontend/src/features/checkout/adminMaintenance.test.tsx`

- [ ] **Step 1: Update `SystemIntegrationsController.java`**
  Inject `AiProperties` and `ZaloSupportService`; add `AiStatus(boolean enabled, String model, boolean geminiConfigured, boolean zaloConfigured, String zaloDisplayName)` to `SystemIntegrationsStatus`.
- [ ] **Step 2: Update `NewsletterAndSystemIntegrationsIT.java`**
  Assert `$.ai.enabled`, `$.ai.model`, `$.ai.geminiConfigured`, `$.ai.zaloConfigured` and confirm response contains no secrets.
- [ ] **Step 3: Update `maintenanceApi.ts`, `AdminMaintenancePage.tsx`, and `adminMaintenance.test.tsx`**
  Add `ai` field to `SystemIntegrationsStatusDto` (with safe fallback if omitted), render the 4th card **Trợ lý AI (Gemini + Zalo)** in `/admin/maintenance`, and verify in `adminMaintenance.test.tsx`.

---

### Task 3: Seed 5-Minute Defense Scenario Orders in `DemoStoreDataService`

**Files:**
- Modify: `backend/src/main/java/com/laptopstore/config/DemoStoreDataService.java`
- Modify: `backend/src/test/java/com/laptopstore/config/DemoStoreDataPostgresIT.java`

- [ ] **Step 1: Extend `DemoStoreDataService.java`**
  Add idempotent `seedDefenseOrdersIfAbsent()` called after `seedInitialInventoryIfAbsent()` and `seedDemoVoucherIfAbsent()`:
  - Insert `DH-DEMO-COD-A32` (`PENDING`, COD, `customer-b@example.test`, 1× `A15-32`, 17.900.000 đ, status history `PENDING`).
  - Insert `DEMO-HIST-01` import movements (1× `A15-32` @ 16.800.000 đ, 1× `B14-32` @ 18.400.000 đ) only if absent.
  - Insert `DH-DEMO-EXPIRED-01` (`DELIVERED`, COD, `PAID`, `customer-a@example.test`, 1× `A15-32`, voucher `LAP300` discount 300.000 đ, `created_at` = 2025-10-10, `delivered_at` = 2025-10-12 → 12m warranty expired, full status history + `EXPORT` movement `-1`).
  - Insert `DH-DEMO-RECENT-01` (`DELIVERED`, COD, `PAID`, `customer-b@example.test`, 1× `B14-32`, no voucher, `delivered_at` = 2 days before `Instant.now()`, full status history + `EXPORT` movement `-1`).
- [ ] **Step 2: Extend `DemoStoreDataPostgresIT.java`**
  Verify all original `availableQty` and `DEMO-INIT-01` assertions stay green, plus verify `DH-DEMO-COD-A32` (`PENDING`), `DH-DEMO-EXPIRED-01` (`DELIVERED`, expired in `order_warranties`, uses `LAP300`), `DH-DEMO-RECENT-01` (`DELIVERED`), and idempotency after repeated `initializer.run()`.

---

### Task 4: Build Business Analytics Engine, SVG Chart, Dashboard UI & CSV Export

**Files:**
- Create: `frontend/src/app/dashboardAnalytics.ts`
- Create: `frontend/src/app/dashboardAnalytics.test.ts`
- Create: `frontend/src/app/RevenueOrdersChart.tsx`
- Modify: `frontend/src/app/AdminDashboardPage.tsx`
- Modify: `frontend/src/app/AdminDashboardPage.test.tsx`

- [ ] **Step 1: Write `dashboardAnalytics.test.ts` covering all metrics and Review Focus cases**
  Test weighted-average SKU import cost, VN daily bucketing (`7d`/`30d`/`all`), `LAP300` usage/adoption/comparison, gross margin & `missingCostSkus`, empty datasets, and CSV output (BOM + escaping + formula neutralization).
- [ ] **Step 2: Implement `dashboardAnalytics.ts`**
  Export `AnalyticsPeriod`, `DailyRevenuePoint`, `VoucherAnalytics`, `MarginAnalytics`, `DashboardAnalyticsResult`, `buildWeightedUnitCostMap`, `computeDashboardAnalytics`, `buildBusinessAnalyticsCsv`, and `triggerCsvDownload`.
- [ ] **Step 3: Implement `RevenueOrdersChart.tsx`**
  Dependency-free responsive SVG combo chart (daily delivered revenue bars + total order count line & dots + legend + summary hover titles + empty state).
- [ ] **Step 4: Integrate into `AdminDashboardPage.tsx` and update `AdminDashboardPage.test.tsx`**
  Keep existing 4 operational KPIs & 2 operational lists intact; add period filter (`7 ngày` / `30 ngày` / `Tất cả`), CSV export button, `RevenueOrdersChart`, `LAP300` campaign effectiveness card, and Gross Profit Margin estimation card. Verify both existing and new assertions pass.

---

### Task 5: Full Verification, Commit, Push & Pull Request to `main`

- [ ] **Step 1: Run frontend tests (`npm test`) and production build (`npm run build`)**
- [ ] **Step 2: Run backend unit tests (`mvnw.cmd test`) and PostgreSQL integration tests (via Docker DB if available)**
- [ ] **Step 3: Validate `docker compose config --quiet`**
- [ ] **Step 4: Commit cleanly on `feat/full-project-integration`, push to origin, and open PR into `main` (without merging before CI passes)**
