-- Chạy trên database thử đã nạp schema.sql. Dữ liệu thử sẽ rollback.
-- Identity có thể nhảy số sau ROLLBACK, không dùng trên dữ liệu thật.
BEGIN;
SET LOCAL plpgsql.check_asserts = on;
DO $test$
DECLARE
    staff bigint; buyer bigint; brand bigint; cat bigint; model bigint;
    small_id bigint; large_id bigint; supplier bigint; cpu_key bigint; gpu_key bigint;
    qr bigint; cod bigint; item bigint; tx bigint; voucher bigint;
    -- Mốc tương lai để tạo phiên chưa hết hạn dù chạy bài thử ngoài giờ hỗ trợ.
    at_time timestamptz := ((now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date + 1 + time '08:00')
                           AT TIME ZONE 'Asia/Ho_Chi_Minh';
    moment timestamptz;
    pct bigint;
BEGIN
    INSERT INTO users(email,password_hash,full_name,role)
      VALUES ('staff@example.test','fixture-only','Admin','ADMIN') RETURNING id INTO staff;
    INSERT INTO users(email,password_hash,full_name)
      VALUES ('buyer@example.test','fixture-only','Khách') RETURNING id INTO buyer;
    INSERT INTO brands(name) VALUES ('Hãng A') RETURNING id INTO brand;
    INSERT INTO categories(name) VALUES ('Phổ thông') RETURNING id INTO cat;
    INSERT INTO products(brand_id,name,slug)
      VALUES (brand,'Mẫu A15','a15') RETURNING id INTO model;
    INSERT INTO product_categories VALUES (model,cat);
    INSERT INTO categories(name) VALUES ('Văn phòng') RETURNING id INTO cat;
    INSERT INTO product_categories VALUES (model,cat);
    ASSERT (SELECT count(*)=2 FROM product_categories WHERE product_id=model);
    INSERT INTO cpus(brand,series,model) VALUES ('Intel','Core i5','1335U') RETURNING id INTO cpu_key;
    INSERT INTO gpus(brand,model,type) VALUES ('Intel','Iris Xe','INTEGRATED') RETURNING id INTO gpu_key;
    INSERT INTO product_variants(product_id,sku,cpu_id,ram_gb,ssd_gb,gpu_id,color,list_price,warranty_months)
      VALUES (model,'A16T',cpu_key,16,1024,gpu_key,'Bạc',18900000,12) RETURNING id INTO small_id;
    INSERT INTO product_variants(product_id,sku,cpu_id,ram_gb,ssd_gb,gpu_id,color,list_price,warranty_months)
      VALUES (model,'A32',cpu_key,32,512,gpu_key,'Bạc',17900000,12) RETURNING id INTO large_id;
    ASSERT NOT EXISTS (SELECT FROM product_variants WHERE product_id=model AND ram_gb=32 AND ssd_gb=1024);
    BEGIN
        INSERT INTO product_variants(product_id,sku,cpu_id,ram_gb,ssd_gb,gpu_id,color,list_price,warranty_months)
        VALUES (model,'DUP',cpu_key,32,512,gpu_key,'Bạc',17900000,12);
        RAISE EXCEPTION 'Duplicate variant accepted';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;
    INSERT INTO suppliers(code,name) VALUES ('S1','Nhà cung cấp mẫu') RETURNING id INTO supplier;
    ASSERT (SELECT on_hand=0 FROM sku_inventory WHERE variant_id=large_id);
    INSERT INTO stock_movements(variant_id,kind,delta,supplier_id,reference_code,unit_cost,actor_id)
      VALUES (small_id,'IMPORT',2,supplier,'PN01',17500000,staff),
             (large_id,'IMPORT',1,supplier,'PN01',16800000,staff);
    BEGIN
        INSERT INTO stock_movements(variant_id,kind,delta,supplier_id,reference_code,unit_cost,actor_id)
          VALUES (large_id,'IMPORT',1,supplier,'PN01',16800000,staff);
        RAISE EXCEPTION 'Duplicate import accepted';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;
    -- Việt Nam UTC+7. Thử biên bằng timestamp có múi giờ tường minh.
    FOREACH moment IN ARRAY ARRAY[at_time - interval '1 second', at_time + interval '12 hours 30 minutes',
                                  at_time + interval '15 hours'] LOOP
        BEGIN
            INSERT INTO orders(order_code,user_id,request_key,recipient,phone,shipping_address,payment_method,
                               subtotal,transfer_code,created_at,pay_by,hold_until)
              VALUES ('BAD',buyer,gen_random_uuid(),'Test','0','VN','QR',17900000,'BAD',moment,
                      moment+interval '15 min',moment+interval '30 min');
            RAISE EXCEPTION 'Invalid QR creation time accepted: %', moment;
        EXCEPTION WHEN check_violation THEN NULL;
        END;
    END LOOP;
    moment := at_time + interval '12 hours 29 minutes 59 seconds';
    INSERT INTO orders(order_code,user_id,request_key,recipient,phone,shipping_address,payment_method,
                       subtotal,transfer_code,created_at,pay_by,hold_until)
      VALUES ('LAST',buyer,gen_random_uuid(),'Test','0','VN','QR',17900000,'LAST',moment,
              moment+interval '15 min',moment+interval '30 min');
    BEGIN
        UPDATE orders SET hold_until=hold_until+interval '1 minute' WHERE order_code='LAST';
        RAISE EXCEPTION 'QR extension accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    UPDATE orders SET status='CANCELLED', cancel_reason='test' WHERE order_code='LAST';
    INSERT INTO vouchers(code,min_subtotal,discount_type,discount_value,starts_at,ends_at,usage_limit_per_user)
      VALUES ('SMOKE_LAP300',15000000,'FIXED',300000,now()-interval '1 day',now()+interval '1 day',1)
      RETURNING id INTO voucher;
    INSERT INTO vouchers(code,discount_type,discount_value,max_discount,starts_at,ends_at,usage_limit)
      VALUES ('P10','PERCENTAGE',10,500000,now()-interval '1 day',now()+interval '1 day',1)
      RETURNING id INTO pct;
    ASSERT voucher_discount(pct,buyer,17900000)=500000;
    ASSERT voucher_discount(pct,buyer,1234567)=123456;
    ASSERT voucher_discount(voucher,buyer,17900000)=300000;
    INSERT INTO orders(order_code,user_id,request_key,recipient,phone,shipping_address,payment_method,subtotal,created_at,voucher_id,voucher_code,discount)
      VALUES ('COD01',buyer,gen_random_uuid(),'Khách','0000000000','TP.HCM','COD',17900000,at_time+interval '15 hours',pct,'P10',500000)
      RETURNING id INTO cod;
    BEGIN
        PERFORM voucher_discount(pct,buyer,17900000);
        RAISE EXCEPTION 'COD pending did not reserve voucher';
    EXCEPTION WHEN raise_exception THEN
        IF SQLERRM <> 'VOUCHER_LIMIT_REACHED' THEN RAISE; END IF;
    END;
    INSERT INTO order_items(order_id,variant_id,product_name,sku,configuration,warranty_months,unit_price,quantity)
      VALUES (cod,large_id,'Mẫu A15','A32','i5 / 32 / 512',12,17900000,1);
    ASSERT (SELECT available_qty=1 FROM sku_inventory WHERE variant_id=large_id);
    PERFORM require_stock(ARRAY[large_id],ARRAY[1]);
    INSERT INTO orders(order_code,user_id,request_key,recipient,phone,shipping_address,payment_method,
                       subtotal,voucher_id,voucher_code,discount,transfer_code,created_at,pay_by,hold_until)
      VALUES ('DH1042',buyer,gen_random_uuid(),'Khách','0000000000','TP.HCM','QR',
              17900000,voucher,'SMOKE_LAP300',300000,'LT1042',at_time,at_time+interval '15 min',at_time+interval '30 min')
      RETURNING id INTO qr;
    INSERT INTO order_items(order_id,variant_id,product_name,sku,configuration,warranty_months,unit_price,quantity)
      VALUES (qr,large_id,'Mẫu A15','A32','i5 / 32 / 512',12,17900000,1) RETURNING id INTO item;
    BEGIN
        PERFORM voucher_discount(voucher,buyer,17900000);
        RAISE EXCEPTION 'Voucher reused';
    EXCEPTION WHEN raise_exception THEN
        IF SQLERRM <> 'VOUCHER_LIMIT_REACHED' THEN RAISE; END IF;
    END;
    BEGIN
        INSERT INTO orders(order_code,user_id,request_key,recipient,phone,shipping_address,payment_method,
                           subtotal,transfer_code,created_at,pay_by,hold_until)
          VALUES ('OTHER',buyer,gen_random_uuid(),'Test','0','VN','QR',17900000,'OTHER',at_time,
                  at_time+interval '15 min',at_time+interval '30 min');
        RAISE EXCEPTION 'Second pending QR accepted';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;
    UPDATE orders SET reported_at=at_time+interval '5 minutes',payment_status='PENDING_VERIFICATION' WHERE id=qr;
    ASSERT (SELECT total_due=17600000 AND paid_at IS NULL AND hold_until=at_time+interval '30 min' FROM orders WHERE id=qr);
    ASSERT (SELECT temporary_qty=1 AND available_qty=0 FROM sku_inventory WHERE variant_id=large_id);
    BEGIN
        PERFORM require_stock(ARRAY[small_id,large_id],ARRAY[1,1]);
        RAISE EXCEPTION 'Oversold';
    EXCEPTION WHEN raise_exception THEN
        IF SQLERRM <> 'STOCK_UNAVAILABLE' THEN RAISE; END IF;
    END;
    ASSERT (SELECT available_qty=2 FROM sku_inventory WHERE variant_id=small_id);
    BEGIN
        UPDATE orders SET status='CONFIRMED' WHERE id=qr;
        RAISE EXCEPTION 'Unpaid QR confirmed';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    INSERT INTO bank_transactions(receiving_account,bank_reference,amount,transfer_note,
        credited_at,recorded_by,order_id,status,verified_by,verified_at)
      VALUES ('DEMO','BANK01',17600000,'LT1042',now(),staff,qr,'VERIFIED',staff,at_time+interval '12 minutes') RETURNING id INTO tx;
    BEGIN
        INSERT INTO bank_transactions(receiving_account,bank_reference,amount,transfer_note,credited_at,recorded_by)
          VALUES ('DEMO','BANK01',17600000,'LT1042',now(),staff);
        RAISE EXCEPTION 'Duplicate credit accepted';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;
    UPDATE orders SET status='CONFIRMED',payment_status='PAID',paid_at=now() WHERE id=qr;
    ASSERT (SELECT available_qty=0 AND confirmed_qty=1 AND temporary_qty=0 FROM sku_inventory WHERE variant_id=large_id);
    ASSERT (SELECT received=17600000 AND collect_on_delivery=0 FROM order_money WHERE order_id=qr);
    UPDATE orders SET status='SHIPPING' WHERE id=qr;
    INSERT INTO stock_movements(variant_id,order_id,kind,delta,actor_id) VALUES (large_id,qr,'EXPORT',-1,staff);
    ASSERT (SELECT available_qty=0 AND confirmed_qty=0 AND on_hand=0 FROM sku_inventory WHERE variant_id=large_id);
    ASSERT NOT EXISTS (SELECT FROM order_warranties WHERE order_item_id=item);
    UPDATE orders SET status='DELIVERED',delivered_at='2026-03-14 18:00:00+00' WHERE id=qr;
    UPDATE product_variants SET warranty_months=6,list_price=19900000 WHERE id=large_id;
    ASSERT (SELECT expires_on=DATE '2027-03-15' FROM order_warranties WHERE order_item_id=item);
    ASSERT (SELECT line_total=17900000 FROM order_items WHERE id=item);
    INSERT INTO reviews(order_item_id,rating,body) VALUES (item,5,'Đúng cấu hình');
    UPDATE orders SET status='CANCELLED',cancel_reason='Hết hàng' WHERE id=cod;
    ASSERT voucher_discount(pct,buyer,17900000)=500000;
    -- Đơn QR hôm trước đã quá hạn, tác vụ dọn đơn chưa chạy.
    moment := at_time - interval '2 days';
    INSERT INTO orders(order_code,user_id,request_key,recipient,phone,shipping_address,payment_method,
                        subtotal,transfer_code,created_at,pay_by,hold_until,voucher_id,voucher_code,discount)
      VALUES ('OLD',buyer,gen_random_uuid(),'Khách','0000000000','TP.HCM','QR',
              18900000,'OLD1',moment,moment+interval '15 minutes',moment+interval '30 minutes',pct,'P10',500000)
      RETURNING id INTO qr;
    ASSERT voucher_discount(pct,buyer,18900000)=500000;
    INSERT INTO order_items(order_id,variant_id,product_name,sku,configuration,warranty_months,unit_price,quantity)
      VALUES (qr,small_id,'Mẫu A15','A16T','i5 / 16 / 1TB',12,18900000,1);
    ASSERT (SELECT available_qty=2 AND temporary_qty=0 FROM sku_inventory WHERE variant_id=small_id);
    UPDATE orders SET status='CANCELLED',payment_status='EXPIRED',cancel_reason='Hết hạn giữ' WHERE id=qr;
    -- Tiền về sau hủy vẫn tra được, không giữ lại máy.
    INSERT INTO bank_transactions(receiving_account,bank_reference,amount,transfer_note,credited_at,recorded_by)
      VALUES ('DEMO','LATE',18400000,'OLD1',now(),staff) RETURNING id INTO tx;
    ASSERT (SELECT received=0 FROM order_money WHERE order_id=qr);
    UPDATE bank_transactions SET order_id=qr,status='VERIFIED',verified_at=now(),verified_by=staff,
           refund_status='PENDING',refund_amount=18400000 WHERE id=tx;
    ASSERT (SELECT refund_pending=18400000 FROM order_money WHERE order_id=qr);
    ASSERT (SELECT available_qty=2 FROM sku_inventory WHERE variant_id=small_id);
    BEGIN
        UPDATE bank_transactions SET order_id=cod WHERE id=tx;
        RAISE EXCEPTION 'Reassigned payment accepted';
    EXCEPTION WHEN raise_exception THEN
        IF SQLERRM <> 'TRANSFER_LOCKED' THEN RAISE; END IF;
    END;
    -- Hàng COD giao thất bại: nhận về một máy đạt, một máy lỗi.
    PERFORM require_stock(ARRAY[small_id],ARRAY[2]);
    INSERT INTO orders(order_code,user_id,request_key,recipient,phone,shipping_address,payment_method,subtotal,status)
      VALUES ('COD02',buyer,gen_random_uuid(),'Khách','0000000000','TP.HCM','COD',37800000,'CONFIRMED')
      RETURNING id INTO cod;
    INSERT INTO order_items(order_id,variant_id,product_name,sku,configuration,warranty_months,unit_price,quantity)
      VALUES (cod,small_id,'Mẫu A15','A16T','i5 / 16 / 1TB',12,18900000,2);
    ASSERT (SELECT collect_on_delivery=37800000 AND received=0 FROM order_money WHERE order_id=cod);
    UPDATE orders SET status='SHIPPING' WHERE id=cod;
    INSERT INTO stock_movements(variant_id,order_id,kind,delta,actor_id) VALUES (small_id,cod,'EXPORT',-2,staff);
    UPDATE orders SET status='RETURNING' WHERE id=cod;
    ASSERT (SELECT available_qty=0 FROM sku_inventory WHERE variant_id=small_id);
    UPDATE orders SET status='RETURNED' WHERE id=cod;
    INSERT INTO stock_movements(variant_id,order_id,kind,delta,damaged_qty,reason,actor_id)
      VALUES (small_id,cod,'RETURN',1,1,'Một máy bị móp',staff);
    ASSERT (SELECT available_qty=1 FROM sku_inventory WHERE variant_id=small_id);
    ASSERT (SELECT received=0 AND collect_on_delivery=0 FROM order_money WHERE order_id=cod);
    ASSERT NOT EXISTS (SELECT FROM order_warranties WHERE order_code='COD02');

    -- Chuyển thêm một giao dịch. Hoàn toàn bộ khoản dư đúng một lần.
    SELECT id INTO qr FROM orders WHERE order_code='DH1042';
    INSERT INTO bank_transactions(receiving_account,bank_reference,amount,transfer_note,
        credited_at,recorded_by,order_id,status,verified_by,verified_at)
      VALUES ('DEMO','BANK02',400000,'LT1042',now(),staff,qr,'VERIFIED',staff,at_time+interval '12 minutes') RETURNING id INTO tx;
    BEGIN
        UPDATE bank_transactions SET refund_status='PENDING',refund_amount=400001 WHERE id=tx;
        RAISE EXCEPTION 'Refund exceeded transfer';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    UPDATE bank_transactions SET refund_status='PENDING',refund_amount=400000 WHERE id=tx;
    ASSERT (SELECT received=18000000 AND refunded=0 AND refund_pending=400000 FROM order_money WHERE order_id=qr);
    UPDATE bank_transactions SET refund_status='REFUNDED',refund_reference='RF01',refunded_by=staff,
      refunded_at=now() WHERE id=tx;
    ASSERT (SELECT received-refunded=total_due AND refund_pending=0 FROM order_money WHERE order_id=qr);
    BEGIN
        UPDATE bank_transactions SET refund_reference='RF02' WHERE id=tx;
        RAISE EXCEPTION 'Second refund accepted';
    EXCEPTION WHEN raise_exception THEN
        IF SQLERRM <> 'TRANSFER_LOCKED' THEN RAISE; END IF;
    END;
    -- Ca riêng cho chuyển dư 100.000 đ và hoàn đúng phần thừa.
    INSERT INTO orders(order_code,user_id,request_key,recipient,phone,shipping_address,payment_method,
                       subtotal,transfer_code,created_at,pay_by,hold_until)
      VALUES ('EXTRA',buyer,gen_random_uuid(),'Test','0','VN','QR',17600000,'EXTRA',at_time,
              at_time+interval '15 min',at_time+interval '30 min') RETURNING id INTO qr;
    INSERT INTO bank_transactions(receiving_account,bank_reference,amount,transfer_note,
        credited_at,recorded_by,order_id,status,verified_by,verified_at)
      VALUES ('DEMO','BANK03',17700000,'EXTRA',now(),staff,qr,'VERIFIED',staff,now()) RETURNING id INTO tx;
    UPDATE bank_transactions SET refund_status='REFUNDED',refund_amount=100000,refund_reference='RF03',
      refunded_at=now(),refunded_by=staff WHERE id=tx;
    ASSERT (SELECT refund_amount=100000 AND amount-refund_amount=17600000 FROM bank_transactions WHERE id=tx);
    ASSERT (SELECT received-refunded=total_due FROM order_money WHERE order_id=qr);
    RAISE NOTICE 'PASS: SKU, import, QR hours, voucher, holds, shipment, warranty, expiry, COD return, refund';
END;
$test$;
ROLLBACK;
