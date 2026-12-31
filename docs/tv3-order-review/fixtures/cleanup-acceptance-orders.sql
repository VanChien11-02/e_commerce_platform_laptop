-- Dọn sạch duy nhất dữ liệu fixture nghiệm thu TV3 Issue #10 (order_code bắt đầu bằng TV3-ACC- và lô nhập PN-TV3-ACC-01).
-- Giữ nguyên tài khoản, danh mục V6 và mọi dữ liệu khác.

BEGIN;

DELETE FROM reviews
WHERE order_item_id IN (
    SELECT oi.id
    FROM order_items oi
    JOIN orders o ON o.id = oi.order_id
    WHERE o.order_code LIKE 'TV3-ACC-%'
);

DELETE FROM bank_transactions
WHERE order_id IN (SELECT id FROM orders WHERE order_code LIKE 'TV3-ACC-%')
   OR bank_reference LIKE 'BANK-TV3-ACC-%';

DELETE FROM stock_movements
WHERE order_id IN (SELECT id FROM orders WHERE order_code LIKE 'TV3-ACC-%')
   OR reference_code = 'PN-TV3-ACC-01';

DELETE FROM order_status_history
WHERE order_id IN (SELECT id FROM orders WHERE order_code LIKE 'TV3-ACC-%');

DELETE FROM order_items
WHERE order_id IN (SELECT id FROM orders WHERE order_code LIKE 'TV3-ACC-%');

DELETE FROM orders
WHERE order_code LIKE 'TV3-ACC-%';

COMMIT;
