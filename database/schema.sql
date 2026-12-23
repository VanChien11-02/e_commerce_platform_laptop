-- PostgreSQL 15+ | Bản thiết kế cho một cửa hàng, một kho.
-- Chạy một lần trong database trống. Tiền VND nguyên, giờ lưu theo thời điểm tuyệt đối.
BEGIN;

-- 1. Tài khoản và danh mục
CREATE TABLE users (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email text NOT NULL CHECK (btrim(email) <> ''),
    password_hash text NOT NULL,
    full_name text NOT NULL,
    phone varchar(20),
    address text,
    role varchar(16) NOT NULL DEFAULT 'CUSTOMER' CHECK (role IN ('CUSTOMER','ADMIN')),
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX users_email_ci ON users (lower(btrim(email)));

CREATE TABLE brands (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name text NOT NULL UNIQUE
);
CREATE TABLE categories (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name text NOT NULL UNIQUE
);
CREATE TABLE products (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    brand_id bigint NOT NULL REFERENCES brands,
    name text NOT NULL,
    slug text NOT NULL UNIQUE,
    description text NOT NULL DEFAULT '',
    screen text,
    weight_grams integer CHECK (weight_grams > 0),
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX products_by_brand ON products(brand_id);
CREATE TABLE product_categories (
    product_id bigint NOT NULL REFERENCES products,
    category_id bigint NOT NULL REFERENCES categories,
    PRIMARY KEY (product_id,category_id)
);
CREATE INDEX category_products ON product_categories(category_id,product_id);

CREATE TABLE cpus (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    brand text NOT NULL,
    series text NOT NULL,
    model text NOT NULL,
    UNIQUE (brand,series,model)
);
CREATE TABLE gpus (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    brand text NOT NULL,
    model text NOT NULL,
    type varchar(16) NOT NULL CHECK (type IN ('INTEGRATED','DEDICATED')),
    UNIQUE (brand,model)
);

CREATE TABLE product_images (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id bigint NOT NULL REFERENCES products,
    url text NOT NULL,
    alt_text text,
    position integer NOT NULL CHECK (position >= 0),
    UNIQUE (product_id, position)
);

CREATE TABLE product_variants (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id bigint NOT NULL REFERENCES products,
    sku varchar(64) NOT NULL UNIQUE CHECK (sku ~ '^[A-Z0-9_-]+$'),
    cpu_id bigint NOT NULL REFERENCES cpus,
    ram_gb integer NOT NULL CHECK (ram_gb > 0),
    ssd_gb integer NOT NULL CHECK (ssd_gb > 0),
    gpu_id bigint NOT NULL REFERENCES gpus,
    color text NOT NULL,
    list_price bigint NOT NULL CHECK (list_price > 0),
    sale_price bigint CHECK (sale_price > 0 AND sale_price < list_price),
    warranty_months integer NOT NULL CHECK (warranty_months > 0),
    active boolean NOT NULL DEFAULT true
);
CREATE UNIQUE INDEX variant_config_unique ON product_variants
    (product_id,cpu_id,ram_gb,ssd_gb,gpu_id,lower(btrim(color)));
CREATE INDEX variant_filters ON product_variants(ram_gb,ssd_gb,(coalesce(sale_price,list_price)))
    WHERE active;

-- Một giỏ hiện tại cho mỗi người. Dòng giỏ không chốt giá hoặc giữ hàng.
CREATE TABLE cart_items (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id bigint NOT NULL REFERENCES users,
    variant_id bigint NOT NULL REFERENCES product_variants,
    quantity integer NOT NULL CHECK (quantity > 0),
    UNIQUE (user_id, variant_id)
);
CREATE TABLE vouchers (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code varchar(40) NOT NULL UNIQUE CHECK (code ~ '^[A-Z0-9_-]+$'),
    min_subtotal bigint NOT NULL DEFAULT 0 CHECK (min_subtotal >= 0),
    discount_type varchar(12) NOT NULL CHECK (discount_type IN ('FIXED','PERCENTAGE')),
    discount_value bigint NOT NULL CHECK (discount_value > 0),
    max_discount bigint CHECK (max_discount > 0),
    usage_limit integer CHECK (usage_limit > 0),
    usage_limit_per_user integer CHECK (usage_limit_per_user > 0),
    CHECK (discount_type <> 'PERCENTAGE' OR discount_value <= 100),
    CHECK (discount_type <> 'FIXED' OR max_discount IS NULL),
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    active boolean NOT NULL DEFAULT true,
    CHECK (starts_at < ends_at)
);

-- 2. Đơn hàng và ảnh chụp thông tin lúc mua
CREATE TABLE orders (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_code varchar(40) NOT NULL UNIQUE,
    user_id bigint NOT NULL REFERENCES users,
    request_key uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    recipient text NOT NULL,
    phone varchar(20) NOT NULL,
    shipping_address text NOT NULL,
    status varchar(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING','CONFIRMED','SHIPPING','DELIVERED','CANCELLED','RETURNING','RETURNED')),
    payment_method varchar(8) NOT NULL CHECK (payment_method IN ('COD','QR')),
    payment_status varchar(24) NOT NULL DEFAULT 'UNPAID'
        CHECK (payment_status IN ('UNPAID','PENDING_VERIFICATION','PAID','EXPIRED','REVIEW_REQUIRED')),
    voucher_id bigint REFERENCES vouchers,
    voucher_code varchar(40),
    subtotal bigint NOT NULL CHECK (subtotal > 0),
    discount bigint NOT NULL DEFAULT 0 CHECK (discount >= 0 AND discount < subtotal),
    shipping_fee bigint NOT NULL DEFAULT 0 CHECK (shipping_fee >= 0),
    total_due bigint GENERATED ALWAYS AS (subtotal - discount + shipping_fee) STORED,
    tracking_code text,
    cancel_reason text,
    delivered_at timestamptz,
    paid_at timestamptz,
    -- Mỗi đơn QR chỉ có một phiên. Giữ mã tham chiếu cả sau khi hủy.
    transfer_code varchar(32) UNIQUE,
    pay_by timestamptz,
    hold_until timestamptz,
    reported_at timestamptz,
    UNIQUE (user_id, request_key),
    CHECK ((voucher_id IS NULL AND voucher_code IS NULL AND discount = 0)
        OR (voucher_id IS NOT NULL AND voucher_code IS NOT NULL AND discount > 0)),
    CHECK ((status = 'DELIVERED') = (delivered_at IS NOT NULL)),
    CHECK (status <> 'CANCELLED' OR nullif(btrim(cancel_reason),'') IS NOT NULL),
    CHECK ((payment_status = 'PAID') = (paid_at IS NOT NULL)),
    CHECK (payment_status <> 'EXPIRED' OR status = 'CANCELLED'),
    CHECK (
        (payment_method = 'COD' AND transfer_code IS NULL AND pay_by IS NULL
            AND hold_until IS NULL AND reported_at IS NULL
            AND payment_status IN ('UNPAID','PAID')
            AND (status = 'DELIVERED') = (payment_status = 'PAID'))
        OR
        (payment_method = 'QR' AND transfer_code IS NOT NULL AND transfer_code ~ '^[A-Z0-9]+$'
            AND pay_by IS NOT NULL AND hold_until IS NOT NULL
            AND (created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::time >= time '08:00'
            AND (created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::time < time '20:30'
            AND pay_by = created_at + interval '15 minutes'
            AND hold_until = created_at + interval '30 minutes'
            AND (reported_at IS NULL OR (reported_at >= created_at AND reported_at < pay_by))
            AND (status IN ('PENDING','CANCELLED') OR payment_status = 'PAID')
            AND (status <> 'PENDING' OR payment_status <> 'PAID'))
    )
);
CREATE INDEX orders_by_user ON orders(user_id, created_at DESC);
CREATE INDEX orders_queue ON orders(status, created_at);
CREATE INDEX qr_expiry ON orders(hold_until) WHERE payment_method = 'QR' AND status = 'PENDING';
-- Đóng đơn quá hạn của cùng khách trước khi cấp phiên khác.
CREATE UNIQUE INDEX one_pending_qr ON orders(user_id)
    WHERE payment_method = 'QR' AND status = 'PENDING';
CREATE INDEX voucher_orders ON orders(voucher_id,user_id) WHERE voucher_id IS NOT NULL;

-- Khóa mã trước khi đếm lượt. Gọi trước INSERT đơn, trong cùng giao dịch READ COMMITTED.
CREATE FUNCTION voucher_discount(v_id bigint, buyer_id bigint, goods_total bigint)
RETURNS bigint LANGUAGE plpgsql VOLATILE AS $$
DECLARE
    v vouchers%ROWTYPE;
    used_total bigint;
    used_by_buyer bigint;
    amount bigint;
    checked_at timestamptz;
BEGIN
    SELECT * INTO v FROM vouchers WHERE id = v_id FOR UPDATE;
    checked_at := clock_timestamp();
    IF v.id IS NULL OR NOT v.active OR checked_at < v.starts_at OR checked_at >= v.ends_at
       OR buyer_id IS NULL OR goods_total IS NULL OR goods_total < v.min_subtotal THEN
        RAISE EXCEPTION 'VOUCHER_NOT_APPLICABLE';
    END IF;
    SELECT count(*), count(*) FILTER (WHERE user_id = buyer_id)
      INTO used_total, used_by_buyer
      FROM orders
      WHERE voucher_id = v.id AND status NOT IN ('CANCELLED','RETURNED')
        AND NOT (payment_method = 'QR' AND status = 'PENDING' AND hold_until <= checked_at);
    IF used_total >= v.usage_limit OR used_by_buyer >= v.usage_limit_per_user THEN
        RAISE EXCEPTION 'VOUCHER_LIMIT_REACHED';
    END IF;
    amount := CASE WHEN v.discount_type = 'FIXED' THEN v.discount_value
              ELSE least(floor(goods_total::numeric * v.discount_value / 100)::bigint, v.max_discount) END;
    IF amount <= 0 OR amount >= goods_total THEN
        RAISE EXCEPTION 'VOUCHER_NOT_APPLICABLE';
    END IF;
    RETURN amount;
END;
$$;

CREATE TABLE order_items (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id bigint NOT NULL REFERENCES orders,
    variant_id bigint NOT NULL REFERENCES product_variants,
    product_name text NOT NULL,
    sku varchar(64) NOT NULL,
    configuration text NOT NULL,
    warranty_months integer NOT NULL CHECK (warranty_months > 0),
    unit_price bigint NOT NULL CHECK (unit_price > 0),
    quantity integer NOT NULL CHECK (quantity > 0),
    line_total bigint GENERATED ALWAYS AS (unit_price * quantity) STORED,
    UNIQUE (order_id, variant_id)
);
CREATE INDEX order_items_by_sku ON order_items(variant_id, order_id);
CREATE TABLE order_status_history (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id bigint NOT NULL REFERENCES orders,
    status varchar(20) NOT NULL
        CHECK (status IN ('PENDING','CONFIRMED','SHIPPING','DELIVERED','CANCELLED','RETURNING','RETURNED')),
    actor_id bigint REFERENCES users,
    reason text,
    changed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE (order_id,status)
);
CREATE TABLE reviews (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_item_id bigint NOT NULL UNIQUE REFERENCES order_items,
    rating smallint NOT NULL CHECK (rating BETWEEN 1 AND 5),
    body text NOT NULL,
    visible boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now()
);

-- 3. Tiền thực nhận và hoàn tiền QR. Mỗi giao dịch có thể chưa khớp đơn.
CREATE TABLE bank_transactions (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    receiving_account text NOT NULL,
    bank_reference text NOT NULL,
    amount bigint NOT NULL CHECK (amount > 0),
    transfer_note text NOT NULL,
    credited_at timestamptz NOT NULL,
    recorded_by bigint NOT NULL REFERENCES users,
    recorded_at timestamptz NOT NULL DEFAULT now(),
    order_id bigint REFERENCES orders,
    status varchar(12) NOT NULL DEFAULT 'UNMATCHED' CHECK (status IN ('UNMATCHED','VERIFIED')),
    verified_by bigint REFERENCES users,
    verified_at timestamptz,
    note text,
    refund_status varchar(12) NOT NULL DEFAULT 'NONE' CHECK (refund_status IN ('NONE','PENDING','REFUNDED')),
    refund_amount bigint NOT NULL DEFAULT 0 CHECK (refund_amount BETWEEN 0 AND amount),
    refund_reference text UNIQUE,
    refunded_at timestamptz,
    refunded_by bigint REFERENCES users,
    UNIQUE (receiving_account, bank_reference),
    CHECK (nullif(btrim(receiving_account),'') IS NOT NULL AND nullif(btrim(bank_reference),'') IS NOT NULL),
    CHECK ((status = 'VERIFIED' AND order_id IS NOT NULL AND verified_by IS NOT NULL AND verified_at IS NOT NULL)
        OR (status = 'UNMATCHED' AND order_id IS NULL AND verified_by IS NULL AND verified_at IS NULL)),
    CHECK ((refund_status = 'NONE') = (refund_amount = 0)),
    CHECK ((refund_status = 'REFUNDED' AND refunded_at IS NOT NULL AND refunded_by IS NOT NULL
           AND nullif(btrim(refund_reference),'') IS NOT NULL)
        OR (refund_status <> 'REFUNDED' AND refunded_at IS NULL AND refunded_by IS NULL AND refund_reference IS NULL))
);
CREATE INDEX matched_transfers ON bank_transactions(order_id);
CREATE INDEX transfers_to_review ON bank_transactions(credited_at) WHERE status = 'UNMATCHED' OR refund_status = 'PENDING';

-- Không tái sử dụng khoản đã khớp hoặc ghi đè lần hoàn đã thực hiện.
CREATE FUNCTION protect_transfer() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (OLD.order_id IS NOT NULL AND NEW.order_id IS DISTINCT FROM OLD.order_id)
       OR (OLD.refund_status = 'REFUNDED' AND NEW IS DISTINCT FROM OLD) THEN
        RAISE EXCEPTION 'TRANSFER_LOCKED';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER protect_transfer_update BEFORE UPDATE ON bank_transactions
    FOR EACH ROW EXECUTE FUNCTION protect_transfer();

-- 4. Nhập trực tiếp và biến động vật lý
CREATE TABLE suppliers (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code varchar(40) NOT NULL UNIQUE,
    name text NOT NULL,
    phone varchar(20),
    email text,
    address text,
    active boolean NOT NULL DEFAULT true
);
-- Số lượng có dấu. Một lô hoàn có thể gồm cả máy đạt và máy lỗi.
CREATE TABLE stock_movements (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    variant_id bigint NOT NULL REFERENCES product_variants,
    kind varchar(16) NOT NULL CHECK (kind IN ('IMPORT','EXPORT','RETURN','ADJUSTMENT')),
    delta integer NOT NULL,
    damaged_qty integer NOT NULL DEFAULT 0 CHECK (damaged_qty >= 0),
    supplier_id bigint REFERENCES suppliers,
    reference_code varchar(40) CHECK (btrim(reference_code) <> ''),
    unit_cost bigint CHECK (unit_cost >= 0),
    order_id bigint,
    reason text,
    actor_id bigint NOT NULL REFERENCES users,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    FOREIGN KEY (order_id,variant_id) REFERENCES order_items(order_id,variant_id),
    UNIQUE (reference_code,variant_id),
    UNIQUE (order_id,variant_id,kind),
    CHECK (kind = 'RETURN' OR damaged_qty = 0),
    CHECK (damaged_qty = 0 OR nullif(btrim(reason),'') IS NOT NULL),
    CHECK ((kind = 'IMPORT' AND supplier_id IS NOT NULL AND reference_code IS NOT NULL AND unit_cost IS NOT NULL)
        OR (kind <> 'IMPORT' AND supplier_id IS NULL AND reference_code IS NULL AND unit_cost IS NULL)),
    CHECK (
        (kind = 'IMPORT' AND order_id IS NULL AND delta > 0)
        OR (kind = 'EXPORT' AND order_id IS NOT NULL AND delta < 0)
        OR (kind = 'RETURN' AND order_id IS NOT NULL AND delta >= 0 AND delta + damaged_qty > 0)
        OR (kind = 'ADJUSTMENT' AND order_id IS NULL AND delta <> 0
            AND nullif(btrim(reason),'') IS NOT NULL)
    )
);
CREATE INDEX movement_ledger ON stock_movements(variant_id,created_at DESC);

-- 5. Các mô hình đọc. Tách tổng hợp để không nhân đôi khi nối nhiều dòng dữ liệu.
CREATE VIEW sku_inventory AS
WITH physical AS (
    SELECT variant_id, sum(delta) AS on_hand
    FROM stock_movements GROUP BY variant_id
), held AS (
    SELECT i.variant_id,
           sum(i.quantity) FILTER (WHERE o.status = 'PENDING') AS temporary_qty,
           sum(i.quantity) FILTER (WHERE o.status = 'CONFIRMED') AS confirmed_qty
    FROM orders o JOIN order_items i ON i.order_id = o.id
    WHERE o.status = 'CONFIRMED'
       OR (o.status = 'PENDING' AND o.payment_method = 'QR' AND o.hold_until > statement_timestamp())
    GROUP BY i.variant_id
)
SELECT v.id AS variant_id, v.sku, coalesce(p.on_hand,0) AS on_hand,
       coalesce(h.temporary_qty,0) AS temporary_qty,
       coalesce(h.confirmed_qty,0) AS confirmed_qty,
       coalesce(p.on_hand,0) - coalesce(h.temporary_qty,0) - coalesce(h.confirmed_qty,0) AS available_qty
FROM product_variants v
LEFT JOIN physical p ON p.variant_id = v.id
LEFT JOIN held h ON h.variant_id = v.id;

CREATE VIEW order_warranties AS
SELECT i.id AS order_item_id, o.user_id, o.order_code, i.sku, i.product_name, i.warranty_months,
       (o.delivered_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS starts_on,
       ((o.delivered_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date
          + make_interval(months => i.warranty_months))::date AS expires_on
FROM orders o JOIN order_items i ON i.order_id = o.id
WHERE o.status = 'DELIVERED';

CREATE VIEW order_money AS
WITH qr AS (
    SELECT order_id, sum(amount) AS received,
           sum(refund_amount) FILTER (WHERE refund_status = 'PENDING') AS pending,
           sum(refund_amount) FILTER (WHERE refund_status = 'REFUNDED') AS settled
    FROM bank_transactions WHERE status = 'VERIFIED' GROUP BY order_id
)
SELECT o.id AS order_id, o.total_due,
       CASE WHEN o.payment_method = 'COD' AND o.payment_status = 'PAID' THEN o.total_due
            ELSE coalesce(q.received,0) END AS received,
       coalesce(q.pending,0) AS refund_pending, coalesce(q.settled,0) AS refunded,
       CASE WHEN o.payment_method = 'COD' AND o.status IN ('CONFIRMED','SHIPPING')
            THEN o.total_due ELSE 0 END AS collect_on_delivery
FROM orders o LEFT JOIN qr q ON q.order_id = o.id;

-- Chốt đơn COD hoặc cấp giữ QR: gọi TRƯỚC khi thêm phần giữ mới.
-- Khóa theo thứ tự tăng dần, sau đó đọc tồn bằng câu lệnh riêng ở READ COMMITTED.
CREATE FUNCTION require_stock(ids bigint[], quantities integer[])
RETURNS void LANGUAGE plpgsql VOLATILE AS $$
DECLARE
    n integer;
BEGIN
    IF ids IS NULL OR quantities IS NULL
        OR cardinality(ids) = 0 OR cardinality(ids) <> cardinality(quantities)
        OR cardinality(ids) <> (SELECT count(DISTINCT x) FROM unnest(ids) x)
        OR EXISTS (SELECT FROM unnest(quantities) q WHERE q IS NULL OR q <= 0) THEN
        RAISE EXCEPTION 'INVALID_STOCK_REQUEST';
    END IF;
    PERFORM v.id FROM product_variants v JOIN products p ON p.id = v.product_id
      WHERE v.id = ANY(ids) AND v.active AND p.active ORDER BY v.id FOR UPDATE OF v;
    GET DIAGNOSTICS n = ROW_COUNT;
    IF n <> cardinality(ids) OR EXISTS (
        SELECT FROM unnest(ids,quantities) AS req(id,qty)
        JOIN sku_inventory s ON s.variant_id = req.id
        WHERE s.available_qty < req.qty
    ) THEN
        RAISE EXCEPTION 'STOCK_UNAVAILABLE';
    END IF;
END;
$$;
COMMIT;
