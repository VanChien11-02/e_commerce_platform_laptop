# TV2 checkout COD implementation plan

Spec: `docs/superpowers/specs/2027-01-01-tv2-checkout-cod.md`.
Base: ff0fd19, branch feature/tv2-voucher-admin. Execute inline with Superpowers TDD; one fresh whole-change review at end.

## Task 1: Authoritative backend

Write PostgreSQL HTTP tests for preview, selected COD creation, unchanged stock, voucher calculation, stale quote, ownership, validation, recovery and concurrent same-key/quota. Run the new IT; expected missing endpoint failures. Add checkout DTOs/controller/service and voucher pricing bridge to existing SQL; reuse OrderCreationService and InventoryService. Run IT until green.

## Task 2: Real customer checkout

Write frontend tests for request payload whitelist, owner-scoped attempt UUID and consistent module gates. Run and observe failures. Preserve demo page, add real selection/preview/voucher/address/COD UI with quote reconfirmation and uncertain-result recovery. Open real order routes, wire cart CTA. Run frontend suite/build; expected pass.

## Task 3: Acceptance and review

Run backend full unit/integration verification, frontend full test/build, SQL smoke. Expected all pass. Start local preview with auth,user,cart,voucher,checkout,order real. Exercise browser happy path and lost-response recovery, capture screenshots. Document API/flow/review checklist. Fresh reviewer evaluates diff since ff0fd19 plus new files. Fix important findings with regressions and rerun affected/full checks as appropriate. Commit only this increment, no push.
