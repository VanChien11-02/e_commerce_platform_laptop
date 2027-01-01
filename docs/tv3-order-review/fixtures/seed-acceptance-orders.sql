-- Fixture dữ liệu nghiệm thu Issue #10 (TV3: order & review với tài khoản thật)
-- Yêu cầu trước khi chạy:
--   1. Flyway V1..V6 đã chạy xong (có 14 SKU mẫu và nhà cung cấp NCC-DIGI).
--   2. Backend đã khởi động với SPRING_PROFILES_ACTIVE=dev,demo để có 3 tài khoản:
--      customer-a@example.test, customer-b@example.test, admin@example.test.
-- Kịch bản idempotent: có thể chạy lại mà không chèn trùng (kiểm tra theo order_code / reference_code).
-- Không chứa mật khẩu, token hay dữ liệu cá nhân thật.

BEGIN;

DO $$
DECLARE
    v_customer_a BIGINT;
    v_customer_b BIGINT;
    v_admin      BIGINT;
    v_supplier   BIGINT;

    v_var_a15_16 BIGINT;
    v_var_a15_32 BIGINT;
    v_var_b14_16 BIGINT;
    v_var_c16_16 BIGINT;

    v_vn_now         TIMESTAMP := now() AT TIME ZONE 'Asia/Ho_Chi_Minh';
    v_yesterday_10vn TIMESTAMPTZ := ((date_trunc('day', now() AT TIME ZONE 'Asia/Ho_Chi_Minh') - interval '1 day') + interval '10 hours') AT TIME ZONE 'Asia/Ho_Chi_Minh';
    v_delivered_at   TIMESTAMPTZ := ((date_trunc('day', now() AT TIME ZONE 'Asia/Ho_Chi_Minh') - interval '5 days') + interval '14 hours') AT TIME ZONE 'Asia/Ho_Chi_Minh';
    v_live_qr_at     TIMESTAMPTZ;

    v_order_id BIGINT;
BEGIN
    SELECT id INTO v_customer_a FROM users WHERE email = 'customer-a@example.test' AND deleted_at IS NULL;
    SELECT id INTO v_customer_b FROM users WHERE email = 'customer-b@example.test' AND deleted_at IS NULL;
    SELECT id INTO v_admin      FROM users WHERE email = 'admin@example.test' AND deleted_at IS NULL;

    IF v_customer_a IS NULL OR v_customer_b IS NULL OR v_admin IS NULL THEN
        RAISE EXCEPTION 'MISSING_DEMO_USERS: Hãy khởi động backend với SPRING_PROFILES_ACTIVE=dev,demo trước khi nạp fixture TV3.';
    END IF;

    SELECT id INTO v_supplier   FROM suppliers WHERE code = 'NCC-DIGI';
    SELECT id INTO v_var_a15_16 FROM product_variants WHERE sku = 'A15-16';
    SELECT id INTO v_var_a15_32 FROM product_variants WHERE sku = 'A15-32';
    SELECT id INTO v_var_b14_16 FROM product_variants WHERE sku = 'B14-16';
    SELECT id INTO v_var_c16_16 FROM product_variants WHERE sku = 'C16-16G';

    IF v_supplier IS NULL OR v_var_a15_16 IS NULL OR v_var_a15_32 IS NULL OR v_var_b14_16 IS NULL OR v_var_c16_16 IS NULL THEN
        RAISE EXCEPTION 'MISSING_V6_CATALOG: Không tìm thấy đủ nhà cung cấp NCC-DIGI hoặc các SKU V6 (A15-16, A15-32, B14-16, C16-16G).';
    END IF;

    -- Chọn mốc created_at hợp lệ trong khung 08:00..20:30 giờ Việt Nam cho đơn QR đang chờ xử lý
    IF v_vn_now::time < time '08:00' THEN
        v_live_qr_at := (date_trunc('day', v_vn_now) + interval '9 hours') AT TIME ZONE 'Asia/Ho_Chi_Minh';
    ELSIF v_vn_now::time < time '20:30' THEN
        v_live_qr_at := date_trunc('second', now());
    ELSE
        v_live_qr_at := ((date_trunc('day', v_vn_now) + interval '1 day') + interval '9 hours') AT TIME ZONE 'Asia/Ho_Chi_Minh';
    END IF;

    -- 1. Nhập tồn kho khởi đầu cho 4 SKU thử nghiệm (idempotent theo reference_code + variant_id)
    INSERT INTO stock_movements (variant_id, kind, delta, supplier_id, reference_code, unit_cost, reason, actor_id)
    VALUES
        (v_var_a15_16, 'IMPORT', 10, v_supplier, 'PN-TV3-ACC-01', 14500000, 'Nhập kho nghiệm thu TV3 Issue #10', v_admin),
        (v_var_a15_32, 'IMPORT', 10, v_supplier, 'PN-TV3-ACC-01', 15500000, 'Nhập kho nghiệm thu TV3 Issue #10', v_admin),
        (v_var_b14_16, 'IMPORT', 10, v_supplier, 'PN-TV3-ACC-01', 15200000, 'Nhập kho nghiệm thu TV3 Issue #10', v_admin),
        (v_var_c16_16, 'IMPORT', 10, v_supplier, 'PN-TV3-ACC-01', 23500000, 'Nhập kho nghiệm thu TV3 Issue #10', v_admin)
    ON CONFLICT (reference_code, variant_id) DO NOTHING;

    -- 2. Khách A · COD · DELIVERED (2 dòng SKU để kiểm tra bảo hành, gửi đánh giá, chặn đánh giá lặp và kiểm tra review sản phẩm thật)
    IF NOT EXISTS (SELECT 1 FROM orders WHERE order_code = 'TV3-ACC-A-DEL') THEN
        INSERT INTO orders (
            order_code, user_id, request_key, recipient, phone, shipping_address,
            payment_method, status, payment_status,
            subtotal, discount, shipping_fee,
            tracking_code, paid_at, delivered_at, created_at
        ) VALUES (
            'TV3-ACC-A-DEL', v_customer_a, '10000000-0000-4000-8000-000000000001'::uuid,
            'Khách A Thử Nghiệm', '0900000001', 'Quận 1, TP.HCM',
            'COD', 'DELIVERED', 'PAID',
            34400000, 0, 0,
            'VN-TV3-ADEL', v_delivered_at, v_delivered_at, v_delivered_at - interval '2 days'
        ) RETURNING id INTO v_order_id;

        INSERT INTO order_items (order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity)
        VALUES
            (v_order_id, v_var_a15_16, 'Dell A15 Gen 13', 'A15-16', 'Intel Core i5-13420H · 16 GB RAM · 512 GB SSD · Iris Xe · Bạc', 12, 16900000, 1),
            (v_order_id, v_var_b14_16, 'Lenovo B14 Pro',  'B14-16', 'AMD Ryzen 7 7840U · 16 GB RAM · 512 GB SSD · Radeon 780M · Xám đậm', 12, 17500000, 1);

        INSERT INTO order_status_history (order_id, status, actor_id, reason, changed_at)
        VALUES
            (v_order_id, 'PENDING',   v_customer_a, 'Tạo đơn COD nghiệm thu TV3', v_delivered_at - interval '2 days'),
            (v_order_id, 'CONFIRMED', v_admin,      'Xác nhận đơn COD và giữ hàng', v_delivered_at - interval '40 hours'),
            (v_order_id, 'SHIPPING',  v_admin,      'Bàn giao vận chuyển (VN-TV3-ADEL)', v_delivered_at - interval '24 hours'),
            (v_order_id, 'DELIVERED', v_admin,      'Giao thành công và kích hoạt bảo hành', v_delivered_at);

        INSERT INTO stock_movements (variant_id, kind, delta, order_id, reason, actor_id, created_at)
        VALUES
            (v_var_a15_16, 'EXPORT', -1, v_order_id, 'Xuất kho bàn giao đơn TV3-ACC-A-DEL', v_admin, v_delivered_at - interval '24 hours'),
            (v_var_b14_16, 'EXPORT', -1, v_order_id, 'Xuất kho bàn giao đơn TV3-ACC-A-DEL', v_admin, v_delivered_at - interval '24 hours');
    END IF;

    -- 3. Khách A · COD · PENDING (kiểm tra khách tự hủy hoặc admin xác nhận -> bàn giao -> giao thành công + chặn ngưng tài khoản TV1)
    IF NOT EXISTS (SELECT 1 FROM orders WHERE order_code = 'TV3-ACC-A-COD-PEND') THEN
        INSERT INTO orders (
            order_code, user_id, request_key, recipient, phone, shipping_address,
            payment_method, status, payment_status,
            subtotal, discount, shipping_fee,
            created_at
        ) VALUES (
            'TV3-ACC-A-COD-PEND', v_customer_a, '10000000-0000-4000-8000-000000000002'::uuid,
            'Khách A Thử Nghiệm', '0900000001', 'Quận 1, TP.HCM',
            'COD', 'PENDING', 'UNPAID',
            16900000, 0, 0,
            now() - interval '2 hours'
        ) RETURNING id INTO v_order_id;

        INSERT INTO order_items (order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity)
        VALUES
            (v_order_id, v_var_a15_16, 'Dell A15 Gen 13', 'A15-16', 'Intel Core i5-13420H · 16 GB RAM · 512 GB SSD · Iris Xe · Bạc', 12, 16900000, 1);

        INSERT INTO order_status_history (order_id, status, actor_id, reason, changed_at)
        VALUES
            (v_order_id, 'PENDING', v_customer_a, 'Tạo đơn COD chờ xác nhận (nghiệm thu TV3)', now() - interval '2 hours');
    END IF;

    -- 4. Khách A · COD · SHIPPING (2 máy A15-32 -> kiểm tra giao thất bại RETURNING và kiểm tra nhận hoàn RETURNED 1 đạt + 1 lỗi)
    IF NOT EXISTS (SELECT 1 FROM orders WHERE order_code = 'TV3-ACC-A-COD-SHIP') THEN
        INSERT INTO orders (
            order_code, user_id, request_key, recipient, phone, shipping_address,
            payment_method, status, payment_status,
            subtotal, discount, shipping_fee,
            tracking_code, created_at
        ) VALUES (
            'TV3-ACC-A-COD-SHIP', v_customer_a, '10000000-0000-4000-8000-000000000003'::uuid,
            'Khách A Thử Nghiệm', '0900000001', 'Quận 1, TP.HCM',
            'COD', 'SHIPPING', 'UNPAID',
            35800000, 0, 0,
            'VN-TV3-ASHIP', now() - interval '6 hours'
        ) RETURNING id INTO v_order_id;

        INSERT INTO order_items (order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity)
        VALUES
            (v_order_id, v_var_a15_32, 'Dell A15 Gen 13', 'A15-32', 'Intel Core i5-13420H · 32 GB RAM · 512 GB SSD · Iris Xe · Bạc', 12, 17900000, 2);

        INSERT INTO order_status_history (order_id, status, actor_id, reason, changed_at)
        VALUES
            (v_order_id, 'PENDING',   v_customer_a, 'Tạo đơn COD 2 máy A15-32', now() - interval '6 hours'),
            (v_order_id, 'CONFIRMED', v_admin,      'Xác nhận đơn COD và giữ 2 máy A15-32', now() - interval '5 hours'),
            (v_order_id, 'SHIPPING',  v_admin,      'Xuất kho bàn giao vận chuyển (VN-TV3-ASHIP)', now() - interval '4 hours');

        INSERT INTO stock_movements (variant_id, kind, delta, order_id, reason, actor_id, created_at)
        VALUES
            (v_var_a15_32, 'EXPORT', -2, v_order_id, 'Xuất kho bàn giao đơn TV3-ACC-A-COD-SHIP', v_admin, now() - interval '4 hours');
    END IF;

    -- 5. Khách A · QR · CONFIRMED + PAID (kèm khoản thu VERIFIED -> kiểm tra admin hủy đơn QR nhả tồn + sinh khoản chờ hoàn + chặn ngưng tài khoản 409)
    IF NOT EXISTS (SELECT 1 FROM orders WHERE order_code = 'TV3-ACC-A-QR-PAID') THEN
        INSERT INTO orders (
            order_code, user_id, request_key, recipient, phone, shipping_address,
            payment_method, status, payment_status,
            subtotal, discount, shipping_fee,
            transfer_code, pay_by, hold_until, reported_at, paid_at, created_at
        ) VALUES (
            'TV3-ACC-A-QR-PAID', v_customer_a, '10000000-0000-4000-8000-000000000004'::uuid,
            'Khách A Thử Nghiệm', '0900000001', 'Quận 1, TP.HCM',
            'QR', 'CONFIRMED', 'PAID',
            26900000, 0, 0,
            'LTTV3AQRPAID', v_yesterday_10vn + interval '15 minutes', v_yesterday_10vn + interval '30 minutes',
            v_yesterday_10vn + interval '4 minutes', v_yesterday_10vn + interval '8 minutes', v_yesterday_10vn
        ) RETURNING id INTO v_order_id;

        INSERT INTO order_items (order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity)
        VALUES
            (v_order_id, v_var_c16_16, 'ASUS Studio C16 RTX', 'C16-16G', 'Intel Core i7-13700H · 16 GB RAM · 1024 GB SSD · RTX 4060 8GB · Đen nhám', 24, 26900000, 1);

        INSERT INTO order_status_history (order_id, status, actor_id, reason, changed_at)
        VALUES
            (v_order_id, 'PENDING',   v_customer_a, 'Tạo đơn QR chờ thanh toán', v_yesterday_10vn),
            (v_order_id, 'CONFIRMED', v_admin,      'Đối soát đủ tiền QR (BANK-TV3-ACC-01)', v_yesterday_10vn + interval '8 minutes');

        INSERT INTO bank_transactions (
            receiving_account, bank_reference, amount, transfer_note, credited_at,
            recorded_by, order_id, status, verified_by, verified_at, note, refund_status, refund_amount
        ) VALUES (
            'VCB-1029384756', 'BANK-TV3-ACC-01', 26900000, 'LTTV3AQRPAID', v_yesterday_10vn + interval '5 minutes',
            v_admin, v_order_id, 'VERIFIED', v_admin, v_yesterday_10vn + interval '8 minutes',
            'Khớp đủ đơn QR nghiệm thu TV3', 'NONE', 0
        ) ON CONFLICT (receiving_account, bank_reference) DO NOTHING;
    END IF;

    -- 6. Khách A · QR · PENDING + UNPAID (giữ tạm 1 máy A15-16 -> thử khách hủy trước payBy nhả tồn, hoặc TV4 báo chuyển + đối soát duyệt PAID)
    IF NOT EXISTS (SELECT 1 FROM orders WHERE order_code = 'TV3-ACC-A-QR-PEND')
       AND NOT EXISTS (SELECT 1 FROM orders WHERE user_id = v_customer_a AND payment_method = 'QR' AND status = 'PENDING') THEN
        INSERT INTO orders (
            order_code, user_id, request_key, recipient, phone, shipping_address,
            payment_method, status, payment_status,
            subtotal, discount, shipping_fee,
            transfer_code, pay_by, hold_until, created_at
        ) VALUES (
            'TV3-ACC-A-QR-PEND', v_customer_a, '10000000-0000-4000-8000-000000000005'::uuid,
            'Khách A Thử Nghiệm', '0900000001', 'Quận 1, TP.HCM',
            'QR', 'PENDING', 'UNPAID',
            16900000, 0, 0,
            'LTTV3AQRPEND', v_live_qr_at + interval '15 minutes', v_live_qr_at + interval '30 minutes', v_live_qr_at
        ) RETURNING id INTO v_order_id;

        INSERT INTO order_items (order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity)
        VALUES
            (v_order_id, v_var_a15_16, 'Dell A15 Gen 13', 'A15-16', 'Intel Core i5-13420H · 16 GB RAM · 512 GB SSD · Iris Xe · Bạc', 12, 16900000, 1);

        INSERT INTO order_status_history (order_id, status, actor_id, reason, changed_at)
        VALUES
            (v_order_id, 'PENDING', v_customer_a, 'Tạo đơn QR giữ tạm 30 phút (nghiệm thu TV3-TV4)', v_live_qr_at);
    END IF;

    -- 7. Khách B · COD · PENDING (kiểm tra cách ly hai khách trên /orders và /orders/:id)
    IF NOT EXISTS (SELECT 1 FROM orders WHERE order_code = 'TV3-ACC-B-COD-PEND') THEN
        INSERT INTO orders (
            order_code, user_id, request_key, recipient, phone, shipping_address,
            payment_method, status, payment_status,
            subtotal, discount, shipping_fee,
            created_at
        ) VALUES (
            'TV3-ACC-B-COD-PEND', v_customer_b, '10000000-0000-4000-8000-000000000006'::uuid,
            'Khách B Thử Nghiệm', '0900000002', 'Quận 3, TP.HCM',
            'COD', 'PENDING', 'UNPAID',
            17500000, 0, 0,
            now() - interval '90 minutes'
        ) RETURNING id INTO v_order_id;

        INSERT INTO order_items (order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity)
        VALUES
            (v_order_id, v_var_b14_16, 'Lenovo B14 Pro', 'B14-16', 'AMD Ryzen 7 7840U · 16 GB RAM · 512 GB SSD · Radeon 780M · Xám đậm', 12, 17500000, 1);

        INSERT INTO order_status_history (order_id, status, actor_id, reason, changed_at)
        VALUES
            (v_order_id, 'PENDING', v_customer_b, 'Tạo đơn COD của khách B (kiểm tra phân quyền)', now() - interval '90 minutes');
    END IF;

    -- 8. Khách B · QR · PENDING quá hạn (hold_until hôm qua 10:30 VN -> thử TV4 expire-overdue chuyển CANCELLED + EXPIRED)
    IF NOT EXISTS (SELECT 1 FROM orders WHERE order_code = 'TV3-ACC-B-QR-EXPIRE')
       AND NOT EXISTS (SELECT 1 FROM orders WHERE user_id = v_customer_b AND payment_method = 'QR' AND status = 'PENDING') THEN
        INSERT INTO orders (
            order_code, user_id, request_key, recipient, phone, shipping_address,
            payment_method, status, payment_status,
            subtotal, discount, shipping_fee,
            transfer_code, pay_by, hold_until, created_at
        ) VALUES (
            'TV3-ACC-B-QR-EXPIRE', v_customer_b, '10000000-0000-4000-8000-000000000007'::uuid,
            'Khách B Thử Nghiệm', '0900000002', 'Quận 3, TP.HCM',
            'QR', 'PENDING', 'UNPAID',
            17500000, 0, 0,
            'LTTV3BQREXP', v_yesterday_10vn + interval '15 minutes', v_yesterday_10vn + interval '30 minutes', v_yesterday_10vn
        ) RETURNING id INTO v_order_id;

        INSERT INTO order_items (order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity)
        VALUES
            (v_order_id, v_var_b14_16, 'Lenovo B14 Pro', 'B14-16', 'AMD Ryzen 7 7840U · 16 GB RAM · 512 GB SSD · Radeon 780M · Xám đậm', 12, 17500000, 1);

        INSERT INTO order_status_history (order_id, status, actor_id, reason, changed_at)
        VALUES
            (v_order_id, 'PENDING', v_customer_b, 'Tạo đơn QR quá hạn phục vụ kiểm tra TV4 expire-overdue', v_yesterday_10vn);
    END IF;

    -- 9. Khách B · COD · DELIVERED (kiểm tra khách A không đọc được bảo hành và không đánh giá được đơn đã giao của khách B)
    IF NOT EXISTS (SELECT 1 FROM orders WHERE order_code = 'TV3-ACC-B-DEL') THEN
        INSERT INTO orders (
            order_code, user_id, request_key, recipient, phone, shipping_address,
            payment_method, status, payment_status,
            subtotal, discount, shipping_fee,
            tracking_code, paid_at, delivered_at, created_at
        ) VALUES (
            'TV3-ACC-B-DEL', v_customer_b, '10000000-0000-4000-8000-000000000008'::uuid,
            'Khách B Thử Nghiệm', '0900000002', 'Quận 3, TP.HCM',
            'COD', 'DELIVERED', 'PAID',
            26900000, 0, 0,
            'VN-TV3-BDEL', v_delivered_at, v_delivered_at, v_delivered_at - interval '2 days'
        ) RETURNING id INTO v_order_id;

        INSERT INTO order_items (order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity)
        VALUES
            (v_order_id, v_var_c16_16, 'ASUS Studio C16 RTX', 'C16-16G', 'Intel Core i7-13700H · 16 GB RAM · 1024 GB SSD · RTX 4060 8GB · Đen nhám', 24, 26900000, 1);

        INSERT INTO order_status_history (order_id, status, actor_id, reason, changed_at)
        VALUES
            (v_order_id, 'PENDING',   v_customer_b, 'Tạo đơn COD của khách B', v_delivered_at - interval '2 days'),
            (v_order_id, 'CONFIRMED', v_admin,      'Xác nhận đơn COD khách B', v_delivered_at - interval '40 hours'),
            (v_order_id, 'SHIPPING',  v_admin,      'Bàn giao vận chuyển (VN-TV3-BDEL)', v_delivered_at - interval '24 hours'),
            (v_order_id, 'DELIVERED', v_admin,      'Giao thành công đơn khách B', v_delivered_at);

        INSERT INTO stock_movements (variant_id, kind, delta, order_id, reason, actor_id, created_at)
        VALUES
            (v_var_c16_16, 'EXPORT', -1, v_order_id, 'Xuất kho bàn giao đơn TV3-ACC-B-DEL', v_admin, v_delivered_at - interval '24 hours');
    END IF;
END;
$$;

COMMIT;

SELECT o.id, o.order_code, u.email AS customer, o.payment_method, o.status, o.payment_status, o.total_due
FROM orders o
JOIN users u ON u.id = o.user_id
WHERE o.order_code LIKE 'TV3-ACC-%'
ORDER BY o.id;

SELECT sku, on_hand, temporary_qty, confirmed_qty, available_qty
FROM sku_inventory
WHERE sku IN ('A15-16', 'A15-32', 'B14-16', 'C16-16G')
ORDER BY sku;
