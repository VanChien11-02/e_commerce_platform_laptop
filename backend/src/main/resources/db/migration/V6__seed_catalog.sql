-- Dữ liệu mẫu danh mục laptop (TV5, chạy sau V2-V5 của TV1) — khớp cấu trúc frontend/src/shared/mock/seedData.ts
-- Tránh toàn bộ giá trị UNIQUE cố định trong database/smoke-test.sql:
--   brands.name: 'Hãng A'
--   categories.name: 'Phổ thông', 'Văn phòng'
--   products.slug: 'a15'
--   cpus: ('Intel', 'Core i5', '1335U')
--   gpus: ('Intel', 'Iris Xe')
--   product_variants.sku: 'A16T', 'A32', 'DUP'
--   suppliers.code: 'S1'
-- Không tạo users giả hoặc stock_movements. Fail-fast khi DB đã có bản ghi trùng khóa mẫu; giữ nguyên dữ liệu cũ không trùng.

-- 1. Hãng sản xuất (3)
INSERT INTO brands (name) VALUES
    ('Dell'),
    ('Lenovo'),
    ('ASUS');

-- 2. Danh mục (4)
INSERT INTO categories (name) VALUES
    ('Học tập & Sinh viên'),
    ('Doanh nhân & Văn phòng'),
    ('Lập trình'),
    ('Đồ họa & Gaming');

-- 3. CPU (5)
INSERT INTO cpus (brand, series, model) VALUES
    ('Intel', 'Core i5', '13420H'),
    ('AMD', 'Ryzen 7', '7840U'),
    ('Intel', 'Core i7', '13700H'),
    ('AMD', 'Ryzen 5', '7530U'),
    ('Intel', 'Core Ultra 5', '125H');

-- 4. GPU (4)
INSERT INTO gpus (brand, model, type) VALUES
    ('Intel', 'Iris Xe Graphics', 'INTEGRATED'),
    ('AMD', 'Radeon 780M', 'INTEGRATED'),
    ('NVIDIA', 'RTX 4060 8GB', 'DEDICATED'),
    ('NVIDIA', 'RTX 4050 6GB', 'DEDICATED');

-- 5. Mẫu laptop (6) — weight_grams là số nguyên gram theo V1
INSERT INTO products (brand_id, name, slug, description, screen, weight_grams, active) VALUES
    (
        (SELECT id FROM brands WHERE name = 'Dell'),
        'Dell A15 Gen 13',
        'dell-a15-gen13',
        'Dòng máy phổ biến cho sinh viên và văn phòng với 4 phiên bản cấu hình nguyên bộ từ 8 GB đến 32 GB RAM. Trọng lượng nhẹ 1,4 kg, bàn phím số tiện lợi, tản nhiệt êm. Đồ họa tích hợp Intel Iris Xe phù hợp văn phòng và lập trình cơ bản.',
        '15.6" FHD IPS',
        1400,
        true
    ),
    (
        (SELECT id FROM brands WHERE name = 'Lenovo'),
        'Lenovo B14 Pro',
        'lenovo-b14-pro',
        'Ultrabook gọn nhẹ màn hình OLED sắc nét, có sẵn cấu hình RAM 32 GB và SSD 1 TB nguyên bản. Pin bền bỉ cùng chip Ryzen 7 tiết kiệm điện. RAM hàn trên bo mạch nên cần chọn đúng cấu hình ngay từ đầu.',
        '14" 2.8K OLED',
        1350,
        true
    ),
    (
        (SELECT id FROM brands WHERE name = 'ASUS'),
        'ASUS Studio C16 RTX',
        'asus-studio-c16',
        'Laptop hiệu năng cao trang bị GPU rời NVIDIA RTX 40 series cho dựng hình 3D, biên tập video và kỹ thuật. Màn hình 16 inch 165Hz chuẩn màu 100% sRGB. Trọng lượng 2,1 kg kèm sạc công suất lớn.',
        '16" QHD+ 165Hz',
        2100,
        true
    ),
    (
        (SELECT id FROM brands WHERE name = 'Dell'),
        'Dell A14 Lite',
        'dell-a14-lite',
        'Mẫu laptop phổ thông dưới 14 triệu tối ưu cho ghi chép bài giảng và tác vụ văn phòng cơ bản. Gọn nhẹ dễ mang theo giảng đường hàng ngày. Chỉ có tùy chọn RAM 8 GB và 16 GB.',
        '14" FHD IPS',
        1320,
        true
    ),
    (
        (SELECT id FROM brands WHERE name = 'Lenovo'),
        'Lenovo B15 Ultra',
        'lenovo-b15-ultra',
        'Mẫu máy văn phòng cao cấp dùng chip Intel Core Ultra tối ưu pin và hội họp trực tuyến. Vỏ nhôm chắc chắn, đầy đủ cổng HDMI và USB-C, bảo hành 24 tháng.',
        '15.6" 2.2K IPS',
        1580,
        true
    ),
    (
        (SELECT id FROM brands WHERE name = 'ASUS'),
        'ASUS Creator C14 Compact',
        'asus-creator-c14',
        'Kết hợp kích thước nhỏ gọn 14.5 inch và card đồ họa rời RTX 4050 cho thiết kế di động. Nhẹ chỉ 1,65 kg nhưng vẫn hỗ trợ render video và Figma nặng.',
        '14.5" 2.5K 120Hz',
        1650,
        true
    );

-- 6. Gán danh mục cho mẫu laptop (12)
INSERT INTO product_categories (product_id, category_id)
SELECT p.id, c.id
FROM (VALUES
    ('dell-a15-gen13', 'Học tập & Sinh viên'),
    ('dell-a15-gen13', 'Doanh nhân & Văn phòng'),
    ('dell-a15-gen13', 'Lập trình'),
    ('lenovo-b14-pro', 'Doanh nhân & Văn phòng'),
    ('lenovo-b14-pro', 'Lập trình'),
    ('asus-studio-c16', 'Lập trình'),
    ('asus-studio-c16', 'Đồ họa & Gaming'),
    ('dell-a14-lite', 'Học tập & Sinh viên'),
    ('dell-a14-lite', 'Doanh nhân & Văn phòng'),
    ('lenovo-b15-ultra', 'Doanh nhân & Văn phòng'),
    ('lenovo-b15-ultra', 'Lập trình'),
    ('asus-creator-c14', 'Đồ họa & Gaming')
) AS m(slug, category_name)
JOIN products p ON p.slug = m.slug
JOIN categories c ON c.name = m.category_name;

-- 7. Ảnh mẫu laptop cục bộ (7)
INSERT INTO product_images (product_id, url, alt_text, position)
SELECT p.id, i.url, i.alt_text, i.position
FROM (VALUES
    ('dell-a15-gen13', '/images/products/laptop-silver.svg', 'Dell A15 Gen 13 bạc', 0),
    ('dell-a15-gen13', '/images/studio-laptop-hero.jpg', 'Dell A15 Gen 13 góc nghiêng', 1),
    ('lenovo-b14-pro', '/images/products/laptop-slate.svg', 'Lenovo B14 Pro xám đậm', 0),
    ('asus-studio-c16', '/images/products/laptop-gaming.svg', 'ASUS Studio C16 RTX đen nhám', 0),
    ('dell-a14-lite', '/images/products/laptop-silver.svg', 'Dell A14 Lite bạc', 0),
    ('lenovo-b15-ultra', '/images/products/laptop-slate.svg', 'Lenovo B15 Ultra xanh thép', 0),
    ('asus-creator-c14', '/images/products/laptop-gaming.svg', 'ASUS Creator C14 Compact xám titan', 0)
) AS i(slug, url, alt_text, position)
JOIN products p ON p.slug = i.slug;

-- 8. 14 phiên bản cấu hình (SKU)
INSERT INTO product_variants (
    product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, sale_price, warranty_months, active
)
SELECT
    p.id,
    v.sku,
    c.id,
    v.ram_gb,
    v.ssd_gb,
    g.id,
    v.color,
    v.list_price,
    v.sale_price,
    v.warranty_months,
    true
FROM (VALUES
    ('dell-a15-gen13',   'A15-8',   'Intel', 'Core i5',      '13420H',  8,  512, 'Intel',  'Iris Xe Graphics', 'Bạc',       14900000::bigint, NULL::bigint,     12),
    ('dell-a15-gen13',   'A15-16',  'Intel', 'Core i5',      '13420H', 16,  512, 'Intel',  'Iris Xe Graphics', 'Bạc',       16900000::bigint, NULL::bigint,     12),
    ('dell-a15-gen13',   'A15-32',  'Intel', 'Core i5',      '13420H', 32,  512, 'Intel',  'Iris Xe Graphics', 'Bạc',       17900000::bigint, NULL::bigint,     12),
    ('dell-a15-gen13',   'A15-16T', 'Intel', 'Core i5',      '13420H', 16, 1024, 'Intel',  'Iris Xe Graphics', 'Bạc',       18900000::bigint, NULL::bigint,     12),
    ('lenovo-b14-pro',   'B14-16',  'AMD',   'Ryzen 7',      '7840U',  16,  512, 'AMD',    'Radeon 780M',      'Xám đậm',   17500000::bigint, NULL::bigint,     12),
    ('lenovo-b14-pro',   'B14-32',  'AMD',   'Ryzen 7',      '7840U',  32, 1024, 'AMD',    'Radeon 780M',      'Xám đậm',   19900000::bigint, NULL::bigint,     12),
    ('asus-studio-c16',  'C16-16G', 'Intel', 'Core i7',      '13700H', 16, 1024, 'NVIDIA', 'RTX 4060 8GB',     'Đen nhám',  28500000::bigint, 26900000::bigint, 24),
    ('asus-studio-c16',  'C16-32G', 'Intel', 'Core i7',      '13700H', 32, 1024, 'NVIDIA', 'RTX 4060 8GB',     'Đen nhám',  31900000::bigint, 29900000::bigint, 24),
    ('dell-a14-lite',    'A14-8',   'AMD',   'Ryzen 5',      '7530U',   8,  512, 'AMD',    'Radeon 780M',      'Bạc',       12900000::bigint, NULL::bigint,     12),
    ('dell-a14-lite',    'A14-16',  'AMD',   'Ryzen 5',      '7530U',  16,  512, 'AMD',    'Radeon 780M',      'Bạc',       14200000::bigint, NULL::bigint,     12),
    ('lenovo-b15-ultra', 'B15-16',  'Intel', 'Core Ultra 5', '125H',   16,  512, 'Intel',  'Iris Xe Graphics', 'Xanh thép', 21500000::bigint, 20400000::bigint, 24),
    ('lenovo-b15-ultra', 'B15-32',  'Intel', 'Core Ultra 5', '125H',   32, 1024, 'Intel',  'Iris Xe Graphics', 'Xanh thép', 24900000::bigint, NULL::bigint,     24),
    ('asus-creator-c14', 'C14-16',  'Intel', 'Core i7',      '13700H', 16,  512, 'NVIDIA', 'RTX 4050 6GB',     'Xám titan', 23900000::bigint, 22900000::bigint, 24),
    ('asus-creator-c14', 'C14-32',  'Intel', 'Core i7',      '13700H', 32, 1024, 'NVIDIA', 'RTX 4050 6GB',     'Xám titan', 26500000::bigint, NULL::bigint,     24)
) AS v(slug, sku, cpu_brand, cpu_series, cpu_model, ram_gb, ssd_gb, gpu_brand, gpu_model, color, list_price, sale_price, warranty_months)
JOIN products p ON p.slug = v.slug
JOIN cpus c ON c.brand = v.cpu_brand AND c.series = v.cpu_series AND c.model = v.cpu_model
JOIN gpus g ON g.brand = v.gpu_brand AND g.model = v.gpu_model;

-- 9. Nhà cung cấp mẫu (2)
INSERT INTO suppliers (code, name, phone, email, address, active) VALUES
    ('NCC-DIGI', 'Nhà phân phối Công nghệ Số Việt', '02839112233', 'nhaphang@digiviet.vn', 'Quận 10, TP.HCM', true),
    ('NCC-TECH', 'Công ty Phân phối Laptop Miền Nam', '02838445566', 'kho@laptopmiennam.vn', 'Quận Bình Thạnh, TP.HCM', true);

-- Kiểm chứng đúng tập bản ghi mẫu vừa chèn (không đếm toàn bảng để không chặn dữ liệu cũ không trùng)
DO $$
BEGIN
    IF (SELECT count(*) FROM brands WHERE name IN ('Dell', 'Lenovo', 'ASUS')) <> 3 THEN
        RAISE EXCEPTION 'SEED_COUNT_MISMATCH: brands';
    END IF;
    IF (SELECT count(*) FROM categories WHERE name IN ('Học tập & Sinh viên', 'Doanh nhân & Văn phòng', 'Lập trình', 'Đồ họa & Gaming')) <> 4 THEN
        RAISE EXCEPTION 'SEED_COUNT_MISMATCH: categories';
    END IF;
    IF (SELECT count(*) FROM cpus WHERE (brand, series, model) IN (
        ('Intel', 'Core i5', '13420H'),
        ('AMD', 'Ryzen 7', '7840U'),
        ('Intel', 'Core i7', '13700H'),
        ('AMD', 'Ryzen 5', '7530U'),
        ('Intel', 'Core Ultra 5', '125H')
    )) <> 5 THEN
        RAISE EXCEPTION 'SEED_COUNT_MISMATCH: cpus';
    END IF;
    IF (SELECT count(*) FROM gpus WHERE (brand, model) IN (
        ('Intel', 'Iris Xe Graphics'),
        ('AMD', 'Radeon 780M'),
        ('NVIDIA', 'RTX 4060 8GB'),
        ('NVIDIA', 'RTX 4050 6GB')
    )) <> 4 THEN
        RAISE EXCEPTION 'SEED_COUNT_MISMATCH: gpus';
    END IF;
    IF (SELECT count(*) FROM products WHERE slug IN (
        'dell-a15-gen13', 'lenovo-b14-pro', 'asus-studio-c16',
        'dell-a14-lite', 'lenovo-b15-ultra', 'asus-creator-c14'
    )) <> 6 THEN
        RAISE EXCEPTION 'SEED_COUNT_MISMATCH: products';
    END IF;
    IF (SELECT count(*) FROM product_categories pc JOIN products p ON p.id = pc.product_id WHERE p.slug IN (
        'dell-a15-gen13', 'lenovo-b14-pro', 'asus-studio-c16',
        'dell-a14-lite', 'lenovo-b15-ultra', 'asus-creator-c14'
    )) <> 12 THEN
        RAISE EXCEPTION 'SEED_COUNT_MISMATCH: product_categories';
    END IF;
    IF (SELECT count(*) FROM product_images pi JOIN products p ON p.id = pi.product_id WHERE p.slug IN (
        'dell-a15-gen13', 'lenovo-b14-pro', 'asus-studio-c16',
        'dell-a14-lite', 'lenovo-b15-ultra', 'asus-creator-c14'
    )) <> 7 THEN
        RAISE EXCEPTION 'SEED_COUNT_MISMATCH: product_images';
    END IF;
    IF (SELECT count(*) FROM product_variants WHERE sku IN (
        'A15-8', 'A15-16', 'A15-32', 'A15-16T',
        'B14-16', 'B14-32',
        'C16-16G', 'C16-32G',
        'A14-8', 'A14-16',
        'B15-16', 'B15-32',
        'C14-16', 'C14-32'
    )) <> 14 THEN
        RAISE EXCEPTION 'SEED_COUNT_MISMATCH: product_variants';
    END IF;
    IF (SELECT count(*) FROM suppliers WHERE code IN ('NCC-DIGI', 'NCC-TECH')) <> 2 THEN
        RAISE EXCEPTION 'SEED_COUNT_MISMATCH: suppliers';
    END IF;
END;
$$;
